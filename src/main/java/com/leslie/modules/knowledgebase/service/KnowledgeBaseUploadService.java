package com.leslie.modules.knowledgebase.service;

import com.leslie.common.config.AppConfigProperties;
import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.infrastructure.file.FileHashService;
import com.leslie.infrastructure.file.FileValidationService;
import com.leslie.infrastructure.file.FileStorageService;
import com.leslie.modules.knowledgebase.listener.VectorizeRabbitProducer;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.model.VectorStatus;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
public class KnowledgeBaseUploadService {
    private final FileValidationService fileValidationService;
    private final KnowledgeBaseParseService parseService;
    private final AppConfigProperties appConfig;
    private final FileHashService fileHashService;
    private final KnowledgeBaseRepositoryService knowledgeBaseRepository;
    private final KnowledgeBasePersistenceService persistenceService;
    private final FileStorageService storageService;
    private final VectorizeRabbitProducer vectorizeRabbitProducer;

    public KnowledgeBaseUploadService(FileValidationService fileValidationService, KnowledgeBaseParseService parseService, AppConfigProperties appConfig, FileHashService fileHashService, KnowledgeBaseRepositoryService knowledgeBaseRepository, KnowledgeBasePersistenceService persistenceService, FileStorageService storageService, VectorizeRabbitProducer vectorizeRabbitProducer) {
        this.fileValidationService = fileValidationService;
        this.parseService = parseService;
        this.appConfig = appConfig;
        this.fileHashService = fileHashService;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
        this.persistenceService = persistenceService;
        this.storageService = storageService;
        this.vectorizeRabbitProducer = vectorizeRabbitProducer;
    }

    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024; // 50MB

    /**
     * 上传知识库文件
     * @param file 上传的文件
     * @param name 知识库名称
     * @return 上传结果和存储信息（包含duplicate字段，表示是否为重复上传）
     */
    public Map<String, Object> uploadKnowledgeBase(MultipartFile file, String name) {
        // 验证文件
        fileValidationService.validateFile(file, MAX_FILE_SIZE,"知识库");

        String filename = file.getOriginalFilename();
        log.info("收到知识库上传文件：{}，大小：{}",filename, file.getSize());

        // 验证文件类型
        String contentType = parseService.detectContentType(file);
        fileValidationService.validateContentTypeByList(contentType,appConfig.getAllowedTypes(),"文件类型不受支持" + contentType);

        // 验证文件是否存在（去重，RAG 独立一个数据库表）
        String fileHash = fileHashService.calculateHash(file);
        Optional<KnowledgeBaseEntity> existingKb = knowledgeBaseRepository.findByFileHashAndName(fileHash, name);
        if (existingKb.isPresent()) {
            log.info("检测文件已在知识库: name={}", existingKb.get().getName());
            return persistenceService.handleDuplicateKnowledgeBase(existingKb.get(), fileHash);
        }

        // 解析知识库文本（用于向量化）
        String content = parseService.parseContent(file);
        if (content == null || content.trim().isEmpty()) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法从文件中提取文本内容，请确保文件格式正确");
        }

        // 保存文件到RustFS
        String fileKey = storageService.uploadKnowledgeBase(file);
        String fileUrl = storageService.getFileUrl(fileKey);
        log.info("知识库已存储到RustFS: {}", fileKey);

        // 保存知识库元数据到数据库（状态为 PENDING）
        KnowledgeBaseEntity savedKb = persistenceService.saveKnowledgeBase(file, name, fileKey, fileUrl, fileHash);

        // 发送向量化任务到 (异步处理）
        vectorizeRabbitProducer.sendVectorizeTask(savedKb.getId(), content);

        // 查询该 name 下的所有文件 ID
        List<Long> allFileIds = knowledgeBaseRepository.findByName(name)
                .stream()
                .map(KnowledgeBaseEntity::getId)
                .collect(Collectors.toList());

        log.info("知识库上传完成，向量化任务已入队: {}, kbId={}, 当前 name 下共 {} 个文件",
                filename, savedKb.getId(), allFileIds.size());

        return Map.of(
                "name", name,
                "fileIds", allFileIds,
                "newFileId", savedKb.getId(),
                "knowledgeBase", Map.of(
                        "id", savedKb.getId(),
                        "name", savedKb.getName(),
                        "fileSize", savedKb.getFileSize(),
                        "contentLength", content.length(),
                        "vectorStatus", VectorStatus.PENDING.name()
                ),
                "storage", Map.of(
                        "fileKey", fileKey,
                        "fileUrl", fileUrl
                ),
                "duplicate", false
        );
    }
}
