package com.shuanglin.ai.rag.service;

import com.shuanglin.ai.config.EpubProperties;
import com.shuanglin.ai.rag.document.DocumentScanService;
import com.shuanglin.ai.rag.document.model.DocumentScanOptions;
import com.shuanglin.ai.rag.document.model.DocumentScanResult;
import com.shuanglin.ai.rag.document.model.EpubChapter;
import com.shuanglin.ai.rag.document.reader.EpubChapterReader;
import com.shuanglin.ai.rag.document.reader.EpubReader;
import com.shuanglin.ai.rag.entity.EntityScanService;
import com.shuanglin.ai.rag.model.EntityScanOptions;
import com.shuanglin.ai.rag.model.EntityScanResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

/**
 * EPUB处理服务
 * <p>
 * 生产级EPUB文档处理服务，支持章节级并行处理
 * </p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class EpubProcessingService {

    private final DocumentScanService documentScanService;
    private final EntityScanService entityScanService;
    private final EpubProperties epubProperties;

    /**
     * 处理EPUB文件
     *
     * @param file     EPUB文件
     * @param sourceId 来源标识（如书籍ID）
     * @return 处理结果
     */
    public EpubProcessResult processEpub(File file, String sourceId) {
        String taskId = UUID.randomUUID().toString().substring(0, 8);
        long startTime = System.currentTimeMillis();

        log.info("[{}] 开始处理EPUB: {}", taskId, file.getName());

        try {
            // 1. 创建章节读取器
            EpubReader reader = new EpubReader();
            EpubChapterReader chapterReader = reader.getChapterReader(
                    file, epubProperties.getProcessing().getMaxChapters());

            List<DocumentScanService.Chapter> chapters = chapterReader.getAllChapters();
            log.info("[{}] 共读取 {} 个章节", taskId, chapters.size());

            // 2. 并行处理章节
            List<ChapterProcessResult> results = processChaptersParallel(chapters, sourceId);

            // 3. 汇总结果
            long successCount = results.stream().filter(ChapterProcessResult::isSuccess).count();
            int totalEntities = results.stream()
                    .filter(ChapterProcessResult::isSuccess)
                    .mapToInt(ChapterProcessResult::getEntityCount)
                    .sum();

            long duration = System.currentTimeMillis() - startTime;

            log.info("[{}] EPUB处理完成: 成功{}/{}章节, 实体{}, 耗时{}ms",
                    taskId, successCount, chapters.size(), totalEntities, duration);

            return EpubProcessResult.builder()
                    .taskId(taskId)
                    .success(true)
                    .totalChapters(chapters.size())
                    .successChapters((int) successCount)
                    .totalEntities(totalEntities)
                    .durationMs(duration)
                    .chapterResults(results)
                    .build();

        } catch (Exception e) {
            log.error("[{}] EPUB处理失败: {}", taskId, file.getName(), e);
            return EpubProcessResult.builder()
                    .taskId(taskId)
                    .success(false)
                    .errorMessage(e.getMessage())
                    .build();
        }
    }

    /**
     * 并行处理章节
     */
    private List<ChapterProcessResult> processChaptersParallel(
            List<DocumentScanService.Chapter> chapters, String sourceId) {

        int concurrency = epubProperties.getProcessing().getMaxConcurrentChapters();
        ExecutorService executor = Executors.newFixedThreadPool(concurrency);

        List<Future<ChapterProcessResult>> futures = new ArrayList<>();
        for (DocumentScanService.Chapter chapter : chapters) {
            futures.add(executor.submit(() -> processChapter(chapter, sourceId)));
        }

        List<ChapterProcessResult> results = new ArrayList<>();
        for (Future<ChapterProcessResult> future : futures) {
            try {
                results.add(future.get(15, TimeUnit.MINUTES));
            } catch (Exception e) {
                log.error("章节处理失败", e);
                results.add(ChapterProcessResult.failed(e.getMessage()));
            }
        }

        executor.shutdown();
        return results;
    }

    /**
     * 处理单个章节
     */
    private ChapterProcessResult processChapter(DocumentScanService.Chapter chapter, String sourceId) {
        try {
            // 1. 文档扫描
            DocumentScanOptions docOptions = DocumentScanOptions.builder()
                    .businessCodePrefix(epubProperties.getStorage().getBusinessCodePrefix())
                    .sourceId(sourceId)
                    .chunkSize(epubProperties.getProcessing().getChunkSize())
                    .chunkOverlap(epubProperties.getProcessing().getChunkOverlap())
                    .build();

            DocumentScanResult docResult = documentScanService.scanChapter(chapter, docOptions);
            if (!docResult.isSuccess()) {
                return ChapterProcessResult.failed(docResult.getErrorMessage());
            }

            // 2. 实体提取
            EntityScanOptions entityOptions = EntityScanOptions.builder()
                    .businessCodePrefix(epubProperties.getStorage().getBusinessCodePrefix())
                    .sourceId(sourceId)
                    .extractionModel(epubProperties.getExtraction().getEntityModel())
                    .build();

            EntityScanResult entityResult = entityScanService.scanChapter(chapter, entityOptions);
            if (!entityResult.isSuccess()) {
                return ChapterProcessResult.failed(entityResult.getErrorMessage());
            }

            // 3. 质量验证
            boolean passed = entityResult.getEntityCount() >=
                    epubProperties.getExtraction().getMinEntitiesPerChapter();

            return ChapterProcessResult.builder()
                    .chapterIndex(chapter.getChapterIndex())
                    .chapterTitle(chapter.getDisplayName())
                    .success(true)
                    .entityCount(entityResult.getEntityCount())
                    .passed(passed)
                    .build();

        } catch (Exception e) {
            log.error("章节 {} 处理失败: {}", chapter.getChapterIndex(), e.getMessage());
            return ChapterProcessResult.failed(e.getMessage());
        }
    }

    /**
     * EPUB处理结果
     */
    @lombok.Data
    @lombok.Builder
    public static class EpubProcessResult {
        private String taskId;
        private boolean success;
        private int totalChapters;
        private int successChapters;
        private int totalEntities;
        private long durationMs;
        private String errorMessage;
        private List<ChapterProcessResult> chapterResults;
    }

    /**
     * 章节处理结果
     */
    @lombok.Data
    @lombok.Builder
    public static class ChapterProcessResult {
        private int chapterIndex;
        private String chapterTitle;
        private boolean success;
        private String errorMessage;
        private int entityCount;
        private boolean passed;

        public static ChapterProcessResult failed(String errorMessage) {
            return ChapterProcessResult.builder()
                    .success(false)
                    .errorMessage(errorMessage)
                    .build();
        }
    }
}
