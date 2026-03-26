package com.shuanglin.ai.research.strategy;

import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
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
import java.util.stream.Collectors;

/**
 * 动态规划搜索策略
 * 根据问题复杂度动态规划搜索步骤，并根据结果置信度调整策略
 */
@Slf4j
@Component
public class DynamicSearchPlanner implements SearchStrategy {

    @Autowired
    private DecomposeAssistant decomposeAssistant;

    @Autowired
    private Neo4jQueryHelper neo4jQueryHelper;

    @Autowired
    @Qualifier("contentQueryRetriever")
    private ContentQueryRetriever vectorRetriever;

    @Override
    public SearchPlan plan(String query, SearchContext context) {
        log.info("开始规划搜索策略，查询: {}", query);

        // 1. 评估复杂度
        ComplexityLevel complexity = assessComplexity(query);

        log.info("问题复杂度评估: {}", complexity);

        // 2. 根据复杂度生成搜索步骤
        List<SearchStep> steps = generateSteps(query, complexity, context);

        // 3. 构建搜索计划
        SearchPlan plan = SearchPlan.builder()
                .planId(UUID.randomUUID().toString())
                .originalQuery(query)
                .complexity(complexity)
                .steps(steps)
                .strategyType(SearchPlan.SearchStrategyType.DYNAMIC)
                .createdAt(System.currentTimeMillis())
                .build();

        log.info("生成搜索计划，步骤数: {}", steps.size());
        return plan;
    }

    @Override
    public List<SearchResult> execute(SearchPlan plan) {
        List<SearchResult> results = new ArrayList<>();
        SearchContext context = SearchContext.builder()
                .query(plan.getOriginalQuery())
                .build();

        log.info("开始执行搜索计划，步骤数: {}", plan.getSteps().size());

        for (SearchStep step : plan.getSteps()) {
            // 检查前置依赖是否满足
            if (!isStepReady(step, results)) {
                log.warn("步骤 {} 依赖未满足，跳过", step.getStepId());
                continue;
            }

            // 执行搜索步骤
            SearchResult result = executeStep(step, context);
            if (result != null) {
                results.add(result);
                context.addPreviousResult(result);

                // 根据结果置信度动态调整后续步骤
                if (result.isSufficient(0.85) && plan.getComplexity() == ComplexityLevel.SIMPLE) {
                    log.info("简单问题已获取足够信息，提前结束");
                    break;
                }
            }
        }

        return results;
    }

    @Override
    public ComplexityLevel assessComplexity(String query) {
        // 简单的规则判断，实际可以使用LLM进行更精确的评估

        // 研究型关键词
        String[] researchKeywords = {"分析", "研究", "比较", "对比", "总结", "历程", "发展", "演变"};
        // 复杂问题关键词
        String[] complexKeywords = {"为什么", "如何", "怎么", "关系", "谁更强", "有什么不同"};
        // 多跳问题模式
        String[] multiHopPatterns = {"的.*是谁", "谁.*后来.*怎样", ".*和.*什么关系"};

        for (String keyword : researchKeywords) {
            if (query.contains(keyword)) {
                return ComplexityLevel.RESEARCH;
            }
        }

        for (String keyword : complexKeywords) {
            if (query.contains(keyword)) {
                return ComplexityLevel.COMPLEX;
            }
        }

        for (String pattern : multiHopPatterns) {
            if (query.matches(pattern)) {
                return ComplexityLevel.COMPLEX;
            }
        }

        return ComplexityLevel.SIMPLE;
    }

    /**
     * 生成搜索步骤
     */
    private List<SearchStep> generateSteps(String query, ComplexityLevel complexity, SearchContext context) {
        List<SearchStep> steps = new ArrayList<>();
        int order = 0;

        switch (complexity) {
            case SIMPLE:
                // 简单问题：直接向量检索
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.VECTOR)
                        .subQuery(query)
                        .target(SearchStep.DataSource.MILVUS)
                        .priority(1)
                        .build());
                break;

