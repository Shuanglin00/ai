package com.shuanglin.ai.research.service;

import com.shuanglin.ai.research.model.ResearchOptions;
import com.shuanglin.ai.research.model.ResearchResult;

/**
 * 研究服务接口
 */
public interface ResearchService {

    /**
     * 执行研究
     * @param query 研究主题/问题
     * @param options 研究选项
     * @return 研究结果
     */
    ResearchResult research(String query, ResearchOptions options);

    /**
     * 获取服务类型
     * @return 研究类型
     */
    ResearchResult.ResearchType getResearchType();
}
