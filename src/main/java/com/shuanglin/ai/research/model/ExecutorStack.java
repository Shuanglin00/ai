package com.shuanglin.ai.research.model;

import com.shuanglin.dao.research.ResearchPlan;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * 执行栈
 * 管理所有待执行的计划，使用 LIFO + 优先级 策略
 * - 高优先级计划优先执行
 * - 同优先级下，后入栈的先执行 (LIFO)
 */
@Slf4j
@Component
public class ExecutorStack {

    /**
     * 计划包装器比较器：优先级降序（高优先级先出队），然后序列号降序（LIFO）
     */
    private static final Comparator<PlanWrapper> PLAN_COMPARATOR = (a, b) -> {
        // 先比较优先级（高优先级在前）
        int priorityCompare = Integer.compare(b.getPriority(), a.getPriority());
        if (priorityCompare != 0) {
            return priorityCompare;
        }
        // 同优先级比较序列号（大序列号在前，即LIFO）
        return Long.compare(b.getSequence(), a.getSequence());
    };

    /**
     * 待执行计划栈 (使用 PriorityBlockingQueue 实现优先级排序 + LIFO)
     */
    private final PriorityBlockingQueue<PlanWrapper> pendingStack;

    /**
     * 执行中的计划 (planId -> wrapper)
     */
    private final ConcurrentHashMap<String, PlanWrapper> executingPlans;

    /**
     * 序列号生成器（用于确保LIFO顺序）
     */
    private final AtomicLong sequenceGenerator;

    /**
     * 统计信息
     */
    private final AtomicInteger totalExecuted;
    private final AtomicInteger totalCompleted;

    public ExecutorStack() {
        this.pendingStack = new PriorityBlockingQueue<>(100, PLAN_COMPARATOR);
        this.executingPlans = new ConcurrentHashMap<>();
        this.sequenceGenerator = new AtomicLong(0);
        this.totalExecuted = new AtomicInteger(0);
        this.totalCompleted = new AtomicInteger(0);
    }

    /**
     * 压栈 - 添加计划到执行栈
     *
     * @param plan 研究计划
     */
    public void push(ResearchPlan plan) {
        PlanWrapper wrapper = new PlanWrapper(plan, sequenceGenerator.incrementAndGet());
        pendingStack.offer(wrapper);
        log.debug("Plan pushed to stack: id={}, priority={}, sequence={}, stackSize={}",
                plan.getId(), wrapper.getPriority(), wrapper.getSequence(), pendingStack.size());
    }

    /**
     * 压栈 - 添加计划到执行栈（指定优先级）
     *
     * @param plan     研究计划
     * @param priority 优先级（数值越大优先级越高）
     */
    public void push(ResearchPlan plan, int priority) {
        PlanWrapper wrapper = new PlanWrapper(plan, priority, sequenceGenerator.incrementAndGet());
        pendingStack.offer(wrapper);
        log.debug("Plan pushed to stack: id={}, priority={}, sequence={}, stackSize={}",
                plan.getId(), priority, wrapper.getSequence(), pendingStack.size());
    }

    /**
     * 出栈 - 获取下一个待执行计划
     * 按照优先级降序 + LIFO 原则返回计划
     *
     * @return Optional<ResearchPlan>
     */
    public Optional<ResearchPlan> pop() {
        PlanWrapper wrapper = pendingStack.poll();
        if (wrapper == null) {
            return Optional.empty();
        }

        executingPlans.put(wrapper.getPlanId(), wrapper);
        totalExecuted.incrementAndGet();

        log.debug("Plan popped from stack: id={}, priority={}, sequence={}, executingCount={}",
                wrapper.getPlanId(), wrapper.getPriority(), wrapper.getSequence(), executingPlans.size());

        return Optional.of(wrapper.getPlan());
    }

    /**
     * 标记计划开始执行
     */
    public void markExecuting(String planId) {
        PlanWrapper wrapper = executingPlans.get(planId);
        if (wrapper != null) {
            wrapper.setStartedAt(LocalDateTime.now());
            log.debug("Plan marked as executing: id={}", planId);
        }
    }

    /**
     * 标记计划完成
     */
    public void markCompleted(String planId) {
        PlanWrapper wrapper = executingPlans.remove(planId);
        if (wrapper != null) {
            wrapper.setCompletedAt(LocalDateTime.now());
            totalCompleted.incrementAndGet();
            log.debug("Plan marked as completed: id={}", planId);
        }
    }

