# 客服接入增强任务单（可依次执行）

执行原则：按顺序执行；每完成一张卡，追加执行日志到 `docs/CS_HANDOFF_EXECUTION_LOG.md`；全程不 push。

---

## 任务卡 0：基线确认与设计文档

- 目标：确认当前代码可编译、设计文档已落盘。
- 步骤：
  1. 确认 `docs/CS_HANDOFF_DESIGN.md` 存在。
  2. 运行 `.\mvnw.cmd -q test`，记录基线通过。
- 验收：测试 PASS，设计文档存在。

---

## 任务卡 1：ticket claims 增加 cardJson 并由商城签发

- 涉及文件：
  - `im-biz/src/main/java/com/example/im/cs/TicketClaims.java`
  - `external-mall/src/main/java/com/example/mall/service/MallTicketService.java`
  - `external-mall/src/test/java/com/example/mall/MallApiControllerTest.java`
- 步骤：
  1. `TicketClaims` 新增 `cardJson` 字段与 getter/setter。
  2. 商城 `MallTicketService` 构造商品/订单卡片 JSON，放入 claims。
  3. 测试验证 im-entry 返回的 ticket 解码后含 `cardJson`。
- 验收命令：`.\mvnw.cmd -q -pl im-biz,external-mall -am test`
- 验收标准：ticket 验签通过且 cardJson 保留。

---

## 任务卡 2：bootstrap 直接进入机器人模式并发送业务卡片

- 涉及文件：
  - `im-biz/src/main/java/com/example/im/cs/CsProperties.java`
  - `im-biz/src/main/java/com/example/im/cs/CustomerServiceController.java`
  - `im-biz/src/main/java/com/example/im/cs/ServiceGroupService.java`
  - `im-biz/src/main/resources/application.yml`（及测试配置）
  - `im-biz/src/test/java/com/example/im/CustomerServiceIntegrationTest.java`
- 步骤：
  1. bootstrap 不再调用 `agentSelector.select()`，改调 `departmentFor()`，`agentUserId=null`，`agentMode=BOT`。
  2. `ServiceGroupService.open()` 注入 `MessageService`，新建群后发送 CUSTOM 卡片消息（内容来自 claims.cardJson）。
  3. 复用群不重复发卡片。
  4. 测试断言 bootstrap `agentMode=BOT`，且群内有一条 CUSTOM 消息。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：新群有卡片、复用群无重复卡片、bootstrap 返回机器人模式。

---

## 任务卡 3：新增 HumanHandoffService（意图识别 + 负载分配 + 抱歉话术）

- 涉及文件（新增）：
  - `im-biz/src/main/java/com/example/im/cs/HumanHandoffService.java`
  - `im-biz/src/main/java/com/example/im/cs/HandoffResult.java`
  - `im-biz/src/test/java/com/example/im/HumanHandoffServiceTest.java`
- 步骤：
  1. `CsProperties` 增加 `handoffKeywords`（逗号分隔，默认转人工等）。
  2. `HumanHandoffService.matchesHandoffIntent(content)`：关键词包含匹配。
  3. `handoff(groupId, department, customerUserId)`：
     - 取在线客服，统计每人活跃客服群数，选最少者
     - 有客服：`ensureServiceMember` 加入群，返回 AGENT_JOINED
     - 无客服：返回 NO_AGENT
  4. 提供机器人话术常量。
  5. 测试覆盖关键词命中/不命中、最少负载选择、无客服分支。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：关键词识别准确、负载最小者被选中、无客服返回 NO_AGENT。

---

## 任务卡 4：调整 AI 自动回复触发条件

- 涉及文件：
  - `im-biz/src/main/java/com/example/im/ai/AiReplyListener.java`
  - `im-biz/src/test/java/com/example/im/ServiceBotFallbackTest.java`
  - `im-biz/src/test/java/com/example/im/AiPersonaTest.java`
- 步骤：
  1. `process()` 入口优先检测转人工关键词，命中则调用 `HumanHandoffService`，机器人发送转接/抱歉话术后 return。
  2. `addServiceBotIfNoAgent()` 改为 `shouldBotReply()`：
     - 被@ → 回复
     - 群内无人工客服成员 → 回复
     - 群内人工客服不在线 → 回复
     - 否则不回复
  3. 群内人工客服识别：排除客户、机器人、群主，且属于目标部门。
  4. 更新原测试以适配新条件。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`
- 验收标准：转人工优先；被@触发；在线客服在群时不触发。

---

## 任务卡 5：新进客服历史消息回填

- 涉及文件：
  - `im-group/src/main/java/com/example/im/group/GroupService.java`
  - `im-group/src/test/java/...`（如无合适测试类则新增）
- 步骤：
  1. `ensureServiceMember()` 新增/恢复成员后，对 SERVICE 群回填历史消息。
  2. 查询 `im_message` 最近 200 条，批量插入 `im_user_inbox`（is_read=0）。
  3. 幂等处理 `DuplicateKeyException`。
  4. 测试：客服加入群后 pull 能看到历史消息。
- 验收命令：`.\mvnw.cmd -q -pl im-group -am test`
- 验收标准：新客服能看到历史，重复加入不重复回填。

---

## 任务卡 6：前端渲染业务卡片

- 涉及文件：
  - `im-web/src/main/resources/static/js/conversation.js`
  - `im-web/src/main/resources/static/css/app.css`
- 步骤：
  1. `renderMessages()` 增加 `CUSTOM` 且 `extra.card` 存在时的卡片渲染分支。
  2. 增加卡片样式。
  3. `node --check` 全量 JS 语法检查。
- 验收命令：JS 语法检查全部通过。
- 验收标准：卡片字段正常展示，内部页面不受影响。

---

## 任务卡 7：补测试、全量编译与端到端验证

- 步骤：
  1. 运行 `.\mvnw.cmd -q test` 全量测试。
  2. 启动 IM（8080）与商城（8082）：
     - 登录商城，商品入口进入，验证卡片消息
     - 客户发送「转人工」，验证机器人回复或客服加入
     - 让售前组客服上线，再次转人工，验证客服进群且能看到历史
  3. 追加执行日志。
- 验收命令：`.\mvnw.cmd -q test` + 端到端脚本
- 验收标准：全量测试 PASS，端到端 5 项验收标准全部满足。

---

## 执行顺序

0 → 1 → 2 → 3 → 4 → 5 → 6 → 7

每卡完成后在 `docs/CS_HANDOFF_EXECUTION_LOG.md` 追加一节日志。
