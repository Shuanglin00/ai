package com.shuanglin.ai.rag.document;

import com.shuanglin.ai.rag.config.RagProperties;
import com.shuanglin.ai.rag.document.reader.DocumentReader;
import com.shuanglin.ai.rag.document.reader.TxtReader;
import com.shuanglin.ai.rag.document.splitter.SimpleTextSplitter;
import com.shuanglin.ai.rag.document.splitter.TextSplitter;
import com.shuanglin.ai.rag.embedding.EmbeddingGenerator;
import com.shuanglin.ai.rag.model.DocumentScanOptions;
import com.shuanglin.ai.rag.model.DocumentScanResult;
import com.shuanglin.ai.unified.service.UnifiedStorageService;
import com.shuanglin.dao.unified.entity.UnifiedContentEntity;
import com.shuanglin.dao.unified.enums.CategoryLevel1;
import com.shuanglin.dao.unified.enums.CategoryLevel2;
import com.shuanglin.dao.unified.enums.ContentType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class DocumentScanService {

    @Autowired
    private UnifiedStorageService storageService;

    @Autowired
    private EmbeddingGenerator embeddingGenerator;

    @Autowired
    private RagProperties ragProperties;

    private final List<DocumentReader> readers = new ArrayList<>();

    public DocumentScanService() {
        readers.add(new TxtReader());
    }

    /**
     * 扫描单个文档
     */
    public DocumentScanResult scanDocument(File file, DocumentScanOptions options) {
        long startTime = System.currentTimeMillis();
        String taskId = generateTaskId();

        try {
            log.info("[{}] Starting document scan: {}", taskId, file.getName());

            // 1. 读取文档
            String content = readDocument(file);
            if (content == null || content.isEmpty()) {
                return DocumentScanResult.builder()
                        .taskId(taskId)
                        .sourceFile(file.getName())
                        .success(false)
                        .errorMessage("Empty document")
                        .durationMs(System.currentTimeMillis() - startTime)
                        .build();
            }

            // 2. 分片
            TextSplitter splitter = createSplitter(options);
            List<TextSplitter.TextChunk> chunks = splitter.split(content);

            // 3. 构建实体并保存
            List<String> chunkIds = new ArrayList<>();
            String businessCode = options.getBusinessCodePrefix() + ":" + sanitizeFilename(file.getName());

            List<UnifiedContentEntity> entities = new ArrayList<>();
            for (TextSplitter.TextChunk chunk : chunks) {
                UnifiedContentEntity entity = UnifiedContentEntity.builder()
                        .contentType(ContentType.DOCUMENT_CHUNK.getCode())
                        .title(file.getName() + "-片段" + (chunk.index() + 1))
                        .content(chunk.content())
                        .categoryLevel1(CategoryLevel1.DOCUMENT.getCode())
                        .categoryLevel2(CategoryLevel2.CHAPTER.getCode())
                        .businessCode(businessCode)
                        .metadata(Map.of(
                                "chunkIndex", chunk.index(),
                                "sourceFile", file.getName(),
                                "wordCount", chunk.wordCount(),
                                "startOffset", chunk.startOffset(),
                                "endOffset", chunk.endOffset()
                        ))
                        .build();
                entities.add(entity);
            }

            // 4. 批量保存（自动生成向量）
            List<UnifiedContentEntity> saved = storageService.batchSaveWithVector(entities);

            saved.forEach(e -> chunkIds.add(e.getId()));

            long duration = System.currentTimeMillis() - startTime;
            log.info("[{}] Document scan completed: {} chunks in {}ms", taskId, chunkIds.size(), duration);

            return DocumentScanResult.builder()
                    .taskId(taskId)
                    .sourceFile(file.getName())
                    .totalChunks(chunks.size())
                    .successCount(chunkIds.size())
                    .failureCount(0)
                    .chunkIds(chunkIds)
                    .durationMs(duration)
                    .success(true)
                    .build();

        } catch (Exception e) {
            log.error("[{}] Document scan failed: {}", taskId, e.getMessage(), e);
            return DocumentScanResult.builder()
                    .taskId(taskId)
                    .sourceFile(file.getName())
                    .success(false)
                    .errorMessage(e.getMessage())
                    .durationMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    /**
     * 读取文档
     */
    private String readDocument(File file) throws IOException {
        for (DocumentReader reader : readers) {
            if (reader.supports(file)) {
                return reader.read(file);
            }
        }
        throw new IOException("No reader found for file: " + file.getName());
    }

    /**
     * 创建分片器
     */
    private TextSplitter createSplitter(DocumentScanOptions options) {
        return switch (options.getSplitterType()) {
            case SIMPLE -> new SimpleTextSplitter(options.getChunkSize(), options.getChunkOverlap());
            case LLM_SEMANTIC -> new SimpleTextSplitter(options.getChunkSize(), options.getChunkOverlap());
        };
    }

    private String generateTaskId() {
        return "doc-" + System.currentTimeMillis();
    }

    private String sanitizeFilename(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5]", "_");
    }
}