    /**
     * 标记计划失败
     */
    public void markFailed(String planId, String errorMessage) {
        PlanWrapper wrapper = executingPlans.remove(planId);
        if (wrapper != null) {
            wrapper.setFailedAt(LocalDateTime.now());
            wrapper.setErrorMessage(errorMessage);
            log.debug("Plan marked as failed: id={}, error={}", planId, errorMessage);
        }
    }

    /**
     * 重新入栈（用于父计划等待子计划完成后恢复）
     *
     * @param planId   计划ID
     * @param priority 优先级
     */
    public void rePush(String planId, int priority) {
        // 从执行中移除
        PlanWrapper wrapper = executingPlans.remove(planId);
        if (wrapper != null) {
            // 更新优先级并重新入栈（分配新的序列号确保在队列中的位置）
            wrapper.setPriority(priority);
            wrapper.setSequence(sequenceGenerator.incrementAndGet());
            wrapper.setResumedAt(LocalDateTime.now());
            pendingStack.offer(wrapper);
            log.debug("Plan re-pushed to stack: id={}, priority={}, sequence={}",
                    planId, priority, wrapper.getSequence());
        }
    }

    /**
     * 是否还有待执行计划
     */
    public boolean hasPending() {
        return !pendingStack.isEmpty();
    }

    /**
     * 获取待执行计划数量
     */
    public int getPendingCount() {
        return pendingStack.size();
    }

    /**
     * 获取执行中计划数量
     */
    public int getExecutingCount() {
        return executingPlans.size();
    }

    /**
     * 获取统计信息
     */
    public StackStats getStats() {
        return StackStats.builder()
                .pendingCount(pendingStack.size())
                .executingCount(executingPlans.size())
                .totalExecuted(totalExecuted.get())
                .totalCompleted(totalCompleted.get())
                .build();
    }

    /**
     * 查看栈顶计划（不移除）
     */
    public Optional<ResearchPlan> peek() {
        return Optional.ofNullable(pendingStack.peek())
                .map(PlanWrapper::getPlan);
    }

    /**
     * 清空栈
     */
    public void clear() {
        pendingStack.clear();
        executingPlans.clear();
        sequenceGenerator.set(0);
        log.info("ExecutorStack cleared");
    }

    /**
     * 获取所有待执行计划ID（按优先级排序）
     */
    public List<String> getPendingPlanIds() {
        return pendingStack.stream()
                .sorted(PLAN_COMPARATOR)
                .map(PlanWrapper::getPlanId)
                .collect(Collectors.toList());
    }

    /**
     * 获取执行中计划ID
     */
    public List<String> getExecutingPlanIds() {
        return List.copyOf(executingPlans.keySet());
    }

    /**
     * 计划包装器
     */
    @Getter
    public static class PlanWrapper {
        private final ResearchPlan plan;
        private final LocalDateTime createdAt;
        private volatile int priority;
        private volatile long sequence;  // 序列号，用于LIFO排序
        private volatile LocalDateTime startedAt;
        private volatile LocalDateTime completedAt;
        private volatile LocalDateTime failedAt;
        private volatile LocalDateTime resumedAt;
        private volatile String errorMessage;

        public PlanWrapper(ResearchPlan plan, long sequence) {
            this.plan = plan;
            this.createdAt = LocalDateTime.now();
            this.priority = plan.getPriority() != null ? plan.getPriority() : 0;
            this.sequence = sequence;
        }

        public PlanWrapper(ResearchPlan plan, int priority, long sequence) {
            this.plan = plan;
            this.createdAt = LocalDateTime.now();
            this.priority = priority;
            this.sequence = sequence;
        }

        public String getPlanId() {
            return plan.getId();
        }

        public void setPriority(int priority) {
            this.priority = priority;
        }

        public void setSequence(long sequence) {
            this.sequence = sequence;
        }

        public void setStartedAt(LocalDateTime startedAt) {
            this.startedAt = startedAt;
        }

        public void setCompletedAt(LocalDateTime completedAt) {
            this.completedAt = completedAt;
        }

        public void setFailedAt(LocalDateTime failedAt) {
            this.failedAt = failedAt;
        }

        public void setResumedAt(LocalDateTime resumedAt) {
            this.resumedAt = resumedAt;
        }

        public void setErrorMessage(String errorMessage) {
            this.errorMessage = errorMessage;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            PlanWrapper that = (PlanWrapper) o;
            return plan.getId().equals(that.plan.getId());
        }

        @Override
        public int hashCode() {
            return plan.getId().hashCode();
        }
    }

    /**
     * 栈统计信息
     */
    @lombok.Builder
    @lombok.Data
    public static class StackStats {
        private final int pendingCount;
        private final int executingCount;
        private final int totalExecuted;
        private final int totalCompleted;
    }
}
