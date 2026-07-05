package com.leslie.modules.material.service.repositoryService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.MaterialAnalysisEntity;

public interface MaterialAnalysisRepositoryService extends IService<MaterialAnalysisEntity> {
    MaterialAnalysisEntity findAnalysisByMaterialId(Long id);
    MaterialAnalysisEntityDTO findAnalysisByMaterialId2DTO(Long id);

    MaterialAnalysisEntity saveAnalysis(Long materialId, MaterialAnalysisEntity analysis);
}
