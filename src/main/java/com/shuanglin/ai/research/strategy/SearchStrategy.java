package com.shuanglin.ai.research.strategy;

import com.shuanglin.ai.research.model.SearchContext;
import com.shuanglin.ai.research.model.SearchPlan;
import com.shuanglin.ai.research.model.SearchResult;

import java.util.List;

/**
 * 搜索策略接口
 */
public interface SearchStrategy {

    /**
     * 规划搜索步骤
     * @param query 查询
     * @param context 搜索上下文
     * @return 搜索计划
     */
    SearchPlan plan(String query, SearchContext context);

    /**
     * 执行搜索计划
     * @param plan 搜索计划
     * @return 搜索结果列表
     */
    List<SearchResult> execute(SearchPlan plan);

    /**
     * 评估问题复杂度
     * @param query 查询
     * @return 复杂度等级
     */
    SearchPlan.ComplexityLevel assessComplexity(String query);
}
