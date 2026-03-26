package com.shuanglin.ai.rag.retrieval;

import com.shuanglin.ai.rag.config.RagProperties;
import com.shuanglin.ai.rag.embedding.EmbeddingGenerator;
import com.shuanglin.ai.rag.entity.EntityExtractor;
import com.shuanglin.ai.rag.model.*;
import com.shuanglin.ai.unified.service.UnifiedStorageQueryService;
import com.shuanglin.ai.unified.service.UnifiedStorageService;
import com.shuanglin.dao.unified.entity.UnifiedContentEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class UnifiedRetrievalService {

    @Autowired
    private UnifiedStorageService storageService;

    @Autowired
    private UnifiedStorageQueryService queryService;

    @Autowired
    private EmbeddingGenerator embeddingGenerator;

    @Autowired
    private EntityExtractor entityExtractor;

    @Autowired
    private RagProperties ragProperties;

    /**
     * 统一检索（语义+关键词+重排序）
     */
    public RetrievalResult retrieve(String query, RetrievalOptions options) {
        long startTime = System.currentTimeMillis();

        try {
            log.info("Starting retrieval for query: {}", query);

            // 1. 提取Query中的实体
            List<String> extractedEntities = extractEntitiesFromQuery(query);
            log.info("Extracted entities from query: {}", extractedEntities);

            // 2. 并行执行两种检索
            List<SearchResult> vectorResults = semanticSearch(query, options);
            List<SearchResult> keywordResults = keywordSearch(extractedEntities, options);

            // 3. 融合重排序
            List<SearchResult> mergedResults = mergeAndRerank(vectorResults, keywordResults, options);

            long duration = System.currentTimeMillis() - startTime;
            log.info("Retrieval completed: {} results in {}ms", mergedResults.size(), duration);

            return RetrievalResult.builder()
                    .query(query)
                    .extractedEntities(extractedEntities)
                    .totalResults(mergedResults.size())
                    .results(mergedResults.subList(0, Math.min(options.getTopK(), mergedResults.size())))
                    .durationMs(duration)
                    .success(true)
                    .build();

        } catch (Exception e) {
            log.error("Retrieval failed: {}", e.getMessage(), e);
            return RetrievalResult.builder()
                    .query(query)
                    .success(false)
                    .errorMessage(e.getMessage())
                    .durationMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    /**
     * 语义检索（向量搜索）
     */
    public List<SearchResult> semanticSearch(String query, RetrievalOptions options) {
        log.debug("Performing semantic search");

        // 构建过滤条件
        Map<String, Object> filters = new HashMap<>();
        if (options.getBusinessCode() != null) {
            filters.put("businessCode", options.getBusinessCode());
        }
        if (options.getCategoryFilter() != null) {
            filters.putAll(options.getCategoryFilter());
        }

        // 向量搜索
        String contentTypeFilter = options.getCategoryFilter() != null
                ? options.getCategoryFilter().get("contentType")
                : null;
        List<UnifiedContentEntity> entities = storageService.search(
                query,
                contentTypeFilter,
                options.getTopK() * 2
        );

        return entities.stream()
                .map(e -> SearchResult.builder()
                        .id(e.getId())
                        .contentType(e.getContentType())
                        .title(e.getTitle())
                        .content(e.getContent())
                        .businessCode(e.getBusinessCode())
                        .score(calculateSimilarityScore(e, query))
                        .source("VECTOR")
                        .metadata(e.getMetadata())
                        .build())
                .collect(Collectors.toList());
    }

    /**
     * 关键词检索（实体匹配）
     */
    public List<SearchResult> keywordSearch(List<String> entities, RetrievalOptions options) {
        if (entities.isEmpty()) {
            return List.of();
        }

        log.debug("Performing keyword search for entities: {}", entities);

        Set<SearchResult> results = new HashSet<>();

        for (String entityName : entities) {
            // 从metadata中搜索包含该实体的文档
            Map<String, Object> criteria = new HashMap<>();
            criteria.put("title", entityName);

            List<UnifiedContentEntity> matched = queryService.findByMetadata(criteria);

            for (UnifiedContentEntity e : matched) {
                results.add(SearchResult.builder()
                        .id(e.getId())
                        .contentType(e.getContentType())
                        .title(e.getTitle())
                        .content(e.getContent())
                        .businessCode(e.getBusinessCode())
                        .score(calculateKeywordScore(e, entityName))
                        .source("KEYWORD")
                        .metadata(e.getMetadata())
                        .build());
            }
        }

        return new ArrayList<>(results);
    }

    /**
     * 提取Query中的实体
     */
    private List<String> extractEntitiesFromQuery(String query) {
        List<ExtractedEntity> entities = entityExtractor.coarseExtract(query);
        return entities.stream()
                .map(ExtractedEntity::getName)
                .collect(Collectors.toList());
    }

    /**
     * 融合重排序
     */
    private List<SearchResult> mergeAndRerank(
            List<SearchResult> vectorResults,
            List<SearchResult> keywordResults,
            RetrievalOptions options) {

        // 合并结果，按ID去重
        Map<String, SearchResult> mergedMap = new HashMap<>();

        // 添加语义检索结果
        for (SearchResult result : vectorResults) {
            mergedMap.put(result.getId(), result);
        }

        // 添加关键词检索结果，合并分数
        for (SearchResult result : keywordResults) {
            if (mergedMap.containsKey(result.getId())) {
                SearchResult existing = mergedMap.get(result.getId());
                double boostedScore = existing.getScore() + result.getScore() * options.getKeywordWeight();
                existing.setScore(boostedScore);
            } else {
                mergedMap.put(result.getId(), result);
            }
        }

        // 按分数排序
        return mergedMap.values().stream()
                .sorted((a, b) -> Double.compare(b.getScore(), a.getScore()))
                .collect(Collectors.toList());
    }

    /**
     * 计算相似度分数
     */
    private double calculateSimilarityScore(UnifiedContentEntity entity, String query) {
        return 0.8;
    }

    /**
     * 计算关键词匹配分数
     */
    private double calculateKeywordScore(UnifiedContentEntity entity, String keyword) {
        String title = entity.getTitle() != null ? entity.getTitle().toLowerCase() : "";
        String content = entity.getContent() != null ? entity.getContent().toLowerCase() : "";
        String lowerKeyword = keyword.toLowerCase();

        if (title.equals(lowerKeyword)) {
            return 1.0;
        } else if (title.contains(lowerKeyword)) {
            return 0.8;
        } else if (content.contains(lowerKeyword)) {
            return 0.5;
        }
        return 0.3;
    }
}
