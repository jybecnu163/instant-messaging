# 售前/售后机器人「追问建议」设计

## 1. 目标

售前/售后机器人回答后，附带 3 个用户很可能继续追问的短问题；前端把它们渲染成可点击按钮，点击后作为普通客户消息发送，AI 再次回答并给出下一组建议。

不在范围：改动 IM 协议/新增表、多轮会话记忆持久化、语义去重、前端「转人工」按钮。

## 2. 总体流程

```mermaid
flowchart LR
    A[客户提问] --> B[AiReplyListener]
    B --> C[Ollama 一次输出: 答案 + ---FOLLOWUPS--- + 3 个问题]
    C --> D[FollowUpParser 拆分]
    D --> E[答案落 im_message, extra.suggestions 存候选问题]
    E --> F[前端渲染 3 个按钮]
    F --> G[点击: MSG_SEND 普通客户消息]
    G --> B
```

## 3. 协议与数据

不新增消息类型，仍用 `MsgType.TEXT`，仅在 AI 回复消息的 `extra` 中增加字段：

```json
{
  "msgType": "TEXT",
  "content": "这款商品支持七天无理由退货……",
  "extra": {
    "suggestions": ["支持货到付款吗？", "有优惠活动吗？", "多久发货？"]
  }
}
```

- 旧前端忽略未知 `extra` 字段，向后兼容。
- 复用现有 `MessageService.send()` 落库、扩散与推送链路，`extra` 已写入 `extra_json`。
- 转人工/抱歉话术不带 `suggestions`，避免用户点出「转人工」导致误 handoff。

## 4. 模型输出约定

在售前/售后机器人 persona 的 system prompt 后追加指令：

```
输出格式必须严格如下，不要输出其他内容：
第一行：用中文简洁回答用户。
第二行：---FOLLOWUPS---
接下来三行：必须正好 3 个用户最可能追问的短问题，每行一个，不要编号，不要重复，不要包含“转人工”等人工客服关键词，少于或多于 3 个都不符合要求。
示例：
支持七天无理由退货。
---FOLLOWUPS---
怎么申请退货？
运费谁承担？
多久能退款？
```

解析规则（`FollowUpParser`）：

1. 用行级正则识别 `---FOLLOWUPS---`（大小写不敏感），之前的内容是答案，之后的内容按行拆分。
2. 去掉行首编号/项目符号，trim；过滤空行。
3. 过滤命中转人工关键词的问题。
4. 去重（忽略大小写），最多保留 3 条，每条最长 60 字符。
5. 未找到分隔符或解析结果为空 → 答案照常展示，不带建议。

复用现有 `AiClient.chat(role, systemPrompt, prompt)`，不新增接口方法、不改 `OllamaClient`；解析放在业务层，测试桩无需改动。

## 5. 模块改造点

| 模块 | 文件 | 改动 |
|---|---|---|
| im-biz | `ai/FollowUpParser.java`（新增） | 解析答案与候选问题 |
| im-biz | `ai/AiReplyListener.java` | 仅售前/售后机器人追加输出指令；解析并设置 `extra.suggestions`；转人工话术不带建议 |
| im-web | `js/conversation.js` | 渲染建议按钮并绑定点击 |
| im-web | `js/message.js` | 新增 `sendSuggestedQuestion()`，复用 `baseMessage()` 与 `MSG_SEND` |
| im-web | `css/app.css` | 建议按钮样式 |
| docs | 本文件、`AI_FOLLOWUP_TASK_CARDS.md`、`AI_FOLLOWUP_EXECUTION_LOG.md` | 设计/任务/日志 |

## 6. 触发条件边界

- 点击建议发送的仍是普通客户消息，完全沿用现有 AI 触发规则：群里没有客服 / 客服不在线 / @机器人 → 回复并生成下一组建议。
- 群里有在线人工客服且未@机器人时，点击建议不会触发 AI 回复（现有设计），消息仍会送达群内客服。
- 候选问题含「转人工」等关键词时会被解析器过滤，避免点击后进入 handoff 流程。
- Ollama 失败降级文案不带建议。

## 7. 验收标准

1. 售前/售后机器人答案含答案文本与最多 3 个 `extra.suggestions`。
2. 转人工/抱歉话术不含 `suggestions`。
3. 前端最多显示 3 个按钮，点击后发出一条客户消息并触发新一轮 AI 回答。
4. 普通 llama/qwen 会话与历史消息渲染不受影响。
5. 全量 Maven 测试通过、JS 语法检查通过、端到端验证通过。
