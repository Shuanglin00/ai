package com.shuanglin.ai.research.model;

import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ExecutorStack 单元测试
 * 验证 LIFO + 优先级栈的核心功能
 */
class ExecutorStackTest {

    private ExecutorStack executorStack;

    @BeforeEach
    void setUp() {
        executorStack = new ExecutorStack();
    }

    @Test
    void testPushAndPop_SinglePlan() {
        // 创建测试计划
        ResearchPlan plan = createPlan("plan1", 0, 10);

        // 压栈
        executorStack.push(plan);

        // 验证栈状态
        assertEquals(1, executorStack.getPendingCount());

        // 出栈
        Optional<ResearchPlan> popped = executorStack.pop();

        // 验证
        assertTrue(popped.isPresent());
        assertEquals("plan1", popped.get().getId());
        assertEquals(0, executorStack.getPendingCount());
    }

    @Test
    void testPushAndPop_MultiplePlans_LIFO() {
        // 创建多个计划，相同优先级
        ResearchPlan plan1 = createPlan("plan1", 0, 10);
        ResearchPlan plan2 = createPlan("plan2", 0, 10);
        ResearchPlan plan3 = createPlan("plan3", 0, 10);

        // 按顺序压栈
        executorStack.push(plan1);
        executorStack.push(plan2);
        executorStack.push(plan3);

        // 验证数量
        assertEquals(3, executorStack.getPendingCount());

        // 出栈应该是 LIFO: plan3, plan2, plan1
        assertEquals("plan3", executorStack.pop().get().getId());
        assertEquals("plan2", executorStack.pop().get().getId());
        assertEquals("plan1", executorStack.pop().get().getId());
    }

    @Test
    void testPriorityOrdering() {
        // 创建不同优先级的计划
        ResearchPlan lowPriority = createPlan("low", 0, 5);
        ResearchPlan highPriority = createPlan("high", 0, 20);
        ResearchPlan mediumPriority = createPlan("medium", 0, 10);

        // 按低->高->中顺序压栈
        executorStack.push(lowPriority);
        executorStack.push(highPriority);
        executorStack.push(mediumPriority);

        // 出栈顺序应该是：high(20) -> medium(10) -> low(5)
        assertEquals("high", executorStack.pop().get().getId());
        assertEquals("medium", executorStack.pop().get().getId());
        assertEquals("low", executorStack.pop().get().getId());
    }

    @Test
    void testPriorityAndLIFO_Combined() {
        // 相同优先级时应该遵循 LIFO
        ResearchPlan plan1 = createPlan("plan1", 0, 10);  // 先压入
        ResearchPlan plan2 = createPlan("plan2", 0, 10);  // 后压入
        ResearchPlan highPriority = createPlan("high", 0, 20);

        executorStack.push(plan1);
        executorStack.push(plan2);
        executorStack.push(highPriority);

        // 出栈：high(20) -> plan2(10, 后入) -> plan1(10, 先入)
        assertEquals("high", executorStack.pop().get().getId());
        assertEquals("plan2", executorStack.pop().get().getId());
        assertEquals("plan1", executorStack.pop().get().getId());
    }

    @Test
    void testMarkExecuting() {
        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        executorStack.pop();
        executorStack.markExecuting("plan1");

        assertEquals(0, executorStack.getPendingCount());
        assertEquals(1, executorStack.getExecutingCount());
    }

    @Test
    void testMarkCompleted() {
        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        executorStack.pop();
        executorStack.markExecuting("plan1");
        executorStack.markCompleted("plan1");

        assertEquals(0, executorStack.getPendingCount());
        assertEquals(0, executorStack.getExecutingCount());

        ExecutorStack.StackStats stats = executorStack.getStats();
        assertEquals(1, stats.getTotalCompleted());
    }

    @Test
    void testMarkFailed() {
        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        executorStack.pop();
        executorStack.markExecuting("plan1");
        executorStack.markFailed("plan1", "Test error");

        assertEquals(0, executorStack.getPendingCount());
        assertEquals(0, executorStack.getExecutingCount());
    }

    @Test
    void testRePush() {
        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        executorStack.pop();
        executorStack.markExecuting("plan1");

        // 重新压栈，降低优先级
        executorStack.rePush("plan1", 5);

        assertEquals(1, executorStack.getPendingCount());
        assertEquals(0, executorStack.getExecutingCount());

        Optional<ResearchPlan> popped = executorStack.pop();
        assertTrue(popped.isPresent());
        assertEquals("plan1", popped.get().getId());
    }

    @Test
    void testHasPending() {
        assertFalse(executorStack.hasPending());

        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        assertTrue(executorStack.hasPending());

        executorStack.pop();
        executorStack.markCompleted("plan1");

        assertFalse(executorStack.hasPending());
    }

    @Test
    void testPeek() {
        ResearchPlan plan = createPlan("plan1", 0, 10);
        executorStack.push(plan);

        Optional<ResearchPlan> peeked = executorStack.peek();
        assertTrue(peeked.isPresent());
        assertEquals("plan1", peeked.get().getId());

        // peek 不移除元素
        assertEquals(1, executorStack.getPendingCount());
    }

    @Test
    void testClear() {
        ResearchPlan plan1 = createPlan("plan1", 0, 10);
        ResearchPlan plan2 = createPlan("plan2", 0, 10);

        executorStack.push(plan1);
        executorStack.push(plan2);

        assertEquals(2, executorStack.getPendingCount());

        executorStack.clear();

        assertEquals(0, executorStack.getPendingCount());
        assertFalse(executorStack.hasPending());
    }

    @Test
    void testChildPriority_DepthFirst() {
        // 模拟深度优先场景：父计划分解为子计划
        ResearchPlan parent = createPlan("parent", 0, 10);
        ResearchPlan child1 = createPlan("child1", 1, 25);  // 子计划应该有更高优先级
        ResearchPlan child2 = createPlan("child2", 1, 26);  // 后创建的子计划优先级更高（LIFO）

        executorStack.push(parent);
        executorStack.push(child1);
        executorStack.push(child2);

        // 出栈顺序：child2(26) -> child1(25) -> parent(10)
        assertEquals("child2", executorStack.pop().get().getId());
        assertEquals("child1", executorStack.pop().get().getId());
        assertEquals("parent", executorStack.pop().get().getId());
    }

    // 辅助方法
    private ResearchPlan createPlan(String id, int depth, int priority) {
        ResearchPlan plan = new ResearchPlan();
        plan.setId(id);
        plan.setDepth(depth);
        plan.setPriority(priority);
        plan.setStatus(ResearchPlanStatus.PENDING);
        return plan;
    }
}
