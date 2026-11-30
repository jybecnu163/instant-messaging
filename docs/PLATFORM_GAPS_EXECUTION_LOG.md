# 平台能力补齐执行日志

对应设计：`docs/PLATFORM_GAPS_DESIGN.md`
对应任务单：`docs/PLATFORM_GAPS_TASK_CARDS.md`
执行原则：按顺序执行，每张卡完成追加日志；不 push。

---

## 卡 1：统一鉴权与越权防护

- 状态：完成
- 改动：
  - 新增 `AuthProperties`（token TTL、管理员列表、`require-token` 开关），`im.auth` 配置写入主/测试 yml。
  - `AuthSession` 增加 ADMIN 角色、签发/过期时间；`AuthService` 签发带 TTL 的 token、拒绝禁用用户、解析时检查过期。
  - `AuthContextFilter` 默认对 `/api/**`、`/files/**` 全局拦截，未登录返回 401；白名单含登录、客服 bootstrap、actuator、静态资源。
  - `AuthContext.assertSameUser()` 对所有角色生效，新增 `assertAdmin()`；`AdminController` 三个接口均校验 ADMIN。
  - 新增 `AuthSecurityTest` 覆盖无 token 401、普通客服访问管理接口被拒、管理员可访问、bootstrap 白名单。
- 问题：测试环境登录接口为 GET（非 POST），断言业务错误码应为响应体 `code` 而非 HTTP 403；均已修正。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD1=OK。
- 结论：接口鉴权基线建立，进入卡 2。

---

## 卡 2：离线推送闭环

- 状态：完成
- 改动：
  - `RouteRegistry` 增加 `onlineDeviceCount()`，`InMemoryRouteRegistry` 返回真实设备数。
  - `im-message` 依赖 `im-push`；`MessageFanoutService` 推送后对在线设备数为 0 的接收者调用 `PushService.sendOfflinePush()`，空内容用消息类型占位并截断到 100 字。
  - 新增 `WebhookPushService`（`im.push.webhook-url` 配置时 `@Primary` 启用），`NoopPushService` 去掉 `@Primary` 避免冲突。
  - 新增 `OfflinePushTest` 验证离线触发与内容生成。
- 问题：`im-push` 缺少 `spring-web` 导致编译失败；Noop 与测试桩双 Primary 冲突；均已修正。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD2=OK。
- 结论：离线触达链路打通，进入卡 3。

---

## 卡 3：消息搜索

- 状态：完成
- 改动：
  - `im-search` 增加 `spring-boot-starter-web/jdbc`；新增 `MessageSearchService`（数据库 LIKE 搜索，群聊校验群成员、单聊校验 inbox 归属，最多 200 条）与 `/api/messages/search` 接口（`AuthContext.assertSameUser`）。
  - `MessageIndexer` 保留占位，便于后续替换 ES。
  - 前端侧边栏新增「消息搜索」输入与结果列表，点击结果跳转会话；`section.js` 纳入折叠状态；`search.js` + CSS 样式。
  - 新增 `MessageSearchIntegrationTest` 验证发送方/接收方可搜、他人不可搜、空关键词返回空。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD3=OK。
- 结论：消息检索可用，进入卡 4。

---

## 卡 4：消息撤回与编辑

- 状态：完成
- 改动：
  - 两份 schema 的 `im_message` 增加 `recalled / edited / updated_at` 列。
  - `MessageApi` 增加 `recall/edit`（默认空实现兼容测试桩）；`MessageService` 校验发送人与时间窗（默认 120 秒）后更新消息，并通过新增 `MessageEventSink` 推送 `MSG_UPDATED` 给会话成员。
  - `SessionManager` 实现 `MessageEventSink`；`PacketDispatcher` 支持 `MSG_RECALL / MSG_EDIT`。
  - `MessageController` 增加 `/api/messages/recall`、`/api/messages/edit`。
  - 前端：自己消息显示「编辑/撤回」按钮，支持 `MSG_UPDATED` 就地更新并显示「已编辑」。
  - 新增 `MessageRecallEditTest`（发送者可操作、他人不可撤回、内容更新）。
- 问题：新增接口方法导致网关测试桩编译失败，改为默认方法后通过。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD4=OK。
- 结论：消息可纠错，进入卡 5。

---

## 卡 5：在线状态、输入中与已读回执展示

- 状态：完成
- 改动：
  - `im-gateway` 增加 `PresenceController`（`GET /api/presence/online` 返回在线设备数）与 `spring-boot-starter-web`；新增 `TypingSink`，`SessionManager` 实现并推送 `TYPING` 包。
  - `PacketDispatcher` 处理 `TYPING` 包，仅群成员可广播给群内其他成员；`im-gateway` 显式依赖 `im-group`。
  - `MessageService.readStatus()` 与 `GET /api/messages/read-status` 返回我方消息的已读人数。
  - 前端：输入框节流上报「正在输入」、聊天头显示在线/离线、消息气泡显示「已读 N」、输入中提示条。
  - 新增 `PresenceReadStatusTest` 验证 ACK 后已读计数变化。
- 问题：`JdbcTemplate.query` lambda 重载歧义需显式转型 `RowCallbackHandler`；`im-gateway` 缺少 `im-group` 显式依赖；均已修正。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD5=OK。
- 结论：状态可见性补齐，进入卡 6。

---

## 卡 6：多端与重启一致性

