package com.shuanglin.ai.novel.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.ai.langchain4j.assistant.KimiAssistant;
import com.shuanglin.ai.novel.util.Neo4jQueryHelper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 小说续写服务
 * 基于知识图谱进行交互式章节续写
 */
@Slf4j
@Service
public class NovelWriteService {

    @Autowired
    private KimiAssistant kimiAssistant;

    @Autowired
    private Driver novelNeo4jDriver;

    @Autowired
    private Neo4jQueryHelper neo4jQueryHelper;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 续写新章节
     *
     * @param bookUuid 书籍UUID
     * @param prompt   续写提示
     * @return 生成的章节内容
     */
    public String continueChapter(String bookUuid, ChapterPrompt prompt) {
        log.info("开始续写章节，书籍: {}, 标题: {}", bookUuid, prompt.getChapterTitle());

        // 1. 检索上下文
        WriteContext context = retrieveContext(bookUuid, prompt);

        // 2. 构建系统提示
        String systemPrompt = buildSystemPrompt(context, prompt);

        // 3. 构建用户提示
        String userPrompt = buildUserPrompt(prompt);

        // 4. 调用LLM生成
        return generate(systemPrompt, userPrompt);
    }

    /**
     * 基于概要生成章节
     *
     * @param bookUuid 书籍UUID
     * @param outline  情节概要
     * @param prompt   章节提示
     * @return 生成的章节内容
     */
    public String generateFromOutline(String bookUuid, String outline, ChapterPrompt prompt) {
        log.info("开始基于概要生成，书籍: {}, 概要: {}", bookUuid,
                outline.substring(0, Math.min(outline.length(), 50)));

        // 1. 检索上下文
        WriteContext context = retrieveContext(bookUuid, prompt);

        // 2. 构建系统提示（强调概要）
        String systemPrompt = buildOutlineSystemPrompt(context, prompt, outline);

        // 3. 构建用户提示
        String userPrompt = buildUserPrompt(prompt);

        // 4. 调用LLM生成
        return generate(systemPrompt, userPrompt);
    }

    /**
     * 问答功能
     *
     * @param bookUuid 书籍UUID
     * @param question 问题
     * @return 回答
     */
    public String answerQuestion(String bookUuid, String question) {
        log.info("问答查询，书籍: {}, 问题: {}", bookUuid, question);

        // 1. 从知识图谱检索相关信息
        List<EntityInfo> entities = queryRelatedEntities(bookUuid, question);
        List<EventInfo> events = queryRelatedEvents(bookUuid, question);

        // 2. 构建问答提示
        String systemPrompt = String.format("""
                # 小说知识问答助手

                你是专门回答小说相关问题的AI助手。请根据以下知识图谱信息回答问题。

                ## 人物信息
                %s

                ## 相关事件
                %s

                ## 回答要求
                1. 仅基于以上提供的信息回答
                2. 如果信息不足，说明"无法从已知信息中找到答案"
                3. 保持简洁明了
                """,
                formatEntities(entities),
                formatEvents(events)
        );

        // 3. 调用LLM
        return generate(systemPrompt, question);
    }

    /**
     * 获取人物当前状态
     *
     * @param bookUuid      书籍UUID
     * @param characterName 人物名称
     * @return 人物状态信息
     */
    public CharacterState getCharacterState(String bookUuid, String characterName) {
        log.debug("查询人物状态: {}", characterName);

        CharacterState state = new CharacterState();
        state.setCharacterName(characterName);

        // 查询当前状态
        List<Map<String, Object>> states = neo4jQueryHelper.queryCharacterFullStates(bookUuid, characterName);
        for (Map<String, Object> map : states) {
            StateInfo info = new StateInfo();
            info.setType((String) map.get("type"));
            info.setValue((String) map.get("value"));
            info.setFromChapter((Integer) map.get("fromChapter"));
            if (map.containsKey("toChapter")) {
                info.setToChapter((Integer) map.get("toChapter"));
            }
            state.addState(info);
        }

        // 查询历史事件
        List<Map<String, Object>> events = neo4jQueryHelper.queryEntityEvents(bookUuid, characterName, 10);
        for (Map<String, Object> map : events) {
            EventInfo info = new EventInfo();
            info.setChapterIndex((Integer) map.get("chapterIndex"));
            info.setType((String) map.get("eventType"));
            info.setDescription((String) map.get("description"));
            state.getRecentEvents().add(info);
        }

        return state;
    }

