package com.shuanglin.ai.utils;

import lombok.Getter;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM 输出格式化工具类
 * <p>
 * 统一处理大语言模型的输出格式化，包括：
 * 1. 提取 <thinking> 标签中的思考内容
 * 2. 清理 Markdown 代码块
 * 3. 提取 JSON 内容
 * </p>
 *
 * @author Shuanglin
 */
public class LLMResponseFormat {

    // 预编译正则表达式以提高性能
    private static final Pattern THINKING_PATTERN = Pattern.compile("(?s)<thinking>(.*?)</thinking>");
    private static final Pattern MARKDOWN_CODE_BLOCK_PATTERN = Pattern.compile("(?s)```(?:\\w+)?\\s*\\n(.*?)```");
    private static final Pattern JSON_BLOCK_PATTERN = Pattern.compile("(?s)```json\\s*\\n(.*?)```");

    /**
     * 将 LLM 输出的原始字符串拆分为"思考"和"回答"两部分
     * 识别格式：<thinking>这是思考过程</thinking>这是最终回答
     *
     * @param rawResponse 原始响应字符串
     * @return 包含 thinking 和 answer 的响应对象
     */
    public static FormattedResponse format(String rawResponse) {
        if (rawResponse == null || rawResponse.isEmpty()) {
            return new FormattedResponse("", "", "");
        }

        String thinking = "";
        String answer = rawResponse;

        Matcher matcher = THINKING_PATTERN.matcher(rawResponse);
        if (matcher.find()) {
            thinking = matcher.group(1).trim();
            answer = rawResponse.replace(matcher.group(0), "").trim();
        }

        return new FormattedResponse(rawResponse, thinking, answer);
    }

    /**
     * 清理 Markdown 代码块，提取内部内容
     *
     * @param text 包含 Markdown 代码块的文本
     * @return 清理后的内容
     */
    public static String cleanMarkdownCodeBlock(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }

        String cleaned = text.trim();

        // 匹配 ```json ... ``` 或 ``` ... ``` 格式
        Matcher matcher = MARKDOWN_CODE_BLOCK_PATTERN.matcher(cleaned);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }

        // 如果上面的正则没有匹配到，尝试简单清理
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
     * 提取 JSON 内容（从 Markdown 代码块或纯文本中）
     *
     * @param text 可能包含 JSON 的文本
     * @return 提取的 JSON 字符串
     */
    public static String extractJson(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }

        // 首先尝试从 ```json 代码块中提取
        Matcher matcher = JSON_BLOCK_PATTERN.matcher(text);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }

        // 然后尝试从普通代码块中提取
        return cleanMarkdownCodeBlock(text);
    }

    /**
     * 完整的格式化流程：提取 thinking + 清理 Markdown + 提取内容
     * <p>
     * 这是推荐的主要入口方法，用于处理 NovelAssistant 的输出
     *
     * @param rawResponse 原始 LLM 响应
     * @return 格式化后的响应对象
     */
    public static FormattedResponse formatComplete(String rawResponse) {
        // 第一步：提取 thinking 和 answer
        FormattedResponse response = format(rawResponse);

        // 第二步：清理 answer 中的 Markdown 代码块
        String cleanedAnswer = cleanMarkdownCodeBlock(response.getAnswer());

        // 第三步：如果有 JSON，尝试提取
        String jsonContent = extractJson(response.getAnswer());

        return new FormattedResponse(
                rawResponse,
                response.getThinking(),
                cleanedAnswer,
                jsonContent
        );
    }

    /**
     * 格式化响应对象
     */
    @Getter
    public static class FormattedResponse {
        private final String rawResponse;
        private final String thinking;
        private final String answer;
        private final String jsonContent;

        public FormattedResponse(String rawResponse, String thinking, String answer) {
            this(rawResponse, thinking, answer, "");
        }

        public FormattedResponse(String rawResponse, String thinking, String answer, String jsonContent) {
            this.rawResponse = rawResponse;
            this.thinking = thinking;
            this.answer = answer;
            this.jsonContent = jsonContent;
        }

        /**
         * 是否有思考内容
         */
        public boolean hasThinking() {
            return thinking != null && !thinking.isEmpty();
        }

        /**
         * 获取有效的内容（如果 answer 为空，则返回 rawResponse）
         */
        public String getEffectiveContent() {
            if (answer != null && !answer.isEmpty()) {
                return answer;
            }
            return rawResponse;
        }

        /**
         * 获取 JSON 内容（如果有），否则返回 answer
         */
        public String getEffectiveJson() {
            if (jsonContent != null && !jsonContent.isEmpty()) {
                return jsonContent;
            }
            return getEffectiveContent();
        }

        @Override
        public String toString() {
            return "FormattedResponse{" +
                    "hasThinking=" + hasThinking() +
                    ", thinkingLength=" + (thinking != null ? thinking.length() : 0) +
                    ", answerLength=" + (answer != null ? answer.length() : 0) +
                    ", jsonContentLength=" + (jsonContent != null ? jsonContent.length() : 0) +
                    '}';
        }
    }

    // 兼容旧版本的方法
    @Deprecated
    public static LLMResponse formatLegacy(String str) {
        FormattedResponse response = format(str);
        return new LLMResponse(response.getAnswer(), response.getThinking());
    }

    /**
     * @deprecated 使用 FormattedResponse 替代
     */
    @Deprecated
    @Getter
    public static class LLMResponse {
        public String answer;
        public String thinking;

        public LLMResponse(String answer, String thinking) {
            this.answer = answer;
            this.thinking = thinking;
        }

        public LLMResponse() {}

        @Override
        public String toString() {
            return "Thinking: " + thinking + "\nAnswer: " + answer;
        }
    }
}
