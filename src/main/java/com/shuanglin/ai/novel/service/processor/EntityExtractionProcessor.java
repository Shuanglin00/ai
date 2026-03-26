package com.shuanglin.ai.novel.service.processor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.dao.model.EntityMention;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 实体提取处理器
 * <p>
 * 负责从章节内容中提取实体（人名、地点、组织等）
 * </p>
 */
@Slf4j
@Component
public class EntityExtractionProcessor implements KnowledgeProcessor {

    private static final int CHUNK_SIZE = 8000;

    private final DecomposeAssistant decomposeAssistant;
    private final ObjectMapper objectMapper;

    public EntityExtractionProcessor(DecomposeAssistant decomposeAssistant,
                                      ObjectMapper objectMapper) {
        this.decomposeAssistant = decomposeAssistant;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getName() {
        return "entityExtraction";
    }

    @Override
    public ProcessingResult process(ProcessingContext context) {
        long startTime = System.currentTimeMillis();

        try {
            List<EntityMention> entities = extractEntities(context);
            context.setEntities(entities);

            long duration = System.currentTimeMillis() - startTime;

            ProcessingResult result = ProcessingResult.success(entities);
            result.setDurationMs(duration);
            return result;

        } catch (Exception e) {
            log.error("实体提取失败：第{}章 {}", context.getChapterIndex(), e.getMessage());
            return ProcessingResult.failure(e.getMessage());
        }
    }

    /**
     * 从章节提取实体
     */
    private List<EntityMention> extractEntities(ProcessingContext context) {
        List<EntityMention> mentions = new ArrayList<>();

        String content = context.getContent();
        String chapterTitle = context.getChapterTitle();
        int chapterIndex = context.getChapterIndex();

        try {
            // 分块处理
            List<String> chunks = splitIntoChunks(content, CHUNK_SIZE);

            for (String chunk : chunks) {
                String enhancedChunk = String.format("【第%d 章 %s】\n%s", chapterIndex, chapterTitle, chunk);
                String llmResult = decomposeAssistant.extractGlobalEntities(enhancedChunk);

                // 解析 JSON
                String jsonStr = cleanMarkdownCodeBlock(llmResult);
                List<Map<String, Object>> jsonList = objectMapper.readValue(
                        jsonStr,
                        new TypeReference<List<Map<String, Object>>>() {
                        }
                );

                for (Map<String, Object> json : jsonList) {
                    EntityMention mention = EntityMention.fromJson(json);
                    mention.setFirstMention(String.format("第%d 章：%s", chapterIndex, mention.getFirstMention()));
                    mentions.add(mention);
                }
            }

            log.info("第{}章 提取实体 {} 个", chapterIndex, mentions.size());

        } catch (Exception e) {
            log.error("第{}章 实体提取失败", chapterIndex, e);
        }

        return mentions;
    }

    /**
     * 清理 Markdown 代码块
     */
    private String cleanMarkdownCodeBlock(String text) {
        if (text == null) {
            return null;
        }
        String cleaned = text.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            int lastBackticks = cleaned.lastIndexOf("```");
            if (firstNewline > 0 && lastBackticks > firstNewline) {
                cleaned = cleaned.substring(firstNewline + 1, lastBackticks).trim();
            } else if (lastBackticks > 3) {
                cleaned = cleaned.substring(3, lastBackticks).trim();
            }
        }
        return cleaned;
    }

    /**
     * 文本分块
     */
    private List<String> splitIntoChunks(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        int length = text.length();
        for (int i = 0; i < length; i += chunkSize) {
            int end = Math.min(i + chunkSize, length);
            chunks.add(text.substring(i, end));
        }
        return chunks;
    }
}
