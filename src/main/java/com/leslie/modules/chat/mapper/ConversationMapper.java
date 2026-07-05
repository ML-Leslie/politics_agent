package com.leslie.modules.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.leslie.modules.chat.model.ConversationEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ConversationMapper extends BaseMapper<ConversationEntity> {
}
