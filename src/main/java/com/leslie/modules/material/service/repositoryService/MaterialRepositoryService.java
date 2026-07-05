package com.leslie.modules.material.service.repositoryService;

import com.baomidou.mybatisplus.extension.service.IService;
import com.leslie.modules.material.model.MaterialAnalysisEntity;
import com.leslie.modules.material.model.MaterialEntity;

import java.util.Optional;

public interface MaterialRepositoryService extends IService<MaterialEntity> {
    Optional<MaterialEntity> findByFileHash(String fileHash);

    Optional<MaterialEntity> findById(Long materialId);
}
