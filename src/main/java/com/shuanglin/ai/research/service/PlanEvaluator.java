package com.shuanglin.ai.research.service;

import com.google.gson.JsonObject;
import com.shuanglin.ai.research.assistant.AssistantSelector;
import com.shuanglin.ai.research.assistant.ResearchAssistant;
import com.shuanglin.ai.research.model.StepType;
import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.ResearchPlan.PlanContext;
import com.shuanglin.dao.research.ResearchPlan.PlanEvaluation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 计划评估器
 * 使用LLM评估计划回答的质量
 */
@Slf4j
@Service
public class PlanEvaluator {

    @Autowired
    private AssistantSelector assistantSelector;

    /**
     * 评估计划回答质量
     *
     * @param plan      计划
     * @param threshold 置信度阈值 (0-1)
     * @return 评估结果
     */
    public PlanEvaluation evaluate(ResearchPlan plan, double threshold) {
        PlanContext context = plan.getContext();
        if (context == null) {
            return PlanEvaluation.builder()
                    .isSatisfactory(false)
                    .confidence(0.0)
                    .feedback("无上下文信息")
                    .build();
        }

        String answer = plan.getAnswer();
        if (answer == null || answer.isEmpty()) {
            return PlanEvaluation.builder()
                    .isSatisfactory(false)
                    .confidence(0.0)
                    .feedback("无回答内容")
                    .build();
        }

        // 使用LLM评估
        try {
            return evaluateWithLLM(plan, threshold);
        } catch (Exception e) {
            log.error("LLM评估失败，使用默认评估", e);
            return evaluateWithDefaultRules(plan, threshold);
        }
    }

    /**
     * 使用LLM进行评估
     */
    private PlanEvaluation evaluateWithLLM(ResearchPlan plan, double threshold) {
        ResearchAssistant assistant = assistantSelector.getAssistant(StepType.ANSWER);

        String prompt = buildEvaluationPrompt(plan);

        String response = assistant.chat(new JsonObject(), prompt);

        return parseLLMResponse(response, threshold);
    }

    /**
     * 使用默认规则进行评估
     */
    private PlanEvaluation evaluateWithDefaultRules(ResearchPlan plan, double threshold) {
        PlanContext context = plan.getContext();
        String answer = plan.getAnswer();

        // 基于回答长度和置信度的简单评估
        double confidence = calculateDefaultConfidence(answer, context);

        boolean satisfactory = confidence >= threshold;

        String feedback = satisfactory ?
                "回答质量满足要求" :
                "回答质量不满足要求，建议深入研究";

        return PlanEvaluation.builder()
                .isSatisfactory(satisfactory)
                .confidence(confidence)
                .feedback(feedback)
                .suggestedNextSteps(satisfactory ? null : "建议搜索更多相关信息")
                .build();
    }

    /**
     * 构建评估Prompt
     */
    private String buildEvaluationPrompt(ResearchPlan plan) {
        PlanContext context = plan.getContext();
        String answer = plan.getAnswer();

        return String.format("""
            请评估以下研究计划的回答质量。

            原始查询：%s

            搜索结果：
            %s

            阅读笔记：
            %s

            思考内容：
            %s

            最终回答：
            %s

            请按照以下JSON格式返回评估结果（只返回JSON，不要其他内容）：
            {
                "isSatisfactory": true/false,
                "confidence": 0.0-1.0,
                "feedback": "具体反馈",
                "suggestedNextSteps": "建议的后续步骤（如果不满意）"
            }
            """,
                plan.getId(),
                context.getSearchResults() != null ? context.getSearchResults() : "无",
                context.getReadingNotes() != null ? context.getReadingNotes() : "无",
                context.getThinkingContent() != null ? context.getThinkingContent() : "无",
                answer
        );
    }

    /**
     * 解析LLM响应
     */
    private PlanEvaluation parseLLMResponse(String response, double threshold) {
        try {
            // 简单的JSON解析
            boolean isSatisfactory = false;
            double confidence = 0.0;
            String feedback = "";
            String suggestedNextSteps = "";

            // 提取关键信息
            response = response.toLowerCase();

            if (response.contains("\"issatisfactory\": true") ||
                response.contains("\"is_satisfactory\": true") ||
                response.contains("\"satisfactory\": true")) {
                isSatisfactory = true;
            }

            // 提取置信度
            int confidenceIdx = response.indexOf("confidence");
            if (confidenceIdx >= 0) {
                String sub = response.substring(confidenceIdx, Math.min(confidenceIdx + 20, response.length()));
                String numStr = sub.replaceAll("[^0-9.]", "");
                if (!numStr.isEmpty()) {
                    try {
                        confidence = Double.parseDouble(numStr);
                    } catch (NumberFormatException ignored) {}
                }
            }

            // 如果LLM返回格式不完整，使用阈值判断
            if (confidence == 0.0) {
                confidence = isSatisfactory ? 0.8 : 0.4;
            }

            // 重新检查阈值
            isSatisfactory = confidence >= threshold;

            // 提取反馈
            int feedbackIdx = response.indexOf("feedback");
            if (feedbackIdx >= 0) {
                int start = response.indexOf(":", feedbackIdx) + 1;
                int end = response.indexOf(",", start);
                if (end < 0) end = response.indexOf("}", start);
                if (end > start) {
                    feedback = response.substring(start, end).replaceAll("[\"}]", "").trim();
                }
            }

            // 提取建议
            int suggestIdx = response.indexOf("suggestednextsteps");
            if (suggestIdx >= 0) {
                int start = response.indexOf(":", suggestIdx) + 1;
                int end = response.indexOf(",", start);
                if (end < 0) end = response.indexOf("}", start);
                if (end > start) {
                    suggestedNextSteps = response.substring(start, end).replaceAll("[\"}]", "").trim();
                }
            }

            return PlanEvaluation.builder()
                    .isSatisfactory(isSatisfactory)
                    .confidence(confidence)
                    .feedback(feedback.isEmpty() ? (isSatisfactory ? "回答质量满足要求" : "回答质量不满足要求") : feedback)
                    .suggestedNextSteps(suggestedNextSteps.isEmpty() ? null : suggestedNextSteps)
                    .build();

        } catch (Exception e) {
            log.error("解析LLM响应失败", e);
            return PlanEvaluation.builder()
                    .isSatisfactory(false)
                    .confidence(0.0)
                    .feedback("评估解析失败")
                    .build();
        }
    }

    /**
     * 计算默认置信度
     */
    private double calculateDefaultConfidence(String answer, PlanContext context) {
        if (answer == null || answer.isEmpty()) {
            return 0.0;
        }

        double confidence = 0.5;

        // 基于回答长度
        int length = answer.length();
        if (length < 50) {
            confidence -= 0.2;
        } else if (length > 200) {
            confidence += 0.1;
        }

        // 基于上下文完整性
        if (context != null) {
            if (context.getSearchResults() != null && !context.getSearchResults().isEmpty()) {
                confidence += 0.1;
            }
            if (context.getReadingNotes() != null && !context.getReadingNotes().isEmpty()) {
                confidence += 0.1;
            }
            if (context.getThinkingContent() != null && !context.getThinkingContent().isEmpty()) {
                confidence += 0.1;
            }
        }

        return Math.min(1.0, Math.max(0.0, confidence));
    }
}
