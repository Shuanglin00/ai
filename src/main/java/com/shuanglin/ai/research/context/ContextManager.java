package com.shuanglin.ai.research.context;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shuanglin.dao.research.ResearchPlan;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 上下文管理器
 * 使用链式引用方式管理研究计划的上下文
 * - 每个节点的上下文只存储增量（delta）变化
 * - 通过 parentId 链接到父节点
 * - 加载时向上遍历链条合并上下文
 */
@Slf4j
@Service
public class ContextManager {

    private final ObjectMapper objectMapper;

    /**
     * 上下文存储 (contextId -> ContextNode)
     */
    private final ConcurrentHashMap<String, ContextNode> contextStore;

    public ContextManager(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.contextStore = new ConcurrentHashMap<>();
    }

    /**
     * 创建根上下文（无父节点）
     *
     * @param initialData 初始数据
     * @return 新上下文ID
     */
    public String createRootContext(Map<String, Object> initialData) {
        String contextId = generateContextId();
        ContextNode node = ContextNode.builder()
                .contextId(contextId)
                .parentId(null)
                .delta(new HashMap<>(initialData != null ? initialData : Collections.emptyMap()))
                .createdAt(System.currentTimeMillis())
                .build();
        contextStore.put(contextId, node);
        log.debug("Created root context: id={}", contextId);
        return contextId;
    }

    /**
     * 创建子上下文（继承父节点）
     *
     * @param parentContextId 父上下文ID
     * @param delta           增量数据
     * @return 新上下文ID
     */
    public String createChildContext(String parentContextId, Map<String, Object> delta) {
        // 验证父上下文存在
        if (!contextStore.containsKey(parentContextId)) {
            throw new IllegalArgumentException("Parent context not found: " + parentContextId);
        }

        String contextId = generateContextId();
        ContextNode node = ContextNode.builder()
                .contextId(contextId)
                .parentId(parentContextId)
                .delta(new HashMap<>(delta != null ? delta : Collections.emptyMap()))
                .createdAt(System.currentTimeMillis())
                .build();
        contextStore.put(contextId, node);
        log.debug("Created child context: id={}, parentId={}", contextId, parentContextId);
        return contextId;
    }

    /**
     * 加载完整上下文（合并链条上所有增量）
     * 子节点优先，父节点作为默认值
     *
     * @param contextId 上下文ID
     * @return 合并后的完整上下文
     */
    public Map<String, Object> loadFullContext(String contextId) {
        if (contextId == null) {
            return new HashMap<>();
        }

        // 从根到当前节点收集所有数据
        List<String> chain = getContextChain(contextId);
        Map<String, Object> result = new HashMap<>();

        // 按链条顺序合并（根在前，当前在后，后面的覆盖前面的）
        for (String nodeId : chain) {
            ContextNode node = contextStore.get(nodeId);
            if (node != null) {
                result.putAll(node.getDelta());
            }
        }

        return result;
    }

