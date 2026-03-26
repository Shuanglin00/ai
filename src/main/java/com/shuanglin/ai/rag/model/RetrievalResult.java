package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class RetrievalResult {
    private String query;
    private List<String> extractedEntities;
    private int totalResults;
    private List<SearchResult> results;
    private long durationMs;
    private boolean success;
    private String errorMessage;
}
