package com.shuanglin.ai.research.service;

import com.shuanglin.ai.research.config.ResearchTaskConfig;
import com.shuanglin.ai.research.context.ContextManager;
import com.shuanglin.ai.research.model.ExecutorStack;
import com.shuanglin.ai.research.model.ResearchOptions;
import com.shuanglin.ai.research.model.SearchContext;
import com.shuanglin.ai.research.repository.ResearchPlanRepository;
import com.shuanglin.ai.research.repository.ResearchTaskRepository;
import com.shuanglin.ai.research.service.PlanExecutor.ExecutionResult;
import com.shuanglin.ai.research.service.PlanExecutor.ExecutionStatus;
import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.ResearchPlan.PlanEvaluation;
import com.shuanglin.dao.research.ResearchTask;
import com.shuanglin.dao.research.ResearchTask.TaskStatus;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 递归深度优先研究服务
 * 主入口：执行四步循环的研究任务
 * 架构：ResearchTask -> ExecutorStack -> Plan -> Step -> Task
 * 支持动态分解：当THINK/ANSWER识别出需要进一步研究时，分解为多个子计划（深度优先）
 */
@Slf4j
@Service
public class ResearchTaskService {

    @Autowired
    private ResearchTaskRepository taskRepository;

    @Autowired
    private ResearchPlanRepository planRepository;

    @Autowired
    private PlanExecutor planExecutor;

    @Autowired
    private PlanEvaluator planEvaluator;

    @Autowired
    private ResearchTaskConfig config;

    @Autowired
    private ContextManager contextManager;

    @Autowired
    private ExecutorStack executorStack;

    // 子计划结果暂存（childPlanId -> childAnswer）
    private final Map<String, String> childResultsCache = new HashMap<>();

    /**
     * 执行研究任务（同步）
     *
     * @param query   研究查询
     * @param options 研究选项
     * @return 任务结果
     */
    public ResearchTask executeResearch(String query, ResearchOptions options) {
        return executeResearch(query, options, null, null, null);
    }

    /**
     * 执行研究任务（带用户/群组信息）
     *
     * @param query    研究查询
     * @param options  研究选项
     * @param userId   用户ID
     * @param groupId  群组ID
     * @param bookUuid 书籍UUID
     * @return 任务结果
     */
    public ResearchTask executeResearch(String query, ResearchOptions options,
                                        String userId, String groupId, String bookUuid) {
        log.info("开始执行研究任务: query={}, maxDepth={}", query, config.getMaxDepth());

        // 1. 创建Task
        ResearchTask task = createTask(query, options, userId, groupId, bookUuid);

        // 2. 创建初始Plan并压栈
        ResearchPlan initialPlan = createInitialPlan(task, query, 0);
        executorStack.push(initialPlan, calculatePriority(initialPlan));

        // 3. 执行主循环
        executeMainLoop(task, options);

        // 4. 完成任务
        completeTask(task);

        log.info("研究任务完成: taskId={}, status={}, totalPlans={}",
                task.getId(), task.getStatus(), task.getPlanIds().size());

        return task;
    }

    /**
     * 主执行循环
     * 从栈中获取计划并执行，支持动态分解
     */
    private void executeMainLoop(ResearchTask task, ResearchOptions options) {
        int processedCount = 0;
        int maxIterations = config.getMaxDepth() * 10; // 防止无限循环

        while (executorStack.hasPending() && processedCount < maxIterations) {
            Optional<ResearchPlan> planOpt = executorStack.pop();
            if (planOpt.isEmpty()) {
                break;
            }

            ResearchPlan plan = planOpt.get();
            processedCount++;

            log.info("执行计划: planId={}, depth={}, priority={}, pendingStack={}",
                    plan.getId(), plan.getDepth(), plan.getPriority(), executorStack.getPendingCount());

            // 标记执行中
            executorStack.markExecuting(plan.getId());
            plan.setStatus(ResearchPlanStatus.RUNNING);
            planRepository.save(plan);

            // 构建搜索上下文
            SearchContext searchContext = buildSearchContext(task, plan);

            // 执行计划
            ExecutionResult result = planExecutor.execute(plan, options, searchContext);

            // 处理执行结果
            handleExecutionResult(task, plan, result, options);
        }

        if (processedCount >= maxIterations) {
            log.warn("达到最大迭代次数限制: taskId={}", task.getId());
        }
    }

