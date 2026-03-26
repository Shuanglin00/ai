package com.shuanglin.ai.research.assistant;

import com.google.gson.JsonObject;

/**
 * 研究框架通用Assistant接口
 * 用于统一不同LLM模型的调用方式
 */
public interface ResearchAssistant {

    /**
     * 聊天
     *
     * @param params  设定角色参数
     * @param prompt 用户问题
     * @return LLM响应
     */
    String chat(JsonObject params, String prompt);

    /**
     * 获取模型名称
     *
     * @return 模型名称
     */
    String getModelName();
}
