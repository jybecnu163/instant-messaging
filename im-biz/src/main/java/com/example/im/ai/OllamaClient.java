package com.example.im.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * 基于本地 Ollama /api/chat 的 AI 客户端实现。
 */
@Component
public class OllamaClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);

    private final RestClient restClient;
    private final String llamaModel;
    private final String qwenModel;

    public OllamaClient(@Value("${im.ai.ollama.base-url:http://localhost:11434}") String baseUrl,
                        @Value("${im.ai.ollama.llama-model:llama3.1:8b}") String llamaModel,
                        @Value("${im.ai.ollama.qwen-model:qwen3-coder:30b}") String qwenModel) {
        this.restClient = RestClient.create(baseUrl);
        this.llamaModel = llamaModel;
        this.qwenModel = qwenModel;
    }

    /**
     * 调用本地 Ollama /api/chat；按 role 选择模型，失败时返回友好降级文案。
     */
    @Override
    public String chat(String role, String prompt) {
        return chat(role, "你是即时通讯中的 AI 助手 " + role + "。请用中文简洁、友好地回答问题。", prompt);
    }

    @Override
    public String chat(String role, String systemPrompt, String prompt) {
        String model = "qwen".equalsIgnoreCase(role) ? qwenModel : llamaModel;
        String safePrompt = prompt == null ? "" : prompt;
        if (safePrompt.length() > 4000) {
            safePrompt = safePrompt.substring(0, 4000);
        }
        String safeSystem = systemPrompt == null || systemPrompt.isBlank()
                ? "你是即时通讯中的 AI 助手。请用中文简洁、友好地回答问题。" : systemPrompt;
        Map<String, Object> request = Map.of(
                "model", model,
                "stream", false,
                "messages", List.of(
                        Map.of("role", "system", "content", safeSystem),
                        Map.of("role", "user", "content", safePrompt)));

        try {
            Map<String, Object> response = restClient.post()
                    .uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
            String content = extractContent(response);
            return content.isEmpty() ? "我暂时没有生成回复。" : content;
        } catch (Exception e) {
            log.warn("调用 Ollama 失败，model={}", model, e);
            return "AI 服务暂时不可用，请稍后再试。";
        }
    }

    /**
     * 兼容 /api/chat 与 /api/generate 两种响应结构，提取模型输出文本。
     */
    private String extractContent(Map<String, Object> response) {
        if (response == null) {
            return "";
        }
        Object messageNode = response.get("message");
        if (messageNode instanceof Map<?, ?> message) {
            Object content = message.get("content");
            if (content != null && !content.toString().isBlank()) {
                return content.toString().trim();
            }
        }
        Object generated = response.get("response");
        if (generated != null && !generated.toString().isBlank()) {
            return generated.toString().trim();
        }
        return "";
    }
}
