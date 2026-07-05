package com.leslie.modules.chat.service.reposityService.Impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.chat.mapper.ConversationMapper;
import com.leslie.modules.chat.model.ConversationEntity;
import com.leslie.modules.chat.service.reposityService.ConversationRepositoryService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class ConversationRepositoryServiceImpl
        extends ServiceImpl<ConversationMapper, ConversationEntity>
        implements ConversationRepositoryService {

    @Override
    public Optional<ConversationEntity> findByConversationId(String conversationId) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(ConversationEntity::getConversationId, conversationId)
                        .one()
        );
    }

    @Override
    public List<ConversationEntity> findAllOrderByUpdatedAt() {
        return this.lambdaQuery()
                .orderByDesc(ConversationEntity::getUpdatedAt)
                .list();
    }
}
