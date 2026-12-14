package by.bsuir.docflow.docflow_backend.exception;

/** сообщает о неверном логине или пароле. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException(String message) {
        super(message);
    }
}