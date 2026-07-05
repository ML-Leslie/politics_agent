package com.leslie.modules.material.service;

import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.DTO.MaterialListItemDTO;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MaterialHistoryService {

    private final MaterialPersistenceService persistenceService;

    public MaterialHistoryService(MaterialPersistenceService persistenceService) {
        this.persistenceService = persistenceService;
    }

    public List<MaterialListItemDTO> getAllMaterials() {
        return persistenceService.getAllMaterial();
    }

    /**
     * 获取材料详情（含 AI 分析结果）
     * @param materialId 材料 ID
     * @return 分析结果 DTO，材料不存在或尚未分析时返回 null
     */
    public MaterialAnalysisEntityDTO getMaterialDetail(Long materialId) {
        return persistenceService.getLatestAnalysis(materialId).orElse(null);
    }
}