    /**
     * 处理执行结果
     */
    private void handleExecutionResult(ResearchTask task, ResearchPlan plan,
                                      ExecutionResult result, ResearchOptions options) {
        switch (result.getStatus()) {
            case COMPLETED:
                handlePlanCompleted(task, plan, result);
                break;
            case NEEDS_DECOMPOSITION:
                handlePlanDecomposition(task, plan, result, options);
                break;
            case FAILED:
                handlePlanFailed(task, plan, result);
                break;
            default:
                log.warn("未知执行状态: {}", result.getStatus());
        }
    }

    /**
     * 处理计划完成
     */
    private void handlePlanCompleted(ResearchTask task, ResearchPlan plan, ExecutionResult result) {
        log.info("计划完成: planId={}", plan.getId());

        // 更新计划状态
        plan.setStatus(ResearchPlanStatus.COMPLETED);
        plan.setCompletedAt(LocalDateTime.now());
        planRepository.save(plan);

        // 标记栈完成
        executorStack.markCompleted(plan.getId());

        // 更新任务统计
        task.markPlanCompleted(plan.getId());
        taskRepository.save(task);

        // 如果有父计划，检查是否可以恢复
        if (plan.getParentPlanId() != null) {
            tryResumeParentPlan(plan);
        }
    }

    /**
     * 处理计划分解
     * 创建子计划并压栈（高优先级，深度优先）
     */
    private void handlePlanDecomposition(ResearchTask task, ResearchPlan parentPlan,
                                        ExecutionResult result, ResearchOptions options) {
        List<String> subQuestions = result.getSubQuestions();
        if (subQuestions.isEmpty()) {
            log.warn("分解结果为空，标记父计划完成: planId={}", parentPlan.getId());
            handlePlanCompleted(task, parentPlan, result);
            return;
        }

        // 检查深度限制
        if (parentPlan.getDepth() >= config.getMaxDepth()) {
            log.info("达到最大深度，不再分解: planId={}, depth={}", parentPlan.getId(), parentPlan.getDepth());
            parentPlan.setStatus(ResearchPlanStatus.MAX_DEPTH_REACHED);
            planRepository.save(parentPlan);
            executorStack.markCompleted(parentPlan.getId());
            return;
        }

        log.info("计划分解: parentPlanId={}, 子问题数={}", parentPlan.getId(), subQuestions.size());

        // 父计划进入等待状态
        parentPlan.setStatus(ResearchPlanStatus.WAITING_CHILDREN);
        parentPlan.setWaitingChildrenCount(subQuestions.size());
        planRepository.save(parentPlan);

        // 创建子计划并压栈（高优先级，后入先出）
        int childDepth = parentPlan.getDepth() + 1;
        for (int i = subQuestions.size() - 1; i >= 0; i--) {
            String subQuestion = subQuestions.get(i);

            // 子计划优先级 = 父优先级 + 深度优先级 + 顺序优先级
            int childPriority = calculateChildPriority(parentPlan, i, subQuestions.size());

            ResearchPlan childPlan = createChildPlan(task, parentPlan, subQuestion, childDepth, childPriority);
            executorStack.push(childPlan, childPriority);

            log.debug("创建子计划: childPlanId={}, subQuestion={}", childPlan.getId(), subQuestion);
        }

        // 更新任务
        taskRepository.save(task);
    }

