package com.shuanglin.ai.research.output;

import com.google.gson.JsonObject;
import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.ai.langchain4j.assistant.GeminiAssistant;
import com.shuanglin.ai.langchain4j.assistant.MiniMaxAssistant;
import com.shuanglin.ai.langchain4j.assistant.OllamaAssistant;
import com.shuanglin.ai.research.model.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 结构化报告生成器
 * 生成包含摘要、关键发现、证据引用、结论等章节的研究报告
 */
@Slf4j
@Component
public class StructuredReportGenerator implements OutputGenerator {

    @Autowired
    private DecomposeAssistant decomposeAssistant;

    @Autowired
    @Qualifier("ollamaAssistant")
    private OllamaAssistant ollamaAssistant;

    @Autowired
    @Qualifier("geminiAssistant")
    private GeminiAssistant geminiAssistant;

    @Override
    public String generate(ResearchResult result, ResearchOptions options) {
        log.info("开始生成结构化研究报告");

        if (result == null || result.getSearchResults() == null || result.getSearchResults().isEmpty()) {
            return generateEmptyReport(result != null ? result.getQuery() : "未知问题");
        }

        try {
            // 1. 提取关键发现
            List<ResearchReport.Finding> findings = extractFindings(result.getSearchResults());

            // 2. 整理证据
            List<ResearchReport.EvidenceSection> evidenceSections = organizeEvidence(result.getSearchResults());

            // 3. 生成摘要
            String summary = generateSummary(result.getQuery(), findings);

            // 4. 生成结论
            String conclusion = generateConclusion(result.getQuery(), findings);

            // 5. 整理参考资料
            List<String> references = extractReferences(result.getSearchResults());

            // 6. 构建报告
            ResearchReport report = ResearchReport.builder()
                    .title(generateTitle(result.getQuery()))
                    .query(result.getQuery())
                    .summary(summary)
                    .keyFindings(findings)
                    .evidence(evidenceSections)
                    .conclusion(conclusion)
                    .references(references)
                    .confidence(result.getOverallConfidence())
                    .generatedAt(System.currentTimeMillis())
                    .metadata(Map.of(
                            "stepsExecuted", result.getStepsExecuted(),
                            "processingTime", result.getProcessingTimeMs(),
                            "researchType", result.getResearchType().name()
                    ))
                    .build();

            // 7. 格式化为文本
            return formatReport(report);

        } catch (Exception e) {
            log.error("报告生成失败", e);
            return generateErrorReport(result.getQuery(), e.getMessage());
        }
    }

    /**
     * 提取关键发现
     */
    private List<ResearchReport.Finding> extractFindings(List<SearchResult> results) {
        List<ResearchReport.Finding> findings = new ArrayList<>();

        // 按内容分组提取发现
        Map<String, List<SearchResult>> groupedByContent = results.stream()
                .filter(r -> r.getContent() != null && !r.getContent().isEmpty())
                .collect(Collectors.groupingBy(SearchResult::getContent));

        int index = 1;
        for (Map.Entry<String, List<SearchResult>> entry : groupedByContent.entrySet()) {
            String content = entry.getKey();
            List<SearchResult> relatedResults = entry.getValue();

            // 生成发现标题
            String title = "发现 " + index++;

            // 获取支持来源
            List<String> sources = relatedResults.stream()
                    .map(r -> r.getDataSource().name())
                    .distinct()
                    .collect(Collectors.toList());

            // 计算置信度
            double avgConfidence = relatedResults.stream()
                    .mapToDouble(SearchResult::getConfidence)
                    .average()
                    .orElse(0.5);

            findings.add(ResearchReport.Finding.builder()
                    .title(title)
                    .description(content)
                    .confidence(avgConfidence)
                    .supportingSources(sources)
                    .build());
        }

        return findings;
    }

    /**
     * 整理证据
     */
    private List<ResearchReport.EvidenceSection> organizeEvidence(List<SearchResult> results) {
        List<ResearchReport.EvidenceSection> sections = new ArrayList<>();

        // 按数据源分组
        Map<SearchStep.DataSource, List<SearchResult>> groupedBySource = results.stream()
                .filter(r -> r.getContent() != null && !r.getContent().isEmpty())
                .collect(Collectors.groupingBy(SearchResult::getDataSource));

        for (Map.Entry<SearchStep.DataSource, List<SearchResult>> entry : groupedBySource.entrySet()) {
            SearchStep.DataSource source = entry.getKey();
            List<SearchResult> sourceResults = entry.getValue();

            String topicName = switch (source) {
                case NEO4J -> "知识图谱证据";
                case MILVUS -> "语义检索证据";
                case MONGODB -> "原文证据";
            };

            List<ResearchReport.Evidence> evidences = sourceResults.stream()
                    .map(r -> ResearchReport.Evidence.builder()
                            .content(r.getContent())
                            .source(source.name())
                            .chapterIndex(r.getChapterIndex())
                            .relevance(r.getConfidence())
                            .build())
                    .collect(Collectors.toList());

            sections.add(ResearchReport.EvidenceSection.builder()
                    .topic(topicName)
                    .evidences(evidences)
                    .build());
        }

        return sections;
    }

