package by.bsuir.docflow.docflow_backend.documents.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/** показывает администратору состояние сохранённой очереди и зависшие задания. */
@RestController
@RequestMapping("/api/admin/processing-health")
public class BatchMonitoringController {
    private final JdbcTemplate jdbc;

    public BatchMonitoringController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping
    public Map<String, Object> get() {
        Map<String, Long> counts = new HashMap<>();
        jdbc.query("SELECT status,COUNT(*) FROM document_batch_items GROUP BY status",
                rs -> { counts.put(rs.getString(1), rs.getLong(2)); });
        Long staleLeases = jdbc.queryForObject("SELECT COUNT(*) FROM document_batch_items "
                        + "WHERE status='PROCESSING' AND lease_until<CURRENT_TIMESTAMP(6)", Long.class);
        Long waiting = jdbc.queryForObject("SELECT COUNT(*) FROM document_batch_items "
                        + "WHERE status IN ('QUEUED','RETRY_WAIT')", Long.class);
        return Map.of("statusCounts", counts, "waiting", waiting == null ? 0 : waiting,
                "staleLeases", staleLeases == null ? 0 : staleLeases);
    }
}
