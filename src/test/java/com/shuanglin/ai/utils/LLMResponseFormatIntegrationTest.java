package com.shuanglin.ai.utils;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LLMResponseFormat 集成测试 - 真实响应格式化
 * <p>
 * 测试使用 LLMResponseFormat 工具处理实际 API 响应格式
 * 不依赖 Spring Boot 上下文，只测试格式化逻辑
 * </p>
 *
 * @author Shuanglin
 */
@Slf4j
public class LLMResponseFormatIntegrationTest {

    /**
     * 测试实体提取 - 模拟真实 API 响应
     */
    @Test
    void testExtractGlobalEntities_RealAPI() {
        // 模拟实际的 API 响应（带 thinking 标签）
        String mockRealResponse = """
            <thinking>
            1. 首先分析文本中的实体
            2. 识别出人物：萧炎、萧薰儿、云山
            3. 识别出地点：云岚宗
            4. 识别出物品：玄重尺
            5. 根据实体类型分类：
               - 萧炎、萧薰儿、云山 → CHARACTER
               - 云岚宗 → ORGANIZATION
               - 玄重尺 → ITEM
            </thinking>

            ```json
            [
              {
                "standardName": "萧炎",
                "aliases": ["萧家小子"],
                "entityType": "CHARACTER",
                "firstMention": "萧炎站在云岚宗的山门前"
              },
              {
                "standardName": "萧薰儿",
                "aliases": [],
                "entityType": "CHARACTER",
                "firstMention": "他身后的萧薰儿轻声说道"
              },
              {
                "standardName": "云山",
                "aliases": [],
                "entityType": "CHARACTER",
                "firstMention": "云山从宗门内走出"
              },
              {
                "standardName": "云岚宗",
                "aliases": [],
                "entityType": "ORGANIZATION",
                "firstMention": "萧炎站在云岚宗的山门前"
              },
              {
                "standardName": "玄重尺",
                "aliases": [],
                "entityType": "ITEM",
                "firstMention": "萧炎握紧玄重尺"
              }
            ]
            ```
            """;

        log.info("开始测试实体提取格式化...");

        // 使用格式化工具处理响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockRealResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - 思考内容长度: {}", formatted.getThinking() != null ? formatted.getThinking().length() : 0);
        log.info("  - Answer 长度: {}", formatted.getAnswer() != null ? formatted.getAnswer().length() : 0);
        log.info("  - JSON 内容长度: {}", formatted.getJsonContent() != null ? formatted.getJsonContent().length() : 0);

        // 验证思考内容提取
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("首先分析文本中的实体"), "thinking 应包含分析过程");
        assertTrue(formatted.getThinking().contains("萧炎"), "thinking 应提及萧炎");
        assertTrue(formatted.getThinking().contains("CHARACTER"), "thinking 应提及实体类型");

        // 验证 JSON 提取
        assertFalse(formatted.getJsonContent().isEmpty(), "应该提取到 JSON 内容");
        assertTrue(formatted.getJsonContent().contains("standardName"), "JSON 应包含 standardName 字段");
        assertTrue(formatted.getJsonContent().contains("萧炎"), "JSON 应包含萧炎");
        assertTrue(formatted.getJsonContent().contains("萧薰儿"), "JSON 应包含萧薰儿");
        assertTrue(formatted.getJsonContent().contains("云岚宗"), "JSON 应包含云岚宗");

