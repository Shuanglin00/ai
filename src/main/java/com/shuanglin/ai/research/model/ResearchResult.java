package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 研究结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResearchResult {

    private String resultId;

    private String query;

    private ResearchType researchType;

    private List<SearchResult> searchResults;

    private String answer;

    private double overallConfidence;

    private long processingTimeMs;

    private int stepsExecuted;

    private Map<String, Object> metadata;

    public enum ResearchType {
        AUTOMATED_DEEP_RESEARCH,  // 自动化深度研究
        MULTI_STEP_REASONING,     // 多步推理
        KNOWLEDGE_GRAPH_ENHANCED  // 知识图谱增强
    }

    /**
     * 判断研究结果是否成功
     */
    public boolean isSuccess() {
        return answer != null && !answer.isEmpty();
    }
}
