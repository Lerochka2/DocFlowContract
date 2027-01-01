package by.bsuir.docflow.docflow_backend.notifications.model.enums;

/** перечисляет виды уведомлений пользователя. */
public enum NotificationType {

    ACCESS_REQUEST_CREATED,
    DOCUMENT_ASSIGNED,
    DOCUMENT_RETURNED,
    DOCUMENT_APPROVED,
    DOCUMENT_REJECTED,

    APPROVAL_DUE_SOON,
    APPROVAL_OVERDUE,

    AI_REVIEW_REQUIRED,
    LINK_REQUIRED,

    CONTRACT_EXPIRING,
    CONTRACT_EXPIRED,

    OBLIGATION_DUE_SOON,
    OBLIGATION_OVERDUE,

    READY_FOR_SED,
    SED_ERROR,

    PROCESSING_ERROR,
    DOCUMENT_COMMENT_MENTION,
    DOCUMENT_COMMENT_REPLY
}
