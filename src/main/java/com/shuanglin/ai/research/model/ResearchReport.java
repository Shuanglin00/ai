package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 结构化研究报告
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResearchReport {

    private String title;

    private String query;

    private String summary;

    private List<Finding> keyFindings;

    private List<EvidenceSection> evidence;

    private Map<String, Object> metadata;

    private String conclusion;

    private List<String> references;

    private double confidence;

    private long generatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Finding {
        private String title;
        private String description;
        private double confidence;
        private List<String> supportingSources;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EvidenceSection {
        private String topic;
        private List<Evidence> evidences;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Evidence {
        private String content;
        private String source;
        private Integer chapterIndex;
        private double relevance;
    }
}
