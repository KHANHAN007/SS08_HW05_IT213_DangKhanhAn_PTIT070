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
