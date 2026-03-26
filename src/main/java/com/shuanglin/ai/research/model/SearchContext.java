package com.shuanglin.ai.research.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 搜索上下文，包含查询相关的所有上下文信息
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchContext {

    private String query;

    private String userId;

    private String groupId;

    private String bookUuid;

    private Map<String, Object> metadata;

    // 搜索历史
    @Builder.Default
    private List<SearchResult> previousResults = new java.util.ArrayList<>();

    // 实体注册表
    private String entityRegistry;

    // 当前置信度
    @Builder.Default
    private double currentConfidence = 0.0;

    // 已识别的实体
    @Builder.Default
    private List<String> identifiedEntities = new java.util.ArrayList<>();

    // 上下文数据（来自ContextManager）
    @Builder.Default
    private Map<String, Object> contextData = new java.util.HashMap<>();

    public void addPreviousResult(SearchResult result) {
        if (previousResults == null) {
            previousResults = new java.util.ArrayList<>();
        }
        previousResults.add(result);
    }

    public void addMetadata(String key, Object value) {
        if (metadata == null) {
            metadata = new HashMap<>();
        }
        metadata.put(key, value);
    }

    public Object getMetadata(String key) {
        return metadata != null ? metadata.get(key) : null;
    }
}
