package com.shuanglin.ai.novel.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.ai.langchain4j.assistant.NovelAssistant;
import com.shuanglin.ai.utils.LLMResponseFormat;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * NovelAssistant 服务包装器
 * <p>
 * 对 NovelAssistant 的所有方法进行包装，统一处理 LLM 输出格式化：
 * 1. 自动提取 <thinking> 标签中的思考内容
 * 2. 自动清理 Markdown 代码块
 * 3. 自动解析 JSON 响应
 * </p>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * // 注入服务
 * @Autowired
 * private NovelAssistantService novelAssistantService;
 *
 * // 调用方法，自动获得格式化后的响应
 * FormattedResult<List<Entity>> result = novelAssistantService.extractGlobalEntities(text);
 *
 * // 获取思考内容
 * String thinking = result.getThinking();
 *
 * // 获取解析后的数据
 * List<Entity> entities = result.getData();
 * }</pre>
 *
 * @author Shuanglin
 */
@Slf4j
@Service
public class NovelAssistantService {

    @Autowired
    private NovelAssistant novelAssistant;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 全局实体提取（阶段一）- 格式化版本
     *
     * @param textChunk 全书文本片段
     * @return 格式化后的实体列表响应
     */
    public FormattedResult<List<Map<String, Object>>> extractGlobalEntities(String textChunk) {
        log.debug("开始全局实体提取，文本长度: {}", textChunk != null ? textChunk.length() : 0);

        try {
            String rawResponse = novelAssistant.extractGlobalEntities(textChunk);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            // 解析 JSON
            String jsonContent = formatted.getEffectiveJson();
            List<Map<String, Object>> entities = objectMapper.readValue(
                    jsonContent,
                    new TypeReference<List<Map<String, Object>>>() {}
            );

            log.debug("实体提取完成，共 {} 个实体，思考内容长度: {}",
                    entities.size(),
                    formatted.getThinking() != null ? formatted.getThinking().length() : 0);

            return new FormattedResult<>(formatted.getThinking(), entities, rawResponse);

        } catch (Exception e) {
            log.error("实体提取失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 全局实体提取 - 仅返回实体列表（简化版）
     */
    public List<Map<String, Object>> extractGlobalEntitiesSimple(String textChunk) {
        FormattedResult<List<Map<String, Object>>> result = extractGlobalEntities(textChunk);
        return result.getData();
    }

    /**
     * 句子级内容分解（阶段二）- 格式化版本
     *
     * @param chapterText    章节文本
     * @param entityRegistry 实体注册表JSON
     * @return 格式化后的句子单元列表
     */
    public FormattedResult<List<Map<String, Object>>> decomposeSentences(String chapterText, String entityRegistry) {
        log.debug("开始句子级内容分解，章节文本长度: {}", chapterText != null ? chapterText.length() : 0);

        try {
            String rawResponse = novelAssistant.decomposeSentences(chapterText, entityRegistry);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            // 解析 JSON
            String jsonContent = formatted.getEffectiveJson();
            List<Map<String, Object>> sentences = objectMapper.readValue(
                    jsonContent,
                    new TypeReference<List<Map<String, Object>>>() {}
            );

            log.debug("句子分解完成，共 {} 个句子", sentences.size());

            return new FormattedResult<>(formatted.getThinking(), sentences, rawResponse);

        } catch (Exception e) {
            log.error("句子分解失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 实体一致性验证（阶段三）- 格式化版本
     *
     * @param entityList  实体列表JSON
     * @param contextText 上下文文本片段
     * @return 格式化后的验证结果
     */
    public FormattedResult<List<Map<String, Object>>> verifyEntities(String entityList, String contextText) {
        log.debug("开始实体一致性验证");

        try {
            String rawResponse = novelAssistant.verifyEntities(entityList, contextText);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            String jsonContent = formatted.getEffectiveJson();
            List<Map<String, Object>> results = objectMapper.readValue(
                    jsonContent,
                    new TypeReference<List<Map<String, Object>>>() {}
            );

            return new FormattedResult<>(formatted.getThinking(), results, rawResponse);

        } catch (Exception e) {
            log.error("实体验证失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 事件验证（阶段三）- 格式化版本
     *
     * @param eventList      事件列表JSON
     * @param entityRegistry 实体注册表JSON
     * @return 格式化后的验证结果
     */
    public FormattedResult<List<Map<String, Object>>> verifyEvents(String eventList, String entityRegistry) {
        log.debug("开始事件验证");

        try {
            String rawResponse = novelAssistant.verifyEvents(eventList, entityRegistry);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            String jsonContent = formatted.getEffectiveJson();
            List<Map<String, Object>> results = objectMapper.readValue(
                    jsonContent,
                    new TypeReference<List<Map<String, Object>>>() {}
            );

            return new FormattedResult<>(formatted.getThinking(), results, rawResponse);

        } catch (Exception e) {
            log.error("事件验证失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 跨章节实体追踪（阶段三）- 格式化版本
     *
     * @param entityName       实体名称
     * @param chapterTextPairs 章节文本对列表
     * @return 格式化后的追踪结果
     */
    public FormattedResult<Map<String, Object>> trackEntityAcrossChapters(String entityName, String chapterTextPairs) {
        log.debug("开始跨章节实体追踪: {}", entityName);

        try {
            String rawResponse = novelAssistant.trackEntityAcrossChapters(entityName, chapterTextPairs);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            String jsonContent = formatted.getEffectiveJson();
            Map<String, Object> result = objectMapper.readValue(
                    jsonContent,
                    new TypeReference<Map<String, Object>>() {}
            );

            return new FormattedResult<>(formatted.getThinking(), result, rawResponse);

        } catch (Exception e) {
            log.error("实体追踪失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 实体描述生成（阶段四）- 格式化版本
     *
     * @param entityName 实体名称
     * @param entityType 实体类型
     * @param events     实体相关事件JSON
     * @return 格式化后的描述
     */
    public FormattedResult<String> generateEntityDescription(String entityName, String entityType, String events) {
        log.debug("开始生成实体描述: {}", entityName);

        try {
            String rawResponse = novelAssistant.generateEntityDescription(entityName, entityType, events);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            // 描述是纯文本，不需要解析 JSON
            String description = formatted.getEffectiveContent();

            return new FormattedResult<>(formatted.getThinking(), description, rawResponse);

        } catch (Exception e) {
            log.error("描述生成失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 通用 Cypher 生成方法
     *
     * @param userPrompt 用户提示词
     * @return 格式化后的 Cypher 响应
     */
    public FormattedResult<String> generateCypher(String userPrompt) {
        log.debug("开始生成 Cypher，提示词长度: {}", userPrompt != null ? userPrompt.length() : 0);

        try {
            String rawResponse = novelAssistant.generateCypher(userPrompt);
            LLMResponseFormat.FormattedResponse formatted = LLMResponseFormat.formatComplete(rawResponse);

            // Cypher 是纯文本，直接返回清理后的内容
            String cypher = formatted.getEffectiveContent();

            log.debug("Cypher 生成完成，思考内容长度: {}",
                    formatted.getThinking() != null ? formatted.getThinking().length() : 0);

            return new FormattedResult<>(formatted.getThinking(), cypher, rawResponse);

        } catch (Exception e) {
            log.error("Cypher 生成失败", e);
            return FormattedResult.error(e.getMessage());
        }
    }

    /**
     * 通用聊天方法 - 格式化版本
     *
     * @param prompt 提示词
     * @return 格式化后的响应
     */
    public FormattedResult<String> chat(String prompt) {
        log.debug("执行通用聊天，提示词长度: {}", prompt != null ? prompt.length() : 0);

        // NovelAssistant 没有直接的 chat 方法，这里可以通过其他方式实现
        // 或者添加一个通用的 chat 方法到 NovelAssistant
        return FormattedResult.error("NovelAssistant 不支持通用 chat 方法，请使用具体的任务方法");
    }

    // ==================== 内部类 ====================

    /**
     * 格式化结果包装类
     * <p>
     * 包含思考内容、解析后的数据和原始响应
     * </p>
     *
     * @param <T> 数据类型
     */
    @Getter
    public static class FormattedResult<T> {
        private final boolean success;
        private final String thinking;
        private final T data;
        private final String rawResponse;
        private final String errorMessage;

        public FormattedResult(String thinking, T data, String rawResponse) {
            this.success = true;
            this.thinking = thinking;
            this.data = data;
            this.rawResponse = rawResponse;
            this.errorMessage = null;
        }

        private FormattedResult(String errorMessage) {
            this.success = false;
            this.thinking = null;
            this.data = null;
            this.rawResponse = null;
            this.errorMessage = errorMessage;
        }

        public static <T> FormattedResult<T> error(String message) {
            return new FormattedResult<>(message);
        }

        /**
         * 是否有思考内容
         */
        public boolean hasThinking() {
            return thinking != null && !thinking.isEmpty();
        }

        @Override
        public String toString() {
            return "FormattedResult{" +
                    "success=" + success +
                    ", hasThinking=" + hasThinking() +
                    ", data=" + data +
                    ", errorMessage='" + errorMessage + '\'' +
                    '}';
        }
    }
}
