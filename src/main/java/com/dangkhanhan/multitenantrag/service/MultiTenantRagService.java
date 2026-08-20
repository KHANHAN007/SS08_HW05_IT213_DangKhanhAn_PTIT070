package com.dangkhanhan.multitenantrag.service;

import com.dangkhanhan.multitenantrag.dto.MultiTenantChatResponse;
import com.dangkhanhan.multitenantrag.dto.ReferenceDocumentDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Service
public class MultiTenantRagService {

    private static final Logger log = LoggerFactory.getLogger(MultiTenantRagService.class);

    private static final int TOP_K = 3;
    private static final double SIMILARITY_THRESHOLD = 0.6;

    private final VectorStore vectorStore;
    private final ChatModel chatModel;

    public MultiTenantRagService(VectorStore vectorStore, ChatModel chatModel) {
        this.vectorStore = vectorStore;
        this.chatModel = chatModel;
    }

    @Transactional(readOnly = true)
    public MultiTenantChatResponse answer(String tenantId, String question) {
        String safeTenantId = validateTenantId(tenantId);
        String safeQuestion = validateQuestion(question);

        String filterExpression = "tenant_id == '" + escapeFilterValue(safeTenantId) + "'";
        SearchRequest searchRequest = SearchRequest.builder()
                .query(safeQuestion)
                .topK(TOP_K)
                .similarityThreshold(SIMILARITY_THRESHOLD)
                .filterExpression(filterExpression)
                .build();

        log.info("RAG query received. tenantId={}, topK={}, threshold={}, filter={}",
                safeTenantId, TOP_K, SIMILARITY_THRESHOLD, filterExpression);

        List<Document> documents = vectorStore.similaritySearch(searchRequest);
        List<ReferenceDocumentDto> references = documents.stream()
                .map(this::toReferenceDocument)
                .toList();

        log.info("VectorStore returned {} document(s) after tenant metadata filter for tenantId={}",
                references.size(), safeTenantId);

        if (references.isEmpty()) {
            return noContextFallback(safeTenantId);
        }

        String prompt = buildGroundedPrompt(safeTenantId, safeQuestion, references);
        ChatResponse response = chatModel.call(new Prompt(prompt));
        String answer = response.getResult().getOutput().getText();

        log.info("LLM answer generated for tenantId={}: {}", safeTenantId, answer);
        return new MultiTenantChatResponse(safeTenantId, answer, references);
    }

    private String validateTenantId(String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalArgumentException("X-Tenant-Id header is required");
        }

        String trimmed = tenantId.trim();
        if (!trimmed.matches("[A-Za-z0-9_-]{2,64}")) {
            throw new IllegalArgumentException("X-Tenant-Id contains invalid characters");
        }
        return trimmed;
    }

    private String validateQuestion(String question) {
        if (!StringUtils.hasText(question)) {
            throw new IllegalArgumentException("question must not be blank");
        }
        return question.trim();
    }

    private String escapeFilterValue(String value) {
        return value.replace("'", "\\'");
    }

    private ReferenceDocumentDto toReferenceDocument(Document document) {
        Map<String, Object> metadata = document.getMetadata();
        return new ReferenceDocumentDto(
                metadataValue(metadata, "document_id", document.getId()),
                metadataValue(metadata, "tenant_id", "UNKNOWN"),
                metadataValue(metadata, "title", "Untitled CRM document"),
                document.getText(),
                document.getScore() == null ? 0.0 : document.getScore()
        );
    }

    private String metadataValue(Map<String, Object> metadata, String key, String defaultValue) {
        Object value = metadata.get(key);
        return value == null || !StringUtils.hasText(value.toString()) ? defaultValue : value.toString();
    }

    private MultiTenantChatResponse noContextFallback(String tenantId) {
        String answer = """
                Hiện tại hệ thống chưa tìm thấy tài liệu CRM phù hợp trong phạm vi tenant của bạn.
                Để tránh trả lời sai hoặc sử dụng dữ liệu ngoài phạm vi được phép, yêu cầu này sẽ được chuyển cho nhân viên phụ trách kiểm tra thủ công.
                """;
        return new MultiTenantChatResponse(tenantId, answer, List.of());
    }

    private String buildGroundedPrompt(String tenantId, String question, List<ReferenceDocumentDto> references) {
        return """
                Bạn là CRM RAG Assistant trong hệ thống SaaS đa khách hàng.

                Quy tắc bắt buộc:
                - Chỉ trả lời bằng tài liệu CRM nằm trong tenantId = %s.
                - Không dùng kiến thức ngoài context.
                - Không nhắc hoặc suy đoán dữ liệu của tenant khác.
                - Nếu context không đủ, nói rõ chưa đủ dữ liệu và đề xuất chuyển xử lý thủ công.
                - Trả lời bằng tiếng Việt, ngắn gọn và chuyên nghiệp.

                Câu hỏi của nhân viên:
                %s

                Context đã được lọc theo tenant:
                %s

                Hãy trả về duy nhất câu trả lời cuối cùng.
                """.formatted(tenantId, question, formatReferences(references));
    }

    private String formatReferences(List<ReferenceDocumentDto> references) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < references.size(); i++) {
            ReferenceDocumentDto reference = references.get(i);
            builder.append(i + 1).append(". ")
                    .append("documentId=").append(reference.documentId()).append("\n")
                    .append("   tenantId=").append(reference.tenantId()).append("\n")
                    .append("   title=").append(reference.title()).append("\n")
                    .append("   score=").append(reference.similarityScore()).append("\n")
                    .append("   content=").append(reference.content()).append("\n");
        }
        return builder.toString();
    }
}
