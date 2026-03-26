package com.shuanglin.ai.research.output;

import com.shuanglin.ai.research.repository.ResearchPlanRepository;
import com.shuanglin.ai.research.repository.ResearchTaskRepository;
import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.ResearchTask;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 任务结果格式化器
 * 将完整的任务结果格式化为可读的报告
 */
@Slf4j
@Component
public class TaskResultFormatter {

    @Autowired
    private ResearchTaskRepository taskRepository;

    @Autowired
    private ResearchPlanRepository planRepository;

    /**
     * 格式化任务结果
     *
     * @param taskId 任务ID
     * @return 格式化的报告
     */
    public String format(String taskId) {
        ResearchTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return "任务不存在: " + taskId;
        }

        return format(task);
    }

    /**
     * 格式化任务结果
     *
     * @param task 任务
     * @return 格式化的报告
     */
    public String format(ResearchTask task) {
        StringBuilder sb = new StringBuilder();

        // 标题
        sb.append("# 深度研究报告\n\n");

        // 基本信息
        sb.append("## 基本信息\n");
        sb.append("- **原始查询**: ").append(task.getOriginalQuery()).append("\n");
        sb.append("- **任务状态**: ").append(task.getStatus()).append("\n");
        sb.append("- **最大深度**: ").append(task.getMaxDepth()).append("\n");
        sb.append("- **计划数量**: ").append(task.getPlanIds() != null ? task.getPlanIds().size() : 0).append("\n");
        sb.append("- **完成进度**: ").append(task.getProgress()).append("\n");
        if (task.getCreatedAt() != null) {
            sb.append("- **创建时间**: ").append(task.getCreatedAt()).append("\n");
        }
        if (task.getCompletedAt() != null) {
            sb.append("- **完成时间**: ").append(task.getCompletedAt()).append("\n");
        }
        sb.append("\n");

        // 获取所有计划并按深度排序
        List<ResearchPlan> plans = planRepository.findByTaskIdOrderByCreatedAtAsc(task.getId());
        plans = plans.stream()
                .sorted(Comparator.comparingInt(p -> p.getDepth() != null ? p.getDepth() : 0))
                .collect(Collectors.toList());

        // 执行摘要
        sb.append("## 执行摘要\n");
        sb.append("共执行了 ").append(plans.size()).append(" 个研究计划\n\n");

        // 每个计划的详细结果
        for (int i = 0; i < plans.size(); i++) {
            ResearchPlan plan = plans.get(i);
            sb.append(formatPlan(plan, i + 1));
        }

        // 结论
        sb.append("## 结论\n");
        sb.append(formatConclusion(task, plans));
        sb.append("\n");

        return sb.toString();
    }

    /**
     * 格式化单个计划
     */
    private String formatPlan(ResearchPlan plan, int index) {
        StringBuilder sb = new StringBuilder();

        sb.append("### 计划 ").append(index).append(" (深度: ").append(plan.getDepth()).append(")\n");
        sb.append("- **状态**: ").append(plan.getStatus()).append("\n");

        if (plan.getEvaluation() != null) {
            sb.append("- **评估结果**:\n");
            sb.append("  - 是否满意: ").append(plan.getEvaluation().getIsSatisfactory() ? "是" : "否").append("\n");
            sb.append("  - 置信度: ").append(String.format("%.2f", plan.getEvaluation().getConfidence())).append("\n");
            if (plan.getEvaluation().getFeedback() != null) {
                sb.append("  - 反馈: ").append(plan.getEvaluation().getFeedback()).append("\n");
            }
        }

        sb.append("\n");

        // 如果计划完成，显示详细信息
        if (plan.getStatus() == ResearchPlanStatus.COMPLETED ||
            plan.getStatus() == ResearchPlanStatus.MAX_DEPTH_REACHED) {

            ResearchPlan.PlanContext context = plan.getContext();

            if (context != null) {
                // 搜索结果
                if (context.getSearchResults() != null && !context.getSearchResults().isEmpty()) {
                    sb.append("#### 搜索结果\n");
                    sb.append(truncate(context.getSearchResults(), 500));
                    sb.append("\n\n");
                }

                // 阅读笔记
                if (context.getReadingNotes() != null && !context.getReadingNotes().isEmpty()) {
                    sb.append("#### 阅读笔记\n");
                    sb.append(truncate(context.getReadingNotes(), 500));
                    sb.append("\n\n");
                }

                // 思考内容
                if (context.getThinkingContent() != null && !context.getThinkingContent().isEmpty()) {
                    sb.append("#### 思考内容\n");
                    sb.append(truncate(context.getThinkingContent(), 500));
                    sb.append("\n\n");
                }
            }

            // 最终回答
            if (plan.getAnswer() != null && !plan.getAnswer().isEmpty()) {
                sb.append("#### 最终回答\n");
                sb.append(plan.getAnswer());
                sb.append("\n\n");
            }
        }

        sb.append("---\n\n");

        return sb.toString();
    }

    /**
     * 格式化结论
     */
    private String formatConclusion(ResearchTask task, List<ResearchPlan> plans) {
        StringBuilder sb = new StringBuilder();

        // 找出最终回答（通常是最后一个计划或最高置信度的计划）
        ResearchPlan finalPlan = plans.stream()
                .filter(p -> p.getStatus() == ResearchPlanStatus.COMPLETED)
                .max(Comparator.comparingDouble(p ->
                        p.getEvaluation() != null && p.getEvaluation().getConfidence() != null ?
                                p.getEvaluation().getConfidence() : 0.0))
                .orElse(null);

        if (finalPlan != null && finalPlan.getAnswer() != null) {
            sb.append("最终回答来自计划(深度 ").append(finalPlan.getDepth()).append("):\n\n");
            sb.append(finalPlan.getAnswer());
        } else {
            // 如果没有满意的回答，显示所有计划的总结
            sb.append("所有计划执行完毕，但未达到满意的置信度阈值。\n\n");
            sb.append("各计划的置信度:\n");
            for (ResearchPlan plan : plans) {
                double confidence = plan.getEvaluation() != null &&
                        plan.getEvaluation().getConfidence() != null ?
                        plan.getEvaluation().getConfidence() : 0.0;
                sb.append("- 计划").append(plan.getDepth())
                        .append(": ").append(String.format("%.2f", confidence));
                if (plan.getStatus() == ResearchPlanStatus.MAX_DEPTH_REACHED) {
                    sb.append(" (达到最大深度)");
                }
                sb.append("\n");
            }
        }

        return sb.toString();
    }

    /**
     * 截断文本
     */
    private String truncate(String text, int maxLength) {
        if (text == null) return "";
        if (text.length() <= maxLength) return text;
        return text.substring(0, maxLength) + "...";
    }

    /**
     * 简单文本格式化
     */
    public String formatSimple(ResearchTask task) {
        if (task == null) {
            return "任务不存在";
        }

        // 找出最终回答
        List<ResearchPlan> plans = planRepository.findByTaskIdOrderByCreatedAtAsc(task.getId());

        ResearchPlan finalPlan = plans.stream()
                .filter(p -> p.getStatus() == ResearchPlanStatus.COMPLETED)
                .max(Comparator.comparingInt(p -> p.getDepth() != null ? p.getDepth() : 0))
                .orElse(null);

        if (finalPlan != null && finalPlan.getAnswer() != null) {
            return finalPlan.getAnswer();
        }

        return "研究任务完成，但未能生成满意的回答";
    }
}
