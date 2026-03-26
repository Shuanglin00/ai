package com.shuanglin.ai.rag.model;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
public class ExtractedEntity {
    private String name;
    private String type;
    private String description;
    private List<String> aliases;
    private String firstMention;
    private int mentionCount;
    private List<String> mentionedInChunks;
    private Map<String, Object> attributes;
}
