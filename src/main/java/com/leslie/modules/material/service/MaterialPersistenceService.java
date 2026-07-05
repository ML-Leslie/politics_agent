package com.leslie.modules.material.service;
import com.leslie.common.exception.BusinessException;
import com.leslie.common.exception.ErrorCode;
import com.leslie.common.model.AsyncTaskStatus;
import java.time.LocalDateTime;

import com.leslie.infrastructure.file.FileHashService;
import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.DTO.MaterialListItemDTO;
import com.leslie.modules.material.model.MaterialEntity;
import com.leslie.modules.material.service.repositoryService.MaterialAnalysisRepositoryService;
import com.leslie.modules.material.service.repositoryService.MaterialRepositoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialPersistenceService {
    
    private final MaterialRepositoryService materialRepository;
    private final FileHashService fileHashService;
    private final MaterialAnalysisRepositoryService analysisRepository;

    /**
     * 检查材料是否已存在（基于文件内容hash）
     *
     * @param file 上传的文件
     * @return 如果存在返回已有的材料实体，否则返回空
     */
    public Optional<MaterialEntity> findExistingMaterial(MultipartFile file) {
        try {
            String fileHash = fileHashService.calculateHash(file);
            Optional<MaterialEntity> existing = materialRepository.findByFileHash(fileHash);

            if (existing.isPresent()) {
                log.info("检测到重复上传材料: hash={}", fileHash);
                MaterialEntity material = existing.get();

                materialRepository.lambdaUpdate()
                        .setSql("access_count = access_count + 1")
                        .eq(MaterialEntity::getId, material.getId())
                        .update();

                // 更新内存里面的 access_count 值
                material.setAccessCount(material.getAccessCount() == null ? 1 : material.getAccessCount() + 1);
            }

            return existing;
        } catch (Exception e) {
            log.error("检查上传材料重复时出错: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 获取分析结果
     * @param id material id
     * @return 分析结果 DTO
     */
    public Optional<MaterialAnalysisEntityDTO> getLatestAnalysis(Long id) {
        return Optional.ofNullable(analysisRepository.findAnalysisByMaterialId2DTO(id));
    }

    /**
     * 保存材料到数据库
     * @param file 文件
     * @param extractedText 提取的内容
     * @param fileKey 文件键
     * @param fileUrl 文件URL
     * @return MaterialEntity 实体
     */
    @Transactional(rollbackFor = Exception.class)
    public MaterialEntity saveMaterial(MultipartFile file, String extractedText, String fileKey, String fileUrl) {
        try {
            String fileHash = fileHashService.calculateHash(file);

            MaterialEntity material = new MaterialEntity();
            material.setFileHash(fileHash);
            material.setOriginalFilename(file.getOriginalFilename());
            material.setFileSize(file.getSize());
            material.setContentType(file.getContentType());
            material.setStorageKey(fileKey);
            material.setStorageUrl(fileUrl);
            material.setExtractedText(extractedText);

            materialRepository.save(material);
            log.info("材料已保存: id={}, hash={}, url = {}", material.getId(), fileHash, fileUrl);

            return material;
        } catch (Exception e) {
            log.error("保存简历失败: {}", e.getMessage(), e);
            throw new BusinessException(ErrorCode.MATERIAL_UPLOAD_FAILED, "保存简历失败（保存到数据库）");
        }
    }


    /**
     * 获取全部材料列表
     * @return 材料列表 DTO
     */
    public List<MaterialListItemDTO> getAllMaterial() {
        List<MaterialEntity> materials = materialRepository.list();
        return materials.stream()
                .map(m -> new MaterialListItemDTO(
                        m.getId(),
                        m.getOriginalFilename(),
                        m.getFileSize(),
                        m.getUploadedAt(),
                        m.getAccessCount(),
                        m.getLastAccessedAt(),
                        m.getAnalyzeStatus()
                ))
                .collect(Collectors.toList());
    }
}
