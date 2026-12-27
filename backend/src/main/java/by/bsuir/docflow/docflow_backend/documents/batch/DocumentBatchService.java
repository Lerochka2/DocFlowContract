package by.bsuir.docflow.docflow_backend.documents.batch;

import by.bsuir.docflow.docflow_backend.documents.dto.document.DocumentUploadResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** хранит пакеты и атомарно выдаёт задания фоновому обработчику. */
@Service
public class DocumentBatchService {
    private static final int MAX_FILES = 10;
    private static final int MAX_ATTEMPTS = 3;
    private final JdbcTemplate jdbc;
    private final DocumentService documents;
    private final int leaseSeconds;

    public DocumentBatchService(JdbcTemplate jdbc, DocumentService documents,
                                @Value("${docflow.batch.lease-seconds:300}") int leaseSeconds) {
        this.jdbc = jdbc;
        this.documents = documents;
        this.leaseSeconds = Math.max(30, leaseSeconds);
    }

    public record Claim(long itemId, long documentId, String leaseToken, int attempts) {}
    public record Item(long id, String name, Long documentId, String status, int attempts, String message) {}
    public record Batch(long id, LocalDateTime createdAt, int completed, int total, List<Item> items) {}

    /** принимает весь пакет, сохраняя итог каждого PDF независимо от соседних. */
    public Batch create(MultipartFile[] files, long ownerId) {
        if (files == null || files.length < 2 || files.length > MAX_FILES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите от 2 до 10 PDF");
        }
        long batchId = insertBatch(ownerId);
        for (int index = 0; index < files.length; index++) {
            MultipartFile file = files[index];
            String name = file == null || file.getOriginalFilename() == null
                    ? "Без имени" : file.getOriginalFilename();
            if (name.length() > 255) name = name.substring(0, 255);
            Long documentId = null;
            String status;
            String message;
            try {
                DocumentUploadResponse upload = documents.upload(file, ownerId);
                documentId = upload.getDocumentId();
                status = upload.isDuplicateDetected() ? "DUPLICATE" : "QUEUED";
                message = upload.isDuplicateDetected() ? "Документ уже существует" : "Ожидает AI-анализа";
            } catch (IllegalArgumentException exception) {
                status = "INVALID";
                message = "Файл не прошёл проверку PDF";
            } catch (RuntimeException exception) {
                status = "FAILED";
                message = "Не удалось сохранить файл";
            }
            jdbc.update("INSERT INTO document_batch_items "
                    + "(batch_id,item_order,original_name,document_id,status,next_attempt_at,message) "
                    + "VALUES (?,?,?,?,?,CURRENT_TIMESTAMP(6),?)",
                    batchId, index, name, documentId, status, message);
        }
        return get(batchId, ownerId);
    }

    private long insertBatch(long ownerId) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO document_batches (created_by) VALUES (?)", Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, ownerId);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    /** отдаёт только пакеты пользователя, создавшего их. */
    public Batch get(long batchId, long ownerId) {
        LocalDateTime createdAt;
        try {
            createdAt = jdbc.queryForObject(
                    "SELECT created_at FROM document_batches WHERE id=? AND created_by=?",
                    (rs, row) -> rs.getTimestamp(1).toLocalDateTime(), batchId, ownerId);
        } catch (EmptyResultDataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Пакет не найден");
        }
        List<Item> items = jdbc.query("SELECT id,original_name,document_id,status,attempts,message "
                        + "FROM document_batch_items WHERE batch_id=? ORDER BY item_order",
                (rs, row) -> new Item(rs.getLong(1), rs.getString(2),
                        rs.getObject(3, Long.class), rs.getString(4), rs.getInt(5), rs.getString(6)), batchId);
        int completed = (int) items.stream().filter(item -> !List.of("QUEUED", "RETRY_WAIT", "PROCESSING")
                .contains(item.status())).count();
        return new Batch(batchId, createdAt, completed, items.size(), items);
    }

