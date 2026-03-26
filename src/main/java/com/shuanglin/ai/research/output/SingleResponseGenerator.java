package com.shuanglin.ai.research.output;

import com.google.gson.JsonObject;
import com.shuanglin.ai.langchain4j.assistant.GeminiAssistant;
import com.shuanglin.ai.langchain4j.assistant.MiniMaxAssistant;
import com.shuanglin.ai.langchain4j.assistant.OllamaAssistant;
import com.shuanglin.ai.research.model.ResearchOptions;
import com.shuanglin.ai.research.model.ResearchResult;
import com.shuanglin.ai.research.model.SearchResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 单次回答生成器
 * 一次性生成完整答案
 */
@Slf4j
@Component
public class SingleResponseGenerator implements OutputGenerator {

    @Autowired
    @Qualifier("ollamaAssistant")
    private OllamaAssistant ollamaAssistant;

    @Autowired
    @Qualifier("geminiAssistant")
    private GeminiAssistant geminiAssistant;

    @Autowired
    @Qualifier("miniMaxAssistant")
    private MiniMaxAssistant miniMaxAssistant;

    // 可以通过配置选择使用的AI模型
    @Qualifier("aiAssistant")
    private Object aiAssistant;

    @Override
    public String generate(ResearchResult result, ResearchOptions options) {
        log.info("开始生成单次回答");

        if (result == null || result.getSearchResults() == null || result.getSearchResults().isEmpty()) {
            return "抱歉，没有找到相关信息来回答您的问题。";
        }

        // 1. 构建上下文
        String context = buildContext(result.getSearchResults());

        // 2. 构建Prompt
        String prompt = buildPrompt(result.getQuery(), context);

        // 3. 调用LLM生成答案
        String answer = invokeLLM(prompt);

        log.info("单次回答生成完成");
        return answer;
    }

    /**
     * 构建搜索上下文
     */
    private String buildContext(List<SearchResult> results) {
        StringBuilder context = new StringBuilder();

        // 按数据源分组
        List<SearchResult> kgResults = results.stream()
                .filter(r -> r.getDataSource() == com.shuanglin.ai.research.model.SearchStep.DataSource.NEO4J)
                .collect(Collectors.toList());

        List<SearchResult> vectorResults = results.stream()
                .filter(r -> r.getDataSource() == com.shuanglin.ai.research.model.SearchStep.DataSource.MILVUS)
                .collect(Collectors.toList());

        List<SearchResult> textResults = results.stream()
                .filter(r -> r.getDataSource() == com.shuanglin.ai.research.model.SearchStep.DataSource.MONGODB)
                .collect(Collectors.toList());

        // 添加知识图谱结果
        if (!kgResults.isEmpty()) {
            context.append("【知识图谱信息】\n");
            for (SearchResult r : kgResults) {
                if (r.getContent() != null && !r.getContent().isEmpty()) {
                    context.append(r.getContent()).append("\n");
                }
            }
            context.append("\n");
        }

        // 添加向量检索结果
        if (!vectorResults.isEmpty()) {
            context.append("【语义检索信息】\n");
            for (SearchResult r : vectorResults) {
                if (r.getContent() != null && !r.getContent().isEmpty()) {
                    context.append(r.getContent()).append("\n");
                }
            }
            context.append("\n");
        }

        // 添加原文结果
        if (!textResults.isEmpty()) {
            context.append("【原文内容】\n");
            for (SearchResult r : textResults) {
                if (r.getContent() != null && !r.getContent().isEmpty()) {
                    context.append(r.getContent()).append("\n");
                }
            }
        }

        return context.toString();
    }

    /**
     * 构建Prompt
     */
    private String buildPrompt(String query, String context) {
        return String.format("""
                你是一个专业的知识问答助手。请根据以下提供的上下文信息回答用户的问题。

                要求：
                1. 只根据提供的上下文信息回答，不要添加额外的信息
                2. 如果上下文中没有相关信息，请明确说明"抱歉，我无法从提供的信息中找到答案"
                3. 回答要简洁明了，直接回答用户的问题

                用户问题：%s

                上下文信息：
                %s

                请给出回答：
                """, query, context);
    }

    /**
     * 调用LLM生成答案
     */
    private String invokeLLM(String prompt) {
        JsonObject params = new JsonObject();
        try {
            // 这里使用Ollama作为默认，可以根据配置切换
            String response = ollamaAssistant.chat(params, prompt);
            return response != null ? response : "生成答案时出现错误";
        } catch (Exception e) {
            log.error("LLM调用失败，尝试备用模型", e);
            try {
                // 尝试备用模型
                JsonObject geminiParams = new JsonObject();
                String response = geminiAssistant.chat(geminiParams, prompt);
                return response != null ? response : "抱歉，生成答案时出现错误";
            } catch (Exception e2) {
                log.error("备用模型也失败", e2);
                return "抱歉，生成答案时出现错误，请稍后再试";
            }
        }
    }
}
