package com.shuanglin.ai.novel.service.processor;

import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.shuanglin.ai.novel.util.CypherSecurityValidator;

/**
 * 事件提取处理器
 * <p>
 * 负责从章节内容中提取事件并生成 Neo4j Cypher 语句
 * </p>
 */
@Slf4j
@Component
public class EventExtractionProcessor implements KnowledgeProcessor {

    private static final int CONTEXT_TRUNCATE_LENGTH = 2000;

    private final Driver neo4jDriver;
    private final CypherSecurityValidator cypherSecurityValidator;

    @Autowired
    public EventExtractionProcessor(Driver neo4jDriver, CypherSecurityValidator cypherSecurityValidator) {
        this.neo4jDriver = neo4jDriver;
        this.cypherSecurityValidator = cypherSecurityValidator;
    }

    @Override
    public String getName() {
        return "eventExtraction";
    }

    @Override
    public ProcessingResult process(ProcessingContext context) {
        long startTime = System.currentTimeMillis();

        try {
            String cypher = extractEventsCypher(context);

            if (cypher != null && !cypher.trim().isEmpty()) {
                executeCypher(cypher);

                long duration = System.currentTimeMillis() - startTime;

                ProcessingResult result = ProcessingResult.success(cypher);
                result.setDurationMs(duration);
                return result;
            } else {
                return ProcessingResult.success("");
            }

        } catch (Exception e) {
            log.error("事件提取失败：第{}章 {}", context.getChapterIndex(), e.getMessage());
            return ProcessingResult.failure(e.getMessage());
        }
    }

    /**
     * 提取事件 Cypher
     */
    private String extractEventsCypher(ProcessingContext context) {
        String chapterText = context.getContent();
        String lastContext = context.getPreviousContext() != null ? context.getPreviousContext() : "";
        String nextContext = context.getNextContext() != null ? context.getNextContext() : "";
        String chapterTitle = context.getChapterTitle();
        int chapterIndex = context.getChapterIndex();
        String entityRegistryJson = context.getEntityRegistryJson();
        String bookUuid = context.getBookUuid();

        String prompt = String.format("""
                ## 任务
                请分析当前章节内容，提取关键事件并生成 Neo4j Cypher 语句。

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
                1. 使用 MERGE 保证幂等性
                2. Event 节点必须包含：uuid, bookUuid, chapterIndex, eventType, description, source
                3. Entity 节点使用双标签，如:Entity:Character
                4. 必须关联到已有实体（使用 entityId）
                5. State 节点记录实体状态变化
                6. **禁止输出 Markdown 代码块，直接返回 Cypher 语句**
                7. 如当前章无新事件，返回空字符串
                """,
                chapterTitle, chapterIndex, bookUuid,
                entityRegistryJson,
                truncate(lastContext, CONTEXT_TRUNCATE_LENGTH),
                chapterText,
                truncate(nextContext, CONTEXT_TRUNCATE_LENGTH)
        );

        // TODO: 调用 LLM 生成 Cypher
        return "";
    }

    /**
     * 执行 Cypher 语句（带安全验证）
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
        try (Session session = neo4jDriver.session()) {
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
            log.error("Cypher 执行失败", e);
            throw e;
        }
    }

    /**
     * 截断文本
     */
    private String truncate(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength);
    }
}
