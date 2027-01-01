package by.bsuir.docflow.docflow_backend.documents.dto;

/** принимает текст нового комментария к документу. */
public record DocumentCommentRequest(
        String comment,
        Long parentCommentId,
        Integer pageNumber
) {
}
