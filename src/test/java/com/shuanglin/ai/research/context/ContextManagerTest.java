package com.shuanglin.ai.research.context;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.dao.research.ResearchPlan;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ContextManager 单元测试
 * 验证链式引用上下文管理功能
 */
class ContextManagerTest {

    private ContextManager contextManager;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        contextManager = new ContextManager(objectMapper);
    }

    @Test
    void testCreateRootContext() {
        Map<String, Object> initialData = new HashMap<>();
        initialData.put("key1", "value1");

        String contextId = contextManager.createRootContext(initialData);

        assertNotNull(contextId);
        assertTrue(contextId.startsWith("ctx_"));

        Map<String, Object> loaded = contextManager.loadFullContext(contextId);
        assertEquals("value1", loaded.get("key1"));
    }

    @Test
    void testCreateRootContext_Empty() {
        String contextId = contextManager.createRootContext();

        assertNotNull(contextId);

        Map<String, Object> loaded = contextManager.loadFullContext(contextId);
        assertTrue(loaded.isEmpty());
    }

    @Test
    void testCreateChildContext() {
        // 创建父上下文
        Map<String, Object> parentData = new HashMap<>();
        parentData.put("parentKey", "parentValue");
        String parentId = contextManager.createRootContext(parentData);

        // 创建子上下文
        Map<String, Object> childData = new HashMap<>();
        childData.put("childKey", "childValue");
        String childId = contextManager.createChildContext(parentId, childData);

        assertNotNull(childId);

        // 加载子上下文应该包含父上下文的数据
        Map<String, Object> loaded = contextManager.loadFullContext(childId);
        assertEquals("parentValue", loaded.get("parentKey"));
        assertEquals("childValue", loaded.get("childKey"));
    }

    @Test
    void testCreateChildContext_EmptyDelta() {
        String parentId = contextManager.createRootContext();
        String childId = contextManager.createChildContext(parentId);

        assertNotNull(childId);

        Map<String, Object> loaded = contextManager.loadFullContext(childId);
        assertTrue(loaded.isEmpty());
    }

    @Test
    void testCreateChildContext_NonExistentParent() {
        assertThrows(IllegalArgumentException.class, () -> {
            contextManager.createChildContext("non-existent", new HashMap<>());
        });
    }

    @Test
    void testChildOverridesParent() {
        // 创建父上下文
        Map<String, Object> parentData = new HashMap<>();
        parentData.put("sharedKey", "parentValue");
        String parentId = contextManager.createRootContext(parentData);

        // 创建子上下文，覆盖父的值
        Map<String, Object> childData = new HashMap<>();
        childData.put("sharedKey", "childValue");
        String childId = contextManager.createChildContext(parentId, childData);

        // 子值应该覆盖父值
        Map<String, Object> loaded = contextManager.loadFullContext(childId);
        assertEquals("childValue", loaded.get("sharedKey"));
    }

    @Test
    void testDeepChain() {
        // 创建深度链条: root -> child1 -> child2
        String rootId = contextManager.createRootContext();
        contextManager.updateDelta(rootId, "level", "root");

        String child1Id = contextManager.createChildContext(rootId);
        contextManager.updateDelta(child1Id, "level", "child1");

        String child2Id = contextManager.createChildContext(child1Id);
        contextManager.updateDelta(child2Id, "level", "child2");

        // 验证链条
        List<String> chain = contextManager.getContextChain(child2Id);
        assertEquals(3, chain.size());
        assertEquals(rootId, chain.get(0));
        assertEquals(child1Id, chain.get(1));
        assertEquals(child2Id, chain.get(2));

        // 验证每个节点的值
        assertEquals("root", contextManager.getValue(rootId, "level"));
        assertEquals("child1", contextManager.getValue(child1Id, "level"));
        assertEquals("child2", contextManager.getValue(child2Id, "level"));
    }

    @Test
    void testGetValue() {
        Map<String, Object> data = new HashMap<>();
        data.put("searchResults", "搜索结果");
        data.put("confidence", 0.85);

        String contextId = contextManager.createRootContext(data);

        assertEquals("搜索结果", contextManager.getValue(contextId, "searchResults"));
        assertEquals(0.85, contextManager.getValue(contextId, "confidence"));
        assertNull(contextManager.getValue(contextId, "nonExistent"));
    }

    @Test
    void testUpdateDelta() {
        String contextId = contextManager.createRootContext();

        contextManager.updateDelta(contextId, "newKey", "newValue");

        Map<String, Object> loaded = contextManager.loadFullContext(contextId);
        assertEquals("newValue", loaded.get("newKey"));
    }

    @Test
    void testUpdateDeltaBatch() {
        String contextId = contextManager.createRootContext();

        Map<String, Object> updates = new HashMap<>();
        updates.put("key1", "value1");
        updates.put("key2", "value2");

        contextManager.updateDeltaBatch(contextId, updates);

        Map<String, Object> loaded = contextManager.loadFullContext(contextId);
        assertEquals("value1", loaded.get("key1"));
        assertEquals("value2", loaded.get("key2"));
    }

    @Test
    void testUpdateContext() {
        String contextId = contextManager.createRootContext();

        Map<String, Object> updates = new HashMap<>();
        updates.put("key1", "value1");

        contextManager.updateContext(contextId, updates);

        Map<String, Object> loaded = contextManager.loadContext(contextId);
        assertEquals("value1", loaded.get("key1"));
    }

    @Test
    void testLoadPartialContext() {
        Map<String, Object> data = new HashMap<>();
        data.put("key1", "value1");
        data.put("key2", "value2");
        data.put("key3", "value3");

        String contextId = contextManager.createRootContext(data);

        Map<String, Object> partial = contextManager.loadPartialContext(
                contextId, List.of("key1", "key3"));

        assertEquals(2, partial.size());
        assertEquals("value1", partial.get("key1"));
        assertEquals("value3", partial.get("key3"));
        assertNull(partial.get("key2"));
    }

    @Test
    void testGetParentId() {
        String parentId = contextManager.createRootContext();
        String childId = contextManager.createChildContext(parentId);

        assertNull(contextManager.getParentId(parentId));
        assertEquals(parentId, contextManager.getParentId(childId));
    }

    @Test
    void testDeleteContext() {
        String rootId = contextManager.createRootContext();
        String child1Id = contextManager.createChildContext(rootId);
        String child2Id = contextManager.createChildContext(rootId);
        String grandChildId = contextManager.createChildContext(child1Id);

        // 删除根节点及其所有子节点
        contextManager.deleteContext(rootId);

        // 验证所有节点都被删除
        assertTrue(contextManager.loadFullContext(rootId).isEmpty());
        assertTrue(contextManager.loadFullContext(child1Id).isEmpty());
        assertTrue(contextManager.loadFullContext(child2Id).isEmpty());
        assertTrue(contextManager.loadFullContext(grandChildId).isEmpty());
    }

    @Test
    void testConvertLegacyContext() {
        ResearchPlan.PlanContext legacyContext = new ResearchPlan.PlanContext();
        legacyContext.setSearchResults("搜索结果");
        legacyContext.setReadingNotes("阅读笔记");
        legacyContext.setThinkingContent("思考内容");

        Map<String, Object> converted = contextManager.convertLegacyContext(legacyContext);

        assertEquals("搜索结果", converted.get("searchResults"));
        assertEquals("阅读笔记", converted.get("readingNotes"));
        assertEquals("思考内容", converted.get("thinkingContent"));
    }

    @Test
    void testConvertLegacyContext_Null() {
        Map<String, Object> converted = contextManager.convertLegacyContext(null);
        assertTrue(converted.isEmpty());
    }

    @Test
    void testSerializeAndDeserialize() {
        Map<String, Object> data = new HashMap<>();
        data.put("query", "测试查询");
        data.put("results", List.of("结果1", "结果2"));

        String contextId = contextManager.createRootContext(data);
        String json = contextManager.serializeContext(contextId);

        assertNotNull(json);
        assertTrue(json.contains("测试查询"));

        // 反序列化
        String newContextId = contextManager.deserializeContext(json);
        Map<String, Object> loaded = contextManager.loadFullContext(newContextId);

        assertEquals("测试查询", loaded.get("query"));
    }

    @Test
    void testGetStats() {
        String root1 = contextManager.createRootContext();
        String root2 = contextManager.createRootContext();
        contextManager.createChildContext(root1);
        contextManager.createChildContext(root1);

        ContextManager.ContextStats stats = contextManager.getStats();

        assertEquals(4, stats.getTotalNodes());
        assertEquals(2, stats.getRootNodes());
        assertEquals(2, stats.getChildNodes());
    }

    @Test
    void testClear() {
        contextManager.createRootContext();
        contextManager.createRootContext();

        assertEquals(2, contextManager.getStats().getTotalNodes());

        contextManager.clear();

        assertEquals(0, contextManager.getStats().getTotalNodes());
    }
}
