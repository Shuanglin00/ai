package com.shuanglin.ai.research.service;

import com.google.gson.JsonObject;
import com.shuanglin.ai.research.assistant.AssistantSelector;
import com.shuanglin.ai.research.assistant.ResearchAssistant;
import com.shuanglin.ai.research.config.ResearchTaskConfig;
import com.shuanglin.ai.research.context.ContextManager;
import com.shuanglin.ai.research.model.ResearchOptions;
import com.shuanglin.ai.research.model.SearchContext;
import com.shuanglin.ai.research.model.SearchPlan;
import com.shuanglin.ai.research.model.SearchResult;
import com.shuanglin.ai.research.model.StepType;
import com.shuanglin.ai.research.strategy.SearchStrategy;
import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.ResearchPlan.PlanStep;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import com.shuanglin.dao.research.enums.ResearchStepStatus;
import com.shuanglin.dao.research.enums.ResearchStepType;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 计划执行器
 * 执行四步循环: 搜索 -> 阅读 -> 思考 -> 回答
 * 支持递归分解：当THINK或ANSWER步骤识别出需要进一步研究时，触发分解
 */
@Slf4j
@Service
public class PlanExecutor {

    @Autowired
    private AssistantSelector assistantSelector;

    @Autowired
    private ResearchTaskConfig config;

    @Autowired
    @Qualifier("dynamicSearchPlanner")
    private SearchStrategy searchStrategy;

    @Autowired
    private ContextManager contextManager;

    // 用于提取分解问题的正则表达式
    private static final Pattern SUB_QUESTION_PATTERN = Pattern.compile(
            "\\[DECOMPOSE\\](.+?)(?=\\[DECOMPOSE\\]|$)", Pattern.DOTALL);
    private static final Pattern NEED_MORE_INFO_PATTERN = Pattern.compile(
            "\\[NEED_MORE_INFO\\]|需要更多信息|需要进一步研究|需要深入搜索", Pattern.CASE_INSENSITIVE);

    /**
     * 执行计划
     *
     * @param plan    计划
     * @param options 研究选项
     * @param context 搜索上下文
     * @return 执行结果
     */
    public ExecutionResult execute(ResearchPlan plan, ResearchOptions options, SearchContext context) {
        log.info("开始执行计划: planId={}, depth={}, status={}",
                plan.getId(), plan.getDepth(), plan.getStatus());

        // 如果是恢复执行，先合并子计划结果
        if (plan.getStatus() == ResearchPlanStatus.RESUMING) {
            mergeChildrenResults(plan);
        }

        plan.setStatus(ResearchPlanStatus.RUNNING);
        plan.setUpdatedAt(LocalDateTime.now());

        try {
            // 初始化步骤
            if (plan.getSteps() == null || plan.getSteps().isEmpty()) {
                plan.initSteps();
            }

            // 加载上下文（如果是链式引用）
            Map<String, Object> loadedContext = loadContextForPlan(plan);

            // 执行每一步
            for (PlanStep step : plan.getSteps()) {
                // 跳过已完成的步骤
                if (step.getStatus() == ResearchStepStatus.COMPLETED) {
                    continue;
                }

                StepExecutionResult stepResult = executeStep(step, plan, options, context, loadedContext);

                // 检查是否需要分解（THINK或ANSWER步骤）
                if (stepResult.isNeedsDecomposition()) {
                    log.info("计划需要分解: planId={}, stepType={}, 子问题数={}",
                            plan.getId(), step.getStepType(), stepResult.getSubQuestions().size());

                    return ExecutionResult.builder()
                            .status(ExecutionStatus.NEEDS_DECOMPOSITION)
                            .plan(plan)
                            .subQuestions(stepResult.getSubQuestions())
                            .currentStepType(step.getStepType())
                            .build();
                }

                // 如果步骤失败，停止执行
                if (step.getStatus() == ResearchStepStatus.FAILED) {
                    log.warn("步骤执行失败: stepType={}, error={}",
                            step.getStepType(), step.getErrorMessage());
                    plan.setStatus(ResearchPlanStatus.FAILED);
                    return ExecutionResult.builder()
                            .status(ExecutionStatus.FAILED)
                            .plan(plan)
                            .errorMessage(step.getErrorMessage())
                            .build();
                }
            }

            // 所有步骤完成
            boolean allCompleted = plan.getSteps().stream()
                    .allMatch(s -> s.getStatus() == ResearchStepStatus.COMPLETED);

            if (allCompleted) {
                plan.setStatus(ResearchPlanStatus.COMPLETED);
                plan.setCompletedAt(LocalDateTime.now());

                // 设置最终回答
                PlanStep answerStep = plan.getAnswerStep();
                if (answerStep != null) {
                    plan.setAnswer(answerStep.getOutput());
                }

                // 保存最终上下文
                saveContextForPlan(plan, loadedContext);

                log.info("计划执行完成: planId={}", plan.getId());
                return ExecutionResult.builder()
                        .status(ExecutionStatus.COMPLETED)
                        .plan(plan)
                        .build();
            } else {
                plan.setStatus(ResearchPlanStatus.FAILED);
                return ExecutionResult.builder()
                        .status(ExecutionStatus.FAILED)
                        .plan(plan)
                        .errorMessage("部分步骤未完成")
                        .build();
            }

        } catch (Exception e) {
            log.error("计划执行异常: planId={}", plan.getId(), e);
            plan.setStatus(ResearchPlanStatus.FAILED);
            return ExecutionResult.builder()
                    .status(ExecutionStatus.FAILED)
                    .plan(plan)
                    .errorMessage(e.getMessage())
                    .build();
        }
    }

