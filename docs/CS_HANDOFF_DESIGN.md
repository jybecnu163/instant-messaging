# 客服接入增强设计：机器人先行 + 关键词转人工 + 业务卡片 + 历史回填

## 1. 目标与范围

改造现有客服场景接入逻辑，达成：

1. 客户进入时**直接由售前/售后机器人服务**，不再在 bootstrap 阶段分配人工客服。
2. 客户消息命中**转人工关键词**时，从对应部门（售前组/售后组）拉取当前在线人工客服：
   - 多人在线时选择**当前服务量最少**的客服（以活跃客服群数衡量）；
   - 无人工在线时仍由机器人服务，并补充一句抱歉话术。
3. 建群时把**商品信息/订单信息作为业务卡片**发送到会话，方便人工与机器人快速处理。
4. AI 自动回复条件调整为：**群里没有客服 / 群里客服不在线 / 机器人被 @** 三者之一才触发。
5. 新进群的客服能看到**群里已有的历史消息**（历史回填）。

不在范围：前端显式「转人工」按钮、AI 语义意图识别、客服工作量持久化表、多租户隔离增强。

## 2. 总体流程

```
客户点击进入 → bootstrap（ticket 校验 + 客户 token + find-or-create 群）
             → 机器人直接服务（agentUserId=null）
             → 建群后发送业务卡片（CUSTOM 消息）

客户发消息
  ├─ 命中转人工关键词 → HumanHandoffService
  │     ├─ 部门在线客服为空 → 机器人回复抱歉话术，继续服务
  │     └─ 有在线客服 → 选活跃客服群数最少者 → 加入群 → 机器人告知已转接
  └─ 未命中 → AI 触发判断
        ├─ 群内无客服 / 群内客服不在线 / 机器人被@ → 机器人按角色提示词回复
        └─ 群内有在线客服且未@ → 不回复，由人工接待
```

新客服进群：`ensureServiceMember` → `refreshGroupMembership` → 历史消息回填到 `im_user_inbox`。

## 3. 数据模型与协议

### 3.1 ticket claims 新增 `cardJson`

`TicketClaims` 增加 `String cardJson`，外部系统签发时把业务卡片 JSON 字符串放入 claims。IM 侧验签后透传，不反查外部库。

卡片 JSON 约定（`extra.card` 对象）：

| 字段 | 说明 |
|---|---|
| `cardType` | `PRODUCT` 或 `ORDER` |
| `title` | 卡片标题 |
| `fields` | 键值对数组：`[{label, value}]` |

商城侧：
- 商品卡片：商品名、编号、分类、价格、描述
- 订单卡片：订单号、商品、金额、状态、下单时间

### 3.2 消息类型

复用 `MsgType.CUSTOM`，`ChatMessage.extra` 中放：

```json
{ "card": { "cardType": "PRODUCT", "title": "商品信息", "fields": [...] } }
```

`content` 放摘要文本（如「商品信息卡片」），前端据此渲染为卡片。

### 3.3 转人工关键词

配置项 `im.cs.handoff-keywords`，默认：`转人工,人工客服,真人客服,人工服务,转客服`。

### 3.4 客服负载统计

不新增表，按活跃客服群数统计：

```sql
SELECT COUNT(*) FROM im_group g
JOIN im_group_member m ON m.group_id = g.id
WHERE m.user_id = ? AND m.status = 1
  AND g.group_type = 'SERVICE' AND g.service_status = 'ACTIVE'
  AND g.customer_user_id <> m.user_id
  AND (g.bot_user_id IS NULL OR g.bot_user_id <> m.user_id)
```

取在线客服中该计数最小者；并列时按 `AgentSelector` 游标轮询打散。

## 4. 模块改造点

| 模块            | 文件                                        | 改动                                              |
|---------------|-------------------------------------------|-------------------------------------------------|
| im-biz        | `cs/TicketClaims.java`                    | 新增 `cardJson` 字段                                |
| im-biz        | `cs/CsProperties.java`                    | 新增 `handoffKeywords`                            |
| im-biz        | `cs/CustomerServiceController.java`       | bootstrap 不再分配人工客服；建群后发送业务卡片；返回 `agentMode=BOT` |
| im-biz        | `cs/ServiceGroupService.java`             | `open()` 增加卡片发送钩子（注入 `MessageService`）          |
| im-biz        | `cs/HumanHandoffService.java`（新增）         | 关键词识别、在线客服选择与最少负载、加入群、机器人话术                     |
| im-biz        | `ai/AiReplyListener.java`                 | 转人工优先分支；AI 触发条件改为群内客服状态/被@                      |
| im-group      | `group/GroupService.java`                 | `ensureServiceMember` 增加历史消息回填                  |
| im-web        | `js/conversation.js`                      | `CUSTOM` 卡片消息渲染                                 |
| im-web        | `css/app.css`                             | 卡片样式                                            |
| external-mall | `MallTicketService.java`                  | 生成商品/订单卡片 JSON 并放入 claims                       |
| external-mall | `MallProperties.java` / `application.yml` | 无需新配置（共享密钥沿用）                                   |

