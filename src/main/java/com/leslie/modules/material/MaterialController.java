package com.leslie.modules.material;

import com.leslie.common.result.Result;
import com.leslie.modules.material.model.DTO.MaterialAnalysisEntityDTO;
import com.leslie.modules.material.model.DTO.MaterialListItemDTO;
import com.leslie.modules.material.service.MaterialDeleteService;
import com.leslie.modules.material.service.MaterialHistoryService;
import com.leslie.modules.material.service.MaterialUploadService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.awt.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@RestController
@RequiredArgsConstructor
public class MaterialController {

    private final MaterialUploadService materialUploadService;
    private final MaterialDeleteService materialDeleteService;
    private final MaterialHistoryService materialHistoryService;

    /**
     * 上传材料并获取分析结果
     *
     * @param file 上传的文件（支持 PDF，DOCX，DOC，TXT，MD 等）
     * @return 材料分析结果
     */
    @PostMapping(value = ".api/material/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> uploadMaterials(@RequestParam("file") MultipartFile file) {
        Map<String, Object> result = materialUploadService.uploadAndProcess(file);
        boolean isDuplicate = (Boolean) result.get("duplicate");
        if (isDuplicate) {
            return Result.success("检测到相同材料，已返回历史分析结果", result);
        }
        return Result.success(result);
    }

    /**
     * 获取所有材料列表
     */
    @GetMapping("/api/materials")
    public Result<List<MaterialListItemDTO>> getMaterialList(){
        List<MaterialListItemDTO> materials = materialHistoryService.getAllMaterials();
        return Result.success(materials);
    }

    /**
     * 获取材料详情（分析结果）
     */
    @GetMapping("/api/materials/{id}/detail")
    public Result<MaterialAnalysisEntityDTO> getMaterialDetail(@PathVariable Long materialId){
        MaterialAnalysisEntityDTO detail = materialHistoryService.getMaterialDetail(materialId);
        return Result.success(detail);
    }

    /**
     * 删除材料及相关的分析
     * TODO
     */

}
