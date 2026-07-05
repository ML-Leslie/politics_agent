package com.leslie.modules.knowledgebase.service;

import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Service
@Slf4j
public class KnowledgeBasePersistenceService {

    private final KnowledgeBaseRepositoryService knowledgeBaseRepository;

    public KnowledgeBasePersistenceService(KnowledgeBaseRepositoryService knowledgeBaseRepository) {
        this.knowledgeBaseRepository = knowledgeBaseRepository;
    }

    /**
     * 处理重复知识库
     * @param knowledgeBaseEntity 知识库实体
     * @param fileHash 文件 hash
     * @return 包含知识库信息和存储信息的 Map，duplicate 字段表示是否为重复上传
     */
    public Map<String, Object> handleDuplicateKnowledgeBase(KnowledgeBaseEntity knowledgeBaseEntity, String fileHash) {
        log.info("检测到重复知识库，返回已有记录: knowledgeBaseEntityId={}", knowledgeBaseEntity.getId());

        // 重复知识库的向量数据应该已经存在，不需要重新向量化
        return Map.of(
                "knowledgeBase", Map.of(
                        "id", knowledgeBaseEntity.getId(),
                        "name", knowledgeBaseEntity.getName(),
                        "fileSize", knowledgeBaseEntity.getFileSize(),
                        "contentLength", 0  // 不再存储content，所以长度为0
                ),
                "storage", Map.of(
                        "fileKey", knowledgeBaseEntity.getStorageKey() != null ? knowledgeBaseEntity.getStorageKey() : "",
                        "fileUrl", knowledgeBaseEntity.getStorageUrl() != null ? knowledgeBaseEntity.getStorageUrl() : ""
                ),
                "duplicate", true
        );
    }

    /**
     * 保存新知识库元数据到数据库
     * @param file 文件
     * @param name 知识库名
     * @param fileKey 文件存储生成 Key
     * @param fileUrl 文件存储生成 URL
     * @param fileHash 文件内容 Hash 值
     * @return 文件存储实体
     */
    public KnowledgeBaseEntity saveKnowledgeBase(MultipartFile file, String name, String fileKey, String fileUrl, String fileHash) {
        try {
            KnowledgeBaseEntity kb = new KnowledgeBaseEntity();
            kb.setFileHash(fileHash);
            kb.setName(name != null && !name.trim().isEmpty() ? name : extractNameFromFilename(file.getOriginalFilename()));
            kb.setOriginalFilename(file.getOriginalFilename());
            kb.setFileSize(file.getSize());
            kb.setContentType(file.getContentType());
            kb.setStorageKey(fileKey);
            kb.setStorageUrl(fileUrl);

            knowledgeBaseRepository.save(kb);
            log.info("知识库已保存: id={}, name={}, hash={}", kb.getId(), kb.getName(), fileHash);
            return kb;
        } catch (Exception e) {
            log.error("保存知识库失败: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "保存知识库失败");
        }
    }

    /**
     * 从文件名提取知识库名称（去除扩展名）
     */
    private String extractNameFromFilename(String filename) {
        if (filename == null || filename.isEmpty()) {
            return "未命名知识库";
        }
        int lastDot = filename.lastIndexOf('.');
        if (lastDot > 0) {
            return filename.substring(0, lastDot);
        }
        return filename;
    }
}
