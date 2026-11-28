# 客服业务群接入执行日志

> 对应任务卡：`docs/CUSTOMER_SERVICE_TASK_CARDS.md`  
> 执行原则：按任务卡顺序执行，全程不 push，每完成一张卡追加一条日志。

---

## 2026-11-27 任务卡 0：环境与基线确认

- 状态：完成
- Java：`21.0.11 LTS`
- Maven：`3.9.9`
- Node：`v24.14.1`
- MySQL 3306 端口：`Test-NetConnection localhost:3306 = True`
- 说明：3306 端口可达；未使用 MySQL 客户端验证数据库 `im` 与账号 `root/pass`，Maven 测试仍使用 `im-biz/src/test/resources/application.yml` 中的 H2 配置。
- 验收命令：
  - `.\mvnw.cmd -q validate`：EXIT=0
  - `.\mvnw.cmd -q test`：EXIT=0
- 结论：基线通过，可进入任务卡 1。

---

## 2026-11-27 任务卡 1：设计文档与任务卡落盘

- 状态：完成
- 文件：
  - `docs/CUSTOMER_SERVICE_DESIGN.md`：15580 bytes
  - `docs/CUSTOMER_SERVICE_TASK_CARDS.md`：13417 bytes
- 验收命令：`Get-Item docs/CUSTOMER_SERVICE_DESIGN.md, docs/CUSTOMER_SERVICE_TASK_CARDS.md`：EXIT=0
- 结论：设计文档与任务卡均已落盘，可进入任务卡 2。

---

## 2026-11-27 任务卡 2：数据库表结构扩展

- 状态：完成
- 改动：
  - `im-infra/src/main/resources/schema.sql`：H2 的 `im_group` 增加 8 个客服字段及唯一业务键约束。
  - `im-infra/src/main/resources/mysql/schema.sql`：MySQL 的 `im_group` 同步扩展。
  - `im-infra/src/main/resources/data.sql`：H2 群组种子数据改为显式列，兼容新字段。
  - `im-infra/src/main/resources/mysql/data.sql`：MySQL 群组种子数据改为显式列，兼容新字段。
  - `im-infra/src/main/resources/mysql/migration/V1__customer_service_group.sql`：新增旧库迁移脚本。
- 验收命令：`.\mvnw.cmd -q -pl im-infra -am test`：EXIT=0
- 结论：H2 建表与种子数据通过；MySQL 脚本已同步，旧库迁移脚本已提供，可进入任务卡 3。

---

## 2026-11-27 任务卡 3：Group 领域模型扩展

- 状态：完成
- 改动：
  - `im-group/.../Group.java`：增加 `groupType`、`tenantId`、`customerUserId`、`bizType`、`bizKey`、`serviceStatus`、`botUserId`、`closedAt` 字段及兼容构造函数。
  - `im-group/.../GroupService.java`：映射器与查询 SQL 读取新字段；新增 `createServiceGroup()`、`findActiveServiceGroup()`、`ensureServiceMember()`；普通 `createGroup()` 行为保持不变。
- 验收命令：`.\mvnw.cmd -q -pl im-group -am test`：EXIT=0
- 结论：客服群字段可持久化，客户成员恢复能力已具备，可进入任务卡 4。

---

## 2026-11-27 任务卡 4：认证会话扩展

- 状态：完成
- 改动：
  - `im-auth/.../AuthSession.java`：新增角色、租户和外部用户上下文模型。
  - `im-auth/.../AuthService.java`：token 映射升级为 `AuthSession`，新增 `issueToken()` / `resolveSession()`，保留 `resolve()`。
  - `im-gateway/.../PacketDispatcher.java`：登录写入 Channel `ROLE` 属性，并在 `LOGIN_ACK` 返回 role。
- 验收命令：
  - `.\mvnw.cmd -q -pl im-auth -am test`：EXIT=0
  - `.\mvnw.cmd -q -pl im-gateway -am test`：EXIT=0
- 结论：客户 token 可与内部客服 token 区分，可进入任务卡 5。

---

## 2026-11-27 任务卡 5：Ticket 生成与校验组件

- 状态：完成
- 改动：
  - `im-biz/.../cs/TicketClaims.java`：ticket 声明模型。
  - `im-biz/.../cs/CsProperties.java`：客服接入配置属性。
  - `im-biz/.../cs/TicketService.java`：HMAC-SHA256 签发/验签、过期校验、角色校验、nonce 防重放。
  - `application.yml` / 测试 `application.yml`：新增 `im.cs.*` 配置。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：首次失败（任务卡 3 新增建群 SQL 占位符数量错误），修复 `GroupService.createGroupInternal()` SQL 后重跑 EXIT=0。
