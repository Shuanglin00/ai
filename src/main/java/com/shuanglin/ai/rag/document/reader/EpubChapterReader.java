package com.shuanglin.ai.rag.document.reader;

import com.shuanglin.ai.rag.document.DocumentScanService;
import com.shuanglin.ai.rag.document.model.EpubChapter;
import com.shuanglin.ai.utils.FileReadUtil;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * EPUB章节读取器
 * <p>
 * 支持逐章读取EPUB文档
 * </p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
@Slf4j
public class EpubChapterReader implements ChapterReader {

    private final List<EpubChapter> chapters;
    private final int maxChapters;
    private final AtomicInteger currentIndex;

    /**
     * 构造函数
     *
     * @param file EPUB文件
     * @param maxChapters 最大读取章节数
     * @throws IOException 读取异常
     */
    public EpubChapterReader(File file, int maxChapters) throws IOException {
        List<FileReadUtil.ParseResult> parseResults = FileReadUtil.readEpubFile(file);

        if (parseResults == null || parseResults.isEmpty()) {
            throw new IllegalArgumentException("EPUB文件无有效章节: " + file.getName());
        }

        this.chapters = new ArrayList<>();
        for (int i = 0; i < parseResults.size(); i++) {
            FileReadUtil.ParseResult result = parseResults.get(i);
            chapters.add(EpubChapter.builder()
                    .title(result.getTitle())
                    .content(result.getContent())
                    .chapterIndex(i + 1)
                    .sourceFile(file.getAbsolutePath())
                    .build());
        }

        this.maxChapters = Math.min(maxChapters, chapters.size());
        this.currentIndex = new AtomicInteger(0);

        log.info("EPUB读取器初始化: 总章节={}, 将处理={}, 文件={}",
                chapters.size(), this.maxChapters, file.getName());
    }

    @Override
    public DocumentScanService.Chapter readNext() {
        if (!hasMore()) {
            throw new NoSuchElementException("无更多章节");
        }
        return chapters.get(currentIndex.getAndIncrement());
    }

    @Override
    public boolean hasMore() {
        return currentIndex.get() < maxChapters;
    }

    @Override
    public int totalChapters() {
        return maxChapters;
    }

    @Override
    public List<DocumentScanService.Chapter> getAllChapters() {
        List<DocumentScanService.Chapter> result = new ArrayList<>();
        for (int i = 0; i < maxChapters; i++) {
            result.add(chapters.get(i));
        }
        return result;
    }

    @Override
    public void close() {
        log.debug("EpubChapterReader已关闭");
    }
}
