package com.shuanglin.ai.rag.document.splitter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TextSplitter 单元测试
 */
class TextSplitterTest {

    @Test
    void testSplitEmptyText() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(100, 10);
        List<TextSplitter.TextChunk> chunks = splitter.split("");
        assertTrue(chunks.isEmpty());
    }

    @Test
    void testSplitNullText() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(100, 10);
        List<TextSplitter.TextChunk> chunks = splitter.split(null);
        assertTrue(chunks.isEmpty());
    }

    @Test
    void testSplitShortText() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(100, 10);
        String text = "这是一段短文本。";
        List<TextSplitter.TextChunk> chunks = splitter.split(text);

        assertEquals(1, chunks.size());
        assertEquals(0, chunks.get(0).index());
        assertEquals(text, chunks.get(0).content());
        assertEquals(0, chunks.get(0).startOffset());
        assertEquals(text.length(), chunks.get(0).endOffset());
    }

    @Test
    void testSplitLongText() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(50, 10);
        // 生成200字符的文本
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            sb.append("这是一段测试文本。");
        }
        String text = sb.toString();

        List<TextSplitter.TextChunk> chunks = splitter.split(text);

        // 应该分成多个块
        assertTrue(chunks.size() > 1);

        // 验证每个块的连续性
        for (int i = 0; i < chunks.size(); i++) {
            TextSplitter.TextChunk chunk = chunks.get(i);
            assertEquals(i, chunk.index());
            assertNotNull(chunk.content());
            assertTrue(chunk.content().length() <= 50 + 10); // 考虑句子边界扩展
        }
    }

    @ParameterizedTest
    @CsvSource({
            "100, 10, 300, 3",  // 300字符，每块100，重叠10，预期约3-4块
            "200, 20, 500, 2",  // 500字符，每块200，重叠20，预期约2-3块
            "50, 5, 100, 2"     // 100字符，每块50，重叠5，预期约2块
    })
    void testSplitWithDifferentSizes(int chunkSize, int overlap, int textLength, int expectedMinChunks) {
        SimpleTextSplitter splitter = new SimpleTextSplitter(chunkSize, overlap);

        StringBuilder sb = new StringBuilder();
        while (sb.length() < textLength) {
            sb.append("测试文本。");
        }
        String text = sb.toString().substring(0, textLength);

        List<TextSplitter.TextChunk> chunks = splitter.split(text);

        assertTrue(chunks.size() >= expectedMinChunks,
                "Expected at least " + expectedMinChunks + " chunks but got " + chunks.size());
    }

    @Test
    void testChunkMetadata() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(30, 5);
        String text = "第一句。第二句。第三句。第四句。第五句。";

        List<TextSplitter.TextChunk> chunks = splitter.split(text);

        assertFalse(chunks.isEmpty());

        for (TextSplitter.TextChunk chunk : chunks) {
            assertTrue(chunk.wordCount() > 0);
            assertTrue(chunk.startOffset() >= 0);
            assertTrue(chunk.endOffset() <= text.length());
            assertTrue(chunk.startOffset() < chunk.endOffset());
        }
    }

    @Test
    void testSentenceBoundary() {
        SimpleTextSplitter splitter = new SimpleTextSplitter(20, 5);
        // 包含标点符号的文本
        String text = "这是第一句。这是第二句！这是第三句？这是第四句。";

        List<TextSplitter.TextChunk> chunks = splitter.split(text);

        assertFalse(chunks.isEmpty());

        // 验证分片不会切断句子（尽可能）
        for (TextSplitter.TextChunk chunk : chunks) {
            String content = chunk.content();
            // 如果不是最后一块，应该以标点结尾
            if (chunk.index() < chunks.size() - 1) {
                char lastChar = content.charAt(content.length() - 1);
                assertTrue(lastChar == '。' || lastChar == '！' || lastChar == '？' || lastChar == '\n',
                        "Chunk should end with sentence delimiter but ended with: " + lastChar);
            }
        }
    }
}
