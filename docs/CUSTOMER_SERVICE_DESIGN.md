# 客服业务群接入设计文档（MVP）

> 状态：**设计稿，暂不落地代码**。  
> 目标：外部业务系统点击按钮后，为“外部客户 + 内部售前/售后人员 + 机器人”拉起一个业务群；客户下线后再次点击可唤醒原群；内部客服继续使用现有 IM 页面。

---

## 1. 背景与目标

外部业务系统希望在自己的页面中通过按钮弹出聊天窗口：

- 售前场景：按 `userId + productId` 建立商品咨询群；
- 售后场景：按 `userId + orderId` 建立订单服务群；
- 群名称自动生成：`用户昵称 + 商品名/订单号`；
- 外部客户侧不显示“群管理”等敏感操作；
- 内部客服继续使用当前 IM 页面，不改变现有操作习惯；
- 客户离线后再次点击，应恢复并进入原来的服务群；
- 当没有售前/售后人员在线时，使用配置好的机器人自动接待。

当前 IM 系统已具备：

- 单聊 / 群聊消息链路；
- WebSocket 推送与 ACK；
- 群组创建、成员加入、群主权限；
- AI 用户与自动回复；
- MySQL 持久化；
- 外部系统 ticket 接入设想。

但目前缺少“客服业务群”的幂等创建、身份区分、客户模式页面和机器人兜底规则。

---

## 2. 范围定义

### 2.1 本期包含

| 编号 | 内容                                                          |
|----|-------------------------------------------------------------|
| F1 | 外部客户按钮弹窗进入 IM                                               |
| F2 | 按 `tenantId + customerUserId + bizType + bizKey` 幂等创建/复用客服群 |
| F3 | 自动生成群名，外部无需输入                                               |
| F4 | 外部客户模式隐藏群管理和成员操作入口                                          |
| F5 | 内部客服沿用现有 IM 页面                                              |
| F6 | 有客服在线时加入对应客服；无客服在线时机器人接待                                    |
| F7 | 服务端校验客户只能进入自己的客服群                                           |

### 2.2 本期不包含

| 编号 | 内容            |
|----|---------------|
| N1 | 完整客服工作台       |
| N2 | Redis 跨实例在线状态 |
| N3 | 知识库 / RAG     |
| N4 | 满意度评价         |
| N5 | 复杂排队和转接策略     |
| N6 | 多租户完整管理后台     |

---

## 3. 核心概念

| 概念                | 说明                                             |
|-------------------|------------------------------------------------|
| 外部客户              | 业务系统中的用户，通过 ticket 映射到 IM 用户                   |
| 客服业务群             | `group_type=SERVICE` 的群，绑定一个商品或订单              |
| 业务键               | `tenantId + customerUserId + bizType + bizKey` |
| `bizType=PRODUCT` | 售前商品咨询                                         |
| `bizType=ORDER`   | 售后订单服务                                         |
| 客户模式              | 外部弹窗 iframe 中的轻量聊天界面                           |
| 客服模式              | 内部人员使用的现有完整 IM 页面                              |
| 机器人兜底             | 无在线客服时，由配置的 AI 用户自动回复                          |

---

## 4. 总体架构

```mermaid
flowchart TB
    BUYER[外部业务页面<br/>按钮 + iframe]
    BIZ[外部业务系统后端<br/>签发 ticket / 校验商品订单归属]
    CS[客服接入层<br/>im-biz/cs]
    IM[现有 IM 核心<br/>group/message/conversation/gateway]
    AI[AI 自动回复<br/>llama / qwen]
    DB[(MySQL/H2)]
    WS[WebSocket 网关]

    BUYER --> BIZ
    BUYER -->|ticket| CS
    CS -->|验签 / find-or-create| IM
    CS --> DB
    IM --> DB
    IM --> WS
    AI --> IM
    CS --> AI
```

职责边界：

- **业务系统后端**：知道当前客户是谁，校验商品/订单是否属于该客户，签发短期 ticket；
- **客服接入层**：验证 ticket、查找或创建服务群、决定客服或机器人、生成 bootstrap 数据；
- **IM 核心**：继续负责消息、会话、未读、群成员、推送；
- **AI 层**：在客服群无人工在线时按配置自动回复。

