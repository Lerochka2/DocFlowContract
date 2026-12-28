package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentPageTextService;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** собирает предложения сроков и фиксирует решения специалиста без автоматического принятия дат. */
@Service
public class ObligationService {
    private final ObligationRepository repository;
    private final DocumentRepository documents;
    private final DocumentLinkRepository links;
    private final DocumentAccessService access;
    private final DocumentPageTextService pages;
    private final ObligationTextExtractor extractor;
    private final AppUserRepository users;

    public ObligationService(ObligationRepository repository, DocumentRepository documents,
                             DocumentLinkRepository links, DocumentAccessService access,
                             DocumentPageTextService pages, ObligationTextExtractor extractor,
                             AppUserRepository users) {
        this.repository = repository;
        this.documents = documents;
        this.links = links;
        this.access = access;
        this.pages = pages;
        this.extractor = extractor;
        this.users = users;
    }

    @Transactional
    public List<ObligationResponse> list(Long documentId) {
        Document document = getDocument(documentId);
        access.requireAccess(document);
        if (!isRelevant(document)) return List.of();
        Document contract = resolveContract(document);
        if (contract == null) return List.of();
        if (!document.getId().equals(contract.getId())) access.requireAccess(contract);
        scanDocument(document, contract);
        if (document.getId().equals(contract.getId())) {
            links.findByContractDocumentIdOrderByCreatedAtDesc(contract.getId()).stream()
                    .map(link -> link.getChildDocument())
                    .filter(access::canAccess)
                    .filter(this::isRelevant)
                    .forEach(child -> scanDocument(child, contract));
        }
        return repository.findByContractDocumentIdOrderByIdDesc(contract.getId()).stream()
                .filter(item -> access.canAccess(item.getSourceDocument()))
                .map(this::toResponse).toList();
    }

    @Transactional
    public void scan(Long documentId) {
        Document source = getDocument(documentId);
        access.requireAccess(source);
        if (!isRelevant(source)) return;
        Document contract = resolveContract(source);
        if (contract == null) return;
        if (!source.getId().equals(contract.getId())) access.requireAccess(contract);
        scanDocument(source, contract);
    }

