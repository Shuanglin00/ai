package com.shuanglin.ai.novel.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.shuanglin.ai.config.initializer.MetadataCollectionInitializer;
import com.shuanglin.ai.config.properties.MilvusProperties;
import com.shuanglin.ai.langchain4j.assistant.DecomposeAssistant;
import com.shuanglin.ai.novel.util.CypherSecurityValidator;
import com.shuanglin.ai.utils.FileReadUtil;
import com.shuanglin.dao.enums.EntityTypeEnum;
import com.shuanglin.dao.milvus.MetadataCollectionEntity;
import com.shuanglin.dao.model.EntityMention;
import com.shuanglin.dao.model.EntityRegistry;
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
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 小说扫描服务
 * 统一处理小说扫描流程：
 * 1. 解析EPUB文件
 * 2. 生成Milvus静态知识库（章节向量）
 * 3. 提取实体到MongoDB
 * 4. 构建Neo4j动态知识图谱（事件、状态、关系）
 */
@Slf4j
@Service
public class NovelScanService {

    private static final int CHUNK_SIZE = 8000;
    private static final int CONTEXT_TRUNCATE_LENGTH = 2000;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".epub");
    private static final long MAX_FILE_SIZE = 100 * 1024 * 1024;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private DecomposeAssistant decomposeAssistant;

    @Autowired
    @Qualifier("qwen3-embedding:8b")
    private EmbeddingModel embeddingModel;

    @Autowired
    private MilvusClientV2 milvusClient;

    @Autowired
    private MilvusProperties milvusProperties;

    @Autowired
    private Driver novelNeo4jDriver;

    @Autowired
    private Gson gson;

    @Autowired
    private CypherSecurityValidator cypherSecurityValidator;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 扫描整本小说，完成全流程处理
     *
     * @param epubPath EPUB文件路径
     * @param bookUuid 书籍UUID
     * @param bookName 书籍名称
     * @return 扫描报告
     */
    public ScanReport scanNovel(String epubPath, String bookUuid, String bookName) {
        log.info("========== 开始扫描小说 ==========");
        log.info("书籍: {}, UUID: {}, 路径: {}", bookName, bookUuid, epubPath);

        long startTime = System.currentTimeMillis();
        ScanReport report = new ScanReport(bookUuid, bookName);

        try {
            // 验证文件路径安全
            File validatedFile = validateEpubPath(epubPath);

            // 1. 解析EPUB
            List<FileReadUtil.ParseResult> chapters = FileReadUtil.readEpubFile(validatedFile);
            report.setTotalChapters(chapters.size());
            log.info("EPUB解析完成，共 {} 章", chapters.size());

            // 2. 处理每章：向量化 + 实体提取 + 事件识别
            for (int i = 0; i < chapters.size(); i++) {
                FileReadUtil.ParseResult chapter = chapters.get(i);
                int chapterIndex = i + 1;

                try {
                    processChapter(chapter, chapterIndex, bookUuid, bookName, report);
                    log.info("已完成第 {}/{} 章: {}", chapterIndex, chapters.size(), chapter.getTitle());
                } catch (Exception e) {
                    log.error("处理第 {} 章失败: {}", chapterIndex, e.getMessage());
                    report.incrementFailedChapters();
                }
            }

            // 3. 合并实体并保存到MongoDB
            mergeAndSaveEntities(bookUuid, report);

            // 4. 基于合并后的实体重新处理事件（使用完整实体库）
            rebuildKnowledgeGraph(bookUuid, chapters, report);

            report.setSuccess(true);
            report.setDurationMs(System.currentTimeMillis() - startTime);

            log.info("========== 小说扫描完成 ==========");
            log.info("总章节: {}, 成功: {}, 失败: {}",
                    report.getTotalChapters(),
                    report.getProcessedChapters(),
                    report.getFailedChapters());
            log.info("提取实体: {}, 构建事件: {}",
                    report.getExtractedEntities(),
                    report.getBuiltEvents());

        } catch (Exception e) {
            log.error("扫描小说失败", e);
            report.setSuccess(false);
            report.setErrorMessage(e.getMessage());
        }

        return report;
    }

    /**
     * 处理单个章节
     */
    private void processChapter(FileReadUtil.ParseResult chapter, int chapterIndex,
                                String bookUuid, String bookName, ScanReport report) {
        String fullContent = String.join("\n", chapter.getContentList());

        // 1. 保存到Milvus（静态知识库）
        saveToMilvus(chapter, chapterIndex, fullContent, bookUuid, bookName);

        // 2. 提取实体（临时存储，后续合并）
        List<EntityMention> mentions = extractEntities(fullContent, chapterIndex, chapter.getTitle());
        report.addEntityMentions(mentions);

        report.incrementProcessedChapters();
    }

    /**
     * 保存章节到Milvus
     */
    private void saveToMilvus(FileReadUtil.ParseResult chapter, int chapterIndex,
                              String fullContent, String bookUuid, String bookName) {
        try {
            // 生成嵌入向量
            TextSegment segment = TextSegment.from(fullContent);
            Embedding embedding = embeddingModel.embed(segment).content();
            float[] vector = embedding.vector();

            // 生成元数据
            ChapterMetadata metadata = generateMetadata(chapter, fullContent, chapterIndex);

            // 构建业务编码
            String businessCode = "novel_" + sanitizeFilename(bookName) + "_ch_" + chapterIndex;

            MetadataCollectionEntity entity = MetadataCollectionEntity.builder()
                    .id(UUID.randomUUID().toString())
                    .businessCode(businessCode)
                    .categoryLevel1("NOVEL")
                    .categoryLevel2(bookName)
                    .categoryLevel3(metadata.getCategory())
                    .title(chapter.getTitle())
                    .content(fullContent)
                    .metadata(gson.toJson(metadata))
                    .contentVector(vector)
                    .bookUuid(bookUuid)
                    .chapterIndex(chapterIndex)
                    .createTime(System.currentTimeMillis())
                    .build();

            upsertToMilvus(entity);

        } catch (Exception e) {
            log.warn("保存章节到Milvus失败: {}", chapter.getTitle(), e);
        }
    }

    /**
     * 提取实体
     */
    private List<EntityMention> extractEntities(String content, int chapterIndex, String chapterTitle) {
        List<EntityMention> mentions = new ArrayList<>();

        try {
            // 分块处理
            List<String> chunks = splitIntoChunks(content, CHUNK_SIZE);

            for (String chunk : chunks) {
                String enhancedChunk = String.format("【第%d章 %s】\n%s", chapterIndex, chapterTitle, chunk);
                String llmResult = decomposeAssistant.extractGlobalEntities(enhancedChunk);

                // 解析JSON
                String jsonStr = cleanMarkdownCodeBlock(llmResult);
                List<Map<String, Object>> jsonList = objectMapper.readValue(
                        jsonStr,
                        new TypeReference<List<Map<String, Object>>>() {}
                );

                for (Map<String, Object> json : jsonList) {
                    EntityMention mention = EntityMention.fromJson(json);
                    mention.setFirstMention(String.format("第%d章: %s", chapterIndex, mention.getFirstMention()));
                    mentions.add(mention);
                }
            }
        } catch (Exception e) {
            log.error("提取实体失败: 第{}章", chapterIndex, e);
        }

        return mentions;
    }

    /**
     * 合并实体并保存到MongoDB
     */
    private void mergeAndSaveEntities(String bookUuid, ScanReport report) {
        log.info("开始合并实体...");

        Map<String, EntityRegistry> mergedEntities = mergeEntitiesByAlias(report.getAllEntityMentions());
        log.info("合并后共 {} 个唯一实体", mergedEntities.size());

        List<EntityRegistry> savedEntities = new ArrayList<>();
        for (EntityRegistry entity : mergedEntities.values()) {
            entity.setBookUuid(bookUuid);
            entity.setCreatedAt(new Date());
            entity.setMentionCount(0);
            entity.setMentionChapters(new ArrayList<>());

            // 检查是否已存在
            Query query = new Query();
            query.addCriteria(Criteria.where("bookUuid").is(bookUuid)
                    .and("standardName").is(entity.getStandardName()));
            EntityRegistry existing = mongoTemplate.findOne(query, EntityRegistry.class, "entity_registry");

            if (existing != null) {
                existing.addAlias(entity.getStandardName());
                entity.getAliases().forEach(existing::addAlias);
                existing.setUpdatedAt(new Date());
                mongoTemplate.save(existing, "entity_registry");
                savedEntities.add(existing);
            } else {
                mongoTemplate.save(entity, "entity_registry");
                savedEntities.add(entity);
            }
        }

        report.setExtractedEntities(savedEntities.size());
        log.info("实体保存完成: {} 个", savedEntities.size());
    }

    /**
     * 重建知识图谱（基于完整实体库）
     */
    private void rebuildKnowledgeGraph(String bookUuid, List<FileReadUtil.ParseResult> chapters, ScanReport report) {
        log.info("开始构建知识图谱...");

        // 获取实体注册表JSON
        String entityRegistryJson = getEntityRegistryJson(bookUuid);
        int totalEvents = 0;

        for (int i = 0; i < chapters.size(); i++) {
            FileReadUtil.ParseResult chapter = chapters.get(i);
            String chapterText = String.join("\n", chapter.getContentList());
            int chapterIndex = i + 1;

            // 准备上下文
            String lastContext = i > 0 ? String.join("\n", chapters.get(i - 1).getContentList()) : "";
            String nextContext = i < chapters.size() - 1 ? String.join("\n", chapters.get(i + 1).getContentList()) : "";

            try {
                // 提取事件Cypher
                String cypher = extractEventsCypher(chapterText, lastContext, nextContext,
                        chapter.getTitle(), chapterIndex, entityRegistryJson, bookUuid);

                if (cypher != null && !cypher.trim().isEmpty()) {
                    executeCypher(cypher);
                    totalEvents++;
                }
            } catch (Exception e) {
                log.error("构建第 {} 章知识图谱失败: {}", chapterIndex, e.getMessage());
            }
        }

        report.setBuiltEvents(totalEvents);
        log.info("知识图谱构建完成: {} 个事件", totalEvents);
    }

    /**
     * 提取事件Cypher
     */
    private String extractEventsCypher(String chapterText, String lastContext, String nextContext,
                                       String chapterTitle, int chapterIndex,
                                       String entityRegistryJson, String bookUuid) {
        String prompt = String.format("""
                ## 任务
                请分析当前章节内容，提取关键事件并生成Neo4j Cypher语句。

                【章节信息】
                - 标题：%s
                - 索引：%d
                - BookUuid：%s

                【实体注册表】
                %s

                【文本内容】
                上文（参考）：
                %s

                当前章（主要提取来源）：
                %s

                下文（参考）：
                %s

                【要求】
                1. 使用MERGE保证幂等性
                2. Event节点必须包含：uuid, bookUuid, chapterIndex, eventType, description, source
                3. Entity节点使用双标签，如:Entity:Character
                4. 必须关联到已有实体（使用entityId）
                5. State节点记录实体状态变化
                6. **禁止输出Markdown代码块，直接返回Cypher语句**
                7. 如当前章无新事件，返回空字符串
                """,
                chapterTitle, chapterIndex, bookUuid,
                entityRegistryJson,
                truncate(lastContext, CONTEXT_TRUNCATE_LENGTH),
                chapterText,
                truncate(nextContext, CONTEXT_TRUNCATE_LENGTH)
        );

        String cypher = decomposeAssistant.generateCypher(prompt);
        return cleanMarkdownCodeBlock(cypher);
    }

    /**
     * 执行Cypher语句（带安全验证）
     */
    private void executeCypher(String cypher) {
        // 1. 清理输入
        String sanitizedCypher = cypherSecurityValidator.sanitize(cypher);

        // 2. 安全验证
        CypherSecurityValidator.ValidationResult validationResult =
                cypherSecurityValidator.validateForKnowledgeGraph(sanitizedCypher);

        if (!validationResult.isValid()) {
            log.error("Cypher语句安全验证失败: {}", validationResult.getMessage());
            throw new SecurityException("Cypher语句不安全: " + validationResult.getMessage());
        }

        // 3. 执行（在只读/受限事务中）
        try (Session session = novelNeo4jDriver.session()) {
            session.writeTransaction(tx -> {
                String[] statements = sanitizedCypher.split(";\\s*(?=CREATE|MERGE|MATCH)");
                for (String statement : statements) {
                    if (statement != null && !statement.trim().isEmpty()) {
                        tx.run(statement.trim());
                    }
                }
                return null;
            });
            log.debug("Cypher执行成功");
        } catch (Exception e) {
            log.error("Cypher执行失败", e);
            throw e;
        }
    }

    /**
     * 别名聚合逻辑
     */
    private Map<String, EntityRegistry> mergeEntitiesByAlias(List<EntityMention> mentions) {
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

        return result;
    }

    /**
     * 获取实体注册表JSON
     */
    private String getEntityRegistryJson(String bookUuid) {
        Query query = new Query();
        query.addCriteria(Criteria.where("bookUuid").is(bookUuid));
        List<EntityRegistry> entities = mongoTemplate.find(query, EntityRegistry.class, "entity_registry");

        List<Map<String, Object>> registryList = entities.stream()
                .map(entity -> {
                    Map<String, Object> map = new HashMap<>();
                    map.put("entityId", entity.getEntityId());
                    map.put("standardName", entity.getStandardName());
                    map.put("aliases", entity.getAliases());
                    map.put("entityType", entity.getEntityType());
                    return map;
                })
                .collect(Collectors.toList());

        try {
            return objectMapper.writeValueAsString(registryList);
        } catch (Exception e) {
            log.error("序列化实体注册表失败", e);
            return "[]";
        }
    }

    /**
     * 生成章节元数据
     */
    private ChapterMetadata generateMetadata(FileReadUtil.ParseResult chapter, String content, int chapterIndex) {
        ChapterMetadata metadata = new ChapterMetadata();
        metadata.setChapterTitle(chapter.getTitle());
        metadata.setChapterNumber(chapterIndex);
        metadata.setContentLength(content.length());
        metadata.setWordCount(content.length());

        // 分类
        if (chapter.getTitle().contains("第") && chapter.getTitle().contains("章")) {
            metadata.setCategory("CHAPTER");
        } else if (chapter.getTitle().contains("序") || chapter.getTitle().contains("前言")) {
            metadata.setCategory("PREFACE");
        } else {
            metadata.setCategory("CONTENT");
        }

        // 场景类型分析
        metadata.setSceneType(analyzeSceneType(content));

        // 摘要
        metadata.setChapterSummary(content.length() > 200
                ? content.substring(0, 200) + "..."
                : content);

        return metadata;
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
        return "NARRATION";
    }

    /**
     * Upsert到Milvus
     */
    private void upsertToMilvus(MetadataCollectionEntity entity) {
        JsonObject data = new JsonObject();
        data.addProperty("id", entity.getId());
        data.addProperty("businessCode", entity.getBusinessCode());
        data.addProperty("categoryLevel1", entity.getCategoryLevel1());
        data.addProperty("categoryLevel2", entity.getCategoryLevel2());
        data.addProperty("categoryLevel3", entity.getCategoryLevel3());
        data.addProperty("title", entity.getTitle());
        data.addProperty("content", entity.getContent());
        data.addProperty("metadata", entity.getMetadata());
        data.addProperty("bookUuid", entity.getBookUuid());
        data.addProperty("chapterIndex", entity.getChapterIndex());
        data.addProperty("createTime", entity.getCreateTime());

        float[] vector = entity.getContentVector();
        List<Float> vectorList = new ArrayList<>();
        for (float v : vector) {
            vectorList.add(v);
        }
        data.add("vector", gson.toJsonTree(vectorList));

        UpsertReq upsertRequest = UpsertReq.builder()
                .data(Collections.singletonList(data))
                .collectionName(MetadataCollectionInitializer.METADATA_COLLECTION_NAME)
                .build();

        milvusClient.upsert(upsertRequest);
    }

    /**
     * 工具方法：文本分块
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

    /**
     * 工具方法：清理Markdown代码块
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
     * 工具方法：截断文本
     */
    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }

    /**
     * 验证EPUB文件路径安全
     *
     * @param epubPath EPUB文件路径
     * @return 验证后的File对象
     * @throws IllegalArgumentException 路径不合法
     * @throws FileNotFoundException 文件不存在
     */
    private File validateEpubPath(String epubPath) throws FileNotFoundException {
        if (epubPath == null || epubPath.trim().isEmpty()) {
            throw new IllegalArgumentException("EPUB路径不能为空");
        }

        // 规范化路径，防止路径遍历
        Path path = Paths.get(epubPath).normalize();
        File file = path.toFile();

        // 检查文件是否存在
        if (!file.exists()) {
            throw new FileNotFoundException("文件不存在: " + epubPath);
        }

        // 检查是否为文件
        if (!file.isFile()) {
            throw new IllegalArgumentException("路径不是文件: " + epubPath);
        }

        // 检查文件扩展名
        String fileName = file.getName().toLowerCase();
        boolean hasValidExtension = ALLOWED_EXTENSIONS.stream()
                .anyMatch(fileName::endsWith);
        if (!hasValidExtension) {
            throw new IllegalArgumentException("只允许EPUB文件，当前文件: " + fileName);
        }

        // 检查文件大小
        if (file.length() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException(
                    String.format("文件大小超过限制(%dMB): %s", MAX_FILE_SIZE / (1024 * 1024), epubPath));
        }

        // 检查路径是否包含危险的遍历模式
        String normalizedPath = path.toString();
        if (normalizedPath.contains("..") || normalizedPath.contains("~")) {
            throw new SecurityException("非法文件路径，包含危险字符: " + epubPath);
        }

        log.debug("路径验证通过: {}", normalizedPath);
        return file;
    }

    /**
     * 工具方法：文件名清理
     */
    private String sanitizeFilename(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5]", "_");
    }

    /**
     * 工具方法：生成实体ID
     */
    private String generateEntityId(String type, int counter) {
        EntityTypeEnum enumType = EntityTypeEnum.fromLabel(type);
        if (enumType != null) {
            return String.format("%s_%03d", enumType.getLabel().toUpperCase(), counter);
        }
        return String.format("ENTITY_%03d", counter);
    }

    // ========== 内部类 ==========

    @Data
    public static class ScanReport {
        private String bookUuid;
        private String bookName;
        private boolean success;
        private String errorMessage;
        private int totalChapters;
        private int processedChapters;
        private int failedChapters;
        private int extractedEntities;
        private int builtEvents;
        private long durationMs;
        private List<EntityMention> allEntityMentions = new ArrayList<>();

        public ScanReport(String bookUuid, String bookName) {
            this.bookUuid = bookUuid;
            this.bookName = bookName;
        }

        public void incrementProcessedChapters() {
            this.processedChapters++;
        }

        public void incrementFailedChapters() {
            this.failedChapters++;
        }

        public void addEntityMentions(List<EntityMention> mentions) {
            this.allEntityMentions.addAll(mentions);
        }
    }

    @Data
    public static class ChapterMetadata {
        private String chapterTitle;
        private String category;
        private Integer chapterNumber;
        private Integer contentLength;
        private Integer wordCount;
        private String sceneType;
        private String chapterSummary;
    }
}
