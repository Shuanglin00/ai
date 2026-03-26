package com.shuanglin.ai.novel.service;

import cn.hutool.core.util.IdUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.shuanglin.ai.config.initializer.MetadataCollectionInitializer;
import com.shuanglin.ai.langchain4j.assistant.NovelAssistant;
import com.shuanglin.ai.novel.util.CypherSecurityValidator;
import com.shuanglin.ai.utils.FileReadUtil;
import com.shuanglin.ai.utils.LLMResponseFormat;
import com.shuanglin.dao.enums.EntityTypeEnum;
import com.shuanglin.dao.enums.category.CategoryLevel1Enum;
import com.shuanglin.dao.enums.category.CategoryLevel2Enum;
import com.shuanglin.dao.milvus.MetadataCollectionEntity;
import com.shuanglin.dao.model.EntityMention;
import com.shuanglin.dao.model.EntityRegistry;
import com.shuanglin.dao.nevol.*;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.vector.request.UpsertReq;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 小说知识库服务
 * <p>
 * 统一的小说知识库构建服务，核心入口为 buildKnowledgeBase 方法
 * 流程：解析 → 提取 → 聚合 → 建图
 * </p>
 *
 * @author Shuanglin
 */
@Slf4j
@Service
public class NovelKnowledgeBaseService {

