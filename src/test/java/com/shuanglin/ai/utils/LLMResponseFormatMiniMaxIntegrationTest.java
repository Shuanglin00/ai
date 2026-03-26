package com.shuanglin.ai.utils;

import com.google.gson.JsonObject;
import com.shuanglin.ai.langchain4j.assistant.MiniMaxAssistant;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * LLMResponseFormat MiniMax API 集成测试
 * <p>
 * 调用实际的 MiniMax API 来测试输出格式化功能
 * </p>
 *
 * <h3>运行条件</h3>
 * <ul>
 *     <li>配置了有效的 MINIMAX_API_KEY</li>
 *     <li>网络可以访问 MiniMax API</li>
 * </ul>
 *
 * <h3>运行方式</h3>
 * <pre>
 * mvn test -pl ai -Dtest=LLMResponseFormatMiniMaxIntegrationTest
 * </pre>
 *
 * @author Shuanglin
 */
@Slf4j
@SpringBootTest
@ActiveProfiles("local")
public class LLMResponseFormatMiniMaxIntegrationTest {

    @Autowired(required = false)
    private MiniMaxAssistant miniMaxAssistant;

    private static final long TEST_TIMEOUT_MS = 30000; // 30秒超时

    /**
     * 检查 MiniMax 是否配置
     */
    @BeforeEach
    void checkMiniMaxAvailable() {
        assumeTrue(miniMaxAssistant != null, "MiniMaxAssistant 未配置，跳过测试");
    }

    /**
     * 测试 MiniMax 基础聊天
     */
    @Test
    void testMiniMaxChat() {
        String message = "请简要介绍小说《斗破苍穹》的主角萧炎";

        log.info("开始调用 MiniMaxAssistant.chat...");
        long startTime = System.currentTimeMillis();

        String rawResponse = miniMaxAssistant.chat(new JsonObject(), message);

        long duration = System.currentTimeMillis() - startTime;
        log.info("MiniMax API 调用完成，耗时: {}ms", duration);
        log.info("原始响应前 500 字符:\n{}",
                rawResponse.substring(0, Math.min(rawResponse.length(), 500)));

        // 验证响应
        assertNotNull(rawResponse, "响应不应为空");
        assertFalse(rawResponse.trim().isEmpty(), "响应不应为空字符串");

        // 格式化响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        if (formatted.hasThinking()) {
            log.info("  - 思考内容:\n{}", formatted.getThinking());
        }
        log.info("  - 清理后内容长度: {}", formatted.getAnswer().length());

        assertTrue(duration < TEST_TIMEOUT_MS, "API 调用应在超时时间内完成");
    }

    /**
     * 测试 MiniMax 对结构化输出的处理
     */
    @Test
    void testMiniMaxStructuredOutput() {
        String message = """
            请分析以下文本中的实体，并以 JSON 格式返回：

            文本：纳兰嫣然是云岚宗的弟子，她来到萧家退婚。

            要求返回格式：
            {
              "entities": [
                {"name": "实体名", "type": "实体类型"}
              ]
            }
            """;

        log.info("开始调用 MiniMaxAssistant 获取结构化输出...");
        long startTime = System.currentTimeMillis();

        String rawResponse = miniMaxAssistant.chat(new JsonObject(), message);

        long duration = System.currentTimeMillis() - startTime;
        log.info("MiniMax API 调用完成，耗时: {}ms", duration);
        log.info("原始响应:\n{}", rawResponse);

        // 格式化响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - JSON 内容:\n{}", formatted.getJsonContent());

        // 验证
        assertNotNull(formatted.getAnswer(), "Answer 不应为空");

        assertTrue(duration < TEST_TIMEOUT_MS, "API 调用应在超时时间内完成");
    }

    /**
     * 测试格式化工具处理 MiniMax 的实际响应
     */
    @Test
    void testFormatMiniMaxRealResponse() {
        // 模拟 MiniMax 可能返回的响应（可能包含 thinking 标签）
        String mockMiniMaxResponse = """
            <thinking>
            用户要求分析文本中的实体。文本是："纳兰嫣然是云岚宗的弟子，她来到萧家退婚。"

            让我识别实体：
            1. 纳兰嫣然 - 人物，云岚宗弟子
            2. 云岚宗 - 组织/宗门
            3. 萧家 - 家族/组织

            需要以指定的 JSON 格式返回。
            </thinking>

            ```json
            {
              "entities": [
                {
                  "name": "纳兰嫣然",
                  "type": "CHARACTER"
                },
                {
                  "name": "云岚宗",
                  "type": "ORGANIZATION"
                },
                {
                  "name": "萧家",
                  "type": "ORGANIZATION"
                }
              ]
            }
            ```
            """;

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockMiniMaxResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - Answer 长度: {}", formatted.getAnswer().length());
        log.info("  - JSON 内容长度: {}", formatted.getJsonContent().length());

        // 验证
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("纳兰嫣然"), "thinking 应包含纳兰嫣然");

        assertFalse(formatted.getJsonContent().isEmpty(), "应该提取到 JSON 内容");
        assertTrue(formatted.getJsonContent().contains("entities"), "JSON 应包含 entities 字段");

        log.info("思考内容:\n{}", formatted.getThinking());
        log.info("JSON 内容:\n{}", formatted.getJsonContent());
    }
}