## 5. 关键逻辑说明

### 5.1 bootstrap 直接进入机器人模式

`CustomerServiceController.bootstrap()`：
- 调用 `agentSelector.departmentFor(bizType)` 取部门（不再调用 `select()`）
- `agentUserId = null`，`agentMode = BOT`
- `ServiceGroupService.open(claims, null, botUserId)` 建群/复用群

### 5.2 业务卡片发送时机

在 `ServiceGroupService.open()` 中，**仅新建群时**发送一条 CUSTOM 消息：
- 发送者：`botUserId`（机器人）
- 内容：`cardJson`
- 通过 `MessageService.send()` 落库与扩散（走正常消息链路，所有成员可见）

复用群时不重复发送卡片。

### 5.3 转人工处理（`HumanHandoffService`）

1. `matchesHandoffIntent(String content)`：按配置关键词做包含匹配（大小写不敏感）。
2. `handoff(groupId, department, userId, content)`：
   - `onlineAgentIds(department)` 取在线客服
   - 对每个客服统计活跃客服群数，取最小；并列时取第一个
   - 无客服：返回 `NO_AGENT`，由调用方让机器人回复抱歉话术
   - 有客服：`ensureServiceMember(groupId, agentId, 0)`，返回 `AGENT_JOINED` 与客服信息
3. 话术由 `HumanHandoffService` 提供常量，机器人身份发送。

### 5.4 AI 触发条件（`AiReplyListener`）

`addServiceBotIfNoAgent()` 改为 `shouldBotReply(event, group, department)`：

- 被@（extra.mentions 含机器人 ID，或内容含 `@机器人昵称`）→ 回复
- 群内无人工客服成员 → 回复
- 群内人工客服均不在线（SessionManager.onlineDevices==0）→ 回复
- 否则 → 不回复

群内人工客服识别：群成员中排除客户（`customerUserId`）、机器人（`botUserId`）、群主（`ownerId`）后的成员，且属于目标部门。

### 5.5 新进客服历史回填

在 `GroupService.ensureServiceMember()` 的成员新增/恢复分支后：
- 若群为 SERVICE 群且新成员是人工客服（通过外部传入标志或按部门判断）
- 查询 `im_message WHERE conversation_id = G_{groupId} AND seq <= last_seq`
- 批量插入 `im_user_inbox`（`is_read=0`、`delivered=1`）
- 幂等：`DuplicateKeyException` 忽略

为避免把回填做得太重，MVP 采用：SERVICE 群任何新成员加入都回填（客户已存在不触发）。

## 6. 测试策略

| 测试                               | 覆盖点                               |
|----------------------------------|-----------------------------------|
| `TicketServiceTest`              | `cardJson` 验签保留                   |
| `MallApiControllerTest`          | im-entry 返回 ticket 含 cardJson     |
| `ServiceGroupServiceTest`        | 建群发送卡片、复用群不重复发送                   |
| `HumanHandoffServiceTest`        | 关键词识别、最少负载选择、无客服分支                |
| `AiPersonaTest`                  | 被@触发、群内客服在线不触发                    |
| `ServiceBotFallbackTest`         | 群内无客服触发（原逻辑调整后）                   |
| `CustomerServiceIntegrationTest` | bootstrap 返回 agentMode=BOT、卡片消息存在 |
| 端到端                              | 登录→商品入口→卡片→转人工→客服进群看历史            |

## 7. 验收标准

1. 商品/订单入口进入后，会话中有一条业务卡片消息。
2. 客户发送「转人工」后有在线客服时，客服被加入群，机器人告知已转接。
3. 无在线客服时机器人回复抱歉话术并继续服务。
4. 群里有在线客服且未被@时，机器人不自动回复。
5. 新进客服能看到进群前的历史消息。
6. 全量 Maven 测试通过，端到端验证通过。

## 8. 风险与注意

- 历史回填对超长会话可能较慢，MVP 限制回填最近 200 条。
- 负载统计基于活跃群数，非实时并发会话数，属于近似值。
- 关键词识别可能误判（如讨论"转人工流程"），MVP 接受。
