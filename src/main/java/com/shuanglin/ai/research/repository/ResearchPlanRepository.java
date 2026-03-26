package com.shuanglin.ai.research.repository;

import com.shuanglin.dao.research.ResearchPlan;
import com.shuanglin.dao.research.enums.ResearchPlanStatus;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 研究计划Repository
 */
@Repository
public interface ResearchPlanRepository extends MongoRepository<ResearchPlan, String> {

    /**
     * 根据任务ID查询所有计划
     */
    List<ResearchPlan> findByTaskIdOrderByCreatedAtAsc(String taskId);

    /**
     * 根据任务ID查询状态为指定状态的计划
     */
    List<ResearchPlan> findByTaskIdAndStatus(String taskId, ResearchPlanStatus status);

    /**
     * 根据父计划ID查询延伸计划
     */
    List<ResearchPlan> findByParentPlanIdOrderByCreatedAtAsc(String parentPlanId);

    /**
     * 根据任务ID和深度查询计划
     */
    List<ResearchPlan> findByTaskIdAndDepth(String taskId, Integer depth);

    /**
     * 根据任务ID统计计划数量
     */
    long countByTaskId(String taskId);

    /**
     * 根据任务ID统计已完成计划数量
     */
    long countByTaskIdAndStatus(String taskId, ResearchPlanStatus status);

    /**
     * 根据任务ID和状态查询计划
     */
    List<ResearchPlan> findByTaskIdAndStatusIn(String taskId, List<ResearchPlanStatus> statuses);

    /**
     * 根据任务ID查询所有计划（不分页）
     */
    List<ResearchPlan> findByTaskId(String taskId);
}
