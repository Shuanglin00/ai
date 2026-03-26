package com.shuanglin.ai.rag.embedding;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EmbeddingGenerator 单元测试
 * 注：此测试需要实际的 EmbeddingModel，这里只做简单的结构测试
 */
class EmbeddingGeneratorTest {

    @Test
    void testEmbeddingGeneratorExists() {
        // 验证类存在
        assertNotNull(EmbeddingGenerator.class);
    }

    @Test
    void testGenerateMethodSignature() {
        // 验证方法存在
        try {
            EmbeddingGenerator.class.getMethod("generate", String.class);
        } catch (NoSuchMethodException e) {
            fail("generate method should exist");
        }
    }

    @Test
    void testGenerateBatchMethodSignature() {
        // 验证方法存在
        try {
            EmbeddingGenerator.class.getMethod("generateBatch", java.util.List.class);
        } catch (NoSuchMethodException e) {
            fail("generateBatch method should exist");
        }
    }
}