---

## 5. 执行流程

```mermaid
sequenceDiagram
    participant C as 外部客户
    participant B as 业务系统后端
    participant P as 业务页面弹窗
    participant S as 客服接入接口
    participant I as IM 前端
    participant W as WebSocket

    C->>B: 点击售前/售后按钮
    B->>B: 校验用户、商品/订单归属
    B->>B: 生成短期 ticket
    B->>P: 返回 ticket
    P->>I: 打开 iframe?ticket=xxx
    I->>S: /api/cs/embed/bootstrap?ticket=xxx
    S->>S: 验签 + 查/建服务群 + 分配客服/机器人
    S-->>I: token + conversationId + groupName + embedMode
    I->>I: 自动进入客户模式聊天页
    I->>W: LOGIN(token)
    I->>I: openConversation(conversationId, groupName)
```

客户离线后再次点击时，`bizKey` 相同，`find-or-create` 会返回原群，从而实现“唤醒之前的群”。

---

## 6. 业务键与幂等规则

### 6.1 业务键

```text
tenantId + customerUserId + bizType + bizKey
```

示例：

| 场景   | bizType   | bizKey             | 群名示例                      |
|------|-----------|--------------------|---------------------------|
| 商品咨询 | `PRODUCT` | `SKU-9001`         | `张三 - iPhone 15 Pro 咨询`   |
| 订单服务 | `ORDER`   | `ORD-202611270001` | `张三 - 订单 202611270001 服务` |

### 6.2 幂等规则

```text
按业务键查询 service_status='ACTIVE' 的群
  ├─ 找到 → 确认客户成员状态，返回原 conversationId
  └─ 未找到 → 创建 SERVICE 群，加入客户、客服或机器人
```

同一客户同一业务键只允许一个有效客服群。

---

## 7. 数据模型调整

### 7.1 `im_group` 扩展字段

```sql
ALTER TABLE im_group
    ADD COLUMN group_type VARCHAR(32) DEFAULT 'NORMAL',
    ADD COLUMN tenant_id VARCHAR(64),
    ADD COLUMN customer_user_id BIGINT,
    ADD COLUMN biz_type VARCHAR(32),
    ADD COLUMN biz_key VARCHAR(128),
    ADD COLUMN service_status VARCHAR(32) DEFAULT 'ACTIVE',
    ADD COLUMN bot_user_id BIGINT,
    ADD COLUMN closed_at TIMESTAMP NULL;

CREATE UNIQUE INDEX uk_im_group_service_key
    ON im_group (tenant_id, customer_user_id, biz_type, biz_key);
```

字段说明：

| 字段                 | 说明                   |
|--------------------|----------------------|
| `group_type`       | `NORMAL` / `SERVICE` |
| `tenant_id`        | 外部业务系统标识             |
| `customer_user_id` | 外部客户映射到的 IM 用户 ID    |
| `biz_type`         | `PRODUCT` / `ORDER`  |
| `biz_key`          | 商品 ID 或订单号           |
| `service_status`   | `ACTIVE` / `CLOSED`  |
| `bot_user_id`      | AI 用户 ID，例如 21 或 22  |
| `closed_at`        | 服务关闭时间               |

### 7.2 H2 / MySQL 同步

需要在两套脚本中同步：

```text
im-infra/src/main/resources/schema.sql
im-infra/src/main/resources/mysql/schema.sql
```

`CREATE TABLE IF NOT EXISTS` 不会给已存在的旧表加列，因此 MySQL 环境需要提供 `ALTER TABLE` 迁移脚本或在初始化时确保库为空。

---

## 8. Ticket 协议

Ticket 由外部业务系统后端生成，IM 侧只验签，不信任浏览器参数。

### 8.1 Claims

```json
{
  "tenantId": "mall",
  "externalUserId": "u10086",
  "imUserId": 10086,
  "username": "cust_10086",
  "nickname": "张三",
  "role": "CUSTOMER",
  "bizType": "ORDER",
  "bizKey": "ORD-202611270001",
  "displayName": "订单 202611270001",
  "exp": 1790000000000,
  "nonce": "8f3c..."
}
```

