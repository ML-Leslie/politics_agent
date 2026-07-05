package com.leslie.infrastructure.file;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 验证上传的资料文件是否合法
 */
@Service
@Slf4j
public class FileValidationService {

    /**
     * 验证文件是否存在且大小合法
     *
     * @param file 文件
     * @param maxSizeBytes 最大文件字节
     * @param fileTypeName 文件类型名称（用于错误消息）
     */
    public void validateFile(MultipartFile file, long maxSizeBytes, String fileTypeName) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException(String.format("请选择要上传的%s文件", fileTypeName));
        }

        if (file.getSize() > maxSizeBytes) {
            throw new IllegalArgumentException("文件大小超过限制");
        }
    }

    /**
     * 查看文件类型是否被允许
     * @param contentType 文件类型
     * @param allowedTypes 支持类型列表
     * @param errorMessage 可以指定的错误信息
     */
    public void validateContentTypeByList(String contentType, List<String> allowedTypes, String errorMessage) {
        if (!isAllowedType(contentType, allowedTypes)) {
            throw new IllegalArgumentException(
                errorMessage != null ? errorMessage : "不支持的文件类型: " + contentType);
        }
    }

    /**
     * 辅助函数，检验文件类型是否在支持列表中
     * @param contentType 文件类型
     * @param allowedTypes 支持列表
     * @return 是否支持
     */
    private boolean isAllowedType(String contentType, List<String> allowedTypes) {
        if(contentType == null || allowedTypes == null || allowedTypes.isEmpty()) {
            return false;
        }

        // 转化为小写
        String lowerContentType = contentType.toLowerCase();
        for (String allowed : allowedTypes) {
            if (lowerContentType.contains(allowed.toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    // TODO: 还有好几个函数
}
