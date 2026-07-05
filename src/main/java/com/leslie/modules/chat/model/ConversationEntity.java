package com.leslie.modules.chat.model;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会话元数据实体（conversations 表）
 * <p>
 * 用于前端展示会话列表（标题、时间、消息数）
 */
@Getter
@Setter
@TableName("conversations")
public class ConversationEntity implements Serializable {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 会话唯一标识（UUID），对外暴露 */
    @TableField("conversation_id")
    private String conversationId;

    /** 会话标题（默认取首条用户消息截断） */
    private String title;

    /** 消息总数 */
    private Integer messageCount;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
