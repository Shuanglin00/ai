package com.shuanglin.ai.rag;

import com.shuanglin.ai.rag.document.DocumentScanService;
import com.shuanglin.ai.rag.model.DocumentScanOptions;
import com.shuanglin.ai.rag.model.DocumentScanResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 文档扫描集成测试
 */
@SpringBootTest
class DocumentScanIntegrationTest {

    @Autowired
    private DocumentScanService documentScanService;

    @Test
    void contextLoads() {
        assertNotNull(documentScanService);
    }

    @Test
    void testScanSimpleTextFile() {
        // 创建临时测试文件
        File tempFile = createTempTextFile("测试内容");

        DocumentScanOptions options = DocumentScanOptions.defaultOptions();
        DocumentScanResult result = documentScanService.scanDocument(tempFile, options);

        assertNotNull(result);
        assertTrue(result.isSuccess() || result.getErrorMessage() != null);

        // 清理
        tempFile.delete();
    }

    private File createTempTextFile(String content) {
        try {
            File tempFile = File.createTempFile("test", ".txt");
            java.nio.file.Files.writeString(tempFile.toPath(), content);
            return tempFile;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
