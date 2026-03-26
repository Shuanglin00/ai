package com.shuanglin.ai.novel.util;

import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.neo4j.driver.Values;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Neo4j 查询工具类
 * 提供安全的参数化 Cypher 查询方法
 */
@Slf4j
@Component
public class Neo4jQueryHelper {

    @Autowired
    private Driver novelNeo4jDriver;

    /**
     * 查询实体状态
     *
     * @param bookUuid   书籍UUID
     * @param entityName 实体名称
     * @return 实体状态列表
     */
    public List<Map<String, Object>> queryEntityStates(String bookUuid, String entityName) {
        List<Map<String, Object>> states = new ArrayList<>();
        String cypher =
                "MATCH (e:Entity {bookUuid: $bookUuid, name: $name})-[:HAS_STATE|CURRENT_STATE]->(s:State) " +
                "RETURN s.stateType as stateType, s.stateValue as stateValue, s.valid_from_chapter as fromChapter " +
                "ORDER BY s.valid_from_chapter DESC";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters("bookUuid", bookUuid, "name", entityName));
            while (result.hasNext()) {
                var record = result.next();
                Map<String, Object> state = new HashMap<>();
                state.put("stateType", record.get("stateType").asString());
                state.put("stateValue", record.get("stateValue").asString());
                if (!record.get("fromChapter").isNull()) {
                    state.put("fromChapter", record.get("fromChapter").asInt());
                }
                states.add(state);
            }
        } catch (Exception e) {
            log.warn("查询实体状态失败: {}", entityName, e);
        }
        return states;
    }

    /**
     * 查询实体事件
     *
     * @param bookUuid   书籍UUID
     * @param entityName 实体名称
     * @param limit      返回最大数量
     * @return 实体事件列表
     */
    public List<Map<String, Object>> queryEntityEvents(String bookUuid, String entityName, int limit) {
        List<Map<String, Object>> events = new ArrayList<>();
        String cypher =
                "MATCH (e:Entity {bookUuid: $bookUuid, name: $name})-[:PARTICIPATED_IN]->(ev:Event) " +
                "RETURN ev.chapterIndex as chapterIndex, ev.eventType as eventType, ev.description as description " +
                "ORDER BY ev.chapterIndex DESC LIMIT $limit";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters(
                    "bookUuid", bookUuid,
                    "name", entityName,
                    "limit", limit));
            while (result.hasNext()) {
                var record = result.next();
                Map<String, Object> event = new HashMap<>();
                event.put("chapterIndex", record.get("chapterIndex").asInt());
                event.put("eventType", record.get("eventType").asString());
                event.put("description", record.get("description").asString());
                events.add(event);
            }
        } catch (Exception e) {
            log.warn("查询实体事件失败: {}", entityName, e);
        }
        return events;
    }

    /**
     * 查询实体事件（默认限制10条）
     *
     * @param bookUuid   书籍UUID
     * @param entityName 实体名称
     * @return 实体事件列表
     */
    public List<Map<String, Object>> queryEntityEvents(String bookUuid, String entityName) {
        return queryEntityEvents(bookUuid, entityName, 10);
    }

    /**
     * 查询最近事件
     *
     * @param bookUuid 书籍UUID
     * @param limit    返回最大数量
     * @return 事件列表
     */
    public List<Map<String, Object>> queryRecentEvents(String bookUuid, int limit) {
        List<Map<String, Object>> events = new ArrayList<>();
        String cypher =
                "MATCH (ev:Event {bookUuid: $bookUuid}) " +
                "RETURN ev.chapterIndex as chapterIndex, ev.eventType as eventType, ev.description as description " +
                "ORDER BY ev.chapterIndex DESC LIMIT $limit";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters("bookUuid", bookUuid, "limit", limit));
            while (result.hasNext()) {
                var record = result.next();
                Map<String, Object> event = new HashMap<>();
                event.put("chapterIndex", record.get("chapterIndex").asInt());
                event.put("eventType", record.get("eventType").asString());
                event.put("description", record.get("description").asString());
                events.add(event);
            }
        } catch (Exception e) {
            log.warn("查询最近事件失败", e);
        }
        return events;
    }

    /**
     * 查询实体详细信息
     *
     * @param bookUuid   书籍UUID
     * @param entityName 实体名称
     * @return 实体信息，如果不存在返回null
     */
    public Map<String, Object> queryEntityInfo(String bookUuid, String entityName) {
        String cypher =
                "MATCH (e:Entity {bookUuid: $bookUuid, name: $name}) " +
                "RETURN e.name as name, e.entityType as type " +
                "LIMIT 1";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters("bookUuid", bookUuid, "name", entityName));
            if (result.hasNext()) {
                var record = result.next();
                Map<String, Object> info = new HashMap<>();
                info.put("name", record.get("name").asString());
                info.put("type", record.get("type").asString());
                return info;
            }
        } catch (Exception e) {
            log.warn("查询实体信息失败: {}", entityName, e);
        }
        return null;
    }

    /**
     * 查询人物完整状态（用于NovelWriteService）
     *
     * @param bookUuid      书籍UUID
     * @param characterName 人物名称
     * @return 状态信息列表
     */
    public List<Map<String, Object>> queryCharacterFullStates(String bookUuid, String characterName) {
        List<Map<String, Object>> states = new ArrayList<>();
        String cypher =
                "MATCH (e:Entity {bookUuid: $bookUuid, name: $name})-[:HAS_STATE|CURRENT_STATE]->(s:State) " +
                "RETURN s.stateType as type, s.stateValue as value, " +
                "       s.valid_from_chapter as fromChapter, s.valid_to_chapter as toChapter " +
                "ORDER BY s.valid_from_chapter DESC";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters("bookUuid", bookUuid, "name", characterName));
            while (result.hasNext()) {
                var record = result.next();
                Map<String, Object> state = new HashMap<>();
                state.put("type", record.get("type").asString());
                state.put("value", record.get("value").asString());
                state.put("fromChapter", record.get("fromChapter").asInt());
                if (!record.get("toChapter").isNull()) {
                    state.put("toChapter", record.get("toChapter").asInt());
                }
                states.add(state);
            }
        } catch (Exception e) {
            log.error("查询人物状态失败: {}", characterName, e);
        }
        return states;
    }

    /**
     * 查询实体状态（用于NovelWriteService，限制5条）
     *
     * @param bookUuid   书籍UUID
     * @param entityName 实体名称
     * @return 状态信息列表
     */
    public List<Map<String, Object>> queryEntityStatesWithLimit(String bookUuid, String entityName) {
        List<Map<String, Object>> states = new ArrayList<>();
        String cypher =
                "MATCH (e:Entity {bookUuid: $bookUuid, name: $name})-[:HAS_STATE|CURRENT_STATE]->(s:State) " +
                "RETURN s.stateType as type, s.stateValue as value " +
                "ORDER BY s.valid_from_chapter DESC " +
                "LIMIT 5";

        try (Session session = novelNeo4jDriver.session()) {
            Result result = session.run(cypher, Values.parameters("bookUuid", bookUuid, "name", entityName));
            while (result.hasNext()) {
                var record = result.next();
                Map<String, Object> state = new HashMap<>();
                state.put("type", record.get("type").asString());
                state.put("value", record.get("value").asString());
                states.add(state);
            }
        } catch (Exception e) {
            log.warn("查询实体状态失败: {}", entityName, e);
        }
        return states;
    }
}