        log.info("思考内容预览:\n{}", formatted.getThinking().substring(0,
                Math.min(formatted.getThinking().length(), 300)));
        log.info("JSON 内容:\n{}", formatted.getJsonContent());
    }

    /**
     * 测试 Cypher 生成 - 模拟真实 API 响应
     */
    @Test
    void testGenerateCypher_RealAPI() {
        // 模拟实际的 Cypher 生成响应
        String mockRealResponse = """
            <thinking>
            1. 分析用户需求：创建小说事件节点
            2. 章节：第1章 陨落的天才
            3. 内容：萧炎从天才变成废物，纳兰嫣然前来退婚
            4. 需要创建 Event 节点
            5. 使用 MERGE 避免重复创建
            6. 属性包括：uuid, bookUuid, chapterIndex, eventType, description
            </thinking>

            ```cypher
            MERGE (e:Event {uuid: "evt-001", bookUuid: "test-book-001", chapterIndex: 1})
            SET e.eventType = "状态变化",
                e.description = "萧炎从天才变成废物，纳兰嫣然前来退婚",
                e.source = "第1章 陨落的天才"
            RETURN e
            ```
            """;

        log.info("开始测试 Cypher 生成格式化...");

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockRealResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - 思考内容:\n{}", formatted.getThinking());

        // 验证思考内容
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("创建 Event 节点"), "thinking 应包含分析");

        // 验证 Cypher 提取
        String cypher = formatted.getAnswer();
        assertTrue(cypher.toUpperCase().contains("MERGE"), "Cypher 应包含 MERGE");
        assertTrue(cypher.contains("Event"), "Cypher 应包含 Event");

        log.info("提取的 Cypher:\n{}", cypher);
    }

    /**
     * 测试实体描述生成 - 模拟真实 API 响应
     */
    @Test
    void testGenerateEntityDescription_RealAPI() {
        // 模拟实际的描述生成响应
        String mockRealResponse = """
            <thinking>
            1. 分析实体信息：萧炎，CHARACTER 类型
            2. 分析相关事件：
               - 退婚事件：纳兰嫣然到萧家退婚，萧炎写下休书
               - 修炼：在魔兽山脉修炼，获得焚决
               - 复仇：三上云岚宗击败云山
            3. 综合信息生成描述
            4. 要求：简洁、信息丰富、100字以内
            </thinking>

            萧炎是《斗破苍穹》的主角，原为萧家天才少年，因药老吸收斗气沦为废物。
            经历纳兰嫣然退婚之辱后，在药老指导下修炼焚决，不断成长。
            最终三上云岚宗击败云山，成为一代强者。
            """;

        log.info("开始测试描述生成格式化...");

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockRealResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - 描述长度: {}", formatted.getAnswer().length());

        // 验证思考内容
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("萧炎"), "thinking 应提及萧炎");

        // 验证描述内容
        String description = formatted.getAnswer();
        assertTrue(description.length() > 10, "描述应该有一定长度");
        assertTrue(description.contains("萧炎"), "描述应包含萧炎");

        log.info("思考内容:\n{}", formatted.getThinking());
        log.info("生成的描述:\n{}", description);
    }

    /**
     * 测试带 thinking 标签的响应格式化
     */
    @Test
    void testFormatRealResponse_withThinkingTag() {
        String mockRealResponse = """
            <thinking>
            1. 首先分析文本中的实体
            2. 识别出人物：萧炎、萧薰儿、云山
            3. 识别出地点：云岚宗
            4. 识别出物品：玄重尺
            5. 根据实体类型分类
            </thinking>

            ```json
            [
              {
                "standardName": "萧炎",
                "aliases": ["萧家小子"],
                "entityType": "CHARACTER",
                "firstMention": "萧炎站在云岚宗的山门前"
              },
              {
                "standardName": "萧薰儿",
                "aliases": [],
                "entityType": "CHARACTER",
                "firstMention": "他身后的萧薰儿轻声说道"
              },
              {
                "standardName": "云山",
                "aliases": [],
                "entityType": "CHARACTER",
                "firstMention": "云山从宗门内走出"
              },
              {
                "standardName": "云岚宗",
                "aliases": [],
                "entityType": "ORGANIZATION",
                "firstMention": "萧炎站在云岚宗的山门前"
              },
              {
                "standardName": "玄重尺",
                "aliases": [],
                "entityType": "ITEM",
                "firstMention": "萧炎握紧玄重尺"
              }
            ]
            ```
            """;

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockRealResponse);

        // 验证思考内容提取
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("首先分析文本中的实体"), "thinking 应包含分析过程");
        assertTrue(formatted.getThinking().contains("萧炎"), "thinking 应提及识别的实体");

        // 验证 JSON 提取
        assertFalse(formatted.getJsonContent().isEmpty(), "应该提取到 JSON 内容");
        assertTrue(formatted.getJsonContent().contains("standardName"), "JSON 应包含 standardName 字段");
        assertTrue(formatted.getJsonContent().contains("萧炎"), "JSON 应包含萧炎");

        log.info("思考内容:\n{}", formatted.getThinking());
        log.info("JSON 内容:\n{}", formatted.getJsonContent());
    }

    /**
     * 测试没有 thinking 标签的实际响应
     */
    @Test
    void testFormatRealResponse_withoutThinkingTag() {
        // 模拟没有 thinking 标签的实际响应
        String mockRealResponse = """
            ```json
            [
              {
                "standardName": "萧炎",
                "entityType": "CHARACTER"
              }
            ]
            ```
            """;

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockRealResponse);

        // 验证没有 thinking 内容
        assertFalse(formatted.hasThinking(), "应该没有 thinking 内容");

        // 但应该能正常提取 JSON
        assertFalse(formatted.getJsonContent().isEmpty(), "应该提取到 JSON 内容");

        log.info("无 thinking 标签的响应处理成功");
        log.info("JSON 内容: {}", formatted.getJsonContent());
    }
}
