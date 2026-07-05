package com.leslie.modules.material.model;

import com.baomidou.mybatisplus.annotation.*;
import com.leslie.common.model.AsyncTaskStatus;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("material")
public class MaterialEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    // 文件内容的SHA-256哈希值，用于去重
    private String fileHash;

    // 原始文件名
    private String originalFilename;

    // 文件大小（字节）
    private Long fileSize;

    // 文件类型
    private String contentType;

    // RustFS存储的文件Key
    private String storageKey;

    // RustFS存储的文件URL
    private String storageUrl;

    // 解析后的材料文本
    private String extractedText;

    // 上传时间
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime uploadedAt;

    // 最后访问时间
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime lastAccessedAt;

    // 访问次数
    @TableField(fill = FieldFill.INSERT)
    private Integer accessCount;

    // 分析状态（新上传时为 PENDING，异步分析完成后变为 COMPLETED）
    private AsyncTaskStatus analyzeStatus = AsyncTaskStatus.PENDING;

    // 分析错误信息（失败时记录）
    private String analyzeError;

    public void incrementAccessCount() {
        this.accessCount++;
        this.lastAccessedAt = LocalDateTime.now();
    }
}
