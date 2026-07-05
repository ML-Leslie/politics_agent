package com.leslie.modules.material.service;

import com.leslie.infrastructure.file.ContentTypeDetectionService;
import com.leslie.infrastructure.file.DocumentParseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.node.StringNode;

@Slf4j
@Service
@RequiredArgsConstructor
public class MaterialParseService {

    private final DocumentParseService documentParseService;
    private final ContentTypeDetectionService contentTypeDetectionService;

    public String detectContentType(MultipartFile file){
        return contentTypeDetectionService.detectContentType(file);
    }

    /**
     * 解析上传的材料文件，提取文本内容
     *
     * @param file 上传的文件
     * @return 提取的文本内容
     */
    public String parseMaterial(MultipartFile file) {
        log.info("开始解析材料文件: {}", file.getOriginalFilename());
        return documentParseService.parseContent(file);
    }
}
