package by.bsuir.docflow.docflow_backend.documents.batch;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** публикует число ожидающих и просроченных заданий без сведений о документах. */
@Component
public class BatchQueueMetrics {
    private final JdbcTemplate jdbc;

    public BatchQueueMetrics(JdbcTemplate jdbc, MeterRegistry registry) {
        this.jdbc = jdbc;
        Gauge.builder("docflow.batch.waiting", this, BatchQueueMetrics::waiting)
                .description("Batch items waiting for processing or retry").register(registry);
        Gauge.builder("docflow.batch.stale.leases", this, BatchQueueMetrics::staleLeases)
                .description("Batch items whose worker lease expired").register(registry);
        Gauge.builder("docflow.batch.oldest.ready.age.seconds", this, BatchQueueMetrics::oldestReadyAgeSeconds)
                .description("Age of the oldest batch item ready to be claimed, in seconds").register(registry);
    }

    private double waiting() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM document_batch_items "
                + "WHERE status IN ('QUEUED','RETRY_WAIT')", Long.class);
        return count == null ? 0 : count;
    }

    private double staleLeases() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM document_batch_items "
                + "WHERE status='PROCESSING' AND lease_until<CURRENT_TIMESTAMP", Long.class);
        return count == null ? 0 : count;
    }

    private double oldestReadyAgeSeconds() {
        Long seconds = jdbc.queryForObject("SELECT GREATEST(0,COALESCE(TIMESTAMPDIFF(SECOND, "
                + "MIN(CASE WHEN status='RETRY_WAIT' THEN next_attempt_at ELSE updated_at END), "
                + "CURRENT_TIMESTAMP(6)),0)) FROM document_batch_items "
                + "WHERE status='QUEUED' OR (status='RETRY_WAIT' AND next_attempt_at<=CURRENT_TIMESTAMP(6))",
                Long.class);
        return seconds == null ? 0 : seconds;
    }
}
