package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class DocumentScanOptions {
    /**
     * 分片大小（字符数）
     */
    private int chunkSize;

    /**
     * 分片重叠大小
     */
    private int chunkOverlap;

    /**
     * 分片策略: SIMPLE 或 LLM_SEMANTIC
     */
    private SplitterType splitterType;

    /**
     * 嵌入模型名称
     */
    private String embeddingModel;

    /**
     * 业务编码前缀
     */
    private String businessCodePrefix;

    /**
     * 是否异步处理
     */
    private boolean async;

    public enum SplitterType {
        SIMPLE,
        LLM_SEMANTIC
    }

    public static DocumentScanOptions defaultOptions() {
        return DocumentScanOptions.builder()
                .chunkSize(8000)
                .chunkOverlap(200)
                .splitterType(SplitterType.SIMPLE)
                .embeddingModel("qwen")
                .businessCodePrefix("doc")
                .async(false)
                .build();
    }
}