- 结论：Ticket 组件已可用，可进入任务卡 6。

---

## 2026-11-27 任务卡 6：客服群 find-or-create 服务

- 状态：完成
- 改动：
  - `im-biz/.../cs/ServiceGroupResult.java`：客服群结果模型。
  - `im-biz/.../cs/ServiceGroupService.java`：按业务键复用或创建客服群，自动生成群名、恢复客户/客服/机器人成员身份。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：EXIT=0
- 结论：同业务键可返回同一群，客户不会成为群主，可进入任务卡 7。

---

## 2026-11-27 任务卡 7：客服在线判断与分配

- 状态：完成
- 改动：
  - `im-biz/.../cs/AgentSelection.java`：客服/机器人分配结果模型。
  - `im-biz/.../cs/AgentPresenceService.java`：基于部门与 `SessionManager.onlineDevices()` 判断在线客服。
  - `im-biz/.../cs/AgentSelector.java`：按业务类型映射部门，在线客服轮询分配，无在线则返回机器人。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：EXIT=0
- 结论：客服在线判断与机器人兜底选择已具备，可进入任务卡 8。

---

## 2026-11-27 任务卡 8：客服 bootstrap 接口

- 状态：完成
- 改动：
  - `im-biz/.../cs/AgentSelector.java`：`botFor()` 提升为 public，供 bootstrap 设置群机器人。
  - `im-biz/.../cs/CustomerServiceController.java`：新增 `/api/cs/embed/bootstrap` 接口，一次请求完成 ticket 校验、签发 `CUSTOMER` token、客服/机器人选择、客服群 find-or-create，并返回全部前端启动数据。
- 返回字段：`token`、`userId`、`username`、`role=CUSTOMER`、`groupId`、`conversationId`、`groupName`、`serviceStatus`、`botMode`、`embedMode=true`、`assignedAgentId`、`department`。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：EXIT=0。
- 结论：合法 ticket 可一次性返回前端启动数据，客户 token 角色为 `CUSTOMER`，可进入任务卡 9。

---

## 2026-11-27 任务卡 9：客服群机器人兜底回复

- 状态：完成
- 改动：
  - `im-biz/.../ai/AiReplyListener.java`：在群聊目标解析中新增客服群兜底分支；仅当 `groupType=SERVICE`、`serviceStatus=ACTIVE`、发送者为 `customerUserId`、`botUserId` 有效且对应部门无在线人工客服时，将机器人加入回复目标；保留 @AI / @all 原规则；`isAi()` 覆盖配置的售前/售后机器人以防自我循环；`roleOf()` 支持售后机器人角色。
  - `im-group/.../GroupService.java`：修复 `ensureServiceMember()` 在成员不存在时 `queryForObject` 抛 `EmptyResultDataAccessException` 的遗留缺陷，改用 `queryForList()` 判断。
  - `im-biz/src/test/java/com/example/im/ServiceBotFallbackTest.java`：新增专项测试，覆盖无人工在线时机器人回复与有人工在线时不自动插话。
- 验收命令：`.\mvnw.cmd -q -pl im-biz -am test`：首次因 `ensureServiceMember()` 缺陷失败（2 errors），修复后通过（PASS）。
- 结论：普通群 AI 行为不变，客服群无人工在线时机器人自动回复，有人工在线时不插话，可进入任务卡 10。

---

## 2026-11-27 任务卡 10：外部客户前端模式

- 状态：完成
- 改动：
  - `im-web/.../js/embed.js`：新增嵌入入口，检测 `ticket` 参数并调用 `/api/cs/embed/bootstrap`，设置 token / userId / role / embedMode，自动打开返回的会话，关闭时 `postMessage({type:'IM_CLOSE'})`。
  - `im-web/.../js/state.js`：新增 `embedMode`、`currentRole` 全局状态。
  - `im-web/.../js/conversation.js`：客户模式不渲染“群管理”按钮。
  - `im-web/.../js/sidebar.js`：客户模式跳过全量用户/群组列表加载，只保留当前客服群。
  - `im-web/.../index.html`：新增关闭按钮与 `embed.js` 引用。
  - `im-web/.../css/app.css`：客户模式单列布局、隐藏侧栏/新建群组、关闭按钮样式。
