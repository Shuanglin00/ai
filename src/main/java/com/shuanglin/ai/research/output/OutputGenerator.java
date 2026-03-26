package com.shuanglin.ai.research.output;

import com.shuanglin.ai.research.model.ResearchOptions;
import com.shuanglin.ai.research.model.ResearchResult;

/**
 * 输出生成器接口
 */
public interface OutputGenerator {

    /**
     * 生成输出
     * @param result 研究结果
     * @param options 输出选项
     * @return 生成的输出
     */
    String generate(ResearchResult result, ResearchOptions options);
}
