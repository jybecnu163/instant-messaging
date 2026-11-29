# 售前/售后机器人追问建议执行日志

对应设计：`docs/AI_FOLLOWUP_DESIGN.md`
对应任务单：`docs/AI_FOLLOWUP_TASK_CARDS.md`
执行原则：按顺序执行，每完成一张任务卡追加日志；全程不 push。

---

## 2026-11-29 任务卡 0：基线确认与设计文档

- 状态：完成
- 产出：`docs/AI_FOLLOWUP_DESIGN.md`、`docs/AI_FOLLOWUP_TASK_CARDS.md`、本日志文件。
- 验收命令：`.\mvnw.cmd -q test`：BASELINE=OK。
- 结论：基线正常，进入任务卡 1。

---

## 2026-11-29 任务卡 1：FollowUpParser

- 状态：完成
- 改动：新增 `ai/FollowUpParser.java`，按 `---FOLLOWUPS---` 行级分隔符拆分答案与候选问题；支持去编号、过滤空行与转人工关键词、去重、最多 3 条、每条最长 60 字符；无分隔符时只返回答案。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD1=OK。
- 结论：解析能力就绪，进入任务卡 2。

---

## 2026-11-29 任务卡 2：AiReplyListener 集成建议生成

- 状态：完成
- 改动：仅售前/售后机器人在 system prompt 后追加 `---FOLLOWUPS---` 输出指令；AI 答案经 `FollowUpParser` 拆分后，`content` 为答案、`extra.suggestions` 为候选问题；转人工/抱歉话术继续走原 `sendReply` 重载，不带建议；qwen/llama 普通会话不追加指令。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD2=OK。
- 结论：后端已能把建议随消息下发，进入任务卡 3。

---

## 2026-11-29 任务卡 3：前端渲染建议按钮并点击继续提问

- 状态：完成
- 改动：
  - `conversation.js`：AI 消息气泡下方渲染最多 3 个 `.suggestion-btn`，绑定点击事件后置灰并调用 `sendSuggestedQuestion()`。
  - `message.js`：新增 `sendSuggestedQuestion()`，复用 `baseMessage()` + `MSG_SEND`，并写入乐观消息。
  - `state.js` / `auth.js`：新增 `suggestionsMap`、`usedSuggestions` 全局状态并在登出时重置，避免重复提交。
  - `app.css`：新增 `.suggestion-list` / `.suggestion-btn` 样式。
- 验收：全量 JS `node --check`：`JS_SYNTAX_OK`。
- 结论：前端按钮走既有发送链路，进入任务卡 4。

---

## 2026-11-29 任务卡 4：补充单元测试

- 状态：完成
- 改动：
  - 新增 `FollowUpParserTest`：正常拆分、编号清理、去重、转人工过滤、最多 3 条、超长截断、无分隔符场景。
  - 新增 `AiFollowUpReplyTest`：售前机器人答案消息 `extra.suggestions` 含 3 条；system prompt 带输出指令；转人工话术不带建议。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD4=OK。
- 结论：解析与消息下发均已覆盖，进入任务卡 5。

---

## 2026-11-29 任务卡 5：全量测试与端到端验证

- 状态：完成
- 验收命令与结果：
  - `.\mvnw.cmd -q test`：全量测试 PASS（多次执行均通过）。
  - 全量 JS `node --check`：`JS_SYNTAX_OK`。
  - 端到端（IM 18080/18081、商城 8082，真实 Ollama `llama3.1:8b`）：
    - PASS 商城入口 ticket 验签 bootstrap，售前机器人 ID=29。
    - PASS AI 回答附带 3 条建议：`["续航多久？", "能充电吗？", "如何维护？"]`。
    - PASS 点击第一条建议后作为普通客户消息发出，机器人再次回答并给出新的 3 条建议。
    - PASS 前端静态资源包含 `suggestion-btn` 与 `sendSuggestedQuestion`。
    - 汇总：`FOLLOWUP_E2E=ALL_PASS`。
- 过程问题与修复：
  1. 模型有时把 `---FOLLOWUPS---` 写在正文同一行，原行级正则无法识别；改为行内/独立行均可匹配，并补 `supportsInlineDelimiter` 测试。
  2. 模型偶尔只输出分隔符与问题、答案为空；答案降级时同步清空建议，避免「我暂时没有生成回复」还挂按钮。
  3. 模型偶尔只给 2 条建议；提示词改为严格格式 + 示例 + “必须正好 3 个”，最终 e2e 稳定得到 3 条。
  4. 安装阶段因用户已有 `java -jar im-biz...` 实例占用 jar，`install` 的 repackage 失败；改用 `spring-boot:run` 在备用端口 18080/18081 验证，未终止用户已有 8080 实例。
- 结论：六项验收标准全部满足，任务单 0–5 执行完毕。
