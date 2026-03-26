package com.shuanglin.ai.research.model;

import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 计划队列
 * 管理所有待执行的计划，优先处理新增计划
 */
@Data
public class PlanQueue {

    /**
     * 待执行计划队列 (FIFO，优先处理新增)
     */
    private ConcurrentLinkedQueue<PlanWrapper> plans;

    /**
     * 已完成计划
     */
    private List<ResearchPlan> completedPlans;

    /**
     * 正在执行的计划
     */
    private PlanWrapper executingPlan;

    public PlanQueue() {
        this.plans = new ConcurrentLinkedQueue<>();
        this.completedPlans = new ArrayList<>();
    }

    /**
     * 添加新计划到队列尾部 (优先处理)
     */
    public void addPlan(ResearchPlan plan) {
        PlanWrapper wrapper = new PlanWrapper(plan, System.currentTimeMillis());
        plans.offer(wrapper);
    }

    /**
     * 获取下一个待执行计划
     * 优先返回最新添加的计划
     */
    public PlanWrapper getNextPlan() {
        return plans.poll();
    }

    /**
     * 标记计划完成
     */
    public void markCompleted(ResearchPlan plan) {
        completedPlans.add(plan);
    }

    /**
     * 是否还有待执行计划
     */
    public boolean hasPending() {
        return !plans.isEmpty() || executingPlan != null;
    }

    /**
     * 获取已完成计划数量
     */
    public int getCompletedCount() {
        return completedPlans.size();
    }

    /**
     * 获取待执行计划数量
     */
    public int getPendingCount() {
        return plans.size();
    }

    /**
     * 获取所有已完成计划
     */
    public List<ResearchPlan> getCompletedPlans() {
        return new ArrayList<>(completedPlans);
    }

    /**
     * 计划包装类 (包含计划和时间戳)
     */
    @Data
    public static class PlanWrapper {
        private final ResearchPlan plan;
        private final long addedTimestamp;

        public PlanWrapper(ResearchPlan plan, long addedTimestamp) {
            this.plan = plan;
            this.addedTimestamp = addedTimestamp;
        }
    }
}
