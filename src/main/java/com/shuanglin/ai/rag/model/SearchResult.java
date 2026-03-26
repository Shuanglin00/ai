package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class SearchResult {
    private String id;
    private String contentType;
    private String title;
    private String content;
    private String businessCode;
    private double score;
    private String source;
    private Map<String, Object> metadata;
}
