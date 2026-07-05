package com.leslie.modules.material.service.repositoryService.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.material.mapper.MaterialAnalysisMapper;
import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.MaterialAnalysisEntity;
import com.leslie.modules.material.service.repositoryService.MaterialAnalysisRepositoryService;
import org.springframework.stereotype.Service;

/**
 * 上传材料的 AI 分析结果 Service 类
 */
@Service
public class MaterialAnalysisRepositoryServiceImpl extends ServiceImpl<MaterialAnalysisMapper, MaterialAnalysisEntity> implements MaterialAnalysisRepositoryService {
    @Override
    public MaterialAnalysisEntity findAnalysisByMaterialId(Long id) {
        return lambdaQuery()
                .eq(MaterialAnalysisEntity::getFileId, id)
                .last("LIMIT 1")
                .one();
    }

    @Override
    public MaterialAnalysisEntityDTO findAnalysisByMaterialId2DTO(Long id) {
        MaterialAnalysisEntity entity = findAnalysisByMaterialId(id);
        if (entity == null) {
            return null;
        }
        return BeanUtil.copyProperties(entity, MaterialAnalysisEntityDTO.class);
    }

    @Override
    public MaterialAnalysisEntity saveAnalysis(Long materialId, MaterialAnalysisEntity analysis) {
        analysis.setFileId(materialId);
        boolean success = save(analysis);
        return success ? analysis : null;
    }
}
