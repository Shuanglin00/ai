package com.shuanglin.ai.novel.service;

import com.shuanglin.ai.novel.service.NovelKnowledgeBaseService.*;
import com.shuanglin.dao.model.EntityRegistry;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 小说知识库评估服务
 * <p>
 * 负责评估知识库的召回率、准确率和整体质量
 * </p>
 *
 * <h3>评估指标</h3>
 * <ul>
 *     <li><b>召回率 (Recall)</b>: 检索出的相关章节数 / 应召回的相关章节总数</li>
 *     <li><b>精确率 (Precision)</b>: 检索出的相关章节数 / 检索出的章节总数</li>
 *     <li><b>问答质量</b>: LLM 评估回答质量（1-5 分）</li>
 * </ul>
 *
 * @author Shuanglin
 */
@Slf4j
@Service
public class KnowledgeEvaluationService {

    private final MongoTemplate mongoTemplate;

    public KnowledgeEvaluationService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    /**
     * 执行召回率测试
     *
     * @param bookUuid 书籍 UUID
     * @param testCases 测试用例
     * @return 测试结果
     */
    public RecallTestResult executeRecallTest(String bookUuid, List<RecallTestCase> testCases) {
        log.info("========== 开始召回率测试 ==========");
        log.info("书籍：{}, 测试用例数：{}", bookUuid, testCases.size());

        RecallTestResult result = new RecallTestResult();
        result.setBookUuid(bookUuid);
        result.setTotalCases(testCases.size());

        for (RecallTestCase testCase : testCases) {
            try {
                // TODO: 执行向量检索
                // List<MetadataCollectionEntity> retrieved = searchChapters(bookUuid, testCase.getQuery(), 10);
                List<Integer> retrievedChapterIndices = new ArrayList<>(); // 临时实现

                // 计算召回率和精确率
                double recall = calculateRecall(testCase.getExpectedChapters(), retrievedChapterIndices);
                double precision = calculatePrecision(testCase.getExpectedChapters(), retrievedChapterIndices);

                TestCaseResult caseResult = new TestCaseResult();
                caseResult.setQuery(testCase.getQuery());
                caseResult.setExpectedChapters(testCase.getExpectedChapters());
                caseResult.setRetrievedChapters(retrievedChapterIndices);
                caseResult.setRecall(recall);
                caseResult.setPrecision(precision);
                caseResult.setSuccess(recall > 0);

                result.addCaseResult(caseResult);
                result.addRecallScore(recall);
                result.addPrecisionScore(precision);

                log.info("查询'{}' - 召回率：{:.2f}, 精确率：{:.2f}",
                        testCase.getQuery(), recall, precision);

            } catch (Exception e) {
                log.error("测试用例执行失败：{}", testCase.getQuery(), e);
                result.incrementFailedCases();
            }
        }

        // 计算平均指标
        result.setAvgRecall(calculateAverage(result.getRecallScores()));
        result.setAvgPrecision(calculateAverage(result.getPrecisionScores()));

        log.info("========== 召回率测试完成 ==========");
        log.info("平均召回率：{:.2f}, 平均精确率：{:.2f}", result.getAvgRecall(), result.getAvgPrecision());

        return result;
    }

    /**
     * 执行问答质量测试
     *
     * @param bookUuid 书籍 UUID
     * @param config 测试配置
     * @return 测试结果
     */
    public QaTestResult executeQaTest(String bookUuid, QaTestConfig config) {
        log.info("========== 开始问答质量测试 ==========");
        log.info("书籍：{}, 配置：{}", bookUuid, config);

        QaTestResult result = new QaTestResult();
        result.setBookUuid(bookUuid);
        result.setConfig(config);

        try {
            // 1. 获取实体列表
            List<EntityRegistry> entities = mongoTemplate.find(
                    Query.query(Criteria.where("bookUuid").is(bookUuid)),
                    EntityRegistry.class, "entity_registry");

            log.info("找到 {} 个实体", entities.size());

            // 2. 生成测试问题
            List<GeneratedQuestion> questions = generateQuestions(entities, config.getQuestionsPerEntity());
            result.setTotalQuestions(questions.size());

            log.info("生成了 {} 个测试问题", questions.size());

            // 3. 执行问答并评估
            for (GeneratedQuestion question : questions) {
                try {
                    // TODO: 检索相关章节
                    // List<MetadataCollectionEntity> context = searchChapters(bookUuid, question.getQuestion(), 5);

                    // TODO: 调用 LLM 回答
                    String answer = "临时回答";

                    // TODO: 评估回答质量
                    int score = 3; // 临时评分

                    QuestionResult questionResult = new QuestionResult();
                    questionResult.setQuestion(question);
                    questionResult.setAnswer(answer);
                    questionResult.setScore(score);

                    result.addQuestionResult(questionResult);
                    result.addScore(score);

                    log.info("问题'{}' - 得分：{}", question.getQuestion(), score);

                } catch (Exception e) {
                    log.error("问答失败：{}", question.getQuestion(), e);
                    result.incrementFailedQuestions();
                }
            }

            result.setAvgScore(calculateAverage(result.getScores()));
            result.setSuccess(true);

        } catch (Exception e) {
            log.error("问答测试失败", e);
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage());
        }

