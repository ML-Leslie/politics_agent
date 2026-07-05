package com.leslie.modules.chat.service.reposityService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.chat.model.ConversationEntity;

import java.util.List;
import java.util.Optional;

public interface ConversationRepositoryService extends IService<ConversationEntity> {

    Optional<ConversationEntity> findByConversationId(String conversationId);

    /** 按更新时间倒序查询所有会话 */
    List<ConversationEntity> findAllOrderByUpdatedAt();
}
