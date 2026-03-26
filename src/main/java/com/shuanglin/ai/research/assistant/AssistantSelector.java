package com.shuanglin.ai.research.assistant;

import com.google.gson.JsonObject;
import com.shuanglin.ai.langchain4j.assistant.GeminiAssistant;
import com.shuanglin.ai.langchain4j.assistant.KimiAssistant;
import com.shuanglin.ai.langchain4j.assistant.MiniMaxAssistant;
import com.shuanglin.ai.langchain4j.assistant.OllamaAssistant;
import com.shuanglin.ai.research.config.ResearchTaskConfig;
import com.shuanglin.ai.research.model.StepType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Assistant选择器
 * 根据步骤类型选择对应的LLM Assistant
 */
@Slf4j
@Component
public class AssistantSelector {

    @Autowired
    private OllamaAssistant ollamaAssistant;

    @Autowired
    private GeminiAssistant geminiAssistant;

    @Autowired
    private MiniMaxAssistant miniMaxAssistant;

    @Autowired
    private KimiAssistant kimiAssistant;

    @Autowired
    private ResearchTaskConfig config;

    /**
     * 获取指定步骤类型的Assistant
     *
     * @param stepType 步骤类型
     * @return 对应的Assistant
     */
    public ResearchAssistant getAssistant(StepType stepType) {
        String modelName = getModelNameForStep(stepType);
        return getAssistantByModel(modelName);
    }

    /**
     * 根据模型名称获取Assistant
     *
     * @param modelName 模型名称
     * @return 对应的Assistant
     */
    public ResearchAssistant getAssistantByModel(String modelName) {
        if (modelName == null) {
            modelName = "ollama";
        }

        switch (modelName.toLowerCase()) {
            case "gemini":
                return new GeminiWrapper(geminiAssistant, "gemini");
            case "minimax":
                return new MiniMaxWrapper(miniMaxAssistant, "minimax");
            case "kimi":
                return new KimiWrapper(kimiAssistant, "kimi");
            case "ollama":
            default:
                return new OllamaWrapper(ollamaAssistant, "ollama");
        }
    }

    /**
     * 获取默认Assistant
     *
     * @return 默认Assistant
     */
    public ResearchAssistant getDefaultAssistant() {
        return new OllamaWrapper(ollamaAssistant, "ollama");
    }

    /**
     * 获取步骤对应的模型名称
     */
    private String getModelNameForStep(StepType stepType) {
        if (stepType == null) {
            return config.getStep().getAnswer().getModel();
        }

        return switch (stepType) {
            case READ -> config.getStep().getRead().getModel();
            case THINK -> config.getStep().getThink().getModel();
            case ANSWER -> config.getStep().getAnswer().getModel();
            case SEARCH -> null; // 搜索步骤不使用LLM
        };
    }

    // ========== Wrapper Classes ==========

    @Slf4j
    private static class OllamaWrapper implements ResearchAssistant {
        private final OllamaAssistant assistant;
        private final String modelName;

        public OllamaWrapper(OllamaAssistant assistant, String modelName) {
            this.assistant = assistant;
            this.modelName = modelName;
        }

        @Override
        public String chat(JsonObject params, String prompt) {
            return assistant.chat(params, prompt);
        }

        @Override
        public String getModelName() {
            return modelName;
        }
    }

    @Slf4j
    private static class GeminiWrapper implements ResearchAssistant {
        private final GeminiAssistant assistant;
        private final String modelName;

        public GeminiWrapper(GeminiAssistant assistant, String modelName) {
            this.assistant = assistant;
            this.modelName = modelName;
        }

        @Override
        public String chat(JsonObject params, String prompt) {
            return assistant.chat(params, prompt);
        }

        @Override
        public String getModelName() {
            return modelName;
        }
    }

    @Slf4j
    private static class MiniMaxWrapper implements ResearchAssistant {
        private final MiniMaxAssistant assistant;
        private final String modelName;

        public MiniMaxWrapper(MiniMaxAssistant assistant, String modelName) {
            this.assistant = assistant;
            this.modelName = modelName;
        }

        @Override
        public String chat(JsonObject params, String prompt) {
            return assistant.chat(params, prompt);
        }

        @Override
        public String getModelName() {
            return modelName;
        }
    }

    @Slf4j
    private static class KimiWrapper implements ResearchAssistant {
        private final KimiAssistant assistant;
        private final String modelName;

        public KimiWrapper(KimiAssistant assistant, String modelName) {
            this.assistant = assistant;
            this.modelName = modelName;
        }

        @Override
        public String chat(JsonObject params, String prompt) {
            return assistant.chat(prompt);
        }

        @Override
        public String getModelName() {
            return modelName;
        }
    }
}