    /**
     * 检索写作上下文
     */
    private WriteContext retrieveContext(String bookUuid, ChapterPrompt prompt) {
        WriteContext context = new WriteContext();
        context.setBookUuid(bookUuid);

        // 提取提示中的实体名
        List<String> entityNames = extractEntityNames(prompt);

        // 查询相关实体和事件
        for (String name : entityNames) {
            EntityInfo info = new EntityInfo();
            info.setName(name);
            info.setStates(queryEntityStates(bookUuid, name));
            info.setEvents(queryEntityEvents(bookUuid, name));
            context.addEntity(info);
        }

        // 查询最近章节的事件
        context.setRecentEvents(queryRecentEvents(bookUuid, 5));

        return context;
    }

    /**
     * 提取提示中的实体名
     */
    private List<String> extractEntityNames(ChapterPrompt prompt) {
        Set<String> names = new HashSet<>();

        // 从各种字段中提取
        extractNamesFromText(names, prompt.getChapterTitle());
        extractNamesFromText(names, prompt.getRecentChaptersSummary());
        extractNamesFromText(names, prompt.getPlotOutline());

        return new ArrayList<>(names);
    }

    /**
     * 从文本中提取人名（简化实现）
     */
    private void extractNamesFromText(Set<String> names, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }

        // 简单的中文姓名识别规则
        // 实际项目中可以使用NER模型
        String[] words = text.split("[，。！？、\\s]+");
        for (String word : words) {
            // 假设2-4个字符的可能是人名
            if (word.length() >= 2 && word.length() <= 4) {
                // 排除常见非人名词
                if (!isCommonNonName(word)) {
                    names.add(word);
                }
            }
        }
    }

    /**
     * 判断是否常见非人名词
     */
    private boolean isCommonNonName(String word) {
        Set<String> nonNames = Set.of(
                "一个", "这个", "那个", "什么", "怎么", "为什么", "因为", "所以",
                "然后", "接着", "突然", "只见", "此时", "此刻", "后来", "之后"
        );
        return nonNames.contains(word);
    }

    /**
     * 查询实体状态
     */
    private List<StateInfo> queryEntityStates(String bookUuid, String entityName) {
        List<StateInfo> states = new ArrayList<>();
        List<Map<String, Object>> results = neo4jQueryHelper.queryEntityStatesWithLimit(bookUuid, entityName);

        for (Map<String, Object> map : results) {
            StateInfo info = new StateInfo();
            info.setType((String) map.get("type"));
            info.setValue((String) map.get("value"));
            states.add(info);
        }

        return states;
    }

    /**
     * 查询实体事件
     */
    private List<EventInfo> queryEntityEvents(String bookUuid, String entityName) {
        List<EventInfo> events = new ArrayList<>();
        List<Map<String, Object>> results = neo4jQueryHelper.queryEntityEvents(bookUuid, entityName, 10);

        for (Map<String, Object> map : results) {
            EventInfo info = new EventInfo();
            info.setChapterIndex((Integer) map.get("chapterIndex"));
            info.setType((String) map.get("eventType"));
            info.setDescription((String) map.get("description"));
            events.add(info);
        }

        return events;
    }

    /**
     * 查询最近事件
     */
    private List<EventInfo> queryRecentEvents(String bookUuid, int limit) {
        List<EventInfo> events = new ArrayList<>();
        List<Map<String, Object>> results = neo4jQueryHelper.queryRecentEvents(bookUuid, limit);

        for (Map<String, Object> map : results) {
            EventInfo info = new EventInfo();
            info.setChapterIndex((Integer) map.get("chapterIndex"));
            info.setType((String) map.get("eventType"));
            info.setDescription((String) map.get("description"));
            events.add(info);
        }

        return events;
    }

    /**
     * 查询相关问题实体
     */
    private List<EntityInfo> queryRelatedEntities(String bookUuid, String question) {
        // 简化实现：提取问题中的词作为实体名查询
        List<String> possibleNames = extractPossibleNames(question);
        List<EntityInfo> entities = new ArrayList<>();

        for (String name : possibleNames) {
            Map<String, Object> entityMap = neo4jQueryHelper.queryEntityInfo(bookUuid, name);
            if (entityMap != null) {
                EntityInfo info = new EntityInfo();
                info.setName((String) entityMap.get("name"));
                info.setType((String) entityMap.get("type"));
                info.setStates(queryEntityStates(bookUuid, info.getName()));
                entities.add(info);
            }
        }

        return entities;
    }

    /**
     * 查询相关问题事件
     */
    private List<EventInfo> queryRelatedEvents(String bookUuid, String question) {
        // 返回最近的事件作为参考
        return queryRecentEvents(bookUuid, 10);
    }

    /**
     * 提取可能的实体名
     */
    private List<String> extractPossibleNames(String text) {
        Set<String> names = new HashSet<>();
        extractNamesFromText(names, text);
        return new ArrayList<>(names);
    }

    /**
     * 构建系统提示
     */
    private String buildSystemPrompt(WriteContext context, ChapterPrompt prompt) {
        return String.format("""
                # 小说续写任务

                你是一位专业的小说作家，擅长根据已有剧情续写新章节。

                ## 写作风格
                - 类型：传统玄幻/仙侠小说
                - 语言：中文白话文，流畅自然
                - 叙事：第三人称全知视角

                ## 人物状态
                %s

                ## 近期事件
                %s

                ## 写作要求
                1. 严格遵循已有的人物设定和世界观
                2. 情节发展要符合逻辑，与前文衔接自然
                3. 保持人物性格一致性
                4. 适当描写环境、动作、心理活动
                5. 对话要符合人物身份

                ## 格式要求
                - 使用标准中文标点
                - 段落分明，层次分明
                - 字数控制在%d字左右
                """,
                formatContextEntities(context.getEntities()),
                formatContextEvents(context.getRecentEvents()),
                prompt.getTargetLength()
        );
    }

    /**
     * 构建概要模式系统提示
     */
    private String buildOutlineSystemPrompt(WriteContext context, ChapterPrompt prompt, String outline) {
        return String.format("""
                # 小说生成任务（概要模式）

                你是一位专业的小说作家，擅长根据情节概要展开详细描写。

                ## 核心概要（必须严格遵循）
                %s

                ## 人物状态参考
                %s

                ## 近期事件参考
                %s

                ## 写作要求
                1. **必须严格按照给定的概要展开**，不可偏离主线
                2. 在概要框架内补充细节描写
                3. 保持人物性格和世界观的连贯性
                4. 适当添加环境描写、动作描写、心理描写
                5. 对话要生动，符合人物特点

                ## 格式要求
                - 使用标准中文标点
                - 段落分明，层次分明
                - 字数控制在%d字左右
                """,
                outline,
                formatContextEntities(context.getEntities()),
                formatContextEvents(context.getRecentEvents()),
                prompt.getTargetLength()
        );
    }

    /**
     * 构建用户提示
     */
    private String buildUserPrompt(ChapterPrompt prompt) {
        StringBuilder sb = new StringBuilder();

        if (prompt.getChapterTitle() != null && !prompt.getChapterTitle().isEmpty()) {
            sb.append("## 章节标题\n").append(prompt.getChapterTitle()).append("\n\n");
        }

        if (prompt.getRecentChaptersSummary() != null && !prompt.getRecentChaptersSummary().isEmpty()) {
            sb.append("## 前文摘要\n").append(prompt.getRecentChaptersSummary()).append("\n\n");
        }

        if (prompt.getPlotOutline() != null && !prompt.getPlotOutline().isEmpty()) {
            sb.append("## 本章要点\n").append(prompt.getPlotOutline()).append("\n\n");
        }

        sb.append("请根据以上信息，创作本章内容。直接输出正文，不要包含标题。");

        return sb.toString();
    }

    /**
     * 格式化上下文实体
     */
    private String formatContextEntities(List<EntityInfo> entities) {
        if (entities == null || entities.isEmpty()) {
            return "暂无相关信息";
        }

        return entities.stream()
                .map(e -> {
                    StringBuilder sb = new StringBuilder("- " + e.getName());
                    if (e.getType() != null) {
                        sb.append(" [").append(e.getType()).append("]");
                    }
                    if (!e.getStates().isEmpty()) {
                        sb.append("：");
                        sb.append(e.getStates().stream()
                                .map(s -> s.getType() + "=" + s.getValue())
                                .collect(Collectors.joining(", ")));
                    }
                    return sb.toString();
                })
                .collect(Collectors.joining("\n"));
    }

    /**
     * 格式化上下文事件
     */
    private String formatContextEvents(List<EventInfo> events) {
        if (events == null || events.isEmpty()) {
            return "暂无相关信息";
        }

        return events.stream()
                .limit(5)
                .map(e -> String.format("- 第%d章 [%s]: %s",
                        e.getChapterIndex(),
                        e.getType(),
                        e.getDescription()))
                .collect(Collectors.joining("\n"));
    }

    /**
     * 格式化实体（用于问答）
     */
    private String formatEntities(List<EntityInfo> entities) {
        if (entities.isEmpty()) {
            return "无";
        }

        return entities.stream()
                .map(e -> {
                    String states = e.getStates().stream()
                            .map(s -> s.getType() + ": " + s.getValue())
                            .collect(Collectors.joining(", "));
                    return String.format("- %s (%s): %s", e.getName(), e.getType(), states);
                })
                .collect(Collectors.joining("\n"));
    }

    /**
     * 格式化事件（用于问答）
     */
    private String formatEvents(List<EventInfo> events) {
        if (events.isEmpty()) {
            return "无";
        }

        return events.stream()
                .limit(10)
                .map(e -> String.format("- 第%d章 [%s]: %s",
                        e.getChapterIndex(), e.getType(), e.getDescription()))
                .collect(Collectors.joining("\n"));
    }

    /**
     * 调用LLM生成内容
     */
    private String generate(String systemPrompt, String userPrompt) {
        try {
            // 组合系统提示和用户提示
            String fullPrompt = systemPrompt + "\n\n" + userPrompt;
            return kimiAssistant.chat(fullPrompt);
        } catch (Exception e) {
            log.error("LLM生成失败", e);
            return "生成失败: " + e.getMessage();
        }
    }

    // ========== 内部类 ==========

    @Data
    public static class ChapterPrompt {
        private String chapterTitle;
        private String recentChaptersSummary;
        private String plotOutline;
        private int targetLength = 3000;
    }

    @Data
    public static class WriteContext {
        private String bookUuid;
        private List<EntityInfo> entities = new ArrayList<>();
        private List<EventInfo> recentEvents = new ArrayList<>();

        public void addEntity(EntityInfo entity) {
            this.entities.add(entity);
        }
    }

    @Data
    public static class EntityInfo {
        private String name;
        private String type;
        private List<StateInfo> states = new ArrayList<>();
        private List<EventInfo> events = new ArrayList<>();
    }

    @Data
    public static class StateInfo {
        private String type;
        private String value;
        private int fromChapter;
        private Integer toChapter;
    }

    @Data
    public static class EventInfo {
        private int chapterIndex;
        private String type;
        private String description;
    }

    @Data
    public static class CharacterState {
        private String characterName;
        private List<StateInfo> states = new ArrayList<>();
        private List<EventInfo> recentEvents = new ArrayList<>();

        public void addState(StateInfo state) {
            this.states.add(state);
        }
    }
}
