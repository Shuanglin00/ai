package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 单个搜索步骤
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchStep {

    private String stepId;

    private int order;

    private StepType type;

    private String subQuery;

    private DataSource target;

    private int priority;

    private List<String> dependsOn;

    private boolean completed;

    private double confidence;

    public enum StepType {
        KNOWLEDGE_GRAPH,  // 知识图谱查询
        VECTOR,           // 向量语义检索
        FULL_TEXT,        // 原文检索
        ENTITY_LINK,      // 实体链接
        MULTI_HOP        // 多跳推理
    }

    public enum DataSource {
        NEO4J,
        MILVUS,
        MONGODB
    }
}
