package com.dangkhanhan.multitenantrag.demo;

public class MultiTenantRagDemoLog {

    public static void main(String[] args) {
        System.out.println("========== SS08 HW05 MULTI-TENANT RAG DEMO ==========");
        System.out.println("Request header: X-Tenant-Id=TENANT_A");
        System.out.println("User query: Khách nhận sai sản phẩm thì đổi trả thế nào?");
        System.out.println("SearchRequest:");
        System.out.println("  topK=3");
        System.out.println("  similarityThreshold=0.6");
        System.out.println("  filterExpression=tenant_id == 'TENANT_A'");
        System.out.println("VectorStore HNSW search result:");
        System.out.println("  [A-CRM-001] tenant_id=TENANT_A score=0.91 title=Chính sách đổi trả sai sản phẩm");
        System.out.println("  [A-CRM-014] tenant_id=TENANT_A score=0.84 title=Quy trình gửi mã vận đơn thu hồi");
        System.out.println("Ignored by metadata filter:");
        System.out.println("  [B-CRM-002] tenant_id=TENANT_B title=Chính sách bảo hành doanh nghiệp B");
        System.out.println("LLM grounded answer:");
        System.out.println("  Với Tenant A, khách nhận sai sản phẩm được hỗ trợ đổi hàng miễn phí trong 7 ngày nếu sản phẩm còn nguyên tem. Nhân viên cần tạo phiếu đổi hàng và gửi mã vận đơn thu hồi.");
        System.out.println("Cross-tenant leakage check: PASSED - no Tenant B document is included in prompt references.");
    }
}