    /**
     * 执行单个步骤
     */
    private StepExecutionResult executeStep(PlanStep step, ResearchPlan plan,
                                           ResearchOptions options, SearchContext context,
                                           Map<String, Object> loadedContext) {
        step.setStatus(ResearchStepStatus.RUNNING);

        try {
            switch (step.getStepType()) {
                case SEARCH:
                    executeSearchStep(step, step.getInput() != null ? step.getInput() :
                            (context != null ? context.getQuery() : ""), options, context, plan, loadedContext);
                    break;
                case READ:
                    executeReadStep(step, loadedContext);
                    break;
                case THINK:
                    return executeThinkStepWithDecompositionCheck(step, plan, loadedContext);
                case ANSWER:
                    return executeAnswerStepWithDecompositionCheck(step, plan, loadedContext);
            }
            step.setStatus(ResearchStepStatus.COMPLETED);
            return StepExecutionResult.completed();

        } catch (Exception e) {
            log.error("步骤执行失败: stepType={}", step.getStepType(), e);
            step.setStatus(ResearchStepStatus.FAILED);
            step.setErrorMessage(e.getMessage());
            return StepExecutionResult.failed(e.getMessage());
        }
    }

    /**
     * 执行搜索步骤
     */
    private void executeSearchStep(PlanStep step, String query,
                                  ResearchOptions options, SearchContext context,
                                  ResearchPlan plan, Map<String, Object> loadedContext) {
        try {
            SearchPlan searchPlan = searchStrategy.plan(query, context);
            List<SearchResult> results = searchStrategy.execute(searchPlan);

            StringBuilder sb = new StringBuilder();
            for (SearchResult result : results) {
                sb.append("---来源: ").append(result.getDataSource()).append("---\n");
                sb.append("内容: ").append(result.getContent()).append("\n");
                sb.append("置信度: ").append(result.getConfidence()).append("\n\n");
            }

            step.setOutput(sb.toString());
            loadedContext.put("searchResults", sb.toString());

        } catch (Exception e) {
            log.error("搜索步骤执行失败", e);
            step.setOutput("搜索失败: " + e.getMessage());
        }
    }

    /**
     * 执行阅读步骤
     */
    private void executeReadStep(PlanStep step, Map<String, Object> context) {
        String searchResults = (String) context.getOrDefault("searchResults", "");
        if (searchResults.isEmpty()) {
            step.setOutput("无搜索结果可阅读");
            return;
        }

        ResearchAssistant assistant = assistantSelector.getAssistant(StepType.READ);
        String prompt = buildReadPrompt(searchResults);
        String result = assistant.chat(new JsonObject(), prompt);

        step.setOutput(result);
        context.put("readingNotes", result);
    }

