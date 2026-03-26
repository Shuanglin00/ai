package com.shuanglin.ai.research.model;

/**
 * 计划步骤类型枚举
 * 对应dbModel中的ResearchStepType
 */
public enum StepType {
    /**
     * 搜索 - 从数据源检索相关信息
     */
    SEARCH,

    /**
     * 阅读 - 理解/摘要搜索结果
     */
    READ,

    /**
     * 思考 - 整合信息，进行推理
     */
    THINK,

    /**
     * 回答 - 生成最终回答
     */
    ANSWER;

    /**
     * 转换为dbModel中的枚举
     */
    public com.shuanglin.dao.research.enums.ResearchStepType toResearchStepType() {
        return com.shuanglin.dao.research.enums.ResearchStepType.valueOf(this.name());
    }

    /**
     * 从dbModel中的枚举转换
     */
    public static StepType fromResearchStepType(com.shuanglin.dao.research.enums.ResearchStepType type) {
        return type != null ? StepType.valueOf(type.name()) : null;
    }
}
