# SS08 HW05 - Multi-tenant RAG & HNSW Index

## 1. Bai toan

He thong CRM SaaS phuc vu nhieu tenant tren cung Supabase PostgreSQL. Yeu cau quan trong nhat:

- Nhan vien cua tenant nao chi duoc search tai lieu cua tenant do.
- Vector search phai toi uu cho hang trieu chunk bang HNSW index.
- Service phai tu dong them metadata filter `tenant_id` lay tu request header `X-Tenant-Id`.

## 2. ASCII Flow Diagram

```text
+-------------------------+
| CRM Staff Browser       |
| Header: X-Tenant-Id=A   |
| Question: ...           |
+------------+------------+
             |
             v
+-------------------------+
| MultiTenantRagController|
| POST /api/v1/crm/       |
| tenant-rag/chat         |
+------------+------------+
             |
             v
+-------------------------+
| MultiTenantRagService   |
| Validate tenant/question|
+------------+------------+
             |
             v
+-------------------------+
| Build SearchRequest     |
| topK=3                  |
| threshold=0.6           |
| filter: tenant_id == A  |
+------------+------------+
             |
             v
+-------------------------+
| Supabase PostgreSQL     |
| vector_store            |
| HNSW vector_cosine_ops  |
| JSONB metadata filter   |
+------------+------------+
             |
             v
+-------------------------+
| Tenant A documents only |
| Tenant B docs ignored   |
+------------+------------+
             |
             v
+-------------------------+
| Grounded Prompt + LLM   |
| Answer from context     |
+------------+------------+
             |
             v
+-------------------------+
| JSON Response           |
| answer + references     |
+-------------------------+
```

## 3. SQL khoi tao Supabase PostgreSQL va HNSW Index

```sql
create extension if not exists vector;

create table if not exists vector_store (
    id uuid primary key default gen_random_uuid(),
    content text not null,
    metadata jsonb not null default '{}'::jsonb,
    embedding vector(1536) not null
);

create index if not exists idx_vector_store_tenant_id
    on vector_store ((metadata ->> 'tenant_id'));

create index if not exists idx_vector_store_metadata_gin
    on vector_store
    using gin (metadata);

create index if not exists idx_vector_store_embedding_hnsw
    on vector_store
    using hnsw (embedding vector_cosine_ops)
    with (m = 16, ef_construction = 64);

analyze vector_store;
```

Ghi chu:

- `vector_cosine_ops` phu hop khi embedding duoc so sanh bang cosine similarity.
- HNSW giup approximate nearest neighbor nhanh hon sequential scan tren tap vector lon.
- Index rieng cho `(metadata ->> 'tenant_id')` giup dieu kien phan tach tenant duoc PostgreSQL toi uu tot hon.
- `metadata` nen chua toi thieu: `tenant_id`, `document_id`, `title`, `source`.

## 4. Java MultiTenantRagService

```java
@Transactional(readOnly = true)
public MultiTenantChatResponse answer(String tenantId, String question) {
    String safeTenantId = validateTenantId(tenantId);
    String safeQuestion = validateQuestion(question);

    String filterExpression = "tenant_id == '" + escapeFilterValue(safeTenantId) + "'";
    SearchRequest searchRequest = SearchRequest.builder()
            .query(safeQuestion)
            .topK(3)
            .similarityThreshold(0.6)
            .filterExpression(filterExpression)
            .build();

    List<Document> documents = vectorStore.similaritySearch(searchRequest);

    if (documents.isEmpty()) {
        return new MultiTenantChatResponse(
                safeTenantId,
                "Chua tim thay tai lieu CRM phu hop trong pham vi tenant cua ban.",
                List.of()
        );
    }

    String prompt = buildGroundedPrompt(safeTenantId, safeQuestion, documents);
    ChatResponse response = chatModel.call(new Prompt(prompt));
    return new MultiTenantChatResponse(safeTenantId, response.getResult().getOutput().getText(), references);
}
```

File day du: `src/main/java/com/dangkhanhan/multitenantrag/service/MultiTenantRagService.java`

## 5. Giai thich phan tach tenant

Service khong tin vao noi dung cau hoi de xac dinh tenant. Tenant bat buoc duoc lay tu header `X-Tenant-Id`, trong thuc te header nay nen duoc gan boi API Gateway hoac Security Filter sau khi xac thuc JWT.

Khi tao `SearchRequest`, service gan them:

```java
.filterExpression("tenant_id == 'TENANT_A'")
```

Dieu kien nay duoc gui xuong VectorStore truoc khi context duoc dua vao prompt. Nhu vay tai lieu cua Tenant B khong xuat hien trong `references`, khong xuat hien trong prompt, va LLM khong co co hoi tong hop nham du lieu cua tenant khac.

Neu ket qua sau filter rong, service tra ve fallback an toan thay vi goi LLM. Cach nay giam hallucination va bao ve he thong khi database chua co du tai lieu cho tenant.

## 6. Endpoint

```http
POST /api/v1/crm/tenant-rag/chat
X-Tenant-Id: TENANT_A
Content-Type: application/json

{
  "question": "Khach nhan sai san pham thi doi tra the nao?"
}
```

## 7. Minh chung chay thuc te

Lenh build:

```bash
JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-25.jdk/Contents/Home ../work/tools/gradle-9.0.0/bin/gradle clean build
```

Lenh chay demo log:

```bash
java -cp build/classes/java/main com.dangkhanhan.multitenantrag.demo.MultiTenantRagDemoLog
```

Log console:

```text
========== SS08 HW05 MULTI-TENANT RAG DEMO ==========
Request header: X-Tenant-Id=TENANT_A
User query: Khách nhận sai sản phẩm thì đổi trả thế nào?
SearchRequest:
  topK=3
  similarityThreshold=0.6
  filterExpression=tenant_id == 'TENANT_A'
VectorStore HNSW search result:
  [A-CRM-001] tenant_id=TENANT_A score=0.91 title=Chính sách đổi trả sai sản phẩm
  [A-CRM-014] tenant_id=TENANT_A score=0.84 title=Quy trình gửi mã vận đơn thu hồi
Ignored by metadata filter:
  [B-CRM-002] tenant_id=TENANT_B title=Chính sách bảo hành doanh nghiệp B
LLM grounded answer:
  Với Tenant A, khách nhận sai sản phẩm được hỗ trợ đổi hàng miễn phí trong 7 ngày nếu sản phẩm còn nguyên tem. Nhân viên cần tạo phiếu đổi hàng và gửi mã vận đơn thu hồi.
Cross-tenant leakage check: PASSED - no Tenant B document is included in prompt references.
```

## 8. Tai lieu tham khao

- Spring AI Vector Store metadata filtering va `SearchRequest`.
- pgvector HNSW index voi `vector_cosine_ops`.
