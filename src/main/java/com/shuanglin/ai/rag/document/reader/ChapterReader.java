package com.shuanglin.ai.rag.document.reader;

import com.shuanglin.ai.rag.document.DocumentScanService;

import java.io.IOException;
import java.util.List;

/**
 * 章节读取器接口
 * <p>
 * 支持逐章读取文档内容
 * </p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
public interface ChapterReader extends AutoCloseable {

    /**
     * 读取下一章节
     *
     * @return 章节数据
     * @throws IOException 读取异常
     */
    DocumentScanService.Chapter readNext() throws IOException;

    /**
     * 是否还有更多章节
     *
     * @return true表示还有章节
     */
    boolean hasMore();

    /**
     * 获取总章节数
     *
     * @return 章节数量
     */
    int totalChapters();

    /**
     * 获取所有章节
     *
     * @return 章节列表
     */
    List<DocumentScanService.Chapter> getAllChapters();

    @Override
    void close();
}
