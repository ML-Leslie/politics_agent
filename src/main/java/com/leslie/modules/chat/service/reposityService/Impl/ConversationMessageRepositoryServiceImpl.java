package com.leslie.modules.chat.service.reposityService.Impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.chat.mapper.ConversationMessageMapper;
import com.leslie.modules.chat.model.ConversationMessageEntity;
import com.leslie.modules.chat.service.reposityService.ConversationMessageRepositoryService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ConversationMessageRepositoryServiceImpl
        extends ServiceImpl<ConversationMessageMapper, ConversationMessageEntity>
        implements ConversationMessageRepositoryService {

    @Override
    public List<ConversationMessageEntity> findByConversationId(String conversationId) {
        return this.lambdaQuery()
                .eq(ConversationMessageEntity::getConversationId, conversationId)
                .orderByAsc(ConversationMessageEntity::getCreatedAt)
                .list();
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        this.lambdaUpdate()
                .eq(ConversationMessageEntity::getConversationId, conversationId)
                .remove();
    }
}
