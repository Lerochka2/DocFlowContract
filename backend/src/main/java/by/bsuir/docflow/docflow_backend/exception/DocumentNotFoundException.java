package by.bsuir.docflow.docflow_backend.exception;

/** сообщает, что запрошенный документ не найден. */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException(String message) {
        super(message);
    }
}