### 8.2 格式

```text
base64url(claimsJson) + "." + base64url(HMAC_SHA256(sharedSecret, claimsJson))
```

### 8.3 校验规则

| 规则                | 说明              |
|-------------------|-----------------|
| 签名正确              | 防止伪造客户身份        |
| 未过期               | 默认 5 分钟         |
| nonce 未使用         | 防止重放            |
| role 必须为 CUSTOMER | 防止外部提权          |
| 业务归属已由外部系统校验      | IM 不负责商品/订单归属判断 |

---

## 9. 接口设计

### 9.1 外部弹窗 bootstrap 接口

```text
GET /api/cs/embed/bootstrap?ticket=xxx
```

返回：

```json
{
  "code": 0,
  "data": {
    "token": "im-token",
    "userId": 10086,
    "username": "cust_10086",
    "role": "CUSTOMER",
    "groupId": "9876543210987654321",
    "conversationId": "G_9876543210987654321",
    "groupName": "张三 - 订单 202611270001 服务",
    "serviceStatus": "ACTIVE",
    "botMode": "AUTO_WHEN_NO_AGENT",
    "embedMode": true
  }
}
```

该接口一次完成：

1. ticket 验签；
2. IM token 签发；
3. 客服群 find-or-create；
4. 客户成员恢复；
5. 客服或机器人分配；
6. bootstrap 数据返回。

### 9.2 内部客服接口

内部客服继续沿用现有接口：

```text
GET /api/groups/mine
GET /api/conversations
POST /api/messages/send
GET /api/messages/pull
POST /api/messages/ack
```

无需新增内部客服专用消息接口。

---

## 10. 建群与成员规则

### 10.1 群主

群主不能是外部客户。

MVP 使用配置的内部服务账号作为群主：

```yaml
im:
  cs:
    service-owner-id: 1
```

群主用于保留群管理能力，避免客户成为群主。

### 10.2 有客服在线

```text
客户 → 普通成员
在线售前/售后客服 → 普通成员
内部服务账号 → 群主
机器人 → 可选成员
```

客服选择规则：

1. 根据 `bizType` 映射到部门：
   - `PRODUCT` → 售前部门；
   - `ORDER` → 售后部门。
2. 查询该部门下 WebSocket 在线用户；
3. 选择在线客服；
4. 加入客服群。

MVP 可用简单轮询选择，不实现复杂排队。

### 10.3 无客服在线

```text
客户 → 普通成员
机器人 → 成员
bot_user_id → 配置值
```

机器人模式：

```text
AUTO_WHEN_NO_AGENT
```

即：当群内没有在线人工客服时，客户普通消息也会触发机器人回复。

现有 @AI 规则保留，不冲突。

---

## 11. AI 自动回复扩展

当前 AI 触发条件主要是：

- 私聊发送给 AI；
- 群内 @AI；
- @all。

客服群需要新增：

```text
如果 group_type=SERVICE
且 service_status=ACTIVE
且 bot_user_id 不为空
且发送者是 customer_user_id
且当前没有在线人工客服
则自动把 bot_user_id 作为回复目标
```

这个规则放在 `AiReplyListener` 中，与现有 `@mentions` 规则合并为一个目标集合。

---

## 12. 前端模式设计

### 12.1 外部客户模式

外部弹窗进入客户模式：

- 隐藏左侧用户列表、群组列表、新建群组按钮；
- 隐藏“群管理”按钮；
- 隐藏加人、移除、解散入口；
- 聊天标题显示 `groupName`；
- 仅保留消息列表、输入框、发送按钮；
- 提供关闭按钮，通过 `postMessage` 通知父页面关闭 iframe。

实现上可以复用现有聊天页，通过 bootstrap 返回的 `embedMode=true` 控制显示。

### 12.2 内部客服模式

内部页面完全不变：

- 继续显示完整侧栏；
- 继续显示群管理按钮；
- 客服群出现在现有群列表中；
- 客服可以加人、移除、解散。

---

## 13. 权限矩阵

