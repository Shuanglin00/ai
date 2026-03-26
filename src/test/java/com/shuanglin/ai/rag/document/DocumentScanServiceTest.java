package com.shuanglin.ai.rag.document;

import com.shuanglin.ai.rag.document.reader.TxtReader;
import com.shuanglin.ai.rag.document.splitter.SimpleTextSplitter;
import com.shuanglin.ai.rag.document.splitter.TextSplitter;
import com.shuanglin.ai.rag.model.DocumentScanOptions;
import com.shuanglin.ai.rag.model.DocumentScanResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DocumentScanService 单元测试
 */
class DocumentScanServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void testScanEmptyFile() throws IOException {
        // 创建空文件
        File emptyFile = tempDir.resolve("empty.txt").toFile();
        Files.write(emptyFile.toPath(), "".getBytes());

        // 由于使用了 Spring 依赖，这里只做简单的文件读取测试
        TxtReader reader = new TxtReader();
        assertTrue(reader.supports(emptyFile));

        String content = reader.read(emptyFile);
        assertEquals("", content);
    }

    @Test
    void testScanSmallFile() throws IOException {
        // 创建小文件
        File smallFile = tempDir.resolve("small.txt").toFile();
        String text = "这是一段测试文本。用于测试文档扫描功能。";
        Files.write(smallFile.toPath(), text.getBytes());

        TxtReader reader = new TxtReader();
        assertTrue(reader.supports(smallFile));

        String content = reader.read(smallFile);
        assertEquals(text, content);
    }

    @Test
    void testTextSplitter() {
        TextSplitter splitter = new SimpleTextSplitter(100, 10);
        String text = "第一句。第二句。第三句。第四句。第五句。";

        var chunks = splitter.split(text);

        assertFalse(chunks.isEmpty());
        assertTrue(chunks.size() >= 1);

        // 验证所有内容加起来包含原文
        StringBuilder reconstructed = new StringBuilder();
        for (var chunk : chunks) {
            reconstructed.append(chunk.content());
        }

        // 由于重叠，内容会有重复，但至少应该包含所有原文
        assertTrue(reconstructed.toString().contains("第一句"));
        assertTrue(reconstructed.toString().contains("第五句"));
    }

    @Test
    void testDocumentScanOptionsDefaultValues() {
        DocumentScanOptions options = DocumentScanOptions.defaultOptions();

        assertEquals(8000, options.getChunkSize());
        assertEquals(200, options.getChunkOverlap());
        assertEquals(DocumentScanOptions.SplitterType.SIMPLE, options.getSplitterType());
        assertEquals("qwen", options.getEmbeddingModel());
        assertEquals("doc", options.getBusinessCodePrefix());
        assertFalse(options.isAsync());
    }

    @Test
    void testDocumentScanOptionsBuilder() {
        DocumentScanOptions options = DocumentScanOptions.builder()
                .chunkSize(5000)
                .chunkOverlap(100)
                .splitterType(DocumentScanOptions.SplitterType.LLM_SEMANTIC)
                .embeddingModel("ollama")
                .businessCodePrefix("novel")
                .async(true)
                .build();

        assertEquals(5000, options.getChunkSize());
        assertEquals(100, options.getChunkOverlap());
        assertEquals(DocumentScanOptions.SplitterType.LLM_SEMANTIC, options.getSplitterType());
        assertEquals("ollama", options.getEmbeddingModel());
        assertEquals("novel", options.getBusinessCodePrefix());
        assertTrue(options.isAsync());
    }

    @Test
    void testDocumentScanResultBuilder() {
        DocumentScanResult result = DocumentScanResult.builder()
                .taskId("task-123")
                .sourceFile("test.txt")
                .totalChunks(10)
                .successCount(10)
                .failureCount(0)
                .success(true)
                .durationMs(1000)
                .build();

        assertEquals("task-123", result.getTaskId());
        assertEquals("test.txt", result.getSourceFile());
        assertEquals(10, result.getTotalChunks());
        assertEquals(10, result.getSuccessCount());
        assertEquals(0, result.getFailureCount());
        assertTrue(result.isSuccess());
        assertEquals(1000, result.getDurationMs());
    }

    @Test
    void testLargeFileSplitting() throws IOException {
        // 创建大文件（超过一个分片大小）
        File largeFile = tempDir.resolve("large.txt").toFile();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            sb.append("这是第").append(i).append("段测试文本。包含足够的内容来测试分片功能。");
        }
        Files.write(largeFile.toPath(), sb.toString().getBytes());

        TxtReader reader = new TxtReader();
        String content = reader.read(largeFile);

        assertTrue(content.length() > 1000);

        TextSplitter splitter = new SimpleTextSplitter(1000, 100);
        var chunks = splitter.split(content);

        assertTrue(chunks.size() > 1, "Large file should be split into multiple chunks");
    }
}
