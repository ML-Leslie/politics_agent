package com.leslie.modules.knowledgebase.model;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("knowledge_bases")
public class KnowledgeBaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    // 知识库名字
    private String name;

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

    // 上传时间
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime uploadedAt;

    // 最后访问时间
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime lastAccessedAt;

    // 访问次数
    @TableField(fill = FieldFill.INSERT)
    private Integer accessCount;

    private VectorStatus vectorStatus = VectorStatus.PENDING;

    private String vectorError;

    // 向量分块数量
    private Integer chunkCount = 0;
}
