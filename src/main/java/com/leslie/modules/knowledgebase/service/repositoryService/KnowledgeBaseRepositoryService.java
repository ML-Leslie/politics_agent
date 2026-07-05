package com.leslie.modules.knowledgebase.service.repositoryService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;

import java.util.List;
import java.util.Optional;

public interface KnowledgeBaseRepositoryService extends IService<KnowledgeBaseEntity> {
    Optional<KnowledgeBaseEntity> findByFileHashAndName(String fileHash, String name);

    Optional<KnowledgeBaseEntity> findById(Long materialId);

    /** 按 name 查询该知识库下所有文件记录 */
    List<KnowledgeBaseEntity> findByName(String name);

    /** 获取所有不重复的知识库名称 */
    List<String> findDistinctNames();
}
