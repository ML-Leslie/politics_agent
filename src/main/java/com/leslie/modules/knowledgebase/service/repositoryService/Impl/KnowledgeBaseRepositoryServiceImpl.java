package com.leslie.modules.knowledgebase.service.repositoryService.Impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.knowledgebase.mapper.KnowledgeBaseMapper;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class KnowledgeBaseRepositoryServiceImpl extends ServiceImpl<KnowledgeBaseMapper, KnowledgeBaseEntity> implements KnowledgeBaseRepositoryService  {
    @Override
    public Optional<KnowledgeBaseEntity> findByFileHashAndName(String fileHash, String name) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(KnowledgeBaseEntity::getFileHash, fileHash)
                        .eq(KnowledgeBaseEntity::getName,name)
                        .last("LIMIT 1")
                        .one()
        );
    }

    @Override
    public Optional<KnowledgeBaseEntity> findById(Long materialId) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(KnowledgeBaseEntity::getId, materialId)
                        .last("LIMIT 1")
                        .one()
        );
    }

    @Override
    public List<KnowledgeBaseEntity> findByName(String name) {
        return this.lambdaQuery()
                .eq(KnowledgeBaseEntity::getName, name)
                .list();
    }

    @Override
    public List<String> findDistinctNames() {
        return this.lambdaQuery()
                .select(KnowledgeBaseEntity::getName)
                .groupBy(KnowledgeBaseEntity::getName)
                .list()
                .stream()
                .map(KnowledgeBaseEntity::getName)
                .toList();
    }
}