            case MEDIUM:
                // 中等问题：先知识图谱，再向量检索
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.KNOWLEDGE_GRAPH)
                        .subQuery(query)
                        .target(SearchStep.DataSource.NEO4J)
                        .priority(1)
                        .build());

                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.VECTOR)
                        .subQuery(query)
                        .target(SearchStep.DataSource.MILVUS)
                        .priority(2)
                        .build());
                break;

            case COMPLEX:
                // 复杂问题：分解查询，多步检索
                // Step 1: 实体识别
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.ENTITY_LINK)
                        .subQuery(query)
                        .target(SearchStep.DataSource.NEO4J)
                        .priority(1)
                        .build());

                // Step 2: 知识图谱查询
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.KNOWLEDGE_GRAPH)
                        .subQuery(query)
                        .target(SearchStep.DataSource.NEO4J)
                        .priority(2)
                        .dependsOn(List.of(steps.get(0).getStepId()))
                        .build());

                // Step 3: 向量检索补充
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.VECTOR)
                        .subQuery(query)
                        .target(SearchStep.DataSource.MILVUS)
                        .priority(3)
                        .build());
                break;

            case RESEARCH:
                // 研究问题：多轮迭代检索
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.ENTITY_LINK)
                        .subQuery(query)
                        .target(SearchStep.DataSource.NEO4J)
                        .priority(1)
                        .build());

                // 知识图谱深度查询
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.MULTI_HOP)
                        .subQuery(query)
                        .target(SearchStep.DataSource.NEO4J)
                        .priority(2)
                        .dependsOn(List.of(steps.get(0).getStepId()))
                        .build());

                // 向量检索
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.VECTOR)
                        .subQuery(query)
                        .target(SearchStep.DataSource.MILVUS)
                        .priority(3)
                        .build());

                // 原文补充
                steps.add(SearchStep.builder()
                        .stepId(UUID.randomUUID().toString())
                        .order(order++)
                        .type(SearchStep.StepType.FULL_TEXT)
                        .subQuery(query)
                        .target(SearchStep.DataSource.MONGODB)
                        .priority(4)
                        .dependsOn(List.of(steps.get(2).getStepId()))
                        .build());
                break;
        }

        return steps;
    }

    /**
     * 检查步骤是否就绪（依赖是否满足）
     */
    private boolean isStepReady(SearchStep step, List<SearchResult> results) {
        if (step.getDependsOn() == null || step.getDependsOn().isEmpty()) {
            return true;
        }

        Set<String> completedSteps = results.stream()
                .map(SearchResult::getStepId)
                .collect(Collectors.toSet());

        for (String depId : step.getDependsOn()) {
            if (!completedSteps.contains(depId)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 执行单个搜索步骤
     */
    private SearchResult executeStep(SearchStep step, SearchContext context) {
        log.info("执行搜索步骤: {}, 类型: {}, 数据源: {}",
                step.getStepId(), step.getType(), step.getTarget());

        try {
            switch (step.getTarget()) {
                case NEO4J:
                    return executeNeo4jSearch(step, context);
                case MILVUS:
                    return executeMilvusSearch(step, context);
                case MONGODB:
                    return executeMongoSearch(step, context);
                default:
                    log.warn("未知的数据源: {}", step.getTarget());
                    return null;
            }
        } catch (Exception e) {
            log.error("搜索步骤执行失败: {}", step.getStepId(), e);
            return SearchResult.builder()
                    .resultId(UUID.randomUUID().toString())
                    .stepId(step.getStepId())
                    .confidence(0.0)
                    .content("")
                    .build();
        }
    }

    /**
     * 执行Neo4j知识图谱搜索
     */
    private SearchResult executeNeo4jSearch(SearchStep step, SearchContext context) {
        String query = step.getSubQuery();
        String bookUuid = context.getBookUuid() != null ? context.getBookUuid() : "default";

        // 1. 尝试进行实体识别（从查询中提取实体名）
        String entityName = extractEntityName(query);

        if (entityName != null) {
            // 2. 查询实体当前状态
            List<Map<String, Object>> states = queryEntityStates(bookUuid, entityName);

            // 3. 查询实体的历史事件
            List<Map<String, Object>> events = queryEntityEvents(bookUuid, entityName);

            // 构建结果
            StringBuilder content = new StringBuilder();
            content.append("实体: ").append(entityName).append("\n");

            if (!states.isEmpty()) {
                content.append("当前状态:\n");
                for (Map<String, Object> state : states) {
                    content.append("- ").append(state.get("stateType"))
                            .append(": ").append(state.get("stateValue")).append("\n");
                }
            }

            if (!events.isEmpty()) {
                content.append("相关事件:\n");
                for (Map<String, Object> event : events) {
                    content.append("- 第").append(event.get("chapterIndex"))
                            .append("章: ").append(event.get("description")).append("\n");
                }
            }

            double confidence = calculateConfidence(states, events, step.getType());

            return SearchResult.builder()
                    .resultId(UUID.randomUUID().toString())
                    .stepId(step.getStepId())
                    .sourceType(step.getType())
                    .dataSource(SearchStep.DataSource.NEO4J)
                    .content(content.toString())
                    .confidence(confidence)
                    .originalQuery(query)
                    .metadata(Map.of("entityName", entityName, "statesCount", states.size(), "eventsCount", events.size()))
                    .build();
        }

        // 如果没有识别到实体，返回低置信度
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
     * 从查询中提取实体名称
     */
    private String extractEntityName(String query) {
        // 简单的实体名提取逻辑，实际可以使用NER模型
        // 例如: "萧炎是谁" -> "萧炎"

        // 移除常见的问题词
        String[] questionWords = {"是谁", "是什么", "在哪里", "干什么", "怎么样", "如何"};
        String processed = query;
        for (String word : questionWords) {
            processed = processed.replace(word, "");
        }

        // 去除空格
        processed = processed.trim();

        // 如果处理后的字符串长度合理，认为是实体名
        if (processed.length() >= 2 && processed.length() <= 20) {
            return processed;
        }

        return null;
    }

    /**
     * 执行Milvus向量搜索
     */
    private SearchResult executeMilvusSearch(SearchStep step, SearchContext context) {
        // 使用LangChain4j的ContentQueryRetriever进行向量检索
        // 这里简化处理，实际需要包装成SearchResult

        return SearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .stepId(step.getStepId())
                .sourceType(step.getType())
                .dataSource(SearchStep.DataSource.MILVUS)
                .content("") // 实际会通过ContentQueryRetriever获取内容
                .confidence(0.6)
                .originalQuery(step.getSubQuery())
                .metadata(Map.of("retriever", "ContentQueryRetriever"))
                .build();
    }

    /**
     * 执行MongoDB原文搜索
     */
    private SearchResult executeMongoSearch(SearchStep step, SearchContext context) {
        // 实际需要从MongoDB获取完整原文
        return SearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .stepId(step.getStepId())
                .sourceType(step.getType())
                .dataSource(SearchStep.DataSource.MONGODB)
                .content("")
                .confidence(0.7)
                .originalQuery(step.getSubQuery())
                .metadata(Map.of("source", "MongoDB"))
                .build();
    }

    /**
     * 计算置信度
     */
    private double calculateConfidence(List<Map<String, Object>> states,
                                        List<Map<String, Object>> events,
                                        SearchStep.StepType stepType) {
        double baseConfidence = 0.5;

        if (stepType == SearchStep.StepType.MULTI_HOP) {
            baseConfidence += 0.2; // 多跳推理增加置信度
        }

        if (!states.isEmpty()) {
            baseConfidence += 0.15;
        }

        if (!events.isEmpty()) {
            baseConfidence += 0.15;
        }

        return Math.min(baseConfidence, 1.0);
    }
}
