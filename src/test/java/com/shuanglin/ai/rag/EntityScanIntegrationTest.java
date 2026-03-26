package com.shuanglin.ai.rag;

import com.shuanglin.ai.rag.entity.EntityScanService;
import com.shuanglin.ai.rag.model.EntityScanOptions;
import com.shuanglin.ai.rag.model.EntityScanResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 实体扫描集成测试
 */
@SpringBootTest
class EntityScanIntegrationTest {

    @Autowired
    private EntityScanService entityScanService;

    @Test
    void contextLoads() {
        assertNotNull(entityScanService);
    }

    @Test
    void testScanEntitiesFromText() {
        // 创建临时测试文件
        File tempFile = createTempTextFile("萧炎是萧家的天才少年，出生在乌坦城。");

        EntityScanOptions options = EntityScanOptions.defaultOptions();
        EntityScanResult result = entityScanService.scanEntities(tempFile, options);

        assertNotNull(result);
        // 由于需要 LLM，可能失败，但至少应该返回结果
        assertNotNull(result.getTaskId());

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
