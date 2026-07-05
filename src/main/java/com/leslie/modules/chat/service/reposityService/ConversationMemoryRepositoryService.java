package com.leslie.modules.chat.service.reposityService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.chat.model.ConversationMemoryEntity;

import java.util.Optional;

public interface ConversationMemoryRepositoryService extends IService<ConversationMemoryEntity> {

    Optional<ConversationMemoryEntity> findByConversationId(String conversationId);

    /** 删除某会话的长期记忆 */
    void deleteByConversationId(String conversationId);
}