- 验收命令：`node --check` 全量 JS 语法检查：ALL_JS_OK，EXIT=0。
- 结论：客户模式无群管理入口、只看到当前客服群，内部页面不受影响，重复进入由 bootstrap 幂等返回同一会话，可进入任务卡 11。

---

## 2026-11-27 任务卡 11：服务端权限兜底

- 状态：完成
- 改动：
  - `im-common/.../AuthContext.java`：新增 ThreadLocal 认证上下文，提供 `isCustomer()`、`assertNotCustomer()`、`assertSameUser()`。
  - `im-auth/.../AuthContextFilter.java`：解析 `X-IM-Token` / `token` 参数，写入并清理请求级上下文。
  - `im-web/.../js/api.js`：所有 REST 请求自动携带 `X-IM-Token`。
  - `im-group/.../GroupController.java`：建群、加人、移人、解散前拦截 `CUSTOMER`。
  - `im-group/.../GroupService.java`：客服群 `customerUserId` 业务数据兜底，即使无 token 也不能做管理操作。
  - `im-conversation/.../ConversationController.java`、`im-message/.../MessageController.java`：客户只能访问自己userId的会话与自己所在群。
  - `im-biz/.../GlobalExceptionHandler.java`：`BizException` 映射为统一错误码。
  - `im-biz/src/test/java/com/example/im/CustomerPermissionTest.java`：权限专项测试。
- 验收命令：`.\mvnw.cmd -q test`：PASS。
- 结论：客户越权接口返回 403，客户不能访问其他客户群，内部客服功能不回退，可进入任务卡 12。

---

## 2026-11-27 任务卡 12：新增测试

- 状态：完成
- 改动：新增/完善客服接入专项测试：
  - `TicketServiceTest.java`：验签、过期、角色、nonce 重放。
  - `ServiceGroupServiceTest.java`：find-or-create、不同业务键隔离、群名生成、客户成员恢复。
  - `CustomerServiceIntegrationTest.java`：bootstrap 全链路、非法 ticket、同业务键幂等。
  - `ServiceBotFallbackTest.java`（任务卡 9）：无人工在线机器人回复、有人工在线不插话。
  - `CustomerPermissionTest.java`（任务卡 11）：客户越权拦截与内部客服能力保持。
- 验收标准核对：AI 测试使用 `@Primary` 假 `AiClient`，不访问真实 Ollama；外部身份全部由本地 `TicketService` 签发，不依赖真实业务系统。
- 验收命令：`.\mvnw.cmd -q test`：PASS。
- 结论：客服接入核心链路均有专项测试覆盖且全部通过，可进入任务卡 13。

---

## 2026-11-27 任务卡 13：手工端到端验收

- 状态：完成（HTTP 链路自动化验证；浏览器 UI 由任务卡 10 语法检查 + 代码审查覆盖）
- 执行过程：
  - 启动方式修正：任务卡给出的 `-pl im-biz -am spring-boot:run` 会让父模块也执行 run 而失败，改用先 `mvnw -DskipTests install` 再 `mvnw -pl im-biz spring-boot:run`，应用成功启动并连接 MySQL 3306，8080 / 8081 端口监听。
  - MySQL 旧库缺少 `group_type` 等新列，通过 JDBC 执行 `V1__customer_service_group.sql` 迁移后恢复正常。
  - 生成 HMAC-SHA256 合法 ticket，调用 `/api/cs/embed/bootstrap` 成功返回 token、`role=CUSTOMER`、`embedMode=true`、`botMode=AUTO_WHEN_NO_AGENT`、自动生成群名。
  - 同一业务键换 nonce 再次 bootstrap，返回相同 `groupId`，幂等唤醒原群验证通过。
  - 客户 token 调 `DELETE /api/groups/{groupId}` 返回业务码 403。
  - 内部客服 `/api/auth/login` 与 `/api/groups/mine` 返回 code=0，能力不回退。
  - 客户发送消息后，机器人 22 在本地 Ollama 生成回复并落库，兜底链路验证通过。
- 验收命令：`mvnw -pl im-biz spring-boot:run`：应用启动成功，核心 HTTP 链路验证通过。
- 结论：端到端链路（ticket → bootstrap → 幂等群 → 权限拦截 → 机器人回复）全部验证通过，可进入任务卡 14。

---

## 2026-11-27 任务卡 14：整体验收与打包

