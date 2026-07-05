package com.leslie.modules.material.service.repositoryService.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.leslie.modules.material.mapper.MaterialMapper;
import com.leslie.modules.material.model.MaterialAnalysisEntity;
import com.leslie.modules.material.model.MaterialEntity;
import com.leslie.modules.material.service.repositoryService.MaterialRepositoryService;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 材料数据库 Service 类
 */
@Service
public class MaterialRepositoryServiceImpl extends ServiceImpl<MaterialMapper, MaterialEntity> implements MaterialRepositoryService {
    /**
     * 根据 fileHash 查找是否有重复文件
     * @param fileHash 文件的 hash 值
     * @return Optional 包装的 MaterialEntity，如果存在则包含实体，否则为空
     */
    @Override
    public Optional<MaterialEntity> findByFileHash(String fileHash) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(MaterialEntity::getFileHash, fileHash)
                        .last("LIMIT 1")
                        .one()
        );
    }

    @Override
    public Optional<MaterialEntity> findById(Long materialId) {
        return Optional.ofNullable(
                this.lambdaQuery()
                        .eq(MaterialEntity::getId, materialId)
                        .last("LIMIT 1")
                        .one()
        );
    }

}
