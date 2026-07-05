package com.leslie.common.model;

/**
 * 材料分析任务的 RabbitMQ 消息载体。
 * Producer 与 Consumer 共用同一个类型，确保序列化/反序列化安全。
 */
public record AnalyzeTaskPayload(Long materialId, String content) {}