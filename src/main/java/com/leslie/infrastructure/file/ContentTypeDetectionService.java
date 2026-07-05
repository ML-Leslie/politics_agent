package com.leslie.infrastructure.file;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;

@Slf4j
@Service
public class ContentTypeDetectionService {
    private final Tika tika;

    public ContentTypeDetectionService(){
        this.tika = new Tika();
    }

    /**
     * 使用 tika 检测文件的 MIME 类型
     * @param file 文件
     * @return 文件的 MIME 类型字符串
     */
    public String detectContentType(MultipartFile file) {
        try(InputStream inputStream = file.getInputStream()) {
            return tika.detect(inputStream, file.getOriginalFilename());
        } catch (Exception e) {
            log.warn("无法使用 tika 检测文件类型，使用 Content-Type 头部: {}", e.getMessage());
            return file.getContentType();
        }
    }

}
