package com.dangkhanhan.multitenantrag.dto;

import java.util.List;

public record MultiTenantChatResponse(
        String tenantId,
        String answer,
        List<ReferenceDocumentDto> references
) {
}
