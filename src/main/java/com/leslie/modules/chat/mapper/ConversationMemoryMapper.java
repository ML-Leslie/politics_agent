package com.leslie.modules.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leslie.modules.chat.model.ConversationMemoryEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ConversationMemoryMapper extends BaseMapper<ConversationMemoryEntity> {}
