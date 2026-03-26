package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class EntityScanOptions {
    /**
     * 粗提取模型
     */
    private String extractionModel;

    /**
     * 精细核对模型
     */
    private String refinementModel;

    /**
     * 处理分块大小
     */
    private int chunkSize;

    /**
     * 业务编码前缀
     */
    private String businessCodePrefix;

    public static EntityScanOptions defaultOptions() {
        return EntityScanOptions.builder()
                .extractionModel("qwen")
                .refinementModel("qwen")
                .chunkSize(8000)
                .businessCodePrefix("novel")
                .build();
    }
}
