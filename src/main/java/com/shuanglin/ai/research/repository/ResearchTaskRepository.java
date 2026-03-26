package com.shuanglin.ai.research.repository;

import com.shuanglin.dao.research.ResearchTask;
import com.shuanglin.dao.research.ResearchTask.TaskStatus;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 研究任务Repository
 */
@Repository
public interface ResearchTaskRepository extends MongoRepository<ResearchTask, String> {

    /**
     * 根据用户ID查询任务列表
     */
    List<ResearchTask> findByUserIdOrderByCreatedAtDesc(String userId);

    /**
     * 根据群组ID查询任务列表
     */
    List<ResearchTask> findByGroupIdOrderByCreatedAtDesc(String groupId);

    /**
     * 根据状态查询任务列表
     */
    List<ResearchTask> findByStatusOrderByCreatedAtDesc(TaskStatus status);

    /**
     * 根据用户ID和状态查询任务列表
     */
    List<ResearchTask> findByUserIdAndStatusOrderByCreatedAtDesc(String userId, TaskStatus status);

    /**
     * 查询进行中的任务
     */
    List<ResearchTask> findByStatusInOrderByCreatedAtDesc(List<TaskStatus> statuses);

    /**
     * 根据书籍UUID查询任务列表
     */
    List<ResearchTask> findByBookUuidOrderByCreatedAtDesc(String bookUuid);
}