- 状态：完成
- 改动：
  - 两份 schema 新增 `im_message_dedupe / im_auth_token / im_conversation_cursor`。
  - `DedupeService` 改为数据库持久化去重回执；`AuthService` token 落库并支持过期与登出。
  - `ConversationService` 新增 `cursor()/advanceCursor()`；`MessageService.pull()` 拉取后推进服务端位点；`/api/conversations/cursor` 暴露位点。
  - 前端打开会话先取服务端位点，再与本地位点取较大值拉取；保留显式 `lastSeq=0` 重新查看历史的能力。
  - 新增 `ConsistencyTest` 覆盖 token 可解析/登出、clientMsgId 幂等、位点持久化。
- 问题：服务端位点参与 `pull()` 过滤会破坏显式传 0 的历史查看语义，已改为「仅拉取后推进、前端用位点初始化」；H2 共享库导致测试串数据，改用独立用户对。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD6=OK。
- 结论：重启与多端位点一致，进入卡 7。

---

## 卡 7：文件上传与访问安全

- 状态：完成
- 改动：
  - 新增 `FileProperties`（大小、扩展名、MIME 白名单）；`FileController.upload()` 校验空文件/超限/扩展名/MIME，计算 SHA-256 并回传 checksum。
  - 新增受控下载接口 `GET /files/{objectKey}`，走全局鉴权过滤器并校验 objectKey 格式与路径越界；移除 `FileWebConfig` 的静态公开映射。
  - 前端 `fileUrl()` 为图片/语音/文件 URL 附加 token。
  - 新增 `FileSecurityTest` 验证超限、非法扩展名与合法文件校验和。
- 问题：`Files.probeContentType` 抛 IOException，下载方法补充异常声明。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD7=OK。
- 结论：文件链路可控，进入卡 8。

---

## 卡 8：客服工作台与会话生命周期

- 状态：完成
- 改动：
  - `GroupService` 新增 `closeServiceGroup()`（标记 CLOSED + closed_at）与 `assignServiceAgent()`（幂等加人并校验操作者权限）。
  - 新增 `CsWorkbenchController`：服务群列表（按业务类型/状态过滤）、关闭、分配客服，仅内部角色可用。
  - 新增 `cs-workbench.html` + `cs-workbench.js` 最小工作台页面，含登录、列表、结束会话、分配客服。
  - 新增 `CsWorkbenchTest` 验证分配与关闭。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD8=OK。
- 结论：客服会话具备生命周期管理，进入卡 9。

---

## 卡 9：满意度评价

- 状态：完成
- 改动：
  - 两份 schema 新增 `im_cs_rating`（每会话唯一）。
  - 新增 `RatingService`：校验服务群、客户本人、1-5 分范围与重复提交；`POST /api/cs/groups/{id}/rating`。
  - 嵌入端聊天头新增「评价服务」按钮，调用该接口。
  - 新增 `RatingServiceTest` 覆盖一次评价、他人评价拒绝、非法分数拒绝。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD9=OK。
- 结论：客服服务质量可度量，进入卡 10。

---

## 卡 10：业务知识接入

- 状态：完成
- 改动：
  - 两份 schema 新增 `im_cs_knowledge`；`KnowledgeService`（LIKE 分词检索、保存、列表）与管理员维护接口 `/api/cs/knowledge`。
  - `AiReplyListener` 仅售前/售后机器人：把命中的知识片段与群里最新业务卡片 JSON 追加到提示词。
  - 新增 `KnowledgePromptTest` 验证提示词包含知识标题与业务卡片标题。
- 问题：H2 不支持 MySQL 的 `KEY` 内联语法；知识检索原先用整句匹配导致命中失败，改为按空白/标点分词后 OR 匹配。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD10=OK。
- 结论：机器人回答具备业务上下文，进入卡 11。

---

## 卡 11：基础设施演进能力

- 状态：完成
- 改动：
  - 新增 `im-gateway/GatewayApplication` 独立启动入口（仅扫描 gateway/auth/infra）。
  - `im-admin` 新增 `GET /api/admin/infrastructure`，报告当前 LOCAL 模式与 Redis/MQ/ES/S3/Protobuf 的替换契约与理由。
  - 新增 `docs/INFRA_EVOLUTION.md` 说明适配器契约与迁移顺序。
  - `InfrastructureReportTest` 验证仅管理员可读取报告。
- 问题：新增启动类与测试用 `GatewayTestApplication` 双 `@SpringBootConfiguration` 冲突；测试配置改为普通 `@Configuration` 并显式 `classes` 指定。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`：CARD11=OK。
- 结论：演进路径与能力可见，进入卡 12。

---

## 卡 12：平台治理与限流

- 状态：完成
- 改动：
  - `UserService.setStatus()` 支持禁用/启用；新增 `SessionKicker` 接口，`SessionManager` 实现按用户踢下线。
  - `AdminController` 新增用户禁用/启用、踢下线、群解散、消息审计接口，均校验 ADMIN。
  - 新增 `RateLimitFilter`（令牌桶，默认 30 次/60 秒）覆盖登录、发消息、上传；超限返回 429。
  - 新增 `GovernanceTest`（审计/禁用后无法登录）与 `RateLimitTest`（第 3 次请求被限流）。
- 问题：`queryForList(sql, Map.class, args)` 泛型冲突，改用 `queryForList(sql, args)`；`im-admin` 显式依赖 `im-protocol`。
- 验收：`.\mvnw.cmd -q test`：CARD12=OK（全量模块通过）。
- 结论：12 张任务卡全部执行完毕，进入收尾验证。

---

## 收尾验证

- 全量测试：`.\mvnw.cmd -q test`：PASS。
- 前端 JS：全量 `node --check`：JS_SYNTAX_OK（发现并修正 `conversation.js` 多余闭合括号）。
- 12 项能力均已落到可运行代码；Redis/MQ/ES/S3/Protobuf 按设计以接口 + 本地实现 + 演进文档交付，真实中间件未引入。
- 全程未 push。
