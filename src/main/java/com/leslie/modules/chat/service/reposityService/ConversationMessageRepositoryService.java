package com.leslie.modules.chat.service.reposityService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.chat.model.ConversationMessageEntity;

import java.util.List;

public interface ConversationMessageRepositoryService extends IService<ConversationMessageEntity> {

    /** 按时间正序查询某会话的所有消息 */
    List<ConversationMessageEntity> findByConversationId(String conversationId);

    /** 删除某会话下的所有消息 */
    void deleteByConversationId(String conversationId);
}
