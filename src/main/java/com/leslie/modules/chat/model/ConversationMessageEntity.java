package com.leslie.modules.chat.model;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 对话消息实体（conversation_messages 表）
 * <p>
 * 持久化存储每条用户/AI 消息，供前端展示完整对话历史
 */
@Getter
@Setter
@TableName("conversation_messages")
public class ConversationMessageEntity implements Serializable {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属会话 ID */
    @TableField("conversation_id")
    private String conversationId;

    /** 消息角色：user / assistant */
    private String role;

    /** 消息内容 */
    private String content;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
