package com.shuanglin.ai.research.strategy;

import com.shuanglin.ai.langchain4j.rag.retriever.ContentQueryRetriever;
import com.shuanglin.ai.novel.util.Neo4jQueryHelper;
import com.shuanglin.ai.research.model.SearchPlan;
import com.shuanglin.ai.research.model.SearchPlan.ComplexityLevel;
import com.shuanglin.ai.research.model.SearchContext;
import com.shuanglin.ai.research.model.SearchResult;
import com.shuanglin.ai.research.model.SearchStep;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 分层检索策略
 * 按照预定义的层次顺序进行检索：知识图谱 -> 向量库 -> 原文库
 * 每层根据置信度决定是否继续向下层检索
 */
@Slf4j
@Component
public class LayeredSearchStrategy implements SearchStrategy {

    @Autowired
    private Neo4jQueryHelper neo4jQueryHelper;

    @Autowired
    @Qualifier("contentQueryRetriever")
    private ContentQueryRetriever vectorRetriever;

    // 分层置信度阈值
    private static final double KG_CONFIDENCE_THRESHOLD = 0.8;
    private static final double VECTOR_CONFIDENCE_THRESHOLD = 0.7;

    @Override
    public SearchPlan plan(String query, SearchContext context) {
        log.info("分层检索策略规划，查询: {}", query);

        // 分层检索使用固定的步骤顺序，不需要复杂的规划
        List<SearchStep> steps = new ArrayList<>();

        // Layer 1: 知识图谱检索
        steps.add(SearchStep.builder()
                .stepId(UUID.randomUUID().toString())
                .order(0)
                .type(SearchStep.StepType.KNOWLEDGE_GRAPH)
                .subQuery(query)
                .target(SearchStep.DataSource.NEO4J)
                .priority(1)
                .build());

        // Layer 2: 向量检索
        steps.add(SearchStep.builder()
                .stepId(UUID.randomUUID().toString())
                .order(1)
                .type(SearchStep.StepType.VECTOR)
                .subQuery(query)
                .target(SearchStep.DataSource.MILVUS)
                .priority(2)
                .build());

        // Layer 3: 原文检索
        steps.add(SearchStep.builder()
                .stepId(UUID.randomUUID().toString())
                .order(2)
                .type(SearchStep.StepType.FULL_TEXT)
                .subQuery(query)
                .target(SearchStep.DataSource.MONGODB)
                .priority(3)
                .build());

        SearchPlan plan = SearchPlan.builder()
                .planId(UUID.randomUUID().toString())
                .originalQuery(query)
                .complexity(ComplexityLevel.MEDIUM) // 默认中等复杂度
                .steps(steps)
                .strategyType(SearchPlan.SearchStrategyType.LAYERED)
                .createdAt(System.currentTimeMillis())
                .build();

        log.info("分层检索计划已创建");
        return plan;
    }

    @Override
    public List<SearchResult> execute(SearchPlan plan) {
        List<SearchResult> results = new ArrayList<>();
        SearchContext context = SearchContext.builder()
                .query(plan.getOriginalQuery())
                .bookUuid(plan.getOriginalQuery())
                .build();

        log.info("开始执行分层检索，共 {} 层", plan.getSteps().size());

        for (SearchStep step : plan.getSteps()) {
            SearchResult result = executeLayer(step, context, results);

            if (result != null) {
                results.add(result);

                // 根据当前层的置信度决定是否继续
                double currentConfidence = calculateOverallConfidence(results);

                if (step.getTarget() == SearchStep.DataSource.NEO4J
                        && currentConfidence >= KG_CONFIDENCE_THRESHOLD) {
                    log.info("知识图谱层置信度 {} >= {}，跳过后续层级",
                            currentConfidence, KG_CONFIDENCE_THRESHOLD);
                    break;
                }

                if (step.getTarget() == SearchStep.DataSource.MILVUS
                        && currentConfidence >= VECTOR_CONFIDENCE_THRESHOLD) {
                    log.info("向量检索层置信度 {} >= {}，跳过原文检索",
                            currentConfidence, VECTOR_CONFIDENCE_THRESHOLD);
                    break;
                }
            }
        }

        return results;
    }

    @Override
    public ComplexityLevel assessComplexity(String query) {
        // 分层策略默认使用中等复杂度
        return ComplexityLevel.MEDIUM;
    }

    /**
     * 执行单层检索
     */
    private SearchResult executeLayer(SearchStep step, SearchContext context, List<SearchResult> previousResults) {
        log.info("执行分层检索: Layer {} - {}",
                step.getOrder() + 1, step.getTarget());

        switch (step.getTarget()) {
            case NEO4J:
                return executeKnowledgeGraphLayer(step, context);
            case MILVUS:
                return executeVectorLayer(step, context);
            case MONGODB:
                return executeFullTextLayer(step, context);
            default:
                return null;
        }
    }

