-- ============================================================================
-- Politics 项目数据库初始化脚本
-- PostgreSQL 17 + pgvector + MyBatis-Plus
-- ============================================================================

-- 1. 启用扩展
-- ============================================================================
CREATE EXTENSION IF NOT EXISTS vector;     -- pgvector 向量存储（扩展名为 vector，非 pgvector）
CREATE EXTENSION IF NOT EXISTS pg_trgm;    -- 文本模糊搜索（可选）

-- ============================================================================
-- 2. 材料模块 (material)
-- ============================================================================

-- 2.1 原始材料表
CREATE TABLE IF NOT EXISTS material (
    id              BIGSERIAL       PRIMARY KEY,
    file_hash       VARCHAR(64)     NOT NULL UNIQUE,       -- SHA-256 哈希，去重
    original_filename VARCHAR(512),                        -- 原始文件名
    file_size       BIGINT,                                -- 文件大小（字节）
    content_type    VARCHAR(128),                          -- MIME 类型
    storage_key     VARCHAR(512),                          -- RustFS/S3 存储 key
    storage_url     VARCHAR(2048),                         -- RustFS/S3 访问 URL
    extracted_text  TEXT,                                  -- Tika 解析后的纯文本
    uploaded_at     TIMESTAMP       NOT NULL DEFAULT NOW(),-- 上传时间
    last_accessed_at TIMESTAMP,                            -- 最后访问时间
    access_count    INTEGER         NOT NULL DEFAULT 0,    -- 访问次数
    analyze_status  VARCHAR(32)     NOT NULL DEFAULT 'PENDING',  -- PENDING / PROCESSING / COMPLETED / FAILED
    analyze_error   TEXT                                   -- 分析失败原因
);

COMMENT ON TABLE  material IS '原始上传材料';
COMMENT ON COLUMN material.file_hash        IS 'SHA-256 文件哈希，用于去重';
COMMENT ON COLUMN material.extracted_text   IS 'Apache Tika 解析后的纯文本';
COMMENT ON COLUMN material.analyze_status   IS 'AI 分析状态: PENDING → PROCESSING → COMPLETED/FAILED';
COMMENT ON COLUMN material.analyze_error    IS '分析失败时的错误信息';

CREATE INDEX IF NOT EXISTS idx_material_file_hash ON material (file_hash);
CREATE INDEX IF NOT EXISTS idx_material_uploaded_at ON material (uploaded_at DESC);
CREATE INDEX IF NOT EXISTS idx_material_analyze_status ON material (analyze_status);

-- 2.2 AI 分析结果表
CREATE TABLE IF NOT EXISTS material_analyses (
    id                      BIGSERIAL       PRIMARY KEY,
    file_id                 BIGINT,                                  -- 关联 material.id（文本粘贴/网页抓取时为 NULL）
    source_type             INTEGER         NOT NULL DEFAULT 2,     -- 0=文本粘贴, 1=网页抓取, 2=文件上传
    content                 TEXT,                                    -- 原始文本内容
    ai_summary              TEXT,                                    -- AI 总体总结
    ai_trend_analysis       TEXT,                                    -- 政治风向 / 深层逻辑解析
    ai_highlights_json      JSONB,                                   -- 核心金句划线与解析 (JSON 数组)
    ai_knowledge_points_json JSONB                                   -- 提炼的相关知识点 (JSON 数组)
);

COMMENT ON TABLE  material_analyses IS 'AI 分析结果';
COMMENT ON COLUMN material_analyses.file_id                IS '关联 material.id，非文件来源时为 NULL';
COMMENT ON COLUMN material_analyses.source_type            IS '0=文本粘贴, 1=网页抓取, 2=文件上传';
COMMENT ON COLUMN material_analyses.ai_highlights_json     IS '金句划线 JSON 数组 [{text, analysis, position}]';
COMMENT ON COLUMN material_analyses.ai_knowledge_points_json IS '知识点 JSON 数组 [{title, explanation, tags}]';

CREATE INDEX IF NOT EXISTS idx_ma_file_id        ON material_analyses (file_id);
CREATE INDEX IF NOT EXISTS idx_ma_highlights_gin ON material_analyses USING gin (ai_highlights_json);
CREATE INDEX IF NOT EXISTS idx_ma_knowledge_gin  ON material_analyses USING gin (ai_knowledge_points_json);

-- ============================================================================
-- 3. 聊天模块 (chat)
-- ============================================================================