    private static final int CHUNK_SIZE = 500;
    private static final int CONTEXT_TRUNCATE_LENGTH = 2000;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".epub");
    private static final long MAX_FILE_SIZE = 100 * 1024 * 1024;

    private final NovelAssistant novelAssistant;
    private final NovelAssistantService novelAssistantService;
    private final MetaDataChunkRepository metaDataChunkRepository;
    private final DocumentRepository documentRepository;
    private final MongoTemplate mongoTemplate;
    private final MilvusClientV2 milvusClient;
    private final Driver neo4jDriver;
    private final EmbeddingModel embeddingModel;
    private final CypherSecurityValidator cypherSecurityValidator;
    private final Gson gson;

    @Autowired
    public NovelKnowledgeBaseService(NovelAssistant novelAssistant,
                                     NovelAssistantService novelAssistantService,
                                     MetaDataChunkRepository metaDataChunkRepository,
                                     DocumentRepository documentRepository,
                                     MongoTemplate mongoTemplate,
                                     MilvusClientV2 milvusClient,
                                     Driver neo4jDriver,
                                     @Qualifier("qwen3-embedding:8b") EmbeddingModel embeddingModel,
                                     CypherSecurityValidator cypherSecurityValidator,
                                     Gson gson) {
        this.novelAssistant = novelAssistant;
        this.novelAssistantService = novelAssistantService;
        this.metaDataChunkRepository = metaDataChunkRepository;
        this.documentRepository = documentRepository;
        this.mongoTemplate = mongoTemplate;
        this.milvusClient = milvusClient;
        this.neo4jDriver = neo4jDriver;
        this.embeddingModel = embeddingModel;
        this.cypherSecurityValidator = cypherSecurityValidator;
        this.gson = gson;
    }

    /**
     * 构建小说知识库（唯一入口）
     *
     * <p>完整流程：</p>
     * <ol>
     *     <li>解析 EPUB，创建 Document</li>
     *     <li>章节处理：保存章节 + 提取实体</li>
     *     <li>合并实体，生成实体注册表</li>
     *     <li>LLM 聚合实体设定，存储到 MetaDataChunk</li>
     *     <li>构建 Neo4j 知识图谱</li>
     * </ol>
     *
     * @param epubPath     EPUB 文件路径
     * @param bookName     书籍名称
     * @param startChapter 起始章节（0-based）
     * @param endChapter   结束章节（exclusive）
     * @return 建模报告
     */
    public ModelingReport buildKnowledgeBase(String epubPath, String bookName,
                                              int startChapter, int endChapter) {
        log.info("========== 开始构建小说知识库 ==========");

        long startTime = System.currentTimeMillis();
        ModelingReport report = new ModelingReport();
        report.setBookName(bookName);

        try {
            // 1. 验证并解析 EPUB
            File validatedFile = validateEpubPath(epubPath);
            List<FileReadUtil.ParseResult> chapters = FileReadUtil.readEpubFile(validatedFile);
            report.setTotalChapters(chapters.size());
            log.info("EPUB 解析完成，共 {} 章", chapters.size());

            // 2. 创建 Document（小说元信息）
            Document document = createDocument(bookName, chapters);
            String documentId = document.getId();
            report.setBookUuid(documentId);
            log.info("创建 Document: id={}, name={}", documentId, bookName);

            // 3. 处理每章：保存分片 + 提取实体
            List<EntityMention> allMentions = new ArrayList<>();
            for (int i = startChapter; i < Math.min(endChapter, chapters.size()); i++) {
                FileReadUtil.ParseResult chapter = chapters.get(i);
                int chapterIndex = i + 1;
                try {
                    List<EntityMention> mentions = processChapter(
                            chapter, chapterIndex, documentId, bookName);
                    allMentions.addAll(mentions);
                    report.incrementProcessedChapters();
                    log.info("已完成第 {}/{} 章：{}", chapterIndex,
                            Math.min(endChapter, chapters.size()), chapter.getTitle());
                } catch (Exception e) {
                    log.error("处理第 {} 章失败：{}", chapterIndex, e.getMessage());
                    report.incrementFailedChapters();
                }
            }
            report.setExtractedMentions(allMentions.size());

            // 4. 合并实体，保存到注册表
            Map<String, EntityRegistry> mergedEntities = mergeEntities(allMentions, documentId);
            report.setExtractedEntities(mergedEntities.size());
            log.info("合并后共 {} 个唯一实体", mergedEntities.size());

            // 5. LLM 聚合实体设定，存储到 MetaDataChunk
            aggregateEntitySettings(mergedEntities, documentId, allMentions);
            log.info("实体设定聚合完成");

            // 6. 构建知识图谱
            int builtEvents = buildKnowledgeGraph(documentId, chapters, startChapter,
                    Math.min(endChapter, chapters.size()), mergedEntities);
            report.setBuiltEvents(builtEvents);
            log.info("知识图谱构建完成：{} 个事件", builtEvents);

            report.setSuccess(true);
            report.setDurationMs(System.currentTimeMillis() - startTime);

            log.info("========== 知识库构建完成 ==========");
            log.info("总章节：{}, 成功：{}, 失败：{}",
                    report.getTotalChapters(), report.getProcessedChapters(), report.getFailedChapters());
            log.info("提取实体：{}, 构建事件：{}", report.getExtractedEntities(), report.getBuiltEvents());

        } catch (Exception e) {
            log.error("构建知识库失败", e);
            report.setSuccess(false);
            report.setErrorMessage(e.getMessage());
        }

        return report;
    }

    // ========== 私有方法：核心流程 ==========

    /**
     * 创建 Document（小说元信息）
     */
    private Document createDocument(String bookName, List<FileReadUtil.ParseResult> chapters) {
        Document document = Document.builder()
                .name(bookName)
                .status("PROCESSING")
                .totalChapters(chapters.size())
                .lastUpdate(LocalDateTime.now())
                .build();
        return documentRepository.save(document);
    }

    /**
     * 处理单个章节：保存分片 + 提取实体
     */
    private List<EntityMention> processChapter(FileReadUtil.ParseResult chapter, int chapterIndex,
                                                String documentId, String bookName) {
        String fullContent = chapter.getContent();

        // 1. 保存章节为 MetaDataChunk
        saveChapterChunk(chapter, chapterIndex, documentId, fullContent);

        // 2. 提取实体
        return extractEntitiesFromChapter(fullContent, chapterIndex, chapter.getTitle(), documentId);
    }

    /**
     * 保存章节分片
     */
    private void saveChapterChunk(FileReadUtil.ParseResult chapter, int chapterIndex,
                                   String documentId, String fullContent) {
        try {
            MetaDataChunk chunk = MetaDataChunk.builder()
                    .id(IdUtil.getSnowflakeNextIdStr())
                    .documentId(documentId)
                    .chunkType("CHAPTER")
                    .title(chapter.getTitle())
                    .content(fullContent)
                    .categoryLevel1(CategoryLevel1Enum.NOVEL)
                    .categoryLevel2(CategoryLevel2Enum.CONTENT)
                    .metadata(Map.of(
                            "chapterIndex", chapterIndex,
                            "contentLength", fullContent.length()
                    ))
                    .createTime(LocalDateTime.now())
                    .updateTime(LocalDateTime.now())
                    .build();
            metaDataChunkRepository.save(chunk);
        } catch (Exception e) {
            log.warn("保存章节分片失败：{}", chapter.getTitle(), e);
        }
    }

    /**
     * 从章节提取实体
     */
    private List<EntityMention> extractEntitiesFromChapter(String content, int chapterIndex,
                                                            String chapterTitle, String documentId) {
        List<EntityMention> mentions = new ArrayList<>();

        try {
            List<String> chunks = splitIntoChunks(content, CHUNK_SIZE);

            for (String chunk : chunks) {
                String enhancedChunk = String.format("【第%d 章 %s】\n%s", chapterIndex, chapterTitle, chunk);

                // 调用 LLM 提取实体
                NovelAssistantService.FormattedResult<List<Map<String, Object>>> result =
                        novelAssistantService.extractGlobalEntities(enhancedChunk);

                if (!result.isSuccess()) {
                    log.warn("实体提取失败: {}", result.getErrorMessage());
                    continue;
                }

                // 记录思考内容（用于调试）
                if (result.hasThinking()) {
                    log.debug("实体提取思考内容: {}", result.getThinking());
                }

                // 转换结果为 EntityMention
                List<Map<String, Object>> entities = result.getData();
                for (Map<String, Object> json : entities) {
                    EntityMention mention = EntityMention.fromJson(json);
                    mention.setFirstMention(String.format("第%d 章：%s", chapterIndex, mention.getFirstMention()));
                    mention.setMetaData(gson.toJson(Map.of(
                            "sourceChunk", enhancedChunk,
                            "chapterIndex", chapterIndex,
                            "chapterTitle", chapterTitle
                    )));
                    mentions.add(mention);
                }

                // 保存实体所在原文分片到 MetaDataChunk
                saveEntityChunk(enhancedChunk, documentId, chapterTitle, chapterIndex, entities);
            }
        } catch (Exception e) {
            log.error("提取实体失败：第{}章", chapterIndex, e);
        }

        return mentions;
    }

    /**
     * 保存实体所在原文分片
     */
    private void saveEntityChunk(String content, String documentId, String chapterTitle,
                                  int chapterIndex, List<Map<String, Object>> entities) {
        try {
            List<String> entityNames = entities.stream()
                    .map(e -> (String) e.get("standardName"))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());

            MetaDataChunk chunk = MetaDataChunk.builder()
                    .id(IdUtil.getSnowflakeNextIdStr())
                    .documentId(documentId)
                    .chunkType("ENTITY")
                    .title(String.join(", ", entityNames))
                    .content(content)
                    .categoryLevel1(CategoryLevel1Enum.NOVEL)
                    .categoryLevel2(CategoryLevel2Enum.ENTITY)
                    .metadata(Map.of(
                            "chapterIndex", chapterIndex,
                            "chapterTitle", chapterTitle,
                            "entities", entityNames
                    ))
                    .createTime(LocalDateTime.now())
                    .updateTime(LocalDateTime.now())
                    .build();

            metaDataChunkRepository.save(chunk);

            // 同时保存到 Milvus 用于向量检索
            saveToMilvus(chunk, documentId);

        } catch (Exception e) {
            log.warn("保存实体分片失败", e);
        }
    }

    /**
     * 保存到 Milvus
     */
    private void saveToMilvus(MetaDataChunk chunk, String documentId) {
        try {
            TextSegment segment = TextSegment.from(chunk.getContent());
            Embedding embedding = embeddingModel.embed(segment).content();

            MetadataCollectionEntity entity = MetadataCollectionEntity.builder()
                    .id(chunk.getId())
                    .businessCode(documentId)
                    .categoryLevel1(chunk.getCategoryLevel1().getCode())
                    .categoryLevel2(chunk.getCategoryLevel2().getCode())
                    .title(chunk.getTitle())
                    .content(chunk.getContent())
                    .metadata(gson.toJson(chunk.getMetadata()))
                    .contentVector(embedding.vector())
                    .build();

            JsonObject data = new JsonObject();
            data.addProperty("id", entity.getId());
            data.addProperty("businessCode", entity.getBusinessCode());
            data.addProperty("categoryLevel1", entity.getCategoryLevel1());
            data.addProperty("categoryLevel2", entity.getCategoryLevel2());
            data.addProperty("title", entity.getTitle());
            data.addProperty("content", entity.getContent());
            data.addProperty("metadata", entity.getMetadata());

            List<Float> vectorList = new ArrayList<>();
            for (float v : entity.getContentVector()) {
                vectorList.add(v);
            }
            data.add("vector", gson.toJsonTree(vectorList));

            UpsertReq upsertRequest = UpsertReq.builder()
                    .data(Collections.singletonList(data))
                    .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                    .build();

            milvusClient.upsert(upsertRequest);

        } catch (Exception e) {
            log.warn("保存到 Milvus 失败: {}", e.getMessage());
        }
    }

    /**
     * 合并实体
     */
    private Map<String, EntityRegistry> mergeEntities(List<EntityMention> mentions, String documentId) {
        Map<String, EntityRegistry> result = new HashMap<>();
        Map<String, String> aliasToEntityId = new HashMap<>();
        AtomicInteger idCounter = new AtomicInteger(1);

        for (EntityMention mention : mentions) {
            String entityId = null;

            // 检查是否已有相同名称或别名
            for (String name : mention.getAllNames()) {
                if (aliasToEntityId.containsKey(name)) {
                    entityId = aliasToEntityId.get(name);
                    break;
                }
            }

            // 新实体
            if (entityId == null) {
                entityId = generateEntityId(mention.getType(), idCounter.getAndIncrement());
                EntityRegistry entity = new EntityRegistry();
                entity.setEntityId(entityId);
                entity.setStandardName(mention.getStandardName());
                entity.setEntityType(mention.getType());
                entity.setAliases(mention.getAliases() != null ? mention.getAliases() : new ArrayList<>());
                entity.setConfidence(mention.getConfidence());
                entity.setFirstMentionSource(mention.getFirstMention());
                entity.setBookUuid(documentId);
                entity.setCreatedAt(new Date());
                result.put(entityId, entity);
            } else {
                // 合并别名
                EntityRegistry existing = result.get(entityId);
                if (mention.getAliases() != null) {
                    for (String alias : mention.getAliases()) {
                        existing.addAlias(alias);
                    }
                }
            }

            // 更新别名映射
            for (String name : mention.getAllNames()) {
                aliasToEntityId.put(name, entityId);
            }
        }

        // 保存到 MongoDB
        for (EntityRegistry entity : result.values()) {
            Query query = new Query();
            query.addCriteria(Criteria.where("bookUuid").is(documentId)
                    .and("standardName").is(entity.getStandardName()));
            EntityRegistry existing = mongoTemplate.findOne(query, EntityRegistry.class, "entity_registry");

            if (existing != null) {
                existing.addAlias(entity.getStandardName());
                entity.getAliases().forEach(existing::addAlias);
                existing.setUpdatedAt(new Date());
                mongoTemplate.save(existing, "entity_registry");
            } else {
                mongoTemplate.save(entity, "entity_registry");
            }
        }

        return result;
    }

    /**
     * 聚合实体设定（LLM 统一聚合）
     */
    private void aggregateEntitySettings(Map<String, EntityRegistry> entities, String documentId,
                                          List<EntityMention> mentions) {
        log.info("开始聚合实体设定...");

        // 按实体分组 mentions
        Map<String, List<EntityMention>> mentionsByEntity = mentions.stream()
                .collect(Collectors.groupingBy(EntityMention::getStandardName));

        for (Map.Entry<String, EntityRegistry> entry : entities.entrySet()) {
            String entityName = entry.getKey();
            EntityRegistry entity = entry.getValue();

            List<EntityMention> entityMentions = mentionsByEntity.getOrDefault(entityName, Collections.emptyList());

            // 收集所有原文片段
            String allContexts = entityMentions.stream()
                    .map(EntityMention::getMetaData)
                    .filter(Objects::nonNull)
                    .limit(5) // 最多取 5 个片段
                    .collect(Collectors.joining("\n\n"));

            if (allContexts.isEmpty()) {
                continue;
            }

            // 使用 LLM 聚合设定
            String prompt = String.format("""
                    请根据以下原文内容，生成实体 "%s" 的完整设定描述。

                    实体类型：%s
                    别名：%s

                    原文片段：
                    %s

                    要求：
                    1. 综合所有信息，生成连贯的设定描述
                    2. 包含实体的关键特征、背景、能力等
                    3. 长度控制在 200-500 字
                    4. 只返回设定描述，不要有其他内容
                    """,
                    entityName, entity.getEntityType(), entity.getAliases(), allContexts);

            try {
                NovelAssistantService.FormattedResult<String> result =
                        novelAssistantService.generateEntityDescription(
                                entityName, entity.getEntityType(), allContexts);

                if (result.isSuccess() && result.hasThinking()) {
                    log.debug("聚合思考内容: {}", result.getThinking());
                }

                String setting = result.isSuccess() ? result.getData() : "";

                // 保存聚合后的设定到 MetaDataChunk
                MetaDataChunk aggregatedChunk = MetaDataChunk.builder()
                        .id(IdUtil.getSnowflakeNextIdStr())
                        .documentId(documentId)
                        .chunkType("ENTITY_AGGREGATED")
                        .title(entityName)
                        .content(setting)
                        .categoryLevel1(CategoryLevel1Enum.NOVEL)
                        .categoryLevel2(CategoryLevel2Enum.ENTITY)
                        .metadata(Map.of(
                                "entityId", entity.getEntityId(),
                                "entityType", entity.getEntityType(),
                                "aliases", entity.getAliases(),
                                "mentionCount", entityMentions.size()
                        ))
                        .createTime(LocalDateTime.now())
                        .updateTime(LocalDateTime.now())
                        .build();

                metaDataChunkRepository.save(aggregatedChunk);

                // 同时保存向量
                saveToMilvus(aggregatedChunk, documentId);

            } catch (Exception e) {
                log.warn("聚合实体设定失败: {}", entityName, e);
            }
        }
    }

    /**
     * 构建知识图谱
     */
    private int buildKnowledgeGraph(String documentId, List<FileReadUtil.ParseResult> chapters,
                                     int startChapter, int endChapter,
                                     Map<String, EntityRegistry> entities) {
        log.info("开始构建知识图谱...");

        String entityRegistryJson = getEntityRegistryJson(entities);
        int totalEvents = 0;

        for (int i = startChapter; i < endChapter; i++) {
            FileReadUtil.ParseResult chapter = chapters.get(i);
            String chapterText = chapter.getContent();
            int chapterIndex = i + 1;

            String lastContext = i > startChapter ? chapters.get(i - 1).getContent() : "";
            String nextContext = i < endChapter - 1 ? chapters.get(i + 1).getContent() : "";

            try {
                String cypher = generateEventCypher(chapterText, lastContext, nextContext,
                        chapter.getTitle(), chapterIndex, entityRegistryJson, documentId);

                if (cypher != null && !cypher.trim().isEmpty()) {
                    executeCypher(cypher);
                    totalEvents++;
                }
            } catch (Exception e) {
                log.error("构建第 {} 章知识图谱失败：{}", chapterIndex, e.getMessage());
            }
        }

        return totalEvents;
    }

    /**
     * 生成事件 Cypher
     */
    private String generateEventCypher(String chapterText, String lastContext, String nextContext,
                                        String chapterTitle, int chapterIndex,
                                        String entityRegistryJson, String documentId) {
        String prompt = String.format("""
                请分析当前章节内容，提取关键事件并生成 Neo4j Cypher 语句。

                【章节信息】
                - 标题：%s
                - 索引：%d
                - BookUuid：%s

                【实体注册表】
                %s

                【文本内容】
                上文（参考）：%s

                当前章（主要提取来源）：%s

                下文（参考）：%s

                【要求】
                1. 使用 MERGE 保证幂等性
                2. Event 节点必须包含：uuid, bookUuid, chapterIndex, eventType, description, source
                3. Entity 节点使用双标签，如:Entity:Character
                4. 必须关联到已有实体（使用 entityId）
                5. State 节点记录实体状态变化
                6. **禁止输出 Markdown 代码块，直接返回 Cypher 语句**
                7. 如当前章无新事件，返回空字符串
                """,
                chapterTitle, chapterIndex, documentId,
                entityRegistryJson,
                truncate(lastContext, CONTEXT_TRUNCATE_LENGTH),
                chapterText,
                truncate(nextContext, CONTEXT_TRUNCATE_LENGTH)
        );

        NovelAssistantService.FormattedResult<String> result =
                novelAssistantService.generateCypher(prompt);

        if (result.isSuccess() && result.hasThinking()) {
            log.debug("Cypher 生成思考内容: {}", result.getThinking());
        }

        return result.isSuccess() ? result.getData() : "";
    }

    /**
     * 执行 Cypher 语句
     */
    private void executeCypher(String cypher) {
        String sanitized = cypherSecurityValidator.sanitize(cypher);

        CypherSecurityValidator.ValidationResult validation =
                cypherSecurityValidator.validateForKnowledgeGraph(sanitized);

        if (!validation.isValid()) {
            throw new SecurityException("Cypher 不安全: " + validation.getMessage());
        }

        try (Session session = neo4jDriver.session()) {
            session.writeTransaction(tx -> {
                String[] statements = sanitized.split(";\\s*(?=CREATE|MERGE|MATCH)");
                for (String stmt : statements) {
                    if (stmt != null && !stmt.trim().isEmpty()) {
                        tx.run(stmt.trim());
                    }
                }
                return null;
            });
        }
    }

    // ========== 工具方法 ==========

    private String getEntityRegistryJson(Map<String, EntityRegistry> entities) {
        List<Map<String, Object>> list = entities.values().stream()
                .map(e -> {
                    Map<String, Object> map = new HashMap<>();
                    map.put("entityId", e.getEntityId());
                    map.put("standardName", e.getStandardName());
                    map.put("aliases", e.getAliases());
                    map.put("entityType", e.getEntityType());
                    return map;
                })
                .collect(Collectors.toList());

        try {
            return new ObjectMapper().writeValueAsString(list);
        } catch (Exception e) {
            log.error("序列化实体注册表失败", e);
            return "[]";
        }
    }

    private String generateEntityId(String type, int counter) {
        EntityTypeEnum enumType = EntityTypeEnum.fromLabel(type);
        if (enumType != null) {
            return String.format("%s_%03d", enumType.getLabel().toUpperCase(), counter);
        }
        return String.format("ENTITY_%03d", counter);
    }

    private List<String> splitIntoChunks(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        for (int i = 0; i < text.length(); i += chunkSize) {
            chunks.add(text.substring(i, Math.min(i + chunkSize, text.length())));
        }
        return chunks;
    }

    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }

    private File validateEpubPath(String epubPath) throws FileNotFoundException {
        if (epubPath == null || epubPath.trim().isEmpty()) {
            throw new IllegalArgumentException("EPUB 路径不能为空");
        }

        Path path = Paths.get(epubPath).normalize();
        File file = path.toFile();

        if (!file.exists()) {
            throw new FileNotFoundException("文件不存在：" + epubPath);
        }
        if (!file.isFile()) {
            throw new IllegalArgumentException("路径不是文件：" + epubPath);
        }

        String fileName = file.getName().toLowerCase();
        if (ALLOWED_EXTENSIONS.stream().noneMatch(fileName::endsWith)) {
            throw new IllegalArgumentException("只允许 EPUB 文件：" + fileName);
        }
        if (file.length() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    String.format("文件大小超过限制 (%dMB): %s", MAX_FILE_SIZE / (1024 * 1024), epubPath));
        }

        return file;
    }

    // ========== 内部数据类 ==========

    @Data
    public static class ModelingReport {
        private String bookUuid;
        private String bookName;
        private boolean success;
        private String errorMessage;
        private int totalChapters;
        private int processedChapters;
        private int failedChapters;
        private int extractedMentions;
        private int extractedEntities;
        private int builtEvents;
        private long durationMs;

        public void incrementProcessedChapters() {
            this.processedChapters++;
        }

        public void incrementFailedChapters() {
            this.failedChapters++;
        }
    }

}