    /**
     * 处理计划失败
     */
    private void handlePlanFailed(ResearchTask task, ResearchPlan plan, ExecutionResult result) {
        log.error("计划执行失败: planId={}, error={}", plan.getId(), result.getErrorMessage());

        plan.setStatus(ResearchPlanStatus.FAILED);
        plan.setCompletedAt(LocalDateTime.now());
        planRepository.save(plan);

        executorStack.markFailed(plan.getId(), result.getErrorMessage());

        // 如果有父计划，也需要通知失败
        if (plan.getParentPlanId() != null) {
            notifyParentChildFailed(plan);
        }
    }

    /**
     * 尝试恢复父计划
     */
    private void tryResumeParentPlan(ResearchPlan childPlan) {
        String parentId = childPlan.getParentPlanId();
        if (parentId == null) {
            return;
        }

        Optional<ResearchPlan> parentOpt = planRepository.findById(parentId);
        if (parentOpt.isEmpty()) {
            return;
        }

        ResearchPlan parentPlan = parentOpt.get();

        // 减少等待计数
        parentPlan.decrementWaitingChildren();
        planRepository.save(parentPlan);

        // 缓存子计划结果
        cacheChildResult(childPlan);

        log.debug("子计划完成，父计划等待计数: parentId={}, remaining={}",
                parentId, parentPlan.getWaitingChildrenCount());

        // 如果所有子计划都完成，恢复父计划
        if (parentPlan.getWaitingChildrenCount() == null || parentPlan.getWaitingChildrenCount() <= 0) {
            log.info("所有子计划完成，恢复父计划: parentId={}", parentId);

            // 合并子计划结果到父计划上下文
            mergeChildResultsToParent(parentPlan);

            // 恢复父计划执行
            parentPlan.setStatus(ResearchPlanStatus.RESUMING);
            planRepository.save(parentPlan);

            // 重新压栈（较低优先级，让新计划先执行）
            int resumePriority = Math.max(0, parentPlan.getPriority() - 5);
            executorStack.rePush(parentPlan.getId(), resumePriority);
        }
    }

    /**
     * 通知父计划子计划失败
     */
    private void notifyParentChildFailed(ResearchPlan childPlan) {
        String parentId = childPlan.getParentPlanId();
        if (parentId == null) {
            return;
        }

        Optional<ResearchPlan> parentOpt = planRepository.findById(parentId);
        if (parentOpt.isEmpty()) {
            return;
        }

        ResearchPlan parentPlan = parentOpt.get();
        parentPlan.decrementWaitingChildren();

        // 记录失败但继续等待其他子计划
        log.warn("子计划失败，父计划继续等待其他子计划: parentId={}, remaining={}",
                parentId, parentPlan.getWaitingChildrenCount());

        planRepository.save(parentPlan);
    }

    /**
     * 缓存子计划结果
     */
    private void cacheChildResult(ResearchPlan childPlan) {
        String answer = childPlan.getAnswer();
        if (answer != null && !answer.isEmpty()) {
            childResultsCache.put(childPlan.getId(), answer);
        }
    }

    /**
     * 合并子计划结果到父计划上下文
     */
    private void mergeChildResultsToParent(ResearchPlan parentPlan) {
        if (parentPlan.getChildrenPlanIds() == null) {
            return;
        }

        StringBuilder mergedResults = new StringBuilder();
        mergedResults.append("\n\n=== 子问题研究结果 ===\n");

        for (String childId : parentPlan.getChildrenPlanIds()) {
            String childAnswer = childResultsCache.get(childId);
            if (childAnswer != null) {
                Optional<ResearchPlan> childOpt = planRepository.findById(childId);
                String questionPrefix = childOpt.map(c -> "[" + c.getSteps().get(0).getInput() + "]\n")
                        .orElse("[子问题]\n");

                mergedResults.append(questionPrefix);
                mergedResults.append(childAnswer).append("\n\n");
            }
        }

        // 更新父计划上下文
        if (parentPlan.getContextId() != null) {
            Map<String, Object> context = contextManager.loadContext(parentPlan.getContextId());
            String existingChildren = (String) context.getOrDefault("childrenAnswers", "");
            context.put("childrenAnswers", existingChildren + mergedResults.toString());
            contextManager.updateContext(parentPlan.getContextId(), context);
        }

        log.debug("合并子计划结果到父计划: parentId={}, length={}",
                parentPlan.getId(), mergedResults.length());
    }

