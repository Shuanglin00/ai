package com.shuanglin.ai.rag.document.splitter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
public class SimpleTextSplitter implements TextSplitter {

    private final int chunkSize;
    private final int chunkOverlap;

    public SimpleTextSplitter() {
        this(8000, 200);
    }

    public SimpleTextSplitter(int chunkSize, int chunkOverlap) {
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
    }

    @Override
    public List<TextChunk> split(String text) {
        List<TextChunk> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }

        int length = text.length();
        int index = 0;
        int startOffset = 0;

        while (startOffset < length) {
            int endOffset = Math.min(startOffset + chunkSize, length);

            // 尝试在句子边界处分割
            if (endOffset < length) {
                endOffset = findSentenceBoundary(text, endOffset);
            }

            String chunk = text.substring(startOffset, endOffset);
            chunks.add(new TextChunk(
                    chunk,
                    index++,
                    startOffset,
                    endOffset,
                    chunk.length()
            ));

            // 下一分片起始位置（考虑重叠）
            startOffset = endOffset - chunkOverlap;
            if (startOffset >= endOffset) {
                startOffset = endOffset;
            }
        }

        log.info("Split text into {} chunks (size={}, overlap={})",
                chunks.size(), chunkSize, chunkOverlap);
        return chunks;
    }

    /**
     * 寻找句子边界
     */
    private int findSentenceBoundary(String text, int position) {
        // 向后查找标点
        for (int i = position; i < Math.min(position + 100, text.length()); i++) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '\n') {
                return i + 1;
            }
        }
        // 向前查找标点
        for (int i = position; i > Math.max(position - 100, 0); i--) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '\n') {
                return i + 1;
            }
        }
        return position;
    }
}
