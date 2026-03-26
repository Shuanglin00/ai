package com.shuanglin.ai.rag.retrieval;

import com.shuanglin.ai.rag.model.RetrievalOptions;
import com.shuanglin.ai.rag.model.RetrievalResult;
import com.shuanglin.ai.rag.model.SearchResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UnifiedRetrievalService 单元测试
 */
class UnifiedRetrievalServiceTest {

    @Test
    void testRetrievalOptionsDefaultValues() {
        RetrievalOptions options = RetrievalOptions.defaultOptions();

        assertEquals(10, options.getTopK());
        assertEquals(0.6, options.getVectorWeight());
        assertEquals(0.4, options.getKeywordWeight());
        assertEquals("qwen", options.getEmbeddingModel());
    }

    @Test
    void testRetrievalOptionsBuilder() {
        RetrievalOptions options = RetrievalOptions.builder()
                .topK(20)
                .vectorWeight(0.7)
                .keywordWeight(0.3)
                .businessCode("novel:斗破苍穹")
                .categoryFilter(Map.of("categoryLevel1", "NOVEL"))
                .embeddingModel("ollama")
                .build();

        assertEquals(20, options.getTopK());
        assertEquals(0.7, options.getVectorWeight());
        assertEquals(0.3, options.getKeywordWeight());
        assertEquals("novel:斗破苍穹", options.getBusinessCode());
        assertEquals("NOVEL", options.getCategoryFilter().get("categoryLevel1"));
        assertEquals("ollama", options.getEmbeddingModel());
    }

    @Test
    void testSearchResultBuilder() {
        SearchResult result = SearchResult.builder()
                .id("id-123")
                .contentType("DOCUMENT_CHUNK")
                .title("测试标题")
                .content("测试内容")
                .businessCode("doc:test")
                .score(0.85)
                .source("VECTOR")
                .metadata(Map.of("key", "value"))
                .build();

        assertEquals("id-123", result.getId());
        assertEquals("DOCUMENT_CHUNK", result.getContentType());
        assertEquals("测试标题", result.getTitle());
        assertEquals("测试内容", result.getContent());
        assertEquals("doc:test", result.getBusinessCode());
        assertEquals(0.85, result.getScore());
        assertEquals("VECTOR", result.getSource());
    }

    @Test
    void testRetrievalResultBuilder() {
        List<SearchResult> results = List.of(
                SearchResult.builder().id("id-1").score(0.9).build(),
                SearchResult.builder().id("id-2").score(0.8).build()
        );

        RetrievalResult result = RetrievalResult.builder()
                .query("测试查询")
                .extractedEntities(List.of("萧炎", "乌坦城"))
                .totalResults(2)
                .results(results)
                .durationMs(150)
                .success(true)
                .build();

        assertEquals("测试查询", result.getQuery());
        assertEquals(2, result.getExtractedEntities().size());
        assertEquals(2, result.getTotalResults());
        assertEquals(2, result.getResults().size());
        assertEquals(150, result.getDurationMs());
        assertTrue(result.isSuccess());
    }

    @Test
    void testRetrievalResultFailure() {
        RetrievalResult result = RetrievalResult.builder()
                .query("测试查询")
                .success(false)
                .errorMessage("检索失败")
                .durationMs(50)
                .build();

        assertFalse(result.isSuccess());
        assertEquals("检索失败", result.getErrorMessage());
    }

    @Test
    void testSearchResultScoreUpdate() {
        SearchResult result = SearchResult.builder()
                .id("id-123")
                .score(0.5)
                .build();

        // 模拟重排序时更新分数
        result.setScore(0.8);

        assertEquals(0.8, result.getScore());
    }

    @Test
    void testEmptyOptions() {
        RetrievalOptions options = RetrievalOptions.builder()
                .topK(10)
                .build();

        assertEquals(10, options.getTopK());
        assertNull(options.getBusinessCode());
        assertNull(options.getCategoryFilter());
    }
}
