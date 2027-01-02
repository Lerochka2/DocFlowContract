package by.bsuir.docflow.docflow_backend.documents.batch;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BatchQueueMetricsTest {
    @Test
    void exposesWaitingAndExpiredLeasesWithoutDocumentData() {
        var jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:queue_metrics;DB_CLOSE_DELAY=-1"));
        jdbc.execute("CREATE TABLE IF NOT EXISTS document_batch_items (status VARCHAR(30), lease_until TIMESTAMP)");
        jdbc.execute("DELETE FROM document_batch_items");
        jdbc.update("INSERT INTO document_batch_items(status,lease_until) VALUES('QUEUED',NULL)");
        jdbc.update("INSERT INTO document_batch_items(status,lease_until) VALUES('RETRY_WAIT',NULL)");
        jdbc.update("INSERT INTO document_batch_items(status,lease_until) VALUES('PROCESSING',DATEADD('SECOND',-1,CURRENT_TIMESTAMP))");

        var registry = new SimpleMeterRegistry();
        new BatchQueueMetrics(jdbc, registry);
        assertEquals(2.0, registry.get("docflow.batch.waiting").gauge().value());
        assertEquals(1.0, registry.get("docflow.batch.stale.leases").gauge().value());
    }

    @Test
    void oldestReadyAgeIgnoresScheduledRetriesAndRecentQueueTraffic() {
        var jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:queue_age;MODE=MySQL;DB_CLOSE_DELAY=-1"));
        jdbc.execute("CREATE TABLE document_batch_items (status VARCHAR(30), lease_until TIMESTAMP, "
                + "updated_at TIMESTAMP, next_attempt_at TIMESTAMP)");
        jdbc.update("INSERT INTO document_batch_items(status,updated_at,next_attempt_at) "
                + "VALUES('QUEUED',DATEADD('SECOND',-610,CURRENT_TIMESTAMP),CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO document_batch_items(status,updated_at,next_attempt_at) "
                + "VALUES('RETRY_WAIT',DATEADD('SECOND',-900,CURRENT_TIMESTAMP),DATEADD('SECOND',60,CURRENT_TIMESTAMP))");
        var registry = new SimpleMeterRegistry();
        new BatchQueueMetrics(jdbc, registry);
        double age = registry.get("docflow.batch.oldest.ready.age.seconds").gauge().value();
        org.junit.jupiter.api.Assertions.assertTrue(age >= 600 && age < 630);
        jdbc.update("UPDATE document_batch_items SET status='DONE' WHERE status='QUEUED'");
        assertEquals(0.0, registry.get("docflow.batch.oldest.ready.age.seconds").gauge().value());
    }
}
