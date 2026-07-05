package com.leslie.modules.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leslie.modules.chat.model.ConversationMessageEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ConversationMessageMapper extends BaseMapper<ConversationMessageEntity> {
}
