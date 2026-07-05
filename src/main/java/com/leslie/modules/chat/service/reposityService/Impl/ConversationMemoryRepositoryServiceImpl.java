package com.leslie.modules.chat.service.reposityService.Impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.chat.mapper.ConversationMemoryMapper;
import com.leslie.modules.chat.model.ConversationMemoryEntity;
import com.leslie.modules.chat.service.reposityService.ConversationMemoryRepositoryService;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class ConversationMemoryRepositoryServiceImpl
        extends ServiceImpl<ConversationMemoryMapper, ConversationMemoryEntity>
        implements ConversationMemoryRepositoryService {

    @Override
    public Optional<ConversationMemoryEntity> findByConversationId(String conversationId) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(ConversationMemoryEntity::getConversationId, conversationId)
                        .one()
        );
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        this.lambdaUpdate()
                .eq(ConversationMemoryEntity::getConversationId, conversationId)
                .remove();
    }
}
