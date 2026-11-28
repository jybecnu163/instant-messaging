package com.example.im.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * AI 角色提示词配置：不同机器人使用不同 system prompt，但底层可共用同一模型。
 */
@Component
@ConfigurationProperties(prefix = "im.ai.personas")
public class AiPersonaProperties {

    private String defaultPrompt = "你是即时通讯中的 AI 助手。请用中文简洁、友好地回答问题。";
    private String preSalePrompt = "你是售前客服助手。请热情、专业地介绍商品信息、功能与适用场景，"
            + "帮助客户选择商品，回答简洁友好。";
    private String afterSalePrompt = "你是售后客服助手。请耐心协助客户处理订单、物流、退换货等问题，"
            + "给出明确解决方案，回答简洁友好。";
    private String llamaPrompt = "你是即时通讯中的 AI 助手。请用中文简洁、友好地回答问题。";
    private String qwenPrompt = "你是即时通讯中的 AI 助手。请用中文简洁、友好地回答问题。";

    public String getDefaultPrompt() {
        return defaultPrompt;
    }

    public void setDefaultPrompt(String defaultPrompt) {
        this.defaultPrompt = defaultPrompt;
    }

    public String getPreSalePrompt() {
        return preSalePrompt;
    }

    public void setPreSalePrompt(String preSalePrompt) {
        this.preSalePrompt = preSalePrompt;
    }

    public String getAfterSalePrompt() {
        return afterSalePrompt;
    }

    public void setAfterSalePrompt(String afterSalePrompt) {
        this.afterSalePrompt = afterSalePrompt;
    }

    public String getLlamaPrompt() {
        return llamaPrompt;
    }

    public void setLlamaPrompt(String llamaPrompt) {
        this.llamaPrompt = llamaPrompt;
    }

    public String getQwenPrompt() {
        return qwenPrompt;
    }

    public void setQwenPrompt(String qwenPrompt) {
        this.qwenPrompt = qwenPrompt;
    }
}
