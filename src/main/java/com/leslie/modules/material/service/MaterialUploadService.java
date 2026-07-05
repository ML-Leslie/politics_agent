package com.leslie.modules.material.service;

import com.leslie.common.config.AppConfigProperties;
import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.common.model.AsyncTaskStatus;
import com.leslie.infrastructure.file.FileStorageService;
import com.leslie.infrastructure.file.FileValidationService;
import com.leslie.modules.material.listener.AnalyzeRabbitProducer;
import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.MaterialEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialUploadService {

    private final FileValidationService fileValidationService;
    private final MaterialParseService materialParseService;
    private final AppConfigProperties appConfig;
    private final MaterialPersistenceService persistenceService;
    private final FileStorageService fileStorageService;
    private final AnalyzeRabbitProducer analyzeRabbitProducer;
    private static final long MAX_FILE_SIZE = 20 * 1024 * 1024; // 20MB


    /**
     * 上传并分析材料（异步进行）
     * @param file 文件
     * @return 上传结果（分析异步）
     */
    public Map<String, Object> uploadAndProcess(MultipartFile file) {
        // 验证文件 (有没有上传）
        fileValidationService.validateFile(file, MAX_FILE_SIZE, "材料");

        String fileName = file.getOriginalFilename();
        log.info("收到材料上传请求: {}, 大小: {} bytes", fileName,file.getSize());

        // 验证文件类型是否符合
        String contentType = materialParseService.detectContentType(file);
        fileValidationService.validateContentTypeByList(contentType,appConfig.getAllowedTypes(),"文件类型不受支持" + contentType);

        // 检测文件是否已经存在
        Optional<MaterialEntity> existingMaterial = persistenceService.findExistingMaterial(file);
        if(existingMaterial.isPresent()){
            return handleDuplicateMaterial(existingMaterial.get());
        }

        // 解析文件文本
        String extractedText = materialParseService.parseMaterial(file);
        if(extractedText == null || extractedText.isBlank()){
            throw new BusinessException(ErrorCode.MATERIAL_PARSE_FAILED, "无法从文件中提取文本内容，请确保文件不是扫描版PDF");
        }

        // 存储文件到 RustFS
        String fileKey = fileStorageService.uploadMaterial(file);
        String fileUrl = fileStorageService.getFileUrl(fileKey);
        log.info("文件已经保存到 RustFS，文件键：{}", fileKey);

        // 存储文件到数据库
        MaterialEntity savedMaterial = persistenceService.saveMaterial(file, extractedText, fileKey, fileUrl);

        // 异步发送到消息队列进行 AI 分析，分析完保存到数据库
        analyzeRabbitProducer.sendAnalyzeTask(savedMaterial.getId(), extractedText);
        log.info("材料分析任务已发送: materialId={}", savedMaterial.getId());

        return Map.of(
                "material",Map.of(
                    "materialId", savedMaterial.getId(),
                    "filename", savedMaterial.getOriginalFilename(),
                    "analyzeStatus", savedMaterial.getAnalyzeStatus().name()
                ),
                "storage", Map.of(
                        "fileKey", fileKey,
                        "fileUrl", fileUrl,
                        "materialId", savedMaterial.getId()
                ),
                "duplicate", false
        );
    }

    private Map<String, Object> handleDuplicateMaterial(MaterialEntity materialEntity) {
        log.info("检测到重复材料，返回历史分析结果：materialId = {}", materialEntity.getId());
        // 返回历史分析结果
        Optional<MaterialAnalysisEntityDTO> analysisOpt = persistenceService.getLatestAnalysis(materialEntity.getId());

        // 已有分析结果，直接返回
        // 没有分析结果（可能之前分析失败），返回当前状态
        return analysisOpt.map(materialAnalysisEntityDTO -> Map.of(
                "analysis", materialAnalysisEntityDTO,
                "storage", Map.of(
                        "fileKey", materialEntity.getStorageKey() != null ? materialEntity.getStorageKey() : "",
                        "fileUrl", materialEntity.getStorageUrl() != null ? materialEntity.getStorageUrl() : "",
                        "materialEntityId", materialEntity.getId()
                ),
                "duplicate", true
        )).orElseGet(() -> Map.of(
                "materialEntity", Map.of(
                        "id", materialEntity.getId(),
                        "filename", materialEntity.getOriginalFilename(),
                        "analyzeStatus", materialEntity.getAnalyzeStatus() != null ? materialEntity.getAnalyzeStatus().name() : AsyncTaskStatus.PENDING.name()
                ),
                "storage", Map.of(
                        "fileKey", materialEntity.getStorageKey() != null ? materialEntity.getStorageKey() : "",
                        "fileUrl", materialEntity.getStorageUrl() != null ? materialEntity.getStorageUrl() : "",
                        "materialEntityId", materialEntity.getId()
                ),
                "duplicate", true
        ));
    }
}
