package com.shuanglin.ai.novel.service.processor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuanglin.ai.config.initializer.MetadataCollectionInitializer;
import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.dao.milvus.MetadataCollectionEntity;
import com.shuanglin.dao.model.EntityMention;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.vector.request.UpsertReq;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 向量化处理器
 * <p>
 * 负责将章节内容转换为向量并存储到 Milvus
 * </p>
 */
@Slf4j
@Component
public class VectorEmbeddingProcessor implements KnowledgeProcessor {

    private static final int CHUNK_SIZE = 8000;

    private final EmbeddingModel embeddingModel;
    private final MilvusClientV2 milvusClient;
    private final DecomposeAssistant decomposeAssistant;
    private final Gson gson;
    private final ObjectMapper objectMapper;

    public VectorEmbeddingProcessor(EmbeddingModel embeddingModel,
                                     MilvusClientV2 milvusClient,
                                     DecomposeAssistant decomposeAssistant,
                                     Gson gson,
                                     ObjectMapper objectMapper) {
        this.embeddingModel = embeddingModel;
        this.milvusClient = milvusClient;
        this.decomposeAssistant = decomposeAssistant;
        this.gson = gson;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getName() {
        return "vectorEmbedding";
    }

    @Override
    public ProcessingResult process(ProcessingContext context) {
        long startTime = System.currentTimeMillis();

        try {
            // 1. 生成向量
            float[] vector = generateVector(context.getContent());
            context.setVector(vector);

            // 2. 构建 Metadata
            ChapterMetadata metadata = buildMetadata(context);
            context.setMetadata(metadata);

            // 3. 保存到 Milvus
            saveToMilvus(context, vector, metadata);

            long duration = System.currentTimeMillis() - startTime;

            return ProcessingResult.success(metadata);

        } catch (Exception e) {
            log.error("向量化处理失败：第{}章 {}", context.getChapterIndex(), e.getMessage());
            return ProcessingResult.failure(e.getMessage());
        }
    }

    /**
     * 生成嵌入向量
     */
    private float[] generateVector(String content) {
        TextSegment segment = TextSegment.from(content);
        Embedding embedding = embeddingModel.embed(segment).content();
        return embedding.vector();
    }

    /**
     * 构建 Metadata
     */
    private ChapterMetadata buildMetadata(ProcessingContext context) {
        ChapterMetadata metadata = new ChapterMetadata();
        metadata.setCategoryLevel1("NOVEL");
        metadata.setCategoryLevel2(context.getBookName());
        metadata.setChapterTitle(context.getChapterTitle());
        metadata.setChapterIndex(context.getChapterIndex());
        metadata.setContentLength(context.getContent().length());

        // 分类
        metadata.setCategoryLevel3(determineCategory(context.getChapterTitle()));

        // 场景类型
        metadata.setSceneType(analyzeSceneType(context.getContent()));

        // 主要实体
        metadata.setMainEntities(extractMainEntities(context.getContent()));

        // 摘要
        metadata.setSummary(generateSummary(context.getContent()));

        return metadata;
    }

    /**
     * 确定分类
     */
    private String determineCategory(String chapterTitle) {
        if (chapterTitle.contains("第") && chapterTitle.contains("章")) {
            return "CHAPTER";
        } else if (chapterTitle.contains("序") || chapterTitle.contains("前言") || chapterTitle.contains("楔子")) {
            return "PREFACE";
        } else if (chapterTitle.contains("目录")) {
            return "TABLE_OF_CONTENTS";
        } else {
            return "CONTENT";
        }
    }

    /**
     * 分析场景类型
     */
    private String analyzeSceneType(String content) {
        content = content.toLowerCase();

        if (content.contains("战斗") || content.contains("对决") || content.contains("击杀")) {
            return "BATTLE";
        }
        if (content.contains("说") && content.contains("\"")) {
            return "DIALOGUE";
        }
        if (content.contains("修炼") || content.contains("突破") || content.contains("升级")) {
            return "CULTIVATION";
        }
        if (content.contains("决定") || content.contains("选择")) {
            return "DECISION";
        }
        if (content.contains("遇到") || content.contains("相遇")) {
            return "ENCOUNTER";
        }
        return "NARRATION";
    }

    /**
     * 提取主要实体
     */
    private List<String> extractMainEntities(String content) {
        try {
            String entitiesJson = decomposeAssistant.extractGlobalEntities(content);
            JsonArray entities = JsonParser.parseString(entitiesJson).getAsJsonArray();

            List<String> mainEntities = new ArrayList<>();
            int maxEntities = Math.min(entities.size(), 10);
            for (int i = 0; i < maxEntities; i++) {
                JsonObject entity = entities.get(i).getAsJsonObject();
                String name = entity.has("standardName") ? entity.get("standardName").getAsString() : "";
                if (!name.isEmpty()) {
                    mainEntities.add(name);
                }
            }
            return mainEntities;
        } catch (Exception e) {
            log.warn("实体提取失败：{}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 生成摘要
     */
    private String generateSummary(String content) {
        if (content.length() <= 200) {
            return content;
        }
        return content.substring(0, 200) + "...";
    }

    /**
     * 保存到 Milvus
     */
    private void saveToMilvus(ProcessingContext context, float[] vector, ChapterMetadata metadata) {
        String businessCode = String.format("novel_%s_ch_%d",
                sanitizeFilename(context.getBookName()),
                context.getChapterIndex());

        MetadataCollectionEntity entity = MetadataCollectionEntity.builder()
                .id(UUID.randomUUID().toString())
                .businessCode(businessCode)
                .categoryLevel1(metadata.getCategoryLevel1())
                .categoryLevel2(metadata.getCategoryLevel2())
                .categoryLevel3(metadata.getCategoryLevel3())
                .title(metadata.getChapterTitle())
                .content(context.getContent())
                .metadata(metadata.toJson(gson))
                .contentVector(vector)
                .chapterIndex(context.getChapterIndex())
                .createTime(System.currentTimeMillis())
                .build();

        JsonObject data = new JsonObject();
        data.addProperty("id", entity.getId());
        data.addProperty("businessCode", entity.getBusinessCode());
        data.addProperty("categoryLevel1", entity.getCategoryLevel1());
        data.addProperty("categoryLevel2", entity.getCategoryLevel2());
        data.addProperty("categoryLevel3", entity.getCategoryLevel3());
        data.addProperty("title", entity.getTitle());
        data.addProperty("content", entity.getContent());
        data.addProperty("metadata", entity.getMetadata());
        data.addProperty("chapterIndex", entity.getChapterIndex());
        data.addProperty("createTime", entity.getCreateTime());

        float[] v = entity.getContentVector();
        List<Float> vectorList = new ArrayList<>();
        for (float value : v) {
            vectorList.add(value);
        }
        data.add("vector", gson.toJsonTree(vectorList));

        UpsertReq upsertRequest = UpsertReq.builder()
                .data(Collections.singletonList(data))
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .build();

        milvusClient.upsert(upsertRequest);
        log.debug("Milvus upsert 完成：businessCode={}", businessCode);
    }

    /**
     * 文件名清理
     */
    private String sanitizeFilename(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5]", "_");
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
