package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * 搜索计划，包含多个搜索步骤
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchPlan {

    private String planId;

    private String originalQuery;

    private ComplexityLevel complexity;

    private List<SearchStep> steps;

    private SearchStrategyType strategyType;

    private long createdAt;

    public enum ComplexityLevel {
        SIMPLE,      // 简单问题，直接检索
        MEDIUM,      // 中等问题，多源检索
        COMPLEX,     // 复杂问题，多步推理
        RESEARCH     // 研究问题，多轮迭代
    }

    public enum SearchStrategyType {
        DYNAMIC,     // 动态规划
        LAYERED     // 分层检索
    }
}
