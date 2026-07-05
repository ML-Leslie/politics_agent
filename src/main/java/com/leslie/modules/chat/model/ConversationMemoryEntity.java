package com.leslie.modules.chat.model;

import com.baomidou.mybatisplus.annotation.*;
import com.leslie.common.config.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 长期记忆实体（conversation_memories 表）
 */
@Getter
@Setter
@TableName(value = "conversation_memories", autoResultMap = true)
public class ConversationMemoryEntity implements Serializable {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("conversation_id")
    private String conversationId;

    @TableField(value = "entities_json", typeHandler = JsonbTypeHandler.class)
    private Set<String> entities = new HashSet<>();

    @TableField(value = "timeline_json", typeHandler = JsonbTypeHandler.class)
    private List<ConversationMemory.TimelineEvent> timeline = new ArrayList<>();

    @TableField(value = "conclusions_json", typeHandler = JsonbTypeHandler.class)
    private List<String> conclusions = new ArrayList<>();

    private Integer turnCount;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
