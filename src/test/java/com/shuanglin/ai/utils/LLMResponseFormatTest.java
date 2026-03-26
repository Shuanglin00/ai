package com.shuanglin.ai.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LLMResponseFormat 工具类单元测试
 *
 * @author Shuanglin
 */
class LLMResponseFormatTest {

    @Test
    void testFormat_withThinkingTag() {
        String raw = "<thinking>这是思考过程</thinking>这是最终回答";

        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format(raw);

        assertEquals("这是思考过程", result.getThinking());
        assertEquals("这是最终回答", result.getAnswer());
        assertEquals(raw, result.getRawResponse());
    }

    @Test
    void testFormat_withMultilineThinking() {
        String raw = """
            <thinking>
            1. 首先分析问题
            2. 然后思考解决方案
            3. 最后得出结论
            </thinking>
            这是最终回答内容
            """;

        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format(raw);

        assertTrue(result.getThinking().contains("首先分析问题"));
        assertTrue(result.getThinking().contains("然后思考解决方案"));
        assertEquals("这是最终回答内容", result.getAnswer());
    }

    @Test
    void testFormat_withoutThinkingTag() {
        String raw = "这是没有思考过程的直接回答";

        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format(raw);

        assertTrue(result.getThinking().isEmpty());
        assertEquals(raw, result.getAnswer());
    }

    @Test
    void testFormat_withEmptyString() {
        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format("");

        assertTrue(result.getThinking().isEmpty());
        assertTrue(result.getAnswer().isEmpty());
    }

    @Test
    void testFormat_withNull() {
        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format(null);

        assertTrue(result.getThinking().isEmpty());
        assertTrue(result.getAnswer().isEmpty());
    }

    @Test
    void testFormat_withOnlyThinkingTag() {
        String raw = "<thinking>只有思考过程</thinking>";

        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.format(raw);

        assertEquals("只有思考过程", result.getThinking());
        assertTrue(result.getAnswer().isEmpty());
    }

    @Test
    void testCleanMarkdownCodeBlock_withJson() {
        String input = "```json\n{\"key\": \"value\"}\n```";
        String result = LLMResponseFormat.cleanMarkdownCodeBlock(input);
        assertEquals("{\"key\": \"value\"}", result);
    }

    @Test
    void testCleanMarkdownCodeBlock_withPlainCode() {
        String input = "```\ncode content\n```";
        String result = LLMResponseFormat.cleanMarkdownCodeBlock(input);
        assertEquals("code content", result);
    }

    @Test
    void testCleanMarkdownCodeBlock_withJava() {
        String input = "```java\nSystem.out.println();\n```";
        String result = LLMResponseFormat.cleanMarkdownCodeBlock(input);
        assertEquals("System.out.println();", result);
    }

    @Test
    void testCleanMarkdownCodeBlock_withoutCodeBlock() {
        String raw = "普通文本内容";

        String result = LLMResponseFormat.cleanMarkdownCodeBlock(raw);

        assertEquals(raw, result);
    }

    @Test
    void testExtractJson_fromJsonCodeBlock() {
        String raw = """
            <thinking>思考中...</thinking>
            ```json
            {"entities": [{"name": "萧炎", "type": "CHARACTER"}]}
            ```
            """;

        String result = LLMResponseFormat.extractJson(raw);

        assertTrue(result.contains("\"entities\""));
        assertTrue(result.contains("萧炎"));
    }

    @Test
    void testFormatComplete_fullWorkflow() {
        String raw = """
            <thinking>需要提取实体...</thinking>
            ```json
            [{"standardName": "萧炎", "entityType": "CHARACTER"}]
            ```
            """;

        LLMResponseFormat.FormattedResponse result = LLMResponseFormat.formatComplete(raw);

        assertEquals("需要提取实体...", result.getThinking());
        assertTrue(result.getAnswer().contains("萧炎"));
        assertTrue(result.getJsonContent().contains("standardName"));
        assertTrue(result.hasThinking());
    }

    @Test
    void testFormattedResponse_getEffectiveContent() {
        // 当 answer 不为空时，返回 answer
        LLMResponseFormat.FormattedResponse result1 =
                new LLMResponseFormat.FormattedResponse("raw", "thinking", "answer");
        assertEquals("answer", result1.getEffectiveContent());

        // 当 answer 为空时，返回 rawResponse
        LLMResponseFormat.FormattedResponse result2 =
                new LLMResponseFormat.FormattedResponse("raw", "thinking", "");
        assertEquals("raw", result2.getEffectiveContent());
    }

    @Test
    void testFormattedResponse_getEffectiveJson() {
        // 当有 jsonContent 时，返回 jsonContent
        LLMResponseFormat.FormattedResponse result1 =
                new LLMResponseFormat.FormattedResponse("raw", "thinking", "answer", "json");
        assertEquals("json", result1.getEffectiveJson());

        // 当 jsonContent 为空时，返回 effectiveContent
        LLMResponseFormat.FormattedResponse result2 =
                new LLMResponseFormat.FormattedResponse("raw", "thinking", "answer", "");
        assertEquals("answer", result2.getEffectiveJson());
    }

    @Test
    void testFormattedResponse_toString() {
        LLMResponseFormat.FormattedResponse result =
                new LLMResponseFormat.FormattedResponse("raw", "thinking", "answer");

        String str = result.toString();

        assertTrue(str.contains("hasThinking=true"));
        assertTrue(str.contains("answerLength=6"));
    }
}