    @Transactional
    public ObligationResponse confirm(Long documentId, Long obligationId, ConfirmObligationRequest request) {
        ContractObligation proposal = proposalForReview(documentId, obligationId);
        if (request == null || request.dueDate() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите проверенную дату исполнения");
        }
        if (request.supersedesId() != null) {
            if (proposal.getSourceDocument().getId().equals(proposal.getContractDocument().getId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Заменить срок основного договора можно только через связанное допсоглашение");
            }
            ContractObligation previous = repository.findById(request.supersedesId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Заменяемое обязательство не найдено"));
            access.requireAccess(previous.getSourceDocument());
            if (!previous.getContractDocument().getId().equals(proposal.getContractDocument().getId())
                    || previous.getKind() != proposal.getKind()
                    || previous.getStatus() != ObligationStatus.CONFIRMED
                    || !isCurrentFile(previous)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Заменяемое обязательство должно быть действующим сроком того же договора и вида");
            }
            previous.setStatus(ObligationStatus.SUPERSEDED);
            proposal.setSupersedes(previous);
            repository.save(previous);
        }
        proposal.setDueDate(request.dueDate());
        proposal.setStatus(ObligationStatus.CONFIRMED);
        proposal.setReviewedBy(currentSpecialist());
        proposal.setReviewedAt(LocalDateTime.now());
        return toResponse(repository.save(proposal));
    }

    @Transactional
    public ObligationResponse reject(Long documentId, Long obligationId) {
        ContractObligation proposal = proposalForReview(documentId, obligationId);
        proposal.setStatus(ObligationStatus.REJECTED);
        proposal.setReviewedBy(currentSpecialist());
        proposal.setReviewedAt(LocalDateTime.now());
        return toResponse(repository.save(proposal));
    }

    @Transactional
    public ObligationResponse complete(Long documentId, Long obligationId) {
        currentSpecialist();
        ContractObligation item = findForDocument(documentId, obligationId);
        if (item.getStatus() != ObligationStatus.CONFIRMED || !isCurrentFile(item)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Завершить можно только действующее подтверждённое обязательство");
        }
        if (item.getCompletedAt() == null) item.setCompletedAt(LocalDateTime.now());
        return toResponse(repository.save(item));
    }

    private void scanDocument(Document source, Document contract) {
        Long fileId = source.getFile().getId();
        if (!repository.findBySourceDocumentIdAndSourceFileIdOrderByIdAsc(source.getId(), fileId).isEmpty()) return;
        List<ContractObligation> proposed = new ArrayList<>();
        for (ExtractedObligation suggestion : extractor.extract(pages.listCurrentPages(source))) {
            ContractObligation item = new ContractObligation();
            item.setSourceDocument(source);
            item.setContractDocument(contract);
            item.setSourceFileId(fileId);
            item.setKind(suggestion.kind());
            item.setDueDate(suggestion.dueDate());
            item.setPageNumber(suggestion.pageNumber());
            item.setExcerpt(suggestion.excerpt());
            item.setEvidenceHash(hash(suggestion));
            item.setStatus(ObligationStatus.PROPOSED);
            proposed.add(item);
        }
        if (!proposed.isEmpty()) repository.saveAll(proposed);
    }

    private String hash(ExtractedObligation suggestion) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String source = suggestion.kind() + "|" + suggestion.dueDate() + "|"
                    + suggestion.pageNumber() + "|" + suggestion.excerpt();
            return HexFormat.of().formatHex(digest.digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 недоступен", error);
        }
    }

    private ContractObligation proposalForReview(Long documentId, Long obligationId) {
        currentSpecialist();
        ContractObligation item = findForDocument(documentId, obligationId);
        if (item.getStatus() != ObligationStatus.PROPOSED || !isCurrentFile(item)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Предложение уже рассмотрено или относится к прежней версии PDF");
        }
        return item;
    }

    private ContractObligation findForDocument(Long documentId, Long obligationId) {
        Document source = getDocument(documentId);
        access.requireAccess(source);
        ContractObligation item = repository.findById(obligationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Обязательство не найдено"));
        if (!item.getSourceDocument().getId().equals(documentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Обязательство не относится к документу");
        }
        access.requireAccess(item.getContractDocument());
        return item;
    }

    private Document resolveContract(Document source) {
        if (source.getDocumentType() == DocumentType.CONTRACT) return source;
        return links.findByChildDocumentId(source.getId())
                .map(link -> link.getContractDocument()).orElse(null);
    }

    private boolean isRelevant(Document source) {
        return source.getDocumentType() == DocumentType.CONTRACT
                || source.getDocumentType() == DocumentType.AMENDMENT_CHANGE
                || source.getDocumentType() == DocumentType.AMENDMENT_PROLONGATION;
    }

    private boolean isCurrentFile(ContractObligation item) {
        return item.getSourceDocument().getFile() != null
                && item.getSourceFileId().equals(item.getSourceDocument().getFile().getId());
    }

    private ObligationResponse toResponse(ContractObligation item) {
        return new ObligationResponse(item.getId(), item.getContractDocument().getId(),
                item.getSourceDocument().getId(), item.getKind(), item.getDueDate(),
                item.getPageNumber(), item.getExcerpt(), item.getStatus(), isCurrentFile(item),
                item.getSupersedes() == null ? null : item.getSupersedes().getId(),
                item.getReviewedAt(), item.getCompletedAt());
    }

    private AppUser currentSpecialist() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getAuthorities().stream().noneMatch(authority ->
                List.of("ROLE_ADMIN", "ROLE_DOCUMENT_OPERATOR", "ROLE_LAWYER", "ROLE_CONTRACT_MANAGER")
                        .contains(authority.getAuthority()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Подтверждение сроков доступно только специалисту");
        }
        return users.findByLogin(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Текущий пользователь не найден"));
    }

    private Document getDocument(Long id) {
        return documents.findById(id).orElseThrow(() ->
                new DocumentNotFoundException("Документ с ID " + id + " не найден"));
    }
}
