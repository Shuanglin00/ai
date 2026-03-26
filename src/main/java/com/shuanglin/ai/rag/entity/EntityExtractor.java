package com.shuanglin.ai.rag.entity;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.ai.rag.model.ExtractedEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class EntityExtractor {

    @Autowired
    private DecomposeAssistant decomposeAssistant;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 粗提取：从文本中提取候选实体
     */
    public List<ExtractedEntity> coarseExtract(String text) {
        log.info("Starting coarse entity extraction");

        String prompt = buildCoarseExtractionPrompt(text);
        String result = decomposeAssistant.extractGlobalEntities(prompt);

        return parseEntities(result);
    }

    /**
     * 精细核对：验证和修正实体
     */
    public ExtractedEntity refineEntity(ExtractedEntity candidate, String context) {
        log.info("Refining entity: {}", candidate.getName());

        String prompt = buildRefinementPrompt(candidate, context);
        String result = decomposeAssistant.extractGlobalEntities(prompt);

        List<ExtractedEntity> refined = parseEntities(result);
        return refined.isEmpty() ? candidate : refined.get(0);
    }

    /**
     * 构建粗提取Prompt
     */
    private String buildCoarseExtractionPrompt(String text) {
        return String.format("""
            请从以下文本中提取所有实体，包括人名、地点、组织、物品、技能等。

            文本内容：
            %s

            请以JSON格式返回，格式如下：
            [
              {
                "name": "实体名称",
                "type": "CHARACTER|LOCATION|ORGANIZATION|ITEM|SKILL",
                "description": "实体描述",
                "aliases": ["别名1", "别名2"],
                "attributes": {"key": "value"}
              }
            ]
            """, text.substring(0, Math.min(text.length(), 8000)));
    }

    /**
     * 构建精细核对Prompt
     */
    private String buildRefinementPrompt(ExtractedEntity candidate, String context) {
        return String.format("""
            请核对以下实体提取是否准确，如有错误请修正。

            实体名称：%s
            实体类型：%s
            实体描述：%s

            原文上下文：
            %s

            请以JSON格式返回修正后的实体：
            {
              "name": "实体名称",
              "type": "CHARACTER|LOCATION|ORGANIZATION|ITEM|SKILL",
              "description": "实体描述",
              "aliases": ["别名1", "别名2"],
              "attributes": {"key": "value"}
            }
            """,
                candidate.getName(),
                candidate.getType(),
                candidate.getDescription(),
                context.substring(0, Math.min(context.length(), 2000))
        );
    }

    /**
     * 解析实体JSON
     */
    private List<ExtractedEntity> parseEntities(String json) {
        try {
            String cleaned = cleanMarkdownCodeBlock(json);
            List<Map<String, Object>> list = objectMapper.readValue(
                    cleaned,
                    new TypeReference<>() {}
            );

            List<ExtractedEntity> entities = new ArrayList<>();
            for (Map<String, Object> map : list) {
                ExtractedEntity entity = ExtractedEntity.builder()
                        .name((String) map.get("name"))
                        .type((String) map.get("type"))
                        .description((String) map.get("description"))
                        .aliases((List<String>) map.getOrDefault("aliases", List.of()))
                        .attributes((Map<String, Object>) map.getOrDefault("attributes", Map.of()))
                        .build();
                entities.add(entity);
            }
            return entities;
        } catch (Exception e) {
            log.error("Failed to parse entities: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 清理Markdown代码块
     */
    private String cleanMarkdownCodeBlock(String text) {
        if (text == null) return "[]";
        String cleaned = text.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            int lastBackticks = cleaned.lastIndexOf("```");
            if (firstNewline > 0 && lastBackticks > firstNewline) {
                cleaned = cleaned.substring(firstNewline + 1, lastBackticks).trim();
            }
        }
        return cleaned;
    }
}
