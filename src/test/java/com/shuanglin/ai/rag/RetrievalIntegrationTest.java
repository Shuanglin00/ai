package com.shuanglin.ai.rag;

import com.shuanglin.ai.rag.model.RetrievalOptions;
import com.shuanglin.ai.rag.model.RetrievalResult;
import com.shuanglin.ai.rag.retrieval.UnifiedRetrievalService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 检索服务集成测试
 */
@SpringBootTest
class RetrievalIntegrationTest {

    @Autowired
    private UnifiedRetrievalService retrievalService;

    @Test
    void contextLoads() {
        assertNotNull(retrievalService);
    }

    @Test
    void testRetrieve() {
        RetrievalOptions options = RetrievalOptions.defaultOptions();
        RetrievalResult result = retrievalService.retrieve("测试查询", options);

        assertNotNull(result);
        assertEquals("测试查询", result.getQuery());
        assertNotNull(result.getResults());
    }

    @Test
    void testSemanticSearch() {
        RetrievalOptions options = RetrievalOptions.defaultOptions();
        var results = retrievalService.semanticSearch("测试查询", options);

        assertNotNull(results);
    }

    @Test
    void testKeywordSearch() {
        RetrievalOptions options = RetrievalOptions.defaultOptions();
        var results = retrievalService.keywordSearch(java.util.List.of("测试"), options);

        assertNotNull(results);
    }
}
