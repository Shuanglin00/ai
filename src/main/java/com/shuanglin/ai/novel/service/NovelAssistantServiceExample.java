package com.shuanglin.ai.novel.service;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * NovelAssistantService 使用示例
 * <p>
 * 演示如何使用格式化后的 NovelAssistant 服务
 * </p>
 *
 * <h3>主要特性</h3>
 * <ul>
 *     <li>自动提取 &lt;thinking&gt; 标签中的思考内容</li>
 *     <li>自动清理 Markdown 代码块</li>
 *     <li>自动解析 JSON 响应</li>
 *     <li>统一的错误处理</li>
 * </ul>
 *
 * @author Shuanglin
 */
@Slf4j
@Component
public class NovelAssistantServiceExample {

    @Autowired
    private NovelAssistantService novelAssistantService;

    /**
     * 示例1：全局实体提取
     */
    public void example1_extractGlobalEntities() {
        String textChunk = """
            萧炎站在云岚宗的山门前，目光坚定地望着前方。
            他身后的萧薰儿轻声说道："萧炎哥哥，小心一些。"
            云山从宗门内走出，冷笑道："萧家的小子，你来送死吗？"
            """;

        // 使用格式化服务提取实体
        NovelAssistantService.FormattedResult<List<Map<String, Object>>> result =
                novelAssistantService.extractGlobalEntities(textChunk);

        if (result.isSuccess()) {
            // 获取思考内容（模型推理过程）
            if (result.hasThinking()) {
                log.info("模型思考过程: {}", result.getThinking());
            }

            // 获取解析后的实体列表
            List<Map<String, Object>> entities = result.getData();
            for (Map<String, Object> entity : entities) {
                String standardName = (String) entity.get("standardName");
                String entityType = (String) entity.get("entityType");
                log.info("提取到实体: {} ({})", standardName, entityType);
            }

            // 获取原始响应（用于调试）
            // String rawResponse = result.getRawResponse();
        } else {
            log.error("实体提取失败: {}", result.getErrorMessage());
        }
    }

    /**
     * 示例2：简化版实体提取（仅返回数据）
     */
    public void example2_extractGlobalEntitiesSimple() {
        String textChunk = "萧薰儿是古族的大小姐...";

        // 简化版方法，直接返回实体列表
        List<Map<String, Object>> entities = novelAssistantService.extractGlobalEntitiesSimple(textChunk);

        for (Map<String, Object> entity : entities) {
            log.info("实体: {}", entity.get("standardName"));
        }
    }

    /**
     * 示例3：句子级内容分解
     */
    public void example3_decomposeSentences() {
        String chapterText = """
            萧炎深吸一口气，体内的斗气开始疯狂运转。
            "云山，今日必让你血债血偿！"萧炎怒喝道。
            云山冷笑一声："就凭你？"
            """;

        String entityRegistry = """
            [
                {"entityId": "CHAR_001", "standardName": "萧炎", "entityType": "CHARACTER"},
                {"entityId": "CHAR_002", "standardName": "云山", "entityType": "CHARACTER"}
            ]
            """;

        NovelAssistantService.FormattedResult<List<Map<String, Object>>> result =
                novelAssistantService.decomposeSentences(chapterText, entityRegistry);

        if (result.isSuccess()) {
            List<Map<String, Object>> sentences = result.getData();
            for (Map<String, Object> sentence : sentences) {
                String sentenceType = (String) sentence.get("sentenceType");
                String originalText = (String) sentence.get("originalText");
                log.info("句子类型: {}, 内容: {}", sentenceType, originalText);
            }
        }
    }

    /**
     * 示例4：生成 Cypher 语句
     */
    public void example4_generateCypher() {
        String prompt = """
            请根据以下信息生成 Neo4j Cypher 语句：

            章节：第1章 陨落的天才
            内容：萧炎从天才变成废物，纳兰嫣然前来退婚

            实体注册表：
            - CHAR_001: 萧炎 (CHARACTER)
            - CHAR_002: 纳兰嫣然 (CHARACTER)
            - ORG_001: 云岚宗 (ORGANIZATION)

            要求：
            1. 创建事件节点
            2. 关联参与实体
            3. 记录状态变化
            """;

        NovelAssistantService.FormattedResult<String> result =
                novelAssistantService.generateCypher(prompt);

        if (result.isSuccess()) {
            if (result.hasThinking()) {
                log.debug("Cypher 生成思考过程: {}", result.getThinking());
            }

            String cypher = result.getData();
            log.info("生成的 Cypher:\n{}", cypher);
        }
    }

    /**
     * 示例5：完整响应信息的使用
     */
    public void example5_fullResponseInfo() {
        String textChunk = "测试文本...";

        NovelAssistantService.FormattedResult<List<Map<String, Object>>> result =
                novelAssistantService.extractGlobalEntities(textChunk);

        // 打印完整信息
        log.info("=== 格式化响应详情 ===");
        log.info("成功状态: {}", result.isSuccess());
        log.info("是否有思考内容: {}", result.hasThinking());
        log.info("思考内容长度: {}",
                result.getThinking() != null ? result.getThinking().length() : 0);
        log.info("数据条目数: {}",
                result.getData() != null ? result.getData().size() : 0);
        log.info("原始响应长度: {}",
                result.getRawResponse() != null ? result.getRawResponse().length() : 0);

        if (!result.isSuccess()) {
            log.error("错误信息: {}", result.getErrorMessage());
        }
    }

    // 可选：启动时运行示例（仅用于开发测试）
    // @PostConstruct
    // public void runExamples() {
    //     log.info("=== NovelAssistantService 使用示例 ===");
    //     example5_fullResponseInfo();
    // }
}