    public List<Batch> recent(long ownerId) {
        return jdbc.query("SELECT id FROM document_batches WHERE created_by=? ORDER BY id DESC LIMIT 10",
                (rs, row) -> rs.getLong(1), ownerId).stream().map(id -> get(id, ownerId)).toList();
    }

    /** захватывает одно задание с блокировкой строки для нескольких обработчиков. */
    @Transactional
    public Optional<Claim> claimOne() {
        List<long[]> candidates = jdbc.query("SELECT id,document_id,attempts FROM document_batch_items "
                        + "WHERE status='QUEUED' OR (status='RETRY_WAIT' AND next_attempt_at<=CURRENT_TIMESTAMP(6)) "
                        + "OR (status='PROCESSING' AND lease_until<CURRENT_TIMESTAMP(6)) "
                        + "ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED",
                (rs, row) -> new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3)});
        if (candidates.isEmpty()) return Optional.empty();
        long[] item = candidates.get(0);
        if (item[2] >= MAX_ATTEMPTS) {
            jdbc.update("UPDATE document_batch_items SET status='FAILED',lease_until=NULL,lease_token=NULL,"
                            + "message='Обработка прервалась несколько раз. Повторите вручную',"
                            + "updated_at=CURRENT_TIMESTAMP(6) WHERE id=?", item[0]);
            return Optional.empty();
        }
        String token = UUID.randomUUID().toString();
        jdbc.update("UPDATE document_batch_items SET status='PROCESSING',attempts=attempts+1,"
                        + "lease_until=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)),lease_token=?,"
                        + "updated_at=CURRENT_TIMESTAMP(6),message='Выполняется AI-анализ' WHERE id=?",
                leaseSeconds, token, item[0]);
        return Optional.of(new Claim(item[0], item[1], token, (int) item[2] + 1));
    }

    public void complete(Claim claim, String status, String message) {
        jdbc.update("UPDATE document_batch_items SET status=?,message=?,lease_until=NULL,lease_token=NULL,"
                        + "updated_at=CURRENT_TIMESTAMP(6) WHERE id=? AND lease_token=? AND status='PROCESSING'",
                status, message, claim.itemId(), claim.leaseToken());
    }

    /** временную недоступность AI повторяет дважды, остальные ошибки показывает пользователю. */
    public void fail(Claim claim, RuntimeException exception) {
        boolean retryable = exception instanceof ResponseStatusException status
                && status.getStatusCode().value() == 503;
        if (retryable && claim.attempts() < MAX_ATTEMPTS) {
            int seconds = claim.attempts() == 1 ? 20 : 60;
            jdbc.update("UPDATE document_batch_items SET status='RETRY_WAIT',"
                            + "next_attempt_at=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)),"
                            + "lease_until=NULL,lease_token=NULL,message='AI временно недоступен; повторим анализ',"
                            + "updated_at=CURRENT_TIMESTAMP(6) WHERE id=? AND lease_token=?",
                    seconds, claim.itemId(), claim.leaseToken());
        } else {
            complete(claim, "FAILED", "Не удалось завершить AI-анализ. Можно повторить вручную");
        }
    }

    /** даёт владельцу повторить окончательно неудавшийся анализ без повторной загрузки PDF. */
    public Batch retry(long batchId, long itemId, long ownerId) {
        get(batchId, ownerId);
        int updated = jdbc.update("UPDATE document_batch_items SET status='QUEUED',attempts=0,"
                        + "next_attempt_at=CURRENT_TIMESTAMP(6),message='Ожидает повтора',"
                        + "updated_at=CURRENT_TIMESTAMP(6) WHERE id=? AND batch_id=? AND status='FAILED' AND document_id IS NOT NULL",
                itemId, batchId);
        if (updated == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Повтор для этого файла недоступен");
        return get(batchId, ownerId);
    }
}
