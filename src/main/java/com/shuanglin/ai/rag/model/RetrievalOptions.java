package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class RetrievalOptions {
    /**
     * 返回数量
     */
    private int topK;

    /**
     * 语义检索权重
     */
    private double vectorWeight;

    /**
     * 关键词检索权重
     */
    private double keywordWeight;

    /**
     * 业务编码过滤
     */
    private String businessCode;

    /**
     * 分类过滤
     */
    private Map<String, String> categoryFilter;

    /**
     * 嵌入模型
     */
    private String embeddingModel;

    public static RetrievalOptions defaultOptions() {
        return RetrievalOptions.builder()
                .topK(10)
                .vectorWeight(0.6)
                .keywordWeight(0.4)
                .embeddingModel("qwen")
                .build();
    }
}
