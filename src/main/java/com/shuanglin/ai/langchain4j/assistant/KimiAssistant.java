package com.shuanglin.ai.langchain4j.assistant;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * Kimi Assistant 接口
 * 使用Moonshot AI的Kimi大模型
 */
public interface KimiAssistant {

    @UserMessage("{{message}}")
    String chat(@V("message") String message);

    @SystemMessage("你是一个专业的知识问答助手，请根据提供的上下文信息准确回答用户的问题。")
    @UserMessage("{{message}}")
    String chatWithContext(@V("message") String message);
}