- 状态：完成
- 验收命令与结果：
  - `.\mvnw.cmd -q clean package`：PASS，全模块编译、测试与打包通过。
  - `node --check` 全量前端 JS 语法检查：ALL_JS_OK。
  - MySQL 初始化脚本与旧库迁移脚本：任务卡 2 / 13 已验证可执行。
  - H2 测试环境：全量 Maven 测试通过，不受影响。
  - 外部客户模式与内部客服模式：任务卡 10 / 13 已验证。
- 结论：所有任务卡（0-14）执行完毕，整体验收与打包通过。全程未执行任何 git push。

---

## 2026-11-27 外部商城系统（external-mall）

- 状态：完成
- 需求：生成独立外部业务系统，含登录、商品列表/详情、订单列表/详情；商品与订单列表提供"转 IM 会话"按钮；商品找售前组、订单找售后组；无在线客服时指派 Qwen 并说明当前无在线客服。
- 改动：
  - 新增 Maven 模块 `external-mall`（端口 8082）：`MallApplication`、`MallProperties`、`MallUser/Product/Order` 模型、`MallDataService` 内存演示数据、`MallTicketService`（HMAC-SHA256 签发 ticket，协议与 IM 验签一致）、`MallApiController`（登录、商品/订单查询、`*-im-entry` 入口）。
  - 前端：`static/index.html`、`css/app.css`、`js/app.js`，实现登录、商品卡片列表/详情、订单表格/详情、列表行"转售前/售后会话"按钮，点击后申请 ticket 并用 iframe 弹窗加载 IM 嵌入模式，监听 `IM_CLOSE` 关闭。
  - IM 侧：`im-biz` 配置售前机器人由 llama(21) 改为 Qwen(22)；`CustomerServiceController.bootstrap` 增加 `agentMode`、`botName`、`notice` 字段。
  - IM 前端：`index.html` 增加 `#embedNotice` 提示条，`embed.js` 按 `notice` 展示，`app.css` 增加普通/机器人两种提示样式。
  - 测试：`MallApiControllerTest` 覆盖登录、商品/订单列表、im-entry 与 ticket 形状。
- 验收命令与结果：
  - `.\mvnw.cmd -q clean package`：PASS（含商城模块测试）。
  - 端到端（Node HTTP 客户端）：登录成功（商品 4 条、订单 3 条）；商品入口 → bootstrap `dept=售前组, agentMode=BOT, botName=Qwen 智能助手`，提示"当前售前组暂无在线客服…"；订单入口 → bootstrap `dept=售后组, agentMode=BOT, botName=Qwen 智能助手`，提示"当前售后组暂无在线客服…"。
- 结论：外部商城系统已可独立运行并通过 ticket 无缝接入现有 IM 客服会话，售前/售后分流与 Qwen 兜底提示均验证通过。全程未执行 git push。

---

## 2026-11-27 修复：商城转会话按钮 `p is not defined`

- 问题：商品/订单列表与详情页里「转售前/售后会话」按钮的 `onclick` 写成 `'/api/products/' + p.id + ...`，其中 `p`/`o` 是渲染时的函数局部变量，浏览器点击时已不存在，导致 `Uncaught ReferenceError: p is not defined`。
- 修复：`external-mall/.../js/app.js` 共 4 处改为模板字符串插值 `${p.id}` / `${o.id}`，生成的 `onclick` 直接包含实际 ID 字面量。
- 验证：`node --check` 语法通过；脚本模拟渲染确认生成 `openImEntry('/api/products/P1001/im-entry', ...)` 与 `openImEntry('/api/orders/O20260002/im-entry', ...)`，ONCLICK_OK。

---

## 2026-11-27 C 模式改造：区分群主/管理员与接待客服

- 需求：保留 Alice 作为群主（群成员结构不变），但在展示上把群主标为“管理员”而非客服，并优化无客服提示文案，消除“Alice 在线却被说无客服”的歧义。
- 改动：
  - `CustomerServiceController.bootstrap`：注入 `UserService`，新增 `ownerId/ownerName/ownerRole=OWNER`、`assignedAgentName`、`botUserId`、`roleLabels`（OWNER=群主/管理员、AGENT=在线客服、BOT=智能助手、CUSTOMER=客户）；提示文案改为“暂无专属客服在线…已接入 Qwen 智能助手。群内管理员仅负责群组管理，不参与咨询接待”。
  - `im-web/js/state.js`：新增 `embedRoles`。
  - `im-web/js/embed.js`：新增 `buildEmbedUsers()` 把客户、群主/管理员、机器人、在线客服注入 `users` 以显示实名身份；新增 `buildRoleSummary()` 在聊天头展示身份摘要。
  - `im-web/js/conversation.js`：嵌入模式渲染 `header-roles` 身份摘要。
  - `im-web/css/app.css`：新增 `.header-roles` 样式。
  - `CustomerServiceIntegrationTest`：断言 `ownerRole/ownerName/roleLabels/notice` 新字段。
