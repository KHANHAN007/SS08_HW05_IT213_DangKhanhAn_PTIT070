package com.dangkhanhan.multitenantrag.dto;

public record ReferenceDocumentDto(
        String documentId,
        String tenantId,
        String title,
        String content,
        double similarityScore
) {
}
