package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 搜索结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResult {

    private String resultId;

    private String stepId;

    private SearchStep.StepType sourceType;

    private SearchStep.DataSource dataSource;

    private String content;

    private double confidence;

    private Map<String, Object> metadata;

    // 关联的实体
    private List<String> relatedEntities;

    // 原始查询
    private String originalQuery;

    // 来源标识（如Neo4j查询的节点ID、Milvus的storeId等）
    private String sourceId;

    // 章节信息（如适用）
    private Integer chapterIndex;

    // 是否是最终结果
    @Builder.Default
    private boolean isFinal = false;

    /**
     * 判断结果是否足够用于生成答案
     */
    public boolean isSufficient(double threshold) {
        return confidence >= threshold;
    }
}
