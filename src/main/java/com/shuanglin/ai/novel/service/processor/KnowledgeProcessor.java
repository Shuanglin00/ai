package com.shuanglin.ai.novel.service.processor;

import lombok.Data;

/**
 * 知识建模处理器接口
 * <p>
 * 每个处理器负责一个独立的职责，支持链式调用和并行执行。
 * </p>
 *
 * @author Shuanglin
 */
public interface KnowledgeProcessor {

    /**
     * 处理步骤
     *
     * @param context 处理上下文
     * @return 处理结果
     */
    ProcessingResult process(ProcessingContext context);

    /**
     * 处理器名称（唯一标识）
     *
     * @return 处理器名称
     */
    String getName();

    /**
     * 依赖的前置处理器名称列表
     *
     * @return 依赖列表
     */
    default java.util.List<String> getDependencies() {
        return java.util.Collections.emptyList();
    }

    /**
     * 是否支持并行执行
     *
     * @return true 表示支持并行
     */
    default boolean supportsParallel() {
        return false;
    }

    /**
     * 处理上下文
     */
    @Data
    class ProcessingContext {
        /**
         * 书籍 UUID
         */
        private String bookUuid;

        /**
         * 书籍名称
         */
        private String bookName;

        /**
         * 当前章节索引（1-based）
         */
        private int chapterIndex;

        /**
         * 章节标题
         */
        private String chapterTitle;

        /**
         * 章节内容
         */
        private String content;

        /**
         * 上文内容（参考）
         */
        private String previousContext;

        /**
         * 下文内容（参考）
         */
        private String nextContext;

        /**
         * 已提取的实体列表
         */
        private java.util.List<com.shuanglin.dao.model.EntityMention> entities;

        /**
         * 实体注册表 JSON（用于事件提取）
         */
        private String entityRegistryJson;

        /**
         * 生成的向量
         */
        private float[] vector;

        /**
         * 生成的 Metadata
         */
        private ChapterMetadata metadata;

        /**
         * 生成的 Cypher 语句
         */
        private String cypher;

        /**
         * 附加数据
         */
        private java.util.Map<String, Object> attributes = new java.util.HashMap<>();

        /**
         * 获取附加属性
         */
        @SuppressWarnings("unchecked")
        public <T> T getAttribute(String key, T defaultValue) {
            return (T) attributes.getOrDefault(key, defaultValue);
        }

        /**
         * 设置附加属性
         */
        public void setAttribute(String key, Object value) {
            this.attributes.put(key, value);
        }
    }

    /**
     * 处理结果
     */
    @Data
    class ProcessingResult {
        /**
         * 是否成功
         */
        private boolean success;

        /**
         * 错误消息
         */
        private String errorMessage;

        /**
         * 处理耗时（毫秒）
         */
        private long durationMs;

        /**
         * 输出数据
         */
        private Object output;

        /**
         * 附加数据
         */
        private java.util.Map<String, Object> attributes = new java.util.HashMap<>();

        public static ProcessingResult success(Object output) {
            ProcessingResult result = new ProcessingResult();
            result.setSuccess(true);
            result.setOutput(output);
            return result;
        }

        public static ProcessingResult failure(String errorMessage) {
            ProcessingResult result = new ProcessingResult();
            result.setSuccess(false);
            result.setErrorMessage(errorMessage);
            return result;
        }

        @SuppressWarnings("unchecked")
        public <T> T getAttribute(String key, T defaultValue) {
            return (T) attributes.getOrDefault(key, defaultValue);
        }

        public void setAttribute(String key, Object value) {
            this.attributes.put(key, value);
        }
    }

    /**
     * 章节 Metadata
     */
    @Data
    public static class ChapterMetadata {
        /**
         * 一级分类（NOVEL/MESSAGE/DOCUMENT）
         */
        private String categoryLevel1;

        /**
         * 二级分类（书名）
         */
        private String categoryLevel2;

        /**
         * 三级分类（CHAPTER/PREFACE/BATTLE/DIALOGUE）
         */
        private String categoryLevel3;

        /**
         * 章节标题
         */
        private String chapterTitle;

        /**
         * 章节索引（1-based）
         */
        private Integer chapterIndex;

        /**
         * 内容长度
         */
        private Integer contentLength;

        /**
         * 场景类型（BATTLE/DIALOGUE/CULTIVATION/NARRATION）
         */
        private String sceneType;

        /**
         * 主要实体列表
         */
        private java.util.List<String> mainEntities;

        /**
         * 事件类型
         */
        private String eventType;

        /**
         * 章节摘要
         */
        private String summary;

        /**
         * 转换为 JSON 字符串
         */
        public String toJson(com.google.gson.Gson gson) {
            return gson.toJson(this);
        }
    }
}
