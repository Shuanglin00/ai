package com.shuanglin.ai.rag.entity;

import com.shuanglin.ai.rag.config.RagProperties;
import com.shuanglin.ai.rag.document.reader.DocumentReader;
import com.shuanglin.ai.rag.document.reader.TxtReader;
import com.shuanglin.ai.rag.model.EntityScanOptions;
import com.shuanglin.ai.rag.model.EntityScanResult;
import com.shuanglin.ai.rag.model.ExtractedEntity;
import com.shuanglin.ai.unified.service.UnifiedStorageService;
import com.shuanglin.dao.unified.entity.UnifiedContentEntity;
import com.shuanglin.dao.unified.enums.CategoryLevel1;
import com.shuanglin.dao.unified.enums.CategoryLevel2;
import com.shuanglin.dao.unified.enums.CategoryLevel3;
import com.shuanglin.dao.unified.enums.ContentType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class EntityScanService {

    @Autowired
    private EntityExtractor entityExtractor;

    @Autowired
    private UnifiedStorageService storageService;

    @Autowired
    private RagProperties ragProperties;

    private final List<DocumentReader> readers = new ArrayList<>();

    public EntityScanService() {
        readers.add(new TxtReader());
    }

    /**
     * 扫描文档提取实体
     */
    public EntityScanResult scanEntities(File file, EntityScanOptions options) {
        long startTime = System.currentTimeMillis();
        String taskId = generateTaskId();

        try {
            log.info("[{}] Starting entity scan: {}", taskId, file.getName());

            // 1. 读取文档
            String content = readDocument(file);
            if (content == null || content.isEmpty()) {
                return EntityScanResult.builder()
                        .taskId(taskId)
                        .sourceFile(file.getName())
                        .success(false)
                        .errorMessage("Empty document")
                        .durationMs(System.currentTimeMillis() - startTime)
                        .build();
            }

            // 2. 第一遍：粗提取
            List<ExtractedEntity> coarseEntities = entityExtractor.coarseExtract(content);
            log.info("[{}] Coarse extraction found {} entities", taskId, coarseEntities.size());

            // 3. 第二遍：精细核对
            List<ExtractedEntity> refinedEntities = new ArrayList<>();
            for (ExtractedEntity candidate : coarseEntities) {
                ExtractedEntity refined = entityExtractor.refineEntity(candidate, content);
                refinedEntities.add(refined);
            }
            log.info("[{}] Refined {} entities", taskId, refinedEntities.size());

            // 4. 去重
            List<ExtractedEntity> uniqueEntities = deduplicateEntities(refinedEntities);

            // 5. 保存到统一存储
            List<String> entityIds = saveEntities(uniqueEntities, file.getName(), options);

            long duration = System.currentTimeMillis() - startTime;
            log.info("[{}] Entity scan completed: {} entities in {}ms", taskId, entityIds.size(), duration);

            return EntityScanResult.builder()
                    .taskId(taskId)
                    .sourceFile(file.getName())
                    .totalEntities(uniqueEntities.size())
                    .successCount(entityIds.size())
                    .failureCount(uniqueEntities.size() - entityIds.size())
                    .entityIds(entityIds)
                    .entities(uniqueEntities)
                    .durationMs(duration)
                    .success(true)
                    .build();

        } catch (Exception e) {
            log.error("[{}] Entity scan failed: {}", taskId, e.getMessage(), e);
            return EntityScanResult.builder()
                    .taskId(taskId)
                    .sourceFile(file.getName())
                    .success(false)
                    .errorMessage(e.getMessage())
                    .durationMs(System.currentTimeMillis() - startTime)
                    .build();
        }
    }

    /**
     * 读取文档
     */
    private String readDocument(File file) throws IOException {
        for (DocumentReader reader : readers) {
            if (reader.supports(file)) {
                return reader.read(file);
            }
        }
        throw new IOException("No reader found for file: " + file.getName());
    }

    /**
     * 去重实体
     */
    private List<ExtractedEntity> deduplicateEntities(List<ExtractedEntity> entities) {
        Map<String, ExtractedEntity> uniqueMap = new HashMap<>();
        for (ExtractedEntity entity : entities) {
            String key = entity.getName().toLowerCase();
            if (!uniqueMap.containsKey(key)) {
                uniqueMap.put(key, entity);
            }
        }
        return new ArrayList<>(uniqueMap.values());
    }

    /**
     * 保存实体到统一存储
     */
    private List<String> saveEntities(List<ExtractedEntity> entities, String sourceFile, EntityScanOptions options) {
        List<String> ids = new ArrayList<>();
        String businessCode = options.getBusinessCodePrefix() + ":" + sanitizeFilename(sourceFile);

        for (ExtractedEntity entity : entities) {
            try {
                ContentType contentType = mapEntityType(entity.getType());

                UnifiedContentEntity unifiedEntity = UnifiedContentEntity.builder()
                        .contentType(contentType.getCode())
                        .title(entity.getName())
                        .content(entity.getDescription())
                        .categoryLevel1(CategoryLevel1.NOVEL.getCode())
                        .categoryLevel2(mapEntityTypeToCategoryLevel2(entity.getType()).getCode())
                        .categoryLevel3(mapToCategoryLevel3(entity.getType()))
                        .businessCode(businessCode)
                        .metadata(Map.of(
                                "entityType", entity.getType(),
                                "aliases", entity.getAliases(),
                                "attributes", entity.getAttributes(),
                                "sourceFile", sourceFile
                        ))
                        .build();

                UnifiedContentEntity saved = storageService.saveWithVector(
                        unifiedEntity,
                        options.getExtractionModel()
                );
                ids.add(saved.getId());

            } catch (Exception e) {
                log.error("Failed to save entity {}: {}", entity.getName(), e.getMessage());
            }
        }

        return ids;
    }

    /**
     * 映射实体类型到ContentType
     */
    private ContentType mapEntityType(String type) {
        return switch (type.toUpperCase()) {
            case "CHARACTER" -> ContentType.ENTITY_CHARACTER;
            case "LOCATION" -> ContentType.ENTITY_LOCATION;
            case "ORGANIZATION" -> ContentType.ENTITY_ORGANIZATION;
            case "ITEM" -> ContentType.ENTITY_ITEM;
            case "SKILL" -> ContentType.ENTITY_SKILL;
            default -> ContentType.ENTITY_CHARACTER;
        };
    }

    /**
     * 映射实体类型到CategoryLevel2
     */
    private CategoryLevel2 mapEntityTypeToCategoryLevel2(String type) {
        return switch (type.toUpperCase()) {
            case "CHARACTER" -> CategoryLevel2.CHARACTER;
            case "LOCATION" -> CategoryLevel2.LOCATION;
            case "ORGANIZATION" -> CategoryLevel2.ORGANIZATION;
            case "ITEM" -> CategoryLevel2.ITEM;
            case "SKILL" -> CategoryLevel2.SKILL;
            default -> CategoryLevel2.CHARACTER;
        };
    }

    /**
     * 映射到CategoryLevel3
     */
    private String mapToCategoryLevel3(String type) {
        return CategoryLevel3.OTHER.getCode();
    }

    private String generateTaskId() {
        return "entity-" + System.currentTimeMillis();
    }

    private String sanitizeFilename(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5]", "_");
    }
}
