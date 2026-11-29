# 售前/售后机器人追问建议任务单

执行原则：按顺序执行；每完成一张卡追加日志到 `docs/AI_FOLLOWUP_EXECUTION_LOG.md`；全程不 push。

---

## 任务卡 0：基线确认与设计文档

- 步骤：确认 `docs/AI_FOLLOWUP_DESIGN.md`、本任务单存在；运行 `.\mvnw.cmd -q test`。
- 验收：测试 PASS，文档存在。

---

## 任务卡 1：FollowUpParser 解析答案与候选问题

- 涉及文件（新增）：`im-biz/src/main/java/com/example/im/ai/FollowUpParser.java`
- 步骤：`parse(raw)` 按 `---FOLLOWUPS---` 拆分；去编号/空行；过滤转人工关键词；去重；最多 3 条；每条最长 60 字符；无分隔符时只返回答案。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：解析逻辑可独立单测（后续任务卡 4 补测试）。

---

## 任务卡 2：AiReplyListener 集成建议生成

- 涉及文件：`im-biz/src/main/java/com/example/im/ai/AiReplyListener.java`
- 步骤：
  1. 仅售前/售后机器人：在 system prompt 后追加固定输出指令。
  2. AI 答案经 `FollowUpParser` 拆分，答案作为 `content`，建议放入 `extra.suggestions`。
  3. 转人工/抱歉话术保持原有 `sendReply` 行为，不带建议。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：AI 答案消息带建议；handoff 消息不带；普通会话不受影响。

---

## 任务卡 3：前端渲染建议按钮并支持点击继续提问

- 涉及文件：`js/conversation.js`、`js/message.js`、`css/app.css`
- 步骤：
  1. `renderMessages()` 在 AI 消息气泡下渲染最多 3 个 `.suggestion-btn`。
  2. 新增 `sendSuggestedQuestion(question)`，复用 `baseMessage()` 发出 `MSG_SEND`。
  3. 点击后按钮置灰防重复提交。
  4. 全部 JS 执行 `node --check`。
- 验收：JS 语法检查通过；按钮走既有发送链路。

---

## 任务卡 4：补充单元测试

- 涉及文件（新增）：
  - `im-biz/src/test/java/com/example/im/FollowUpParserTest.java`
  - `im-biz/src/test/java/com/example/im/AiFollowUpReplyTest.java`
- 步骤：覆盖正常 3 条、编号清理、去重、转人工过滤、无分隔符；AI 答案带建议、handoff 不带建议。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：全部通过。

---

## 任务卡 5：全量测试与端到端验证

- 步骤：
  1. `.\mvnw.cmd -q test` 全量测试。
  2. 启动 IM（8080/8081）与商城（8082），进入商品咨询，确认答案 + 3 个按钮；点击按钮确认再次 AI 回答。
  3. 追加执行日志。
- 验收标准：全量测试 PASS、端到端通过、日志完整。

---

## 执行顺序

0 → 1 → 2 → 3 → 4 → 5
