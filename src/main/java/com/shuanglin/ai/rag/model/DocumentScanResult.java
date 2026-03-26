package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class DocumentScanResult {
    private String taskId;
    private String sourceFile;
    private int totalChunks;
    private int successCount;
    private int failureCount;
    private List<String> chunkIds;
    private long durationMs;
    private boolean success;
    private String errorMessage;
}
