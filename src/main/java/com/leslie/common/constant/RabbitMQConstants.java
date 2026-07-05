package com.leslie.common.constant;

public final class RabbitMQConstants {
    private RabbitMQConstants() {}

    // 材料分析相关的RabbitMQ常量
    public static final String NEWS_EXCHANGE = "news.exchange";
    public static final String NEWS_ANALYZE_QUEUE = "news.analyze.queue";
    public static final String NEWS_ROUTING_KEY = "news.analyze.key";

    // 知识库相关的 RabbitMQ 常量
    public static final String RAG_EXCHANGE = "rag.exchange";
    public static final String RAG_ANALYZE_QUEUE = "rag.analyze.queue";
    public static final String RAG_ROUTING_KEY = "rag.analyze.key";

    // 长期记忆压缩相关的 RabbitMQ 常量
    public static final String MEMORY_COMPRESS_EXCHANGE = "memory.compress.exchange";
    public static final String MEMORY_COMPRESS_QUEUE = "memory.compress.queue";
    public static final String MEMORY_COMPRESS_ROUTING_KEY = "memory.compress.key";

    public static final int MAX_RETRY_COUNT = 3;
    public static final String HEADER_RETRY_COUNT = "x-retry-count";
}
