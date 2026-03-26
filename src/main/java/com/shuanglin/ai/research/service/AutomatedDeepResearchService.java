package com.shuanglin.ai.research.service;

import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.ai.research.model.*;
import com.shuanglin.ai.research.output.SingleResponseGenerator;
import com.shuanglin.ai.research.output.StructuredReportGenerator;
import com.shuanglin.ai.research.strategy.DynamicSearchPlanner;
import com.shuanglin.ai.research.strategy.LayeredSearchStrategy;
import com.shuanglin.ai.research.strategy.SearchStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 自动化深度研究服务
 * 用户输入研究主题，系统自动规划检索步骤、多轮迭代收集信息、生成结构化研究报告
 */
@Slf4j
@Service
public class AutomatedDeepResearchService implements ResearchService {

    @Autowired
    private DynamicSearchPlanner dynamicPlanner;

    @Autowired
    private LayeredSearchStrategy layeredStrategy;

    @Autowired
    private DecomposeAssistant decomposeAssistant;

    @Autowired
    private SingleResponseGenerator singleResponseGenerator;

    @Autowired
    private StructuredReportGenerator reportGenerator;

    @Override
    public ResearchResult research(String query, ResearchOptions options) {
        log.info("========== 开始自动化深度研究 ==========");
        log.info("查询: {}", query);
        log.info("选项: maxIterations={}, confidenceThreshold={}, strategyType={}",
                options.getMaxIterations(), options.getConfidenceThreshold(), options.getStrategyType());

        long startTime = System.currentTimeMillis();
        List<SearchResult> allResults = new ArrayList<>();

        try {
            // 1. 选择搜索策略
            SearchStrategy strategy = selectStrategy(options.getStrategyType());

            // 2. 构建搜索上下文
            SearchContext context = SearchContext.builder()
                    .query(query)
                    .build();

            // 3. 多轮迭代研究
            ResearchResult result = iterateResearch(query, options, strategy, context, allResults);

            // 4. 设置处理时间
            long processingTime = System.currentTimeMillis() - startTime;
            result.setProcessingTimeMs(processingTime);

            log.info("========== 深度研究完成 ==========");
            log.info("总搜索结果数: {}, 处理时间: {}ms", allResults.size(), processingTime);

            return result;

        } catch (Exception e) {
            log.error("深度研究执行失败", e);
            return ResearchResult.builder()
                    .resultId(UUID.randomUUID().toString())
                    .query(query)
                    .researchType(ResearchResult.ResearchType.AUTOMATED_DEEP_RESEARCH)
                    .answer("研究过程出错: " + e.getMessage())
                    .overallConfidence(0.0)
                    .processingTimeMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    @Override
    public ResearchResult.ResearchType getResearchType() {
        return ResearchResult.ResearchType.AUTOMATED_DEEP_RESEARCH;
    }

    /**
     * 选择搜索策略
     */
    private SearchStrategy selectStrategy(SearchPlan.SearchStrategyType strategyType) {
        if (strategyType == SearchPlan.SearchStrategyType.LAYERED) {
            return layeredStrategy;
        }
        return dynamicPlanner;
    }

    /**
     * 多轮迭代研究
     */
    private ResearchResult iterateResearch(String query,
                                           ResearchOptions options,
                                           SearchStrategy strategy,
                                           SearchContext context,
                                           List<SearchResult> allResults) {

        for (int iteration = 0; iteration < options.getMaxIterations(); iteration++) {
            log.info("--- 第 {} 轮迭代 ---", iteration + 1);

            // 1. 规划搜索步骤
            SearchPlan plan = strategy.plan(query, context);

            // 2. 执行搜索
            List<SearchResult> results = strategy.execute(plan);
            allResults.addAll(results);

            // 3. 检查是否满足置信度要求
            double currentConfidence = calculateConfidence(results);
            log.info("当前置信度: {} / 阈值: {}", currentConfidence, options.getConfidenceThreshold());

            if (currentConfidence >= options.getConfidenceThreshold()) {
                log.info("已达到置信度阈值，停止迭代");
                break;
            }

            // 4. 如果未达到阈值，进行查询扩展
            if (iteration < options.getMaxIterations() - 1 && currentConfidence < options.getConfidenceThreshold()) {
                // 尝试分解查询获取更多信息
                String expandedQuery = expandQuery(query, results);
                if (!expandedQuery.equals(query)) {
                    log.info("扩展查询: {} -> {}", query, expandedQuery);
                    query = expandedQuery;
                    context.setQuery(query);
                }
            }
        }

        // 5. 生成答案
        return generateAnswer(query, options, allResults);
    }

    /**
     * 扩展查询
     */
    private String expandQuery(String originalQuery, List<SearchResult> results) {
        try {
            // 使用LLM分解查询，获取更多子问题
            String decomposed = decomposeAssistant.decompose(originalQuery);
            if (decomposed != null && !decomposed.isEmpty()) {
                // 取第一个子问题作为扩展
                String[] parts = decomposed.split(";");
                if (parts.length > 0) {
                    return parts[0].trim();
                }
            }
        } catch (Exception e) {
            log.warn("查询扩展失败", e);
        }
        return originalQuery;
    }

    /**
     * 计算置信度
     */
    private double calculateConfidence(List<SearchResult> results) {
        if (results.isEmpty()) {
            return 0.0;
        }

        // 根据不同数据源加权计算
        double kgWeight = 0.5;
        double vectorWeight = 0.3;
        double textWeight = 0.2;

        double kgConfidence = results.stream()
                .filter(r -> r.getDataSource() == SearchStep.DataSource.NEO4J)
                .mapToDouble(SearchResult::getConfidence)
                .average()
                .orElse(0.0);

        double vectorConfidence = results.stream()
                .filter(r -> r.getDataSource() == SearchStep.DataSource.MILVUS)
                .mapToDouble(SearchResult::getConfidence)
                .average()
                .orElse(0.0);

        double textConfidence = results.stream()
                .filter(r -> r.getDataSource() == SearchStep.DataSource.MONGODB)
                .mapToDouble(SearchResult::getConfidence)
                .average()
                .orElse(0.0);

        return kgConfidence * kgWeight + vectorConfidence * vectorWeight + textConfidence * textWeight;
    }

    /**
     * 生成答案
     */
    private ResearchResult generateAnswer(String query,
                                          ResearchOptions options,
                                          List<SearchResult> results) {

        // 1. 构建研究结果
        ResearchResult result = ResearchResult.builder()
                .resultId(UUID.randomUUID().toString())
                .query(query)
                .researchType(ResearchResult.ResearchType.AUTOMATED_DEEP_RESEARCH)
                .searchResults(results)
                .stepsExecuted(results.size())
                .overallConfidence(calculateConfidence(results))
                .build();

        // 2. 根据输出类型生成答案
        if (options.getOutputType() == ResearchOptions.OutputType.REPORT) {
            // 生成结构化报告
            String reportContent = reportGenerator.generate(result, options);
            result.setAnswer(reportContent);
        } else {
            // 生成单次回答
            String answer = singleResponseGenerator.generate(result, options);
            result.setAnswer(answer);
        }

        return result;
    }
}