    /**
     * 计算计划优先级
     */
    private int calculatePriority(ResearchPlan plan) {
        // 基础优先级 + 深度优先级（越浅优先级越高）
        int basePriority = 10;
        int depthPriority = Math.max(0, (config.getMaxDepth() - plan.getDepth()) * 5);
        return basePriority + depthPriority;
    }

    /**
     * 计算子计划优先级（确保深度优先）
     */
    private int calculateChildPriority(ResearchPlan parentPlan, int index, int total) {
        // 父优先级 + 深度加成 + 顺序加成（后面的先入栈，所以优先级更高）
        int parentPriority = parentPlan.getPriority() != null ? parentPlan.getPriority() : 0;
        int depthBonus = (config.getMaxDepth() - parentPlan.getDepth()) * 10;
        int orderBonus = (total - index) * 2; // 确保后入栈的先执行

        return parentPriority + depthBonus + orderBonus + 20; // +20确保子计划优先于父计划
    }

    /**
     * 创建任务
     */
    private ResearchTask createTask(String query, ResearchOptions options,
                                   String userId, String groupId, String bookUuid) {
        ResearchTask task = ResearchTask.builder()
                .id(UUID.randomUUID().toString())
                .originalQuery(query)
                .userId(userId)
                .groupId(groupId)
                .bookUuid(bookUuid)
                .status(TaskStatus.RUNNING)
                .maxDepth(config.getMaxDepth())
                .build();
        task.init(query, task.getMaxDepth());

        task = taskRepository.save(task);
        log.info("创建任务: taskId={}, maxDepth={}", task.getId(), task.getMaxDepth());

        return task;
    }

    /**
     * 创建初始计划
     */
    private ResearchPlan createInitialPlan(ResearchTask task, String query, int depth) {
        // 创建上下文
        String contextId = contextManager.createRootContext();

        ResearchPlan plan = ResearchPlan.builder()
                .id(UUID.randomUUID().toString())
                .taskId(task.getId())
                .depth(depth)
                .priority(calculatePriorityFromDepth(depth))
                .status(ResearchPlanStatus.PENDING)
                .contextId(contextId)
                .build();
        plan.initSteps();

        // 设置搜索步骤的输入
        plan.getSearchStep().setInput(query);

        plan.setCreatedAt(LocalDateTime.now());
        plan = planRepository.save(plan);

        // 更新Task
        task.addPlanId(plan.getId());
        taskRepository.save(task);

        log.info("创建初始计划: planId={}, depth={}, contextId={}",
                plan.getId(), depth, contextId);

        return plan;
    }

    /**
     * 创建子计划
     */
    private ResearchPlan createChildPlan(ResearchTask task, ResearchPlan parentPlan,
                                        String subQuestion, int depth, int priority) {
        // 创建子上下文（继承父上下文）
        String childContextId = contextManager.createChildContext(parentPlan.getContextId());

        // 初始化子上下文数据
        Map<String, Object> delta = new HashMap<>();
        delta.put("subQuestion", subQuestion);
        delta.put("parentAnswer", parentPlan.getAnswer());
        contextManager.updateContext(childContextId, delta);

        ResearchPlan childPlan = ResearchPlan.builder()
                .id(UUID.randomUUID().toString())
                .taskId(task.getId())
                .parentPlanId(parentPlan.getId())
                .depth(depth)
                .priority(priority)
                .status(ResearchPlanStatus.PENDING)
                .contextId(childContextId)
                .build();
        childPlan.initSteps();

        // 设置搜索步骤的输入为子问题
        childPlan.getSearchStep().setInput(subQuestion);

        childPlan.setCreatedAt(LocalDateTime.now());
        childPlan = planRepository.save(childPlan);

        // 关联到父计划
        parentPlan.addChildPlanId(childPlan.getId());
        planRepository.save(parentPlan);

        // 更新Task
        task.addPlanId(childPlan.getId());
        taskRepository.save(task);

        log.info("创建子计划: childPlanId={}, parentId={}, depth={}, subQuestion={}",
                childPlan.getId(), parentPlan.getId(), depth, subQuestion.substring(0, Math.min(50, subQuestion.length())));

        return childPlan;
    }