    /**
     * 执行思考步骤（带分解检测）
     */
    private StepExecutionResult executeThinkStepWithDecompositionCheck(PlanStep step,
                                                                       ResearchPlan plan,
                                                                       Map<String, Object> context) {
        String searchResults = (String) context.getOrDefault("searchResults", "");
        String readingNotes = (String) context.getOrDefault("readingNotes", "");

        ResearchAssistant assistant = assistantSelector.getAssistant(StepType.THINK);
        String prompt = buildThinkPromptWithDecompositionHint(searchResults, readingNotes, plan.getDepth());
        String result = assistant.chat(new JsonObject(), prompt);

        step.setOutput(result);
        context.put("thinkingContent", result);
        step.setStatus(ResearchStepStatus.COMPLETED);

        // 检测是否需要分解
        List<String> subQuestions = extractSubQuestions(result);
        if (!subQuestions.isEmpty()) {
            return StepExecutionResult.needsDecomposition(subQuestions);
        }

        return StepExecutionResult.completed();
    }

    /**
     * 执行回答步骤（带分解检测）
     */
    private StepExecutionResult executeAnswerStepWithDecompositionCheck(PlanStep step,
                                                                        ResearchPlan plan,
                                                                        Map<String, Object> context) {
        // 如果有子计划结果，先合并到上下文中
        if (plan.hasChildren()) {
            mergeChildrenResultsToContext(plan, context);
        }

        String searchResults = (String) context.getOrDefault("searchResults", "");
        String readingNotes = (String) context.getOrDefault("readingNotes", "");
        String thinkingContent = (String) context.getOrDefault("thinkingContent", "");

        ResearchAssistant assistant = assistantSelector.getAssistant(StepType.ANSWER);
        String prompt = buildAnswerPromptWithDecompositionHint(
                searchResults, readingNotes, thinkingContent, plan.hasChildren());
        String result = assistant.chat(new JsonObject(), prompt);

        step.setOutput(result);
        step.setConfidence(calculateConfidence(result));
        step.setStatus(ResearchStepStatus.COMPLETED);

        // 检测是否需要进一步分解
        List<String> subQuestions = extractSubQuestions(result);
        if (!subQuestions.isEmpty() && plan.getDepth() < config.getMaxDepth()) {
            return StepExecutionResult.needsDecomposition(subQuestions);
        }

        return StepExecutionResult.completed();
    }

    /**
     * 从输出中提取子问题（分解指令）
     */
    private List<String> extractSubQuestions(String output) {
        List<String> subQuestions = new ArrayList<>();
        Matcher matcher = SUB_QUESTION_PATTERN.matcher(output);
        while (matcher.find()) {
            String question = matcher.group(1).trim();
            if (!question.isEmpty()) {
                subQuestions.add(question);
            }
        }
        return subQuestions;
    }

    /**
     * 检查是否需要更多信息
     */
    private boolean needsMoreInfo(String output) {
        return NEED_MORE_INFO_PATTERN.matcher(output).find();
    }

    /**
     * 合并子计划结果到父计划
     */
    private void mergeChildrenResults(ResearchPlan plan) {
        log.debug("合并子计划结果: planId={}, childrenCount={}",
                plan.getId(), plan.getChildrenCount());

        // 这里可以通过contextManager获取子计划的上下文并合并
        // 具体实现取决于子计划结果如何存储
    }

    /**
     * 合并子计划结果到上下文
     */
    private void mergeChildrenResultsToContext(ResearchPlan plan, Map<String, Object> context) {
        StringBuilder childrenAnswers = new StringBuilder();
        childrenAnswers.append("\n\n=== 子研究结果 ===\n");

        // 从上下文中获取子计划答案
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> childContexts = (List<Map<String, Object>>) context.get("childContexts");
        if (childContexts != null) {
            for (int i = 0; i < childContexts.size(); i++) {
                Map<String, Object> childContext = childContexts.get(i);
                String childAnswer = (String) childContext.getOrDefault("answer", "");
                String childQuestion = (String) childContext.getOrDefault("subQuestion", "子问题" + (i + 1));

                childrenAnswers.append("\n[").append(childQuestion).append("]\n");
                childrenAnswers.append(childAnswer).append("\n");
            }
        }

        context.put("childrenAnswers", childrenAnswers.toString());
    }

