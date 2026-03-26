package com.shuanglin.ai.utils;

import com.shuanglin.ai.langchain4j.assistant.KimiAssistant;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.HttpURLConnection;
import java.net.URL;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * LLMResponseFormat Kimi API 集成测试
 * <p>
 * 调用实际的 Kimi API (Moonshot AI) 来测试输出格式化功能
 * </p>
 *
 * <h3>运行条件</h3>
 * <ul>
 *     <li>配置了有效的 KIMI_API_KEY</li>
 *     <li>网络可以访问 Moonshot API (https://api.moonshot.cn)</li>
 * </ul>
 *
 * <h3>运行方式</h3>
 * <pre>
 * mvn test -pl ai -Dtest=LLMResponseFormatKimiIntegrationTest
 * </pre>
 *
 * @author Shuanglin
 */
@Slf4j
@SpringBootTest
@ActiveProfiles("local")
public class LLMResponseFormatKimiIntegrationTest {

    @Autowired
    private KimiAssistant kimiAssistant;

    private static final String KIMI_API_URL = "https://api.moonshot.cn/v1/models";
    private static final long TEST_TIMEOUT_MS = 30000; // 30秒超时

    /**
     * 检查 Kimi API 是否可用
     */
    @BeforeEach
    void checkKimiAvailable() {
        // 简单检查：如果注入了 kimiAssistant 就假设配置正确
        assumeTrue(kimiAssistant != null, "KimiAssistant 未配置，跳过测试");
    }

    /**
     * 测试 Kimi 基础聊天 - 验证 thinking 标签处理
     */
    @Test
    void testKimiChat_withThinking() {
        String message = """
            请分析以下小说段落中的实体：
            萧炎站在云岚宗的山门前，目光坚定地望着前方。
            请以 JSON 格式返回识别的实体列表。
            """;

        log.info("开始调用 KimiAssistant.chat...");
        long startTime = System.currentTimeMillis();

        // 调用 Kimi API
        String rawResponse = kimiAssistant.chat(message);

        long duration = System.currentTimeMillis() - startTime;
        log.info("Kimi API 调用完成，耗时: {}ms", duration);
        log.info("原始响应:\n{}", rawResponse);

        // 验证响应
        assertNotNull(rawResponse, "响应不应为空");
        assertFalse(rawResponse.trim().isEmpty(), "响应不应为空字符串");

        // 使用格式化工具处理响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        if (formatted.hasThinking()) {
            log.info("  - 思考内容:\n{}", formatted.getThinking());
        }
        log.info("  - Answer 长度: {}", formatted.getAnswer() != null ? formatted.getAnswer().length() : 0);

        // 验证基本结构
        assertNotNull(formatted.getAnswer(), "Answer 不应为空");

        assertTrue(duration < TEST_TIMEOUT_MS, "API 调用应在超时时间内完成");
    }

    /**
     * 测试 Kimi 使用 System Prompt 的聊天
     */
    @Test
    void testKimiChatWithContext() {
        String message = "请解释云岚宗在小说中的作用和地位";

        log.info("开始调用 KimiAssistant.chatWithContext...");
        long startTime = System.currentTimeMillis();

        String rawResponse = kimiAssistant.chatWithContext(message);

        long duration = System.currentTimeMillis() - startTime;
        log.info("Kimi API 调用完成，耗时: {}ms", duration);
        log.info("原始响应前 500 字符:\n{}",
                rawResponse.substring(0, Math.min(rawResponse.length(), 500)));

        // 验证响应
        assertNotNull(rawResponse, "响应不应为空");
        assertFalse(rawResponse.trim().isEmpty(), "响应不应为空字符串");

        // 格式化响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - 清理后内容长度: {}", formatted.getAnswer().length());

        assertTrue(duration < TEST_TIMEOUT_MS, "API 调用应在超时时间内完成");
    }

    /**
     * 测试 Kimi 对 JSON 格式的输出
     */
    @Test
    void testKimiJsonOutput() {
        String message = """
            请从以下文本中提取实体，并以 JSON 数组格式返回：

            文本：萧炎和萧薰儿一起走进云岚宗大殿。

            要求：
            1. 返回 JSON 数组格式
            2. 每个实体包含 name 和 type 字段
            3. type 可以是：CHARACTER, LOCATION, ORGANIZATION
            """;

        log.info("开始调用 KimiAssistant 获取 JSON 输出...");
        long startTime = System.currentTimeMillis();

        String rawResponse = kimiAssistant.chat(message);

        long duration = System.currentTimeMillis() - startTime;
        log.info("Kimi API 调用完成，耗时: {}ms", duration);
        log.info("原始响应:\n{}", rawResponse);

        // 格式化响应
        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - JSON 内容:\n{}", formatted.getJsonContent());

        // 验证 JSON 提取
        if (!formatted.getJsonContent().isEmpty()) {
            String json = formatted.getJsonContent();
            assertTrue(json.startsWith("[") || json.startsWith("{"),
                    "提取的 JSON 应该以 [ 或 { 开头");
        }

        assertTrue(duration < TEST_TIMEOUT_MS, "API 调用应在超时时间内完成");
    }

    /**
     * 测试格式化工具处理 Kimi 的实际响应（模拟真实响应格式）
     */
    @Test
    void testFormatKimiRealResponse() {
        // 模拟 Kimi 可能返回的带 thinking 标签的响应
        String mockKimiResponse = """
            <thinking>
            用户要求分析小说段落中的实体。让我仔细分析：

            1. 文本内容："萧炎站在云岚宗的山门前，目光坚定地望着前方。"
            2. 识别人物：萧炎（主角）
            3. 识别地点：云岚宗（宗门）、山门（地点）
            4. 其他实体：无

            需要以 JSON 格式返回，包含 name 和 type 字段。
            </thinking>

            根据文本分析，识别到的实体如下：

            ```json
            [
              {
                "name": "萧炎",
                "type": "CHARACTER",
                "description": "主角，站在山门前"
              },
              {
                "name": "云岚宗",
                "type": "ORGANIZATION",
                "description": "宗门势力"
              },
              {
                "name": "山门",
                "type": "LOCATION",
                "description": "云岚宗的山门"
              }
            ]
            ```
            """;

        LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(mockKimiResponse);

        log.info("格式化结果:");
        log.info("  - 是否有思考内容: {}", formatted.hasThinking());
        log.info("  - Answer 长度: {}", formatted.getAnswer().length());
        log.info("  - JSON 内容长度: {}", formatted.getJsonContent().length());

        // 验证思考内容
        assertTrue(formatted.hasThinking(), "应该提取到 thinking 内容");
        assertTrue(formatted.getThinking().contains("萧炎"), "thinking 应包含萧炎");
        assertTrue(formatted.getThinking().contains("云岚宗"), "thinking 应包含云岚宗");

        // 验证 JSON 提取
        assertFalse(formatted.getJsonContent().isEmpty(), "应该提取到 JSON 内容");
        assertTrue(formatted.getJsonContent().contains("name"), "JSON 应包含 name 字段");
        assertTrue(formatted.getJsonContent().contains("CHARACTER"), "JSON 应包含 CHARACTER 类型");
        assertTrue(formatted.getJsonContent().contains("ORGANIZATION"), "JSON 应包含 ORGANIZATION 类型");

        log.info("思考内容预览:\n{}", formatted.getThinking().substring(0,
                Math.min(formatted.getThinking().length(), 300)));
        log.info("JSON 内容:\n{}", formatted.getJsonContent());
    }
}