| 操作       | 外部客户 | 内部客服  | 群主账号 | 机器人  |
|----------|------|-------|------|------|
| 查看自己的客服群 | 允许   | 允许    | 允许   | 不适用  |
| 发消息      | 允许   | 允许    | 允许   | 自动回复 |
| 群管理按钮    | 禁止   | 允许    | 允许   | 禁止   |
| 添加成员     | 禁止   | 允许    | 允许   | 禁止   |
| 移除成员     | 禁止   | 仅群主   | 允许   | 禁止   |
| 解散群      | 禁止   | 仅群主   | 允许   | 禁止   |
| 查看其他客户群  | 禁止   | 按现有权限 | 允许   | 禁止   |

注意：前端隐藏只是体验控制，服务端必须按 token 中的 `role` 强制校验。

---

## 14. 配置项

```yaml
im:
  cs:
    enabled: true
    shared-secret: change-me
    ticket-ttl-seconds: 300
    service-owner-id: 1
    pre-sale-department: 售前部
    after-sale-department: 售后部
    pre-sale-bot-user-id: 21
    after-sale-bot-user-id: 22
```

说明：

| 配置                       | 说明               |
|--------------------------|------------------|
| `shared-secret`          | 与业务系统共享的 HMAC 密钥 |
| `ticket-ttl-seconds`     | ticket 有效期       |
| `service-owner-id`       | 客服群内部群主账号        |
| `pre-sale-department`    | 售前人员部门           |
| `after-sale-department`  | 售后人员部门           |
| `pre-sale-bot-user-id`   | 售前机器人            |
| `after-sale-bot-user-id` | 售后机器人            |

---

## 15. 错误场景

| 场景          | 处理                   |
|-------------|----------------------|
| ticket 过期   | 返回票据过期，业务系统刷新 ticket |
| ticket 签名错误 | 拒绝并记日志               |
| 客户重复点击      | 返回同一个 conversationId |
| 客户曾经被移除     | 恢复为有效成员              |
| 群已关闭        | 默认返回 `CLOSED`，不自动建新群 |
| 商品/订单不属于客户  | 由外部业务系统签发前拦截         |
| 无在线客服       | 分配机器人                |
| Ollama 不可用  | 返回友好提示，不阻塞聊天         |

---

## 16. 测试策略

### 16.1 单元测试

| 测试点            | 说明                 |
|----------------|--------------------|
| ticket 验签      | 正确签名通过，错误签名失败      |
| ticket 过期      | 超时失败               |
| nonce 重放       | 第二次使用失败            |
| find-or-create | 相同业务键返回同一群         |
| 客户成员恢复         | 软删除后重新进入恢复         |
| 机器人兜底          | 无客服时触发 bot_user_id |
| 客户权限           | 客户不能加人、删人、解散       |

### 16.2 集成测试

| 场景      | 期望                  |
|---------|---------------------|
| 有在线售前   | 返回产品咨询群，包含售前客服      |
| 无在线售后   | 返回订单群，机器人自动接待       |
| 重复点击    | 返回同一 conversationId |
| 内部客服打开群 | 仍可看到群管理按钮           |
| 外部客户打开群 | 不显示群管理按钮            |

---

## 17. 风险与后续演进

### 17.1 当前风险

- 在线状态是单进程内存，不适合多实例；
- 机器人提示词仍是通用角色，缺少售前/售后知识库；
- 客服分配是简单轮询，不含负载均衡和排队；
- 客户身份依赖外部业务系统签发的 ticket。

### 17.2 后续演进

1. Redis 保存在线状态和客服负载；
2. 客服工作台实现接单、转接、结束会话；
3. 机器人接入知识库 / RAG；
4. 增加满意度、会话归档、审计；
5. 多租户隔离和细粒度权限。

---

## 18. 验收标准

MVP 完成时满足：

1. 外部按钮可弹出聊天窗；
2. 商品/订单自动建群或复用群；
3. 群名自动生成；
4. 客户再次进入回到原群；
5. 外部客户无群管理按钮；
6. 内部客服现有页面可正常使用；
7. 无客服在线时机器人自动回复；
8. 全量 Maven 测试与前端语法检查通过。
