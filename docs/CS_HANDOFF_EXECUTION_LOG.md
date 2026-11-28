# 客服接入增强执行日志

对应设计：`docs/CS_HANDOFF_DESIGN.md`
对应任务单：`docs/CS_HANDOFF_TASK_CARDS.md`
执行原则：按顺序执行，每完成一张任务卡追加日志；全程不 push。

---

## 2026-11-28 任务卡 0：基线确认与设计文档

- 状态：完成
- 产出：`docs/CS_HANDOFF_DESIGN.md`、`docs/CS_HANDOFF_TASK_CARDS.md`、本日志文件。
- 验收命令：`.\mvnw.cmd -q test`：BASELINE=OK；设计文档与任务单均存在。
- 结论：基线正常，可进入任务卡 1。

---

## 2026-11-28 任务卡 1：ticket claims 增加 cardJson 并由商城签发

- 状态：完成
- 改动：
  - `TicketClaims` 新增 `cardJson` 字段与 getter/setter。
  - `MallTicketService` 商品/订单 ticket 分别构造业务卡片 JSON（cardType/title/fields）并放入 claims。
  - `MallApiControllerTest` 验证 ticket payload 包含 cardJson 与卡片类型。
- 验收命令：`.\mvnw.cmd -q -pl im-biz,external-mall -am test`：CARD1=OK。
- 结论：ticket 可携带业务卡片数据并通过验签，进入任务卡 2。

---

## 2026-11-28 任务卡 2：bootstrap 机器人模式与业务卡片

- 状态：完成
- 改动：
  - `CustomerServiceController.bootstrap`：不再调用 `agentSelector.select()`，改用 `departmentFor()`，`agentUserId=null`，`agentMode=BOT`，notice 改为机器人先行并提示“转人工”。
  - `ServiceGroupService`：注入 `MessageService`，新建群后以机器人身份发送 `MsgType.CUSTOM` 业务卡片消息（`extra.card` 来自 ticket.cardJson），复用群不重复发送。
  - `CustomerServiceIntegrationTest`：claims 增加 cardJson；断言 agentMode=BOT、assignedAgentId 不存在；新增测试验证新群一张卡片、复用群不重复。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD2=OK。
- 结论：进入即机器人服务且新群带业务卡片，进入任务卡 3。

---

## 2026-11-28 任务卡 3：HumanHandoffService

- 状态：完成
- 改动：
  - `CsProperties` 新增 `handoffKeywords`（默认转人工/人工客服/真人客服/人工服务/转客服）。
  - 新增 `HandoffResult`（joined/noAgent）。
  - 新增 `HumanHandoffService`：关键词包含匹配；按部门在线客服列表统计活跃客服群数（排除客户/机器人），选最少负载者加入群；无客服返回 noAgent；提供抱歉话术与转接话术常量。
  - 新增 `HumanHandoffServiceTest`：关键词识别、无客服、最少负载选择。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD3=OK。
- 结论：转人工意图识别与最少负载分配已实现，进入任务卡 4。

---

## 2026-11-28 任务卡 4：调整 AI 自动回复触发条件

- 状态：完成
- 改动：
  - `AgentPresenceService` 新增 `isOnline(userId)`。
  - `AiReplyListener`：注入 `HumanHandoffService`；`process()` 入口优先处理转人工意图（客户在 SERVICE 群命中关键词时，机器人发送转接/抱歉话术并 return）；新增 `shouldBotReply()`，仅在被@ / 群内无人工客服 / 群内人工客服均不在线时触发机器人回复。
  - H2/MySQL 种子数据新增真实客服用户：31 售前客服（售前组）、32 售后客服（售后组）。
  - `ServiceBotFallbackTest` 更新为群内有在线售前客服时不回复。
- 过程问题：首次测试失败，因 H2 种子数据没有售前组普通客服（用户 23 不存在），导致 `shouldBotReply` 认不出客服；新增 31/32 客服用户后通过。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：CARD4=OK。
- 结论：转人工优先、被@触发、群内客服在线不触发均生效，进入任务卡 5。

---

## 2026-11-28 任务卡 5：新进客服历史消息回填

- 状态：完成
- 改动：
  - `GroupService.refreshGroupMembership()` 在成员新增/恢复并初始化游标后，对 SERVICE 群调用 `backfillServiceHistory()`。
  - 历史回填查询 `im_message WHERE conversation_id=G_{groupId} ORDER BY seq DESC LIMIT 200`，逐条插入 `im_user_inbox`（`delivered=1`、`is_read=0`），逐条捕获 `DuplicateKeyException` 保证幂等；普通群不回填。
  - 新增 `im-group` 测试 `ServiceMemberHistoryBackfillTest`（`@JdbcTest`）：覆盖新成员回填、重复加入幂等、被移除后恢复再次回填、200 条上限、普通群不回填。
- 过程问题：`@JdbcTest` 首次报「Unable to find a @SpringBootConfiguration」，在测试类内补充嵌套 `@SpringBootConfiguration` 后通过。
- 验收命令：`.\mvnw.cmd -q -pl im-group -am test`：CARD5=OK；`.\mvnw.cmd -q -pl im-biz -am test`：回归通过。
- 结论：新客服进群可见历史且重复加入不重复回填，进入任务卡 6。

---

## 2026-11-28 任务卡 6：前端渲染业务卡片

- 状态：完成
- 改动：
  - `conversation.js`：`renderMessages()` 新增 `CUSTOM` + `extra.card` 分支，调用 `renderBusinessCard()`；按 `cardType/title/fields` 渲染标签、标题与键值行，字段值统一 `escapeHtml`。
  - `app.css`：新增 `.biz-card / .biz-card-head / .biz-card-tag / .biz-card-title / .biz-card-body / .biz-card-row / .biz-card-label / .biz-card-value` 卡片样式。
- 验收：对 `im-web/src/main/resources/static/js/*.js` 全量执行 `node --check`：`JS_SYNTAX_OK`。
- 结论：业务卡片前端渲染就绪，内部页面消息渲染分支未受影响，进入任务卡 7。

---

## 2026-11-28 任务卡 7：补测试、全量编译与端到端验证

- 状态：完成
- 验收命令与结果：
  - `.\mvnw.cmd -q test`：全量测试 PASS。
  - `.\mvnw.cmd -q -DskipTests install`：模块安装成功，保证 e2e 使用最新代码。
  - 端到端（启动 IM 8080/8081 与商城 8082，商城登录→商品 im-entry→bootstrap→WebSocket 收发）：
    - PASS 商城商品入口 ticket 验签 bootstrap（`agentMode=BOT`，`botUserId=29`）。
    - PASS 建群业务卡片（新群 `CUSTOM` 卡片 1 张，`title=商品信息`）。
    - PASS 无在线客服时机器人回复「抱歉，当前暂无在线人工客服……」。
    - PASS 售前客服 31 上线后发送「转人工」，机器人回复「已为您转接人工客服 售前客服」。
    - PASS 新进客服拉取会话得到 5 条消息（含卡片与历史「转人工」消息）。
    - PASS 群内客服在线且未@时，10 秒内机器人无自动回复。
    - 汇总：`E2E_RESULT=ALL_PASS`。
- 过程问题：首轮 e2e 命中旧 MySQL 群（无卡片、群内残留客服）导致误判；改用全新 `bizKey` ticket（同样携带商城卡片结构）创建干净群后通过。另修正脚本中 `botUserId` 字符串/数字类型比较。
- 结论：六项验收标准全部满足，任务单 0–7 执行完毕。
