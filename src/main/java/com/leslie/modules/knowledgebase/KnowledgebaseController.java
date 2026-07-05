package com.leslie.modules.knowledgebase;

import com.leslie.common.result.Result;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseEntity;
import com.leslie.modules.knowledgebase.model.KnowledgeBaseGroupDTO;
import com.leslie.modules.knowledgebase.model.QueryRequest;
import com.leslie.modules.knowledgebase.service.KnowledgeBaseDeleteService;
import com.leslie.modules.knowledgebase.service.KnowledgeBaseQueryService;
import com.leslie.modules.knowledgebase.service.KnowledgeBaseUploadService;
import com.leslie.modules.knowledgebase.service.repositoryService.KnowledgeBaseRepositoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequiredArgsConstructor
public class KnowledgebaseController {

    private final KnowledgeBaseUploadService uploadService;
    private final KnowledgeBaseQueryService queryService;
    private final KnowledgeBaseDeleteService deleteService;
    private final KnowledgeBaseRepositoryService knowledgeBaseRepository;

    // ======= 上传 ========
    /**
     * 上传知识库文件
     * TODO ：限流
     */
    @PostMapping(value = "/api/knowledgebase/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Map<String, Object>> uploadKnowledgeBase(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "name", required = false) String name
    ) {
        return Result.success(uploadService.uploadKnowledgeBase(file, name));
    }

    // ======= 查询 ========
    @PostMapping(value = "/api/knowledgebase/query/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> queryKnowledgeBaseStream(@Valid @RequestBody QueryRequest request) {
        log.debug("收到知识库流式查询请求: names={}, question={}", request.names(), request.question());
        return queryService.answerQuestionStream(request.names(), request.question());
    }

    // ======= 列表与详情 ========
    @GetMapping("/api/knowledgebase/list")
    public Result<List<KnowledgeBaseGroupDTO>> listKnowledgeBases() {
        List<String> distinctNames = knowledgeBaseRepository.findDistinctNames();
        List<KnowledgeBaseGroupDTO> groups = distinctNames.stream()
                .map(this::buildGroupDTO)
                .toList();
        return Result.success(groups);
    }

    @GetMapping("/api/knowledgebase/{name}")
    public Result<KnowledgeBaseGroupDTO> getKnowledgeBase(@PathVariable String name) {
        List<KnowledgeBaseEntity> files = knowledgeBaseRepository.findByName(name);
        if (files.isEmpty()) {
            return Result.success(new KnowledgeBaseGroupDTO(name, 0, List.of()));
        }
        return Result.success(buildGroupDTO(name));
    }

    private KnowledgeBaseGroupDTO buildGroupDTO(String name) {
        List<KnowledgeBaseEntity> files = knowledgeBaseRepository.findByName(name);
        List<KnowledgeBaseGroupDTO.FileInfo> fileInfos = files.stream()
                .map(f -> new KnowledgeBaseGroupDTO.FileInfo(
                        f.getId(),
                        f.getOriginalFilename(),
                        f.getFileSize(),
                        f.getVectorStatus().name(),
                        f.getChunkCount(),
                        f.getUploadedAt()
                ))
                .collect(Collectors.toList());
        return new KnowledgeBaseGroupDTO(name, fileInfos.size(), fileInfos);
    }

    // ======= 删除 ========
    @DeleteMapping("/api/knowledgebase/{name}/files/{fileId}")
    public Result<Void> deleteFile(@PathVariable String name, @PathVariable Long fileId) {
        deleteService.deleteFile(fileId);
        return Result.success(null);
    }

    @DeleteMapping("/api/knowledgebase/{name}")
    public Result<Void> deleteKnowledgeBase(@PathVariable String name) {
        deleteService.deleteByName(name);
        return Result.success(null);
    }
}