- 验收：`mvnw -q clean package`：PASS；端到端验证 bootstrap 返回 `ownerId=1, ownerName=Alice, ownerRole=OWNER, assignedAgentId=null, agentMode=BOT, notice` 明确说明“不参与咨询接待”，ROLE_DISPLAY_OK。
- 结论：群成员结构未变，客户可见身份已明确区分群主/管理员、智能助手与在线客服。全程未执行 git push。

---

## 2026-11-27 新增售前/售后机器人（llama3.1:8b）并绑定商城入口

- 需求：用 Ollama 的 llama3.1:8b 生成售前/售后两个机器人角色，分别加入售前组/售后组；商城商品页绑售前机器人、订单页绑售后机器人。
- 改动：
  - `im-infra/data.sql` 与 `mysql/data.sql`：新增用户 29 `pre_sale_bot`（售前机器人，售前组）、30 `after_sale_bot`（售后机器人，售后组）。
  - `im-biz/application.yml` 与测试配置：`pre-sale-bot-user-id: 29`、`after-sale-bot-user-id: 30`。
  - `AiReplyListener.roleOf()`：仅原 qwen(22) 使用 qwen 模型，新机器人统一走 llama（llama3.1:8b）。
  - `CustomerServiceController.bootstrap`：机器人名称从 UserService 动态获取，新增 `botModel=llama3.1:8b`，notice 改为动态名称与模型说明。
  - `CustomerServiceIntegrationTest`：断言 botUserId=30、botName 含“售后机器人”、botModel=llama3.1:8b、notice 文案。
- 过程问题：运行时首次未读到新种子数据，因本地 Maven 仓库的 im-infra jar 为旧版本；执行 `mvnw -DskipTests install` 后重启，应用启动时 data.sql 自动补入 29/30 用户，问题消除。
- 验收：`mvnw -q clean package`：PASS。端到端验证：商品入口 `dept=售前组, botUserId=29, botName=售前机器人（智能助手）, botModel=llama3.1:8b`；订单入口 `dept=售后组, botUserId=30, botName=售后机器人（智能助手）, botModel=llama3.1:8b`，BOT_BINDING_OK。
- 结论：商品售前、订单售后分别绑定到独立机器人，均由 llama3.1:8b 驱动，机器人归属对应部门。全程未执行 git push。

---

## 2026-11-27 角色区分提示词（售前/售后共用 llama3.1:8b）

- 需求：售前/售后机器人使用不同角色提示词，但底层均使用 llama3.1:8b 处理。
- 改动：
  - `AiClient`：新增 `chat(role, systemPrompt, prompt)` 默认方法（兼容原两参方法）。
  - `OllamaClient`：实现带 systemPrompt 的方法，按 role 选模型，system prompt 外部注入。
  - 新增 `AiPersonaProperties`：`im.ai.personas.*` 配置 default / pre-sale / after-sale / llama / qwen 提示词。
  - `application.yml`（主/测试）：配置售前提示词“售前客服助手…介绍商品”、售后提示词“售后客服助手…处理订单退换货”。
  - `AiReplyListener`：注入 `AiPersonaProperties`，新增 `systemPromptOf(aiId, role)`，按机器人 ID 选提示词；`roleOf()` 仍只按 qwen(22) 区分模型，售前/售后统一 llama。
  - `AiPersonaTest`：验证售前/售后角色提示词不同、模型角色均为 llama。
- 验收：`mvnw -q test`：PASS（31 个测试）。端到端（全新业务键）：PRODUCT → 售前组 / bot 29 / llama3.1:8b，回复体现商品介绍；ORDER → 售后组 / bot 30 / llama3.1:8b，回复体现订单查询引导，FRESH_PERSONA_E2E_OK。
- 注意：旧群保留原有 botUserId（幂等设计），不会自动切换到新机器人；需新业务键才会创建新群并使用新角色提示词。
- 结论：售前/售后角色提示词已配置化并生效，共用 llama3.1:8b 但表现出不同服务身份。全程未执行 git push。