    /**
     * 加载部分上下文（只获取指定键）
     *
     * @param contextId   上下文ID
     * @param requiredKeys 需要的键列表
     * @return 部分上下文
     */
    public Map<String, Object> loadPartialContext(String contextId, List<String> requiredKeys) {
        Map<String, Object> fullContext = loadFullContext(contextId);
        return fullContext.entrySet().stream()
                .filter(e -> requiredKeys.contains(e.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * 获取单个值
     *
     * @param contextId 上下文ID
     * @param key       键
     * @return 值，不存在返回 null
     */
    @SuppressWarnings("unchecked")
    public <T> T getValue(String contextId, String key) {
        // 直接从链条中查找最近的值
        Set<String> visited = new HashSet<>();
        String currentId = contextId;

        while (currentId != null && !visited.contains(currentId)) {
            visited.add(currentId);
            ContextNode node = contextStore.get(currentId);
            if (node == null) {
                break;
            }

            if (node.getDelta().containsKey(key)) {
                return (T) node.getDelta().get(key);
            }
            currentId = node.getParentId();
        }

        return null;
    }

    /**
     * 更新当前节点的增量
     *
     * @param contextId 上下文ID
     * @param key       键
     * @param value     值
     */
    public void updateDelta(String contextId, String key, Object value) {
        ContextNode node = contextStore.get(contextId);
        if (node == null) {
            throw new IllegalArgumentException("Context not found: " + contextId);
        }
        node.getDelta().put(key, value);
        log.debug("Updated context delta: contextId={}, key={}", contextId, key);
    }

    /**
     * 批量更新增量
     *
     * @param contextId 上下文ID
     * @param delta     增量数据
     */
    public void updateDeltaBatch(String contextId, Map<String, Object> delta) {
        ContextNode node = contextStore.get(contextId);
        if (node == null) {
            throw new IllegalArgumentException("Context not found: " + contextId);
        }
        node.getDelta().putAll(delta);
        log.debug("Updated context delta batch: contextId={}, keys={}", contextId, delta.keySet());
    }

    /**
     * 获取上下文链条（从根到当前）
     *
     * @param contextId 上下文ID
     * @return 链条上的所有节点ID（根在前，当前在后）
     */
    public List<String> getContextChain(String contextId) {
        List<String> chain = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String currentId = contextId;

        // 先收集到列表（从当前到根）
        while (currentId != null && !visited.contains(currentId)) {
            visited.add(currentId);
            chain.add(currentId);
            ContextNode node = contextStore.get(currentId);
            if (node == null) {
                break;
            }
            currentId = node.getParentId();
        }

        // 反转，使根在前
        Collections.reverse(chain);
        return chain;
    }

    /**
     * 获取父上下文ID
     */
    public String getParentId(String contextId) {
        ContextNode node = contextStore.get(contextId);
        return node != null ? node.getParentId() : null;
    }

    /**
     * 删除上下文（连同所有子节点）
     *
     * @param contextId 上下文ID
     */
    public void deleteContext(String contextId) {
        // 找到所有子节点
        Set<String> toDelete = new HashSet<>();
        collectChildren(contextId, toDelete);

        // 删除
        for (String id : toDelete) {
            contextStore.remove(id);
        }
        log.debug("Deleted context chain: root={}, count={}", contextId, toDelete.size());
    }

    /**
     * 递归收集所有子节点
     */
    private void collectChildren(String parentId, Set<String> result) {
        result.add(parentId);
        contextStore.values().stream()
                .filter(node -> parentId.equals(node.getParentId()))
                .forEach(node -> collectChildren(node.getContextId(), result));
    }

    /**
     * 序列化上下文为JSON（用于存储到数据库）
     *
     * @param contextId 上下文ID
     * @return JSON字符串
     */
    public String serializeContext(String contextId) {
        Map<String, Object> fullContext = loadFullContext(contextId);
        try {
            return objectMapper.writeValueAsString(fullContext);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize context: {}", contextId, e);
            throw new RuntimeException("Failed to serialize context", e);
        }
    }

    /**
     * 从JSON反序列化并创建根上下文
     *
     * @param json JSON字符串
     * @return 新上下文ID
     */
    public String deserializeContext(String json) {
        try {
            Map<String, Object> data = objectMapper.readValue(json, new TypeReference<>() {});
            return createRootContext(data);
        } catch (JsonProcessingException e) {
            log.error("Failed to deserialize context", e);
            throw new RuntimeException("Failed to deserialize context", e);
        }
    }

    /**
     * 获取上下文统计信息
     */
    public ContextStats getStats() {
        int rootCount = (int) contextStore.values().stream()
                .filter(n -> n.getParentId() == null)
                .count();
        int childCount = (int) contextStore.values().stream()
                .filter(n -> n.getParentId() != null)
                .count();

        return ContextStats.builder()
                .totalNodes(contextStore.size())
                .rootNodes(rootCount)
                .childNodes(childCount)
                .build();
    }

    /**
     * 清空所有上下文
     */
    public void clear() {
        contextStore.clear();
        log.info("ContextManager cleared");
    }

    /**
     * 创建根上下文（无初始数据）
     */
    public String createRootContext() {
        return createRootContext(new HashMap<>());
    }

    /**
     * 创建子上下文（只继承父ID，无初始增量）
     */
    public String createChildContext(String parentContextId) {
        return createChildContext(parentContextId, new HashMap<>());
    }

    /**
     * 更新上下文数据（批量更新）
     */
    public void updateContext(String contextId, Map<String, Object> data) {
        if (contextId == null || data == null || data.isEmpty()) {
            return;
        }
        updateDeltaBatch(contextId, data);
    }

    /**
     * 加载上下文（等同于loadFullContext的别名）
     */
    public Map<String, Object> loadContext(String contextId) {
        return loadFullContext(contextId);
    }

    /**
     * 将旧版PlanContext转换为新版Map格式
     */
    public Map<String, Object> convertLegacyContext(ResearchPlan.PlanContext legacyContext) {
        Map<String, Object> result = new HashMap<>();
        if (legacyContext != null) {
            if (legacyContext.getSearchResults() != null) {
                result.put("searchResults", legacyContext.getSearchResults());
            }
            if (legacyContext.getReadingNotes() != null) {
                result.put("readingNotes", legacyContext.getReadingNotes());
            }
            if (legacyContext.getThinkingContent() != null) {
                result.put("thinkingContent", legacyContext.getThinkingContent());
            }
        }
        return result;
    }

    /**
     * 生成上下文ID
     */
    private String generateContextId() {
        return "ctx_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /**
     * 上下文节点
     */
    @Data
    @Builder
    public static class ContextNode {
        private final String contextId;
        private final String parentId;
        private final Map<String, Object> delta;
        private final long createdAt;
    }

    /**
     * 上下文统计
     */
    @lombok.Builder
    @lombok.Data
    public static class ContextStats {
        private final int totalNodes;
        private final int rootNodes;
        private final int childNodes;
    }
}
