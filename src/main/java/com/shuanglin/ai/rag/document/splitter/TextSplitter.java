package com.shuanglin.ai.rag.document.splitter;

import java.util.List;

/**
 * 文本分片器接口
 */
public interface TextSplitter {

    /**
     * 将文本分片
     *
     * @param text 原始文本
     * @return 分片列表，每个分片包含原文和元数据
     */
    List<TextChunk> split(String text);

    /**
     * 分片数据
     */
    record TextChunk(String content, int index, int startOffset, int endOffset, int wordCount) {
    }
}
