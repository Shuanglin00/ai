package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class EntityScanResult {
    private String taskId;
    private String sourceFile;
    private int totalEntities;
    private int successCount;
    private int failureCount;
    private List<String> entityIds;
    private List<ExtractedEntity> entities;
    private long durationMs;
    private boolean success;
    private String errorMessage;
}