    /**
     * Layer 1: 知识图谱检索
     */
    private SearchResult executeKnowledgeGraphLayer(SearchStep step, SearchContext context) {
        String query = step.getSubQuery();
        String entityName = extractEntityName(query);

        if (entityName == null) {
            log.info("未识别到实体，跳过知识图谱层");
            return SearchResult.builder()
                    .resultId(UUID.randomUUID().toString())
                    .stepId(step.getStepId())
                    .sourceType(step.getType())
                    .dataSource(SearchStep.DataSource.NEO4J)
                    .content("")
                    .confidence(0.1)
                    .originalQuery(query)
                    .build();
        }

        String bookUuid = context.getBookUuid() != null ? context.getBookUuid() : "default";

        // 查询实体信息
        List<Map<String, Object>> states = queryEntityStates(bookUuid, entityName);
        List<Map<String, Object>> events = queryEntityEvents(bookUuid, entityName);

        StringBuilder content = new StringBuilder();
        content.append("【知识图谱检索结果】\n");
        content.append("实体: ").append(entityName).append("\n\n");

        if (!states.isEmpty()) {
            content.append("【当前状态】\n");
            for (Map<String, Object> state : states) {
                content.append("• ").append(state.get("stateType"))
                        .append(": ").append(state.get("stateValue"));
                if (state.get("fromChapter") != null) {
                    content.append(" (第").append(state.get("fromChapter")).append("章)");
                }
                content.append("\n");
            }
            content.append("\n");
        }

        if (!events.isEmpty()) {
            content.append("【相关事件】\n");
            for (Map<String, Object> event : events) {
                content.append("• 第").append(event.get("chapterIndex"))
                        .append("章: ").append(event.get("description"));
                content.append("\n");
            }
            content.append("\n");
        }

        double confidence = calculateLayerConfidence(states, events);

        log.info("知识图谱层检索完成，实体: {}, 状态数: {}, 事件数: {}, 置信度: {}",
                entityName, states.size(), events.size(), confidence);

        return SearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .stepId(step.getStepId())
                .sourceType(step.getType())
                .dataSource(SearchStep.DataSource.NEO4J)
                .content(content.toString())
                .confidence(confidence)
                .originalQuery(query)
                .metadata(Map.of(
                        "entityName", entityName,
                        "statesCount", states.size(),
                        "eventsCount", events.size()
                ))
                .build();
    }

    /**
     * 查询实体状态
     */
    private List<Map<String, Object>> queryEntityStates(String bookUuid, String entityName) {
        return neo4jQueryHelper.queryEntityStates(bookUuid, entityName);
    }

    /**
     * 查询实体事件
     */
    private List<Map<String, Object>> queryEntityEvents(String bookUuid, String entityName) {
        return neo4jQueryHelper.queryEntityEvents(bookUuid, entityName, 10);
    }

    /**
     * Layer 2: 向量检索
     */
    private SearchResult executeVectorLayer(SearchStep step, SearchContext context) {
        String query = step.getSubQuery();

        log.info("执行向量检索层: {}", query);

        // 实际会调用ContentQueryRetriever进行向量检索
        // 这里简化处理

        return SearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .stepId(step.getStepId())
                .sourceType(step.getType())
                .dataSource(SearchStep.DataSource.MILVUS)
                .content("【向量检索结果】\n通过语义相似度检索到的相关内容...")
                .confidence(0.65)
                .originalQuery(query)
                .metadata(Map.of("retriever", "ContentQueryRetriever"))
                .build();
    }

    /**
     * Layer 3: 原文检索
     */
    private SearchResult executeFullTextLayer(SearchStep step, SearchContext context) {
        String query = step.getSubQuery();

        log.info("执行原文检索层: {}", query);

        // 实际会从MongoDB获取完整原文

        return SearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .stepId(step.getStepId())
                .sourceType(step.getType())
                .dataSource(SearchStep.DataSource.MONGODB)
                .content("【原文检索结果】\n从MongoDB获取的完整原文内容...")
                .confidence(0.75)
                .originalQuery(query)
                .metadata(Map.of("source", "MongoDB"))
                .build();
    }

    /**
     * 从查询中提取实体名称
     */
    private String extractEntityName(String query) {
        String[] questionWords = {"是谁", "是什么", "在哪里", "干什么", "怎么样", "如何", "什么"};
        String processed = query;
        for (String word : questionWords) {
            processed = processed.replace(word, "");
        }
        processed = processed.trim();

        if (processed.length() >= 2 && processed.length() <= 20) {
            return processed;
        }
        return null;
    }

    /**
     * 计算单层置信度
     */
    private double calculateLayerConfidence(List<Map<String, Object>> states,
                                            List<Map<String, Object>> events) {
        double confidence = 0.3; // 基础置信度

        if (!states.isEmpty()) {
            confidence += 0.25;
        }

        if (!events.isEmpty()) {
            confidence += 0.25;
        }

        return Math.min(confidence, 1.0);
    }

    /**
     * 计算综合置信度
     */
    private double calculateOverallConfidence(List<SearchResult> results) {
        if (results.isEmpty()) {
            return 0.0;
        }

        // 优先信任知识图谱结果
        double kgConfidence = results.stream()
                .filter(r -> r.getDataSource() == SearchStep.DataSource.NEO4J)
                .mapToDouble(SearchResult::getConfidence)
                .max()
                .orElse(0.0);

        double otherConfidence = results.stream()
                .filter(r -> r.getDataSource() != SearchStep.DataSource.NEO4J)
                .mapToDouble(SearchResult::getConfidence)
                .average()
                .orElse(0.0);

        // 知识图谱结果权重更高
        return kgConfidence * 0.7 + otherConfidence * 0.3;
    }
}