        log.info("========== 问答测试完成 ==========");
        log.info("平均得分：{:.2f}/5.0", result.getAvgScore());

        return result;
    }

    /**
     * 生成测试问题
     */
    private List<GeneratedQuestion> generateQuestions(List<EntityRegistry> entities, int questionsPerEntity) {
        List<GeneratedQuestion> questions = new ArrayList<>();

        for (EntityRegistry entity : entities) {
            // 事实性问题
            questions.add(new GeneratedQuestion(
                    entity.getStandardName(),
                    String.format("%s是谁？", entity.getStandardName()),
                    "fact"
            ));

            if (questionsPerEntity > 1) {
                // 关系性问题
                questions.add(new GeneratedQuestion(
                        entity.getStandardName(),
                        String.format("%s和其他角色有什么关系？", entity.getStandardName()),
                        "relationship"
            ));
            }

            if (questions.size() >= entities.size() * questionsPerEntity) {
                break;
            }
        }

        return questions;
    }

    /**
     * 计算召回率
     */
    private double calculateRecall(List<Integer> expected, List<Integer> retrieved) {
        if (expected.isEmpty()) {
            return 0;
        }
        return intersectionSize(expected, retrieved) / (double) expected.size();
    }

    /**
     * 计算精确率
     */
    private double calculatePrecision(List<Integer> expected, List<Integer> retrieved) {
        if (retrieved.isEmpty()) {
            return 0;
        }
        return intersectionSize(expected, retrieved) / (double) retrieved.size();
    }

    /**
     * 计算交集大小
     */
    private int intersectionSize(List<Integer> list1, List<Integer> list2) {
        return (int) list1.stream()
                .filter(list2::contains)
                .count();
    }

    /**
     * 计算平均值
     */
    private double calculateAverage(List<? extends Number> scores) {
        if (scores.isEmpty()) {
            return 0;
        }
        return scores.stream()
                .mapToDouble(Number::doubleValue)
                .average()
                .orElse(0);
    }

    // ========== 数据类 ==========

    /**
     * 召回率测试结果
     */
    @Data
    public static class RecallTestResult {
        private String bookUuid;
        private int totalCases;
        private int failedCases;
        private List<TestCaseResult> caseResults = new ArrayList<>();
        private List<Double> recallScores = new ArrayList<>();
        private List<Double> precisionScores = new ArrayList<>();
        private double avgRecall;
        private double avgPrecision;

        public void addCaseResult(TestCaseResult result) {
            this.caseResults.add(result);
        }

        public void addRecallScore(double score) {
            this.recallScores.add(score);
        }

        public void addPrecisionScore(double score) {
            this.precisionScores.add(score);
        }

        public void incrementFailedCases() {
            this.failedCases++;
        }
    }

    /**
     * 单个测试用例结果
     */
    @Data
    public static class TestCaseResult {
        private String query;
        private List<Integer> expectedChapters;
        private List<Integer> retrievedChapters;
        private double recall;
        private double precision;
        private boolean success;
    }

    /**
     * 召回率测试用例
     */
    @Data
    public static class RecallTestCase {
        private String query;
        private List<Integer> expectedChapters;

        public RecallTestCase(String query, List<Integer> expectedChapters) {
            this.query = query;
            this.expectedChapters = expectedChapters;
        }

        /**
         * 创建测试用例
         *
         * @param query 查询语句
         * @param expectedChapters 预期召回的章节列表
         */
        public static RecallTestCase of(String query, Integer... expectedChapters) {
            return new RecallTestCase(query, List.of(expectedChapters));
        }
    }

    /**
     * 问答测试结果
     */
    @Data
    public static class QaTestResult {
        private String bookUuid;
        private QaTestConfig config;
        private boolean success;
        private String errorMessage;
        private int totalQuestions;
        private int failedQuestions;
        private List<QuestionResult> questionResults = new ArrayList<>();
        private List<Integer> scores = new ArrayList<>();
        private double avgScore;

        public void addQuestionResult(QuestionResult result) {
            this.questionResults.add(result);
        }

        public void addScore(int score) {
            this.scores.add(score);
        }

        public void incrementFailedQuestions() {
            this.failedQuestions++;
        }
    }

    /**
     * 问答测试配置
     */
    @Data
    public static class QaTestConfig {
        /**
         * 每个实体生成的问题数
         */
        private int questionsPerEntity = 2;

        /**
         * 最大问题数
         */
        private int maxQuestions = 50;
    }

    /**
     * 生成的问题
     */
    @Data
    public static class GeneratedQuestion {
        private String entityName;
        private String question;
        private String type;

        public GeneratedQuestion(String entityName, String question, String type) {
            this.entityName = entityName;
            this.question = question;
            this.type = type;
        }
    }

    /**
     * 问题回答结果
     */
    @Data
    public static class QuestionResult {
        private GeneratedQuestion question;
        private String answer;
        private int score;
        private List<Integer> contextChapters;
    }
}
