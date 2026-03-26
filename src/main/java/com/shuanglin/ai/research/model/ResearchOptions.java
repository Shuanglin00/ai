package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 研究选项
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResearchOptions {

    @Builder.Default
    private int maxIterations = 3;

    @Builder.Default
    private int maxStepsPerIteration = 5;

    @Builder.Default
    private double confidenceThreshold = 0.8;

    @Builder.Default
    private boolean useKnowledgeGraph = true;

    @Builder.Default
    private boolean useVectorStore = true;

    @Builder.Default
    private boolean useFullText = true;

    @Builder.Default
    private SearchPlan.SearchStrategyType strategyType = SearchPlan.SearchStrategyType.DYNAMIC;

    @Builder.Default
    private OutputType outputType = OutputType.SINGLE;

    public enum OutputType {
        SINGLE,      // 单次回答
        REPORT       // 结构化报告
    }
}