    /**
     * 加载计划的上下文
     */
    private Map<String, Object> loadContextForPlan(ResearchPlan plan) {
        if (plan.getContextId() != null) {
            return contextManager.loadContext(plan.getContextId());
        }
        // 兼容旧版本
        if (plan.getContext() != null) {
            return contextManager.convertLegacyContext(plan.getContext());
        }
        return new java.util.HashMap<>();
    }

    /**
     * 保存计划的上下文
     */
    private void saveContextForPlan(ResearchPlan plan, Map<String, Object> context) {
        if (plan.getContextId() != null) {
            contextManager.updateContext(plan.getContextId(), context);
        }
    }

    // ========== Prompt构建方法 ==========

    private String buildReadPrompt(String searchResults) {
        return String.format("""
            请仔细阅读以下搜索结果，并理解其内容。

            搜索结果：
            %s

            请提供一个简洁的摘要，说明这些搜索结果包含了哪些关键信息。
            """, searchResults);
    }

    private String buildThinkPromptWithDecompositionHint(String searchResults, String readingNotes, int depth) {
        int remainingDepth = config.getMaxDepth() - depth;
        return String.format("""
            基于以下搜索结果和阅读笔记，请进行深入分析和推理。

            搜索结果：
            %s

            阅读笔记：
            %s

            当前深度: %d, 剩余可分解深度: %d

            请分析：
            1. 这些信息之间的关联性
            2. 可能的推理结论
            3. 需要进一步验证的观点

            如果问题复杂需要分解为多个子问题研究，请在回答中使用以下格式：
            [DECOMPOSE]子问题1的具体描述[DECOMPOSE]
            [DECOMPOSE]子问题2的具体描述[DECOMPOSE]

            如果信息不足需要更多搜索，请包含关键词：[NEED_MORE_INFO]
            """, searchResults, readingNotes, depth, remainingDepth);
    }

    private String buildAnswerPromptWithDecompositionHint(String searchResults, String readingNotes,
                                                           String thinkingContent, boolean hasChildrenResults) {
        String childrenHint = hasChildrenResults ?
            "（注意：此回答包含了子计划的研究结果，请综合所有信息给出完整回答）" : "";

        return String.format("""
            基于以下完整的研究过程，请给出最终回答。%s

            搜索结果：
            %s

            阅读笔记：
            %s

            思考内容：
            %s

            请给出完整、准确、有条理的回答。

            如果回答后仍需要进一步研究其他子问题，请使用格式：
            [DECOMPOSE]子问题的具体描述[DECOMPOSE]
            """, childrenHint, searchResults, readingNotes, thinkingContent);
    }

    /**
     * 简单的置信度计算
     */
    private double calculateConfidence(String answer) {
        if (answer == null || answer.isEmpty()) {
            return 0.0;
        }
        double length = answer.length();
        if (length < 50) return 0.3;
        if (length < 200) return 0.5;
        if (length < 500) return 0.7;
        if (length < 1000) return 0.8;
        return 0.85;
    }

    // ========== 执行结果类 ==========

    @Data
    @Builder
    public static class ExecutionResult {
        private final ExecutionStatus status;
        private final ResearchPlan plan;
        private final List<String> subQuestions;
        private final ResearchStepType currentStepType;
        private final String errorMessage;

        public boolean isNeedsDecomposition() {
            return status == ExecutionStatus.NEEDS_DECOMPOSITION;
        }
    }

    public enum ExecutionStatus {
        COMPLETED,          // 执行完成
        NEEDS_DECOMPOSITION, // 需要分解为子计划
        FAILED,             // 执行失败
        WAITING_CHILDREN    // 等待子计划完成
    }

    @Data
    @Builder
    private static class StepExecutionResult {
        private final boolean needsDecomposition;
        private final List<String> subQuestions;
        private final String errorMessage;

        static StepExecutionResult completed() {
            return StepExecutionResult.builder()
                    .needsDecomposition(false)
                    .build();
        }

        static StepExecutionResult needsDecomposition(List<String> subQuestions) {
            return StepExecutionResult.builder()
                    .needsDecomposition(true)
                    .subQuestions(subQuestions)
                    .build();
        }

        static StepExecutionResult failed(String errorMessage) {
            return StepExecutionResult.builder()
                    .needsDecomposition(false)
                    .errorMessage(errorMessage)
                    .build();
        }
    }
}