    /**
     * 生成摘要
     */
    private String generateSummary(String query, List<ResearchReport.Finding> findings) {
        if (findings.isEmpty()) {
            return "未找到相关信息";
        }

        try {
            String prompt = String.format("""
                    请为以下研究主题生成一个简洁的摘要（50-100字）：

                    研究主题：%s

                    发现数量：%d

                    请直接返回摘要内容：
                    """, query, findings.size());

            JsonObject params = new JsonObject();
            return ollamaAssistant.chat(params, prompt);
        } catch (Exception e) {
            log.warn("LLM生成摘要失败，使用默认摘要", e);
            return String.format("关于「%s」的研究，共发现%d个关键信息点。",
                    query, findings.size());
        }
    }

    /**
     * 生成结论
     */
    private String generateConclusion(String query, List<ResearchReport.Finding> findings) {
        if (findings.isEmpty()) {
            return "无法得出结论";
        }

        try {
            String findingsSummary = findings.stream()
                    .map(ResearchReport.Finding::getDescription)
                    .limit(3)
                    .collect(Collectors.joining("\n"));

            String prompt = String.format("""
                    请基于以下研究发现，为用户问题生成一个结论：

                    用户问题：%s

                    主要发现：
                    %s

                    请直接返回结论（50-100字）：
                    """, query, findingsSummary);

            JsonObject params = new JsonObject();
            return ollamaAssistant.chat(params, prompt);
        } catch (Exception e) {
            log.warn("LLM生成结论失败，使用默认结论", e);
            return String.format("基于研究结果，关于「%s」的问题已找到相关信息。", query);
        }
    }

    /**
     * 提取参考资料
     */
    private List<String> extractReferences(List<SearchResult> results) {
        return results.stream()
                .filter(r -> r.getSourceId() != null)
                .map(SearchResult::getSourceId)
                .distinct()
                .limit(10)
                .collect(Collectors.toList());
    }

    /**
     * 生成标题
     */
    private String generateTitle(String query) {
        return "关于「" + query + "」的研究报告";
    }

    /**
     * 格式化报告
     */
    private String formatReport(ResearchReport report) {
        StringBuilder sb = new StringBuilder();

        // 标题
        sb.append("═══════════════════════════════════════════════════════════════\n");
        sb.append("                    ").append(report.getTitle()).append("\n");
        sb.append("═══════════════════════════════════════════════════════════════\n\n");

        // 摘要
        sb.append("【摘要】\n");
        sb.append(report.getSummary()).append("\n\n");

        // 关键发现
        sb.append("【关键发现】\n");
        for (ResearchReport.Finding finding : report.getKeyFindings()) {
            sb.append(finding.getTitle()).append("\n");
            sb.append("  ").append(finding.getDescription()).append("\n");
            sb.append("  置信度: ").append(String.format("%.1f%%", finding.getConfidence() * 100)).append("\n");
            if (!finding.getSupportingSources().isEmpty()) {
                sb.append("  来源: ").append(String.join(", ", finding.getSupportingSources())).append("\n");
            }
            sb.append("\n");
        }

        // 证据引用
        if (!report.getEvidence().isEmpty()) {
            sb.append("【证据详情】\n");
            for (ResearchReport.EvidenceSection section : report.getEvidence()) {
                sb.append("▶ ").append(section.getTopic()).append("\n");
                for (ResearchReport.Evidence evidence : section.getEvidences()) {
                    sb.append("  • ").append(evidence.getContent(), 0,
                            Math.min(evidence.getContent().length(), 100));
                    if (evidence.getContent().length() > 100) {
                        sb.append("...");
                    }
                    sb.append("\n");
                }
                sb.append("\n");
            }
        }

        // 结论
        sb.append("【结论】\n");
        sb.append(report.getConclusion()).append("\n\n");

        // 元数据
        sb.append("───────────────────────────────────────────────────────────────\n");
        if (report.getMetadata() != null) {
            sb.append("处理信息：\n");
            sb.append("  - 执行步骤数: ").append(report.getMetadata().getOrDefault("stepsExecuted", 0)).append("\n");
            sb.append("  - 处理时间: ").append(report.getMetadata().getOrDefault("processingTime", 0)).append("ms\n");
            sb.append("  - 研究类型: ").append(report.getMetadata().getOrDefault("researchType", "N/A")).append("\n");
        }
        sb.append("  - 整体置信度: ").append(String.format("%.1f%%", report.getConfidence() * 100)).append("\n");
        sb.append("───────────────────────────────────────────────────────────────\n");

        return sb.toString();
    }

    /**
     * 生成空报告
     */
    private String generateEmptyReport(String query) {
        return String.format("""
                ════════════════════════════════════════════════════════════════
                                     研究报告
                ════════════════════════════════════════════════════════════════

                主题：%s

                摘要：未找到相关信息

                结论：抱歉，无法从现有数据中找到关于该主题的信息。

                ────────────────────────────────────────────────────────────────
                """, query);
    }

    /**
     * 生成错误报告
     */
    private String generateErrorReport(String query, String error) {
        return String.format("""
                ════════════════════════════════════════════════════════════════
                                     研究报告（错误）
                ════════════════════════════════════════════════════════════════

                主题：%s

                摘要：报告生成过程中出现错误

                错误信息：%s

                ────────────────────────────────────────────────────────────────
                """, query, error);
    }
}