    /**
     * 根据深度计算优先级
     */
    private int calculatePriorityFromDepth(int depth) {
        return Math.max(0, (config.getMaxDepth() - depth) * 10);
    }

    /**
     * 构建搜索上下文
     */
    private SearchContext buildSearchContext(ResearchTask task, ResearchPlan plan) {
        SearchContext.SearchContextBuilder builder = SearchContext.builder()
                .query(task.getOriginalQuery())
                .bookUuid(task.getBookUuid());

        // 加载上下文数据
        if (plan.getContextId() != null) {
            Map<String, Object> contextData = contextManager.loadContext(plan.getContextId());
            builder.contextData(contextData);
        }

        return builder.build();
    }

    /**
     * 完成任务
     */
    private void completeTask(ResearchTask task) {
        // 确定最终状态
        TaskStatus finalStatus = determineTaskStatus(task);
        task.setStatus(finalStatus);
        task.setCompletedAt(LocalDateTime.now());

        // 设置最终答案（使用根计划的答案）
        List<ResearchPlan> rootPlans = planRepository.findByTaskIdAndDepth(task.getId(), 0);
        if (!rootPlans.isEmpty()) {
            ResearchPlan rootPlan = rootPlans.get(0);
            task.setFinalResult(rootPlan.getAnswer());
        }

        taskRepository.save(task);

        // 清理缓存
        cleanupTaskCache(task.getId());

        log.info("任务完成: taskId={}, status={}, plansCount={}",
                task.getId(), finalStatus, task.getPlanIds().size());
    }

    /**
     * 确定任务最终状态
     */
    private TaskStatus determineTaskStatus(ResearchTask task) {
        long completedCount = planRepository.countByTaskIdAndStatus(
                task.getId(), ResearchPlanStatus.COMPLETED);
        long failedCount = planRepository.countByTaskIdAndStatus(
                task.getId(), ResearchPlanStatus.FAILED);
        long maxDepthCount = planRepository.countByTaskIdAndStatus(
                task.getId(), ResearchPlanStatus.MAX_DEPTH_REACHED);

        if (completedCount > 0 && failedCount == 0) {
            return TaskStatus.COMPLETED;
        }
        if (failedCount > 0 && completedCount == 0) {
            return TaskStatus.FAILED;
        }
        if (maxDepthCount > 0) {
            return TaskStatus.MAX_DEPTH_REACHED;
        }
        return TaskStatus.COMPLETED; // 部分成功也算完成
    }

    /**
     * 清理任务相关缓存
     */
    private void cleanupTaskCache(String taskId) {
        // 清理childResultsCache中属于该任务的记录
        List<ResearchPlan> taskPlans = planRepository.findByTaskId(taskId);
        for (ResearchPlan plan : taskPlans) {
            childResultsCache.remove(plan.getId());
        }
    }

    /**
     * 根据ID获取任务
     */
    public ResearchTask getTask(String taskId) {
        return taskRepository.findById(taskId).orElse(null);
    }

    /**
     * 根据ID获取计划
     */
    public ResearchPlan getPlan(String planId) {
        return planRepository.findById(planId).orElse(null);
    }

    /**
     * 异步执行任务（如果配置了线程池）
     */
    // @Async("researchTaskExecutor")
    // public void executeResearchAsync(String query, ResearchOptions options,
    //                                 String userId, String groupId, String bookUuid) {
    //     executeResearch(query, options, userId, groupId, bookUuid);
    // }
}
