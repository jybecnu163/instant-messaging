package com.example.im.ai;

/**
 * AI 客户端：按模型角色与角色提示词（persona）调用大模型。
 */
public interface AiClient {

    /**
     * 使用默认角色设定调用 AI（保持原有调用方式兼容）。
     */
    String chat(String role, String prompt);

    /**
     * 使用指定角色设定调用 AI。
     *
     * @param role        模型角色，决定底层模型（llama / qwen）
     * @param systemPrompt 角色设定提示词
     * @param prompt       本次用户消息
     */
    default String chat(String role, String systemPrompt, String prompt) {
        return chat(role, prompt);
    }
}
