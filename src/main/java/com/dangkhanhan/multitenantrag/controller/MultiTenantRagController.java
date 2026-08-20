package com.dangkhanhan.multitenantrag.controller;

import com.dangkhanhan.multitenantrag.dto.MultiTenantChatRequest;
import com.dangkhanhan.multitenantrag.dto.MultiTenantChatResponse;
import com.dangkhanhan.multitenantrag.service.MultiTenantRagService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/crm")
public class MultiTenantRagController {

    private static final Logger log = LoggerFactory.getLogger(MultiTenantRagController.class);

    private final MultiTenantRagService multiTenantRagService;

    public MultiTenantRagController(MultiTenantRagService multiTenantRagService) {
        this.multiTenantRagService = multiTenantRagService;
    }

    @PostMapping("/tenant-rag/chat")
    public MultiTenantChatResponse chat(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody MultiTenantChatRequest request
    ) {
        return multiTenantRagService.answer(tenantId, request == null ? null : request.question());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<MultiTenantChatResponse> handleBadRequest(IllegalArgumentException exception) {
        log.warn("Invalid multi-tenant RAG request: {}", exception.getMessage());
        return ResponseEntity.badRequest()
                .body(new MultiTenantChatResponse(null, exception.getMessage(), List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<MultiTenantChatResponse> handleRagFailure(Exception exception) {
        log.error("Multi-tenant RAG pipeline failed", exception);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new MultiTenantChatResponse(
                        null,
                        "Hệ thống CRM RAG hiện chưa thể truy vấn Supabase hoặc gọi LLM. Vui lòng thử lại sau.",
                        List.of()
                ));
    }
}
