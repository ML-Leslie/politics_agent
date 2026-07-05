package com.leslie.modules.knowledgebase.service;

import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.infrastructure.file.FileStorageService;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import com.leslie.modules.knowledgebase.service.repositoryService.Impl.VectorRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 知识库删除服务
 * <p>
 * 删除顺序：RustFS 文件 → vector_store 向量 → knowledge_bases 记录
 */
@Slf4j
@Service
public class KnowledgeBaseDeleteService {

    private final KnowledgeBaseRepositoryService knowledgeBaseRepository;
    private final VectorRepository vectorRepository;
    private final FileStorageService fileStorageService;

    public KnowledgeBaseDeleteService(KnowledgeBaseRepositoryService knowledgeBaseRepository,
                                       VectorRepository vectorRepository,
                                       FileStorageService fileStorageService) {
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.vectorRepository = vectorRepository;
        this.fileStorageService = fileStorageService;
    }

    /**
     * 删除知识库下的单个文件
     * <p>
     * 三处清理：RustFS 文件 → 向量数据 → 数据库记录
     *
     * @param fileId 文件 ID（knowledge_bases.id）
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteFile(Long fileId) {
        KnowledgeBaseEntity kb = knowledgeBaseRepository.findById(fileId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "文件不存在: " + fileId));

        log.info("开始删除知识库文件: fileId={}, name={}, originalFilename={}",
                fileId, kb.getName(), kb.getOriginalFilename());

        // 1. 删除 RustFS 存储文件
        if (kb.getStorageKey() != null) {
            try {
                fileStorageService.deleteKnowledgeBase(kb.getStorageKey());
                log.info("RustFS 文件已删除: {}", kb.getStorageKey());
            } catch (Exception e) {
                log.warn("删除 RustFS 文件失败（继续删除其他资源）: {}", e.getMessage());
            }
        }

        // 2. 删除向量数据
        vectorRepository.deleteByKnowledgeBaseId(fileId);

        // 3. 删除数据库记录
        knowledgeBaseRepository.removeById(fileId);

        log.info("知识库文件删除完成: fileId={}", fileId);
    }

    /**
     * 删除整个知识库（按 name 查找所有文件并逐个删除）
     *
     * @param name 知识库名称
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteByName(String name) {
        List<KnowledgeBaseEntity> files = knowledgeBaseRepository.findByName(name);
        if (files.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "知识库不存在: " + name);
        }

        log.info("开始删除整个知识库: name={}, 文件数={}", name, files.size());

        for (KnowledgeBaseEntity file : files) {
            deleteFile(file.getId());
        }

        log.info("知识库删除完成: name={}", name);
    }
}