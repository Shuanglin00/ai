package com.shuanglin.ai.rag.controller;

import com.shuanglin.ai.rag.model.RetrievalOptions;
import com.shuanglin.ai.rag.model.RetrievalResult;
import com.shuanglin.ai.rag.retrieval.UnifiedRetrievalService;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * RAG召回率评估Controller
 * <p>提供API端点执行RAG召回测试</p>
 *
 * @author Shuanglin
 * @since 1.0.0
 */
@Slf4j
@RestController
@RequestMapping("/api/rag/evaluation")
@RequiredArgsConstructor
public class RagEvaluationController {

    private final UnifiedRetrievalService retrievalService;

    // ==================== 60个正确问题 ====================
    private static final String[] VALID_QUERIES = {
        // 基础概念类 (10个)
        "什么是网络安全法",
        "网络安全法是什么时候实施的",
        "网络安全法的基本原则是什么",
        "网络安全法的适用范围包括哪些",
        "什么是网络空间主权",
        "网络安全法对个人信息保护有什么规定",
        "网络安全等级保护制度是什么",
        "关键信息基础设施保护规定",
        "网络安全法对网络运营者有什么要求",
        "网络安全法的立法目的是什么",

        // 主体责任类 (10个)
        "网络运营者的安全义务有哪些",
        "关键信息基础设施运营者的特殊义务",
        "网络产品提供者的安全义务",
        "网络服务提供者的责任是什么",
        "网络安全法如何规定个人信息收集",
        "网络运营者如何保护用户信息安全",
        "网络安全法对未成年人保护的规定",
        "网络运营者的应急处置义务",
        "网络安全法中的实名制要求",
        "网络运营者的安全审查义务",

        // 监管执法类 (10个)
        "网信部门的职责是什么",
        "公安机关的网络安全监管权",
        "网络安全事件的通报制度",
        "网络安全违法行为的法律责任",
        "网络安全法如何处罚违法行为",
        "网络安全法的执法主体",
        "网络安全监测预警机制",
        "网络安全应急响应措施",
        "网络安全监督检查制度",
        "网络安全信息共享机制",

        // 技术安全类 (10个)
        "网络安全等级保护技术要求",
        "网络数据安全技术措施",
        "网络安全事件应急预案",
        "网络日志留存要求",
        "网络安全风险评估制度",
        "网络安全漏洞管理",
        "网络攻击防范措施",
        "数据备份和恢复要求",
        "网络安全产品管理",
        "密码技术在网络安全中的应用",

        // 公民权益类 (10个)
        "公民的网络安全权利",
        "个人信息保护权利",
        "网络侵权的投诉渠道",
        "网络信息的真实性要求",
        "禁止网络欺凌和诈骗",
        "网络言论自由的边界",
        "网络隐私保护规定",
        "公民参与网络安全建设",
        "网络举报的权利和义务",
        "遭受网络侵害的救济途径",

        // 具体条款类 (10个)
        "网络安全法第二十一条内容",
        "网络安全法第二十四条关于实名制的规定",
        "网络安全法第三十七条数据出境规定",
        "网络安全法第四十一条个人信息收集规定",
        "网络安全法第五十九条处罚规定",
        "网络安全法第六十条执法措施",
        "网络安全法第七十六条术语定义",
        "网络安全法规定的网络运营者范围",
        "关键信息基础设施的具体范围",
        "网络安全法的附则内容"
    };

    // ==================== 30个无关问题 ====================
    private static final String[] IRRELEVANT_QUERIES = {
        // 其他法律 (15个)
        "中华人民共和国刑法的内容",
        "民法典关于婚姻的规定",
        "劳动法中的工时制度",
        "环境保护法的责任条款",
        "消费者权益保护法",
        "公司法关于股东权利的规定",
        "税收征管法的主要内容",
        "道路交通安全法",
        "食品安全法的监管要求",
        "药品管理法的审批流程",
        "著作权法的保护期限",
        "专利法的申请条件",
        "商标法的侵权认定",
        "合同法的违约责任",
        "物权法的所有权规定",

        // 其他主题 (15个)
        "如何提高编程技能",
        "Java中的多线程编程",
        "Spring Boot框架介绍",
        "人工智能的发展历程",
        "机器学习的基本算法",
        "深度学习的应用场景",
        "区块链技术原理",
        "云计算服务模式",
        "物联网的应用领域",
        "5G技术的特点",
        "大数据分析方法",
        "敏捷开发方法论",
        "微服务架构设计",
        "DevOps实践指南",
        "容器化技术应用"
    };