-- 3.1 会话表
CREATE TABLE IF NOT EXISTS conversations (
    id              BIGSERIAL       PRIMARY KEY,
    conversation_id VARCHAR(36)     NOT NULL UNIQUE,        -- UUID，对外暴露
    title           VARCHAR(256),                           -- 首条用户消息截断
    message_count   INTEGER         NOT NULL DEFAULT 0,     -- 消息总数
    created_at      TIMESTAMP       NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP       NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE  conversations IS '会话元数据，前端展示会话列表';
COMMENT ON COLUMN conversations.conversation_id IS 'UUID 格式会话标识，对外 API 使用';
COMMENT ON COLUMN conversations.title           IS '自动截取首条用户消息作为标题';
COMMENT ON COLUMN conversations.message_count  IS '会话中的消息条数（user + assistant）';

CREATE INDEX IF NOT EXISTS idx_conv_cid        ON conversations (conversation_id);
CREATE INDEX IF NOT EXISTS idx_conv_updated_at ON conversations (updated_at DESC);

-- 3.2 对话消息表（持久化完整聊天记录）
CREATE TABLE IF NOT EXISTS conversation_messages (
    id              BIGSERIAL       PRIMARY KEY,
    conversation_id VARCHAR(36)     NOT NULL,               -- 关联 conversations.conversation_id
    role            VARCHAR(16)     NOT NULL,               -- user / assistant
    content         TEXT            NOT NULL,               -- 消息正文
    created_at      TIMESTAMP       NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE  conversation_messages IS '原始对话消息，供前端展示完整历史';
COMMENT ON COLUMN conversation_messages.role    IS 'user=用户消息, assistant=AI 回复';
COMMENT ON COLUMN conversation_messages.content IS '消息全文（未经压缩）';

CREATE INDEX IF NOT EXISTS idx_cm_cid_created ON conversation_messages (conversation_id, created_at);

-- 3.3 长期记忆表（LLM 压缩摘要，JSONB 存储）
CREATE TABLE IF NOT EXISTS conversation_memories (
    id              BIGSERIAL       PRIMARY KEY,
    conversation_id VARCHAR(36)     NOT NULL,               -- 关联 conversations.conversation_id
    entities_json   JSONB           NOT NULL DEFAULT '[]',  -- Set<String> 关键实体
    timeline_json   JSONB           NOT NULL DEFAULT '[]',  -- List<TimelineEvent> 事件时间线
    conclusions_json JSONB          NOT NULL DEFAULT '[]',  -- List<String> 已得出结论
    turn_count      INTEGER         NOT NULL DEFAULT 0,     -- 当前轮次
    updated_at      TIMESTAMP       NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE  conversation_memories IS 'LLM 压缩的长期记忆，注入后续对话上下文';
COMMENT ON COLUMN conversation_memories.entities_json    IS '讨论过的关键实体: ["人名","组织","地点"]';
COMMENT ON COLUMN conversation_memories.timeline_json    IS '事件时间线: [{"event":"...","roundKey":"...","timestamp":"..."}]';
COMMENT ON COLUMN conversation_memories.conclusions_json IS '已得出的重要结论列表';
COMMENT ON COLUMN conversation_memories.turn_count       IS '已累计的对话轮数';

CREATE INDEX IF NOT EXISTS idx_cmem_cid        ON conversation_memories (conversation_id);
CREATE INDEX IF NOT EXISTS idx_cmem_entities   ON conversation_memories USING gin (entities_json);
CREATE INDEX IF NOT EXISTS idx_cmem_conclusions ON conversation_memories USING gin (conclusions_json);

-- ============================================================================
-- 4. 知识库模块 (knowledgebase)
-- ============================================================================

CREATE TABLE IF NOT EXISTS knowledge_bases (
    id              BIGSERIAL       PRIMARY KEY,
    name            VARCHAR(256)    NOT NULL,               -- 知识库名称
    file_hash       VARCHAR(64)     NOT NULL UNIQUE,        -- SHA-256 哈希，去重
    original_filename VARCHAR(512),                        -- 原始文件名
    file_size       BIGINT,                                -- 文件大小（字节）
    content_type    VARCHAR(128),                          -- MIME 类型
    storage_key     VARCHAR(512),                          -- RustFS/S3 存储 key
    storage_url     VARCHAR(2048),                         -- RustFS/S3 访问 URL
    uploaded_at     TIMESTAMP       NOT NULL DEFAULT NOW(),-- 上传时间
    last_accessed_at TIMESTAMP,                            -- 最后访问时间
    access_count    INTEGER         NOT NULL DEFAULT 0,    -- 访问次数
    vector_status   VARCHAR(32)     NOT NULL DEFAULT 'PENDING', -- PENDING / PROCESSING / COMPLETED / FAILED
    vector_error    TEXT,                                   -- 向量化失败原因
    chunk_count     INTEGER         NOT NULL DEFAULT 0     -- 分块数量
);

COMMENT ON TABLE  knowledge_bases IS '知识库文档元数据';
COMMENT ON COLUMN knowledge_bases.vector_status IS '向量化状态: PENDING → PROCESSING → COMPLETED/FAILED';
COMMENT ON COLUMN knowledge_bases.chunk_count   IS '语义分块的 chunk 数量';

CREATE INDEX IF NOT EXISTS idx_kb_file_hash    ON knowledge_bases (file_hash);
CREATE INDEX IF NOT EXISTS idx_kb_vector_status ON knowledge_bases (vector_status);
CREATE INDEX IF NOT EXISTS idx_kb_uploaded_at  ON knowledge_bases (uploaded_at DESC);

-- ============================================================================
-- 5. pgvector 向量存储表（Spring AI 自动管理）
-- ============================================================================

-- 注意：当 application.yml 中 initialize-schema: true 时，
-- Spring AI 会在启动时自动创建此表，手动 DDL 仅作为参考。

CREATE TABLE IF NOT EXISTS vector_store (
    id          UUID        NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    content     TEXT,                                     -- chunk 文本内容
    metadata    JSONB,                                    -- 元数据（文件名、chunk索引等）
    embedding   vector(1024)                              -- text-embedding-v3 向量 (1024维)
);

COMMENT ON TABLE  vector_store IS 'pgvector 向量存储（Spring AI 自动管理）';
COMMENT ON COLUMN vector_store.embedding IS 'text-embedding-v3 生成的 1024 维向量';

-- HNSW 索引（COSINE_DISTANCE），与 application.yml 配置一致
CREATE INDEX IF NOT EXISTS vector_store_hnsw_idx
    ON vector_store
    USING hnsw (embedding vector_cosine_ops);