    // ==================== 10个噪点数据 ====================
    private static final String[] NOISE_QUERIES = {
        "asdfghjklqwertyuiop",
        "1234567890!@#$%^&*",
        "??????????????????",
        "...........................",
        "哈哈哈哈哈哈哈哈哈哈",
        "test test test test",
        "xyz abc def ghi jkl",
        "111111222222333333",
        "~~~~~~~~~~~~~~~",
        "AAAAAAAAAAAAAAAAAA"
    };

    /**
     * 执行RAG召回评估
     */
    @GetMapping("/recall")
    public EvaluationReport evaluateRagRecall() {
        log.info("╔════════════════════════════════════════════════════════════╗");
        log.info("║          RAG 召回率评估测试                                 ║");
        log.info("╚════════════════════════════════════════════════════════════╝");

        List<TestResult> validResults = new ArrayList<>();
        List<TestResult> irrelevantResults = new ArrayList<>();
        List<TestResult> noiseResults = new ArrayList<>();

        // 测试正确问题
        log.info("\n>>> 开始测试正确问题 ({}个)...", VALID_QUERIES.length);
        for (int i = 0; i < VALID_QUERIES.length; i++) {
            String query = VALID_QUERIES[i];
            log.info("  [{}/{}] 查询: {}", i + 1, VALID_QUERIES.length, query);
            TestResult result = executeQuery(query, true);
            validResults.add(result);
        }

        // 测试无关问题
        log.info("\n>>> 开始测试无关问题 ({}个)...", IRRELEVANT_QUERIES.length);
        for (int i = 0; i < IRRELEVANT_QUERIES.length; i++) {
            String query = IRRELEVANT_QUERIES[i];
            log.info("  [{}/{}] 查询: {}", i + 1, IRRELEVANT_QUERIES.length, query);
            TestResult result = executeQuery(query, false);
            irrelevantResults.add(result);
        }

        // 测试噪点数据
        log.info("\n>>> 开始测试噪点数据 ({}个)...", NOISE_QUERIES.length);
        for (int i = 0; i < NOISE_QUERIES.length; i++) {
            String query = NOISE_QUERIES[i];
            log.info("  [{}/{}] 查询: {}", i + 1, NOISE_QUERIES.length,
                    query.length() > 20 ? query.substring(0, 20) + "..." : query);
            TestResult result = executeQuery(query, false);
            noiseResults.add(result);
        }

        // 计算指标
        EvaluationMetrics metrics = calculateMetrics(validResults, irrelevantResults, noiseResults);

        // 生成报告
        EvaluationReport report = EvaluationReport.builder()
                .timestamp(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
                .totalQueries(VALID_QUERIES.length + IRRELEVANT_QUERIES.length + NOISE_QUERIES.length)
                .validQueryCount(VALID_QUERIES.length)
                .irrelevantQueryCount(IRRELEVANT_QUERIES.length)
                .noiseQueryCount(NOISE_QUERIES.length)
                .metrics(metrics)
                .validResults(validResults)
                .irrelevantResults(irrelevantResults)
                .noiseResults(noiseResults)
                .build();

        // 输出报告
        printReport(report);

        return report;
    }

    /**
     * 执行单次查询
     */
    private TestResult executeQuery(String query, boolean isValidQuery) {
        long startTime = System.currentTimeMillis();

        try {
            RetrievalOptions options = RetrievalOptions.defaultOptions();
            RetrievalResult result = retrievalService.retrieve(query, options);

            long responseTime = System.currentTimeMillis() - startTime;

            // 判断召回是否成功（返回结果数量 > 0）
            boolean hasResults = result != null &&
                    result.getResults() != null &&
                    !result.getResults().isEmpty();

            return TestResult.builder()
                    .query(query)
                    .success(true)
                    .hasResults(hasResults)
                    .resultCount(hasResults ? result.getResults().size() : 0)
                    .responseTimeMs(responseTime)
                    .errorMessage(null)
                    .build();

        } catch (Exception e) {
            long responseTime = System.currentTimeMillis() - startTime;
            log.error("查询失败: {}", query, e);

            return TestResult.builder()
                    .query(query)
                    .success(false)
                    .hasResults(false)
                    .resultCount(0)
                    .responseTimeMs(responseTime)
                    .errorMessage(e.getMessage())
                    .build();
        }
    }

    /**
     * 计算评估指标
     */
    private EvaluationMetrics calculateMetrics(
            List<TestResult> validResults,
            List<TestResult> irrelevantResults,
            List<TestResult> noiseResults) {

        // 计算有效问题的召回率
        long validWithResults = validResults.stream().filter(TestResult::isHasResults).count();
        double validRecallRate = (double) validWithResults / validResults.size();

        // 计算无关问题的过滤率（期望返回空结果）
        long irrelevantWithoutResults = irrelevantResults.stream()
                .filter(r -> !r.isHasResults()).count();
        double irrelevantFilterRate = (double) irrelevantWithoutResults / irrelevantResults.size();

        // 计算噪点数据的过滤率
        long noiseWithoutResults = noiseResults.stream()
                .filter(r -> !r.isHasResults()).count();
        double noiseFilterRate = (double) noiseWithoutResults / noiseResults.size();

        // 计算平均响应时间
        double avgResponseTime = validResults.stream()
                .mapToLong(TestResult::getResponseTimeMs)
                .average()
                .orElse(0.0);

        // 计算综合F1分数
        // 精确率 = 正确返回的 / 总返回的
        // 召回率 = 正确返回的 / 应该返回的
        double precision = validWithResults / (double) (validResults.size() + irrelevantResults.size() + noiseResults.size());
        double recall = validRecallRate;
        double f1Score = (precision + recall) > 0 ? 2 * (precision * recall) / (precision + recall) : 0;

        return EvaluationMetrics.builder()
                .validRecallRate(validRecallRate)
                .irrelevantFilterRate(irrelevantFilterRate)
                .noiseFilterRate(noiseFilterRate)
                .precision(precision)
                .recall(recall)
                .f1Score(f1Score)
                .avgResponseTimeMs(avgResponseTime)
                .totalQueries(validResults.size() + irrelevantResults.size() + noiseResults.size())
                .successCount((int) (validResults.stream().filter(TestResult::isSuccess).count()
                        + irrelevantResults.stream().filter(TestResult::isSuccess).count()
                        + noiseResults.stream().filter(TestResult::isSuccess).count()))
                .build();
    }

    /**
     * 输出评估报告
     */
    private void printReport(EvaluationReport report) {
        log.info("");
        log.info("╔════════════════════════════════════════════════════════════╗");
        log.info("║                   RAG 召回评估报告                          ║");
        log.info("╚════════════════════════════════════════════════════════════╝");
        log.info("测试时间: {}", report.getTimestamp());
        log.info("测试总数: {} (有效{} / 无关{} / 噪点{})",
                report.getTotalQueries(),
                report.getValidQueryCount(),
                report.getIrrelevantQueryCount(),
                report.getNoiseQueryCount());
        log.info("");
        log.info("【核心指标】");
        log.info("  有效问题召回率:  {:.2f}% ({} / {})",
                report.getMetrics().getValidRecallRate() * 100,
                report.getValidResults().stream().filter(TestResult::isHasResults).count(),
                report.getValidResults().size());
        log.info("  无关问题过滤率:  {:.2f}%", report.getMetrics().getIrrelevantFilterRate() * 100);
        log.info("  噪点数据过滤率:  {:.2f}%", report.getMetrics().getNoiseFilterRate() * 100);
        log.info("  精确率:          {:.2f}%", report.getMetrics().getPrecision() * 100);
        log.info("  召回率:          {:.2f}%", report.getMetrics().getRecall() * 100);
        log.info("  F1分数:          {:.4f}", report.getMetrics().getF1Score());
        log.info("  平均响应时间:    {:.2f}ms", report.getMetrics().getAvgResponseTimeMs());
        log.info("");
        log.info("【查询结果统计】");
        log.info("  成功查询:        {} / {}", report.getMetrics().getSuccessCount(), report.getTotalQueries());
        log.info("  失败查询:        {}", report.getTotalQueries() - report.getMetrics().getSuccessCount());
        log.info("╚════════════════════════════════════════════════════════════╝");
    }

    // ==================== 数据类 ====================

    @Data
    @Builder
    public static class TestResult {
        private String query;
        private boolean success;
        private boolean hasResults;
        private int resultCount;
        private long responseTimeMs;
        private String errorMessage;
    }

    @Data
    @Builder
    public static class EvaluationMetrics {
        private double validRecallRate;      // 有效问题召回率
        private double irrelevantFilterRate; // 无关问题过滤率
        private double noiseFilterRate;      // 噪点过滤率
        private double precision;            // 精确率
        private double recall;               // 召回率
        private double f1Score;              // F1分数
        private double avgResponseTimeMs;    // 平均响应时间
        private int totalQueries;            // 总查询数
        private int successCount;            // 成功查询数
    }

    @Data
    @Builder
    public static class EvaluationReport {
        private String timestamp;
        private int totalQueries;
        private int validQueryCount;
        private int irrelevantQueryCount;
        private int noiseQueryCount;
        private EvaluationMetrics metrics;
        private List<TestResult> validResults;
        private List<TestResult> irrelevantResults;
        private List<TestResult> noiseResults;
    }
}
