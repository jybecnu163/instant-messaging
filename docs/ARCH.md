# instant-messaging 当前架构说明

> 本文描述**当前仓库已落地实现**。早期设计中的 Redis、Kafka/RocketMQ、Elasticsearch、MinIO、独立部署网关等属于演进方向，当前代码尚未接入。

---

## 1. 当前能力概览

| 能力     | 当前实现                                             |
|--------|--------------------------------------------------|
| 单聊     | 文本、图片、语音、文件；按 `P_{minUserId}_{maxUserId}` 建立会话   |
| 群聊     | 写扩散 + 读扩散混合模式；建群、加人、移除、解散、群说明                    |
| Web 前台 | `HTML + CSS + 模块化 JS`，无前端构建工具                     |
| 管理后台   | 只读展示配置、用户、群组                                     |
| @提醒    | 候选选人、键盘导航、@某人、@全体成员                              |
| AI 角色  | `llama` 与 `qwen`，分别调用本地 Ollama 模型，支持私聊和群内 @ 自动回复 |
| 持久化    | MySQL 数据库 + 本地文件存储；测试使用 H2 内存库                   |
| 长连接    | Netty WebSocket，嵌入 `im-biz` 单进程，可由配置开关控制         |

---

## 2. 总体架构

```mermaid
flowchart TB
    WEB[Web 客户端<br/>index.html + js/*.js]
    ADMIN[管理后台<br/>admin/index.html]

    subgraph Process[单进程开发形态 im-biz]
        HTTP[Spring MVC REST 8080]
        GW[im-gateway<br/>Netty WebSocket 8081]
        BIZ[业务模块<br/>auth/user/group/message/conversation/file/admin]
        AI[im-biz/ai<br/>AI 自动回复]
    end

    MYSQL[(MySQL<br/>localhost:3306/im)]
    FILE[(本地文件<br/>data/files)]
    OLLAMA[(本地 Ollama<br/>localhost:11434)]

    WEB -->|HTTP REST| HTTP
    WEB -->|WebSocket JSON| GW
    ADMIN --> HTTP

    GW --> BIZ
    HTTP --> BIZ
    BIZ --> MYSQL
    BIZ --> FILE
    BIZ --> AI
    AI --> OLLAMA
```

- 默认通过 `im-biz` 打成一个 Spring Boot 应用启动。
- `im.gateway.enabled=true` 时 WebSocket 网关嵌入启动，端口 `8081`。
- AI 回复由 `im-biz` 中的 `com.example.im.ai` 包承载，不是独立模块。
- 当前没有 Redis、MQ、Elasticsearch 或对象存储依赖。
- 运行时使用 MySQL；`im-biz` 测试通过 `im-biz/src/test/resources/application.yml` 使用 H2 内存库，避免测试依赖外部数据库。
- MySQL 初始化脚本位于 `im-infra/src/main/resources/mysql/schema.sql` 与 `mysql/data.sql`。

---

## 3. Maven 模块划分

当前根 `pom.xml` 声明 **15 个模块**：

| 模块                | 当前职责                                          |
|-------------------|-----------------------------------------------|
| `im-common`       | 统一返回、错误码、异常、ID 生成、JSON 工具                     |
| `im-protocol`     | WebSocket 包结构、ChatMessage 等 DTO、`im.proto` 契约 |
| `im-infra`        | `schema.sql` / `data.sql`、序列号服务、路由抽象、文件存储抽象   |
| `im-auth`         | 登录、内存 token、登出                                |
| `im-user`         | 用户资料、部门、手机号、用户查询                              |
| `im-group`        | 群组、成员、角色、群说明、扩散模式选择                           |
| `im-conversation` | 会话列表、单聊会话创建、未读计算                              |
| `im-message`      | 消息发送、去重、序列号、持久化、ACK、拉取、fanout、AI 回复事件         |
| `im-file`         | 图片、语音、文件上传与访问                                 |
| `im-push`         | 离线推送抽象，默认 Noop                                |
| `im-search`       | 消息搜索抽象，默认 Noop                                |
| `im-gateway`      | Netty WebSocket 长连接、登录、心跳、下行推送                |
| `im-admin`        | 管理接口与静态后台页面                                   |
| `im-web`          | Web 聊天静态页面                                    |
| `im-biz`          | 启动入口、配置聚合、AI 自动回复实现                           |

---

## 4. 请求与消息链路

### 4.1 登录 / 登出

- `GET /api/auth/login?username=alice` 返回 token。
- 前端保存 token 到内存变量，打开 WebSocket 后发送 `LOGIN` 包。
- `POST /api/auth/logout?token=...` 清理服务端内存 token。
- 前端登出时：
  1. 先清空本地 token，避免 WebSocket `onclose` 自动重连；
  2. 调用登出接口；
  3. 关闭 WebSocket；
  4. 清空本地会话状态并返回登录页。

### 4.2 消息发送

两条入口最终都进入 `MessageService.send(senderId, ChatMessage)`：

1. WebSocket：`MSG_SEND` → `PacketDispatcher` → `MessageApi.send`
2. HTTP：`POST /api/messages/send?userId=...`

`MessageService.send` 当前流程：

```text
参数校验
  -> clientMsgId 去重
  -> resolveConversationId（单聊 P_ / 群聊 G_，群成员校验）
  -> im_sequence 生成会话内 seq
  -> 写 im_message
  -> 写 im_attachment（如有附件）
  -> conversationService.touch 更新会话
  -> MessageFanoutService.fanout 写 inbox / cursor / push
  -> 构造 SendMessageResp(clientMsgId, msgId, seq, createdAt)
  -> dedupeService.remember
  -> 发布 AiReplyEvent
```

### 4.3 推送、拉取与 ACK

- `MessageFanoutService` 负责：
  - 单聊：给发送方与接收方写 `im_user_inbox`；
  - 写扩散群：给所有成员写 `im_user_inbox`；
  - 读扩散群：发送方更新 `im_group_cursor`，@目标写 `im_user_inbox`；
  - 推送：通过 `MessageSink` → `SessionManager` 下发 `MSG_PUSH`。
- 前端：
  - `MSG_PUSH` 收到消息后按会话发送 ACK；
  - 当前会话发送 `ackType=2` 已读 ACK；
  - 其他会话发送 `ackType=1` 投递 ACK；
  - `lastSeqMap` 只记录服务端确认过的 seq，乐观消息使用 `seq: 0`。

---

## 5. 当前协议

### 5.1 WebSocket 命令

`Cmd` 枚举当前包含：

```text
LOGIN, LOGIN_ACK, MSG_SEND, MSG_SEND_ACK, MSG_PUSH, MSG_ACK,
MSG_PULL, MSG_PULL_RESP, GROUP_JOIN, GROUP_UPDATE, HEARTBEAT, ERROR
```

`PacketDispatcher` 当前实际处理入站命令：

| 命令          | 处理                                          |
|-------------|---------------------------------------------|
| `LOGIN`     | 解析 token、注册 session、返回 `LOGIN_ACK`          |
| `MSG_SEND`  | 调用 `MessageService.send`，返回 `MSG_SEND_ACK`  |
| `MSG_PULL`  | 调用 `MessageService.pull`，返回 `MSG_PULL_RESP` |
| `MSG_ACK`   | 调用 `MessageService.ack`                     |
| `HEARTBEAT` | 返回带时间戳的 `HEARTBEAT`                         |

`GROUP_JOIN`、`GROUP_UPDATE` 等枚举值保留，当前未进入入站分发。

### 5.2 ChatMessage 与 extra

`ChatMessage.extra` 当前为 `Map<String, Object>`，已使用字段：

| key           | 用途               |
|---------------|------------------|
| `clientMsgId` | 前端乐观消息去重和服务端回执关联 |
| `mentions`    | 被 @ 的用户 ID 数组    |
| `mentionAll`  | 是否 @全体成员，布尔值     |

`SendMessageResp` 当前包含 `clientMsgId`，用于前端确认乐观消息。

### 5.3 REST 接口

当前主要接口：

| 方法     | 路径                                                         |
|--------|------------------------------------------------------------|
| GET    | `/api/auth/login`                                          |
| POST   | `/api/auth/logout`                                         |
| GET    | `/api/users`、`/api/users/{id}`                             |
| GET    | `/api/conversations`                                       |
| POST   | `/api/messages/send`                                       |
| GET    | `/api/messages/pull`                                       |
| POST   | `/api/messages/ack`                                        |
| POST   | `/api/groups`                                              |
| POST   | `/api/groups/{groupId}/members`                            |
| GET    | `/api/groups/{groupId}/members`                            |
| DELETE | `/api/groups/{groupId}/members/{userId}`                   |
| DELETE | `/api/groups/{groupId}`                                    |
| GET    | `/api/groups/mine`                                         |
| POST   | `/api/files/upload`                                        |
| GET    | `/api/admin/users`、`/api/admin/groups`、`/api/admin/config` |

另有静态转发：`/admin/` 与 `/files/**`。

---

## 6. 群聊混合扩散

`im_group` 中使用：

- `fanout_mode=1`：写扩散
- `fanout_mode=2`：读扩散
- `fanout_threshold`：切换阈值，当前默认配置为 `2`

当前默认 10 个群均为读扩散模式。

| 场景    | 写库行为                   | 客户端读取                              |
|-------|------------------------|------------------------------------|
| 小群写扩散 | 给每个成员写 `im_user_inbox` | 从个人收件箱按 seq 拉取                     |
| 大群读扩散 | 只写一条 `im_message` 群时间线 | 用 `im_group_cursor.last_seq` 拉群时间线 |
| @某人   | 读扩散下额外写目标成员 inbox      | 保证被 @ 用户收到提醒                       |
| @全体成员 | 展开为所有群成员               | 所有成员收到提醒                           |

群聊已支持：

- 新建群时填写群说明；
- 聊天窗口顶部显示群说明；
- 群成员列表；所有成员均可添加成员，仅群主可移除成员和解散群组；
- 群 ID 以字符串传递，避免 19 位 ID 的 JS 精度丢失。

---

## 7. AI 自动回复

### 7.1 角色与配置

默认 AI 用户：

| ID | 用户名     | 模型                |
|----|---------|-------------------|
| 21 | `llama` | `llama3.1:8b`     |
| 22 | `qwen`  | `qwen3-coder:30b` |

两个用户位于“AI 助手”部门，并已加入全部 10 个默认群组。

配置位于 `im-biz/src/main/resources/application.yml`：

```yaml
im:
  ai:
    enabled: true
    llama-user-id: 21
    qwen-user-id: 22
    ollama:
      base-url: http://localhost:11434
      llama-model: llama3.1:8b
      qwen-model: qwen3-coder:30b
```

### 7.2 触发规则

`MessageService.send` 在消息落库并提交后发布 `AiReplyEvent`。`AiReplyListener` 使用 `@Async` + `@TransactionalEventListener(AFTER_COMMIT)` 异步处理：

- 过滤 AI 自己发出的消息，避免循环；
- 单聊：接收方是 21 或 22 时，对应 AI 回复；
- 群聊：
  - `extra.mentions` 包含 AI 用户；
  - `extra.mentionAll=true` 或内容包含 `@全体成员` / `@all`；
  - 内容包含 `@llama` / `@qwen`；
  - 同时校验 AI 仍是群成员。
- 回复通过 `messageService.send(aiId, reply)` 以 AI 身份写回会话，复用正常 fanout 与 WebSocket 推送链路。

`OllamaClient` 使用 Spring `RestClient` 调用 `/api/chat`，失败时返回“AI 服务暂时不可用，请稍后再试。”，不影响正常消息发送。

---

## 8. 数据模型

当前 `schema.sql` 共 10 张表：

```text
im_user
im_device
im_group
im_group_member
im_conversation
im_sequence
im_message
im_user_inbox
im_group_cursor
im_attachment
```

关键字段：

- `im_user.department`：用户部门，默认“未分组”；
- `im_user.phone`：用户手机号；
- `im_group.description`：群说明；
- `im_message.extra_json`：保存 `clientMsgId`、`mentions`、`mentionAll` 等扩展信息；
- `im_message.msg_type`：字符串类型，如 `TEXT`、`IMAGE`、`VOICE`、`FILE`；
- `im_user_inbox` 唯一键包含 `(user_id, conversation_id, seq)`，避免重复收件箱行。

默认数据：

- 用户 22 个：ID 1–20 为普通演示用户，21/22 为 AI 用户；
- 群组 10 个：ID 1001–1010；
- AI 用户已加入全部默认群组并初始化 `im_group_cursor`。

---

## 9. Web 前端

实际静态资源按职责拆分：

```text
im-web/src/main/resources/static/
├── index.html
├── css/app.css
└── js/
    ├── state.js        // 全局状态
    ├── utils.js        // HTML 转义、日期与部门显示工具
    ├── api.js          // REST 封装
    ├── ws.js           // WebSocket 连接与协议分发
    ├── auth.js         // 登录 / 登出
    ├── section.js      // 折叠状态与本地持久化
    ├── sidebar.js      // 会话 / 用户 / 群组列表渲染
    ├── conversation.js // 会话打开、消息追加与 ACK
    ├── message.js      // 文本与附件发送
    ├── mention.js      // @提醒候选与键盘选择
    └── group.js        // 建群与群管理
```

当前功能：

- 用户登录 / 登出；
- WebSocket 连接、断线重连、补包；
- 用户列表：部门分组、折叠、搜索、手机号显示；
- 群组列表：折叠、搜索；
- 新建群组：群名称、群说明、搜索选人、部门显示；
- 群管理：成员列表、加人、移除、解散；
- 会话列表与未读角标；
- 消息列表：按日期分隔、当天显示“今天”、前一天显示“昨天”；
- 文本输入：自动增高、`Enter` 发送、`Shift + Enter` 换行；
- @候选：搜索、上下键选择、回车选中、显示部门；
- 附件上传；
- ACK 已读回执；
- AI 用户以普通联系人形式展示，可私聊、可在群内 @。

前端折叠状态使用 `localStorage` 保存。

---

## 10. 配置与运行

当前核心配置：

```yaml
server:
  port: 8080

spring:
  datasource:
    url: jdbc:mysql://localhost:3306/im?useUnicode=true&characterEncoding=utf8
    driver-class-name: com.mysql.cj.jdbc.Driver
    username: root
    password: pass
  sql:
    init:
      mode: always
      schema-locations: classpath:mysql/schema.sql
      data-locations: classpath:mysql/data.sql

im:
  gateway:
    enabled: true
    port: 8081
    path: /ws
  group:
    write-diffusion-threshold: 2
  file:
    base-dir: ./data/files
```

运行：

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

访问：

- Web：`http://localhost:8080/`
- Admin：`http://localhost:8080/admin/`
- WebSocket：`ws://localhost:8081/ws`

AI 自动回复需要本机 Ollama 服务运行在 `http://localhost:11434`，并已安装 `llama3.1:8b` 与 `qwen3-coder:30b`。

---

## 11. 当前测试

当前共 7 个测试类、23 个 `@Test`：

| 测试类                    | 覆盖                             |
|------------------------|--------------------------------|
| `MessageServiceTest`   | 单聊、写扩散、读扩散、未读 ACK、@提醒、@all、群说明 |
| `ImApplicationTests`   | 上下文、会话命名、建群、成员管理、通知、参数绑定       |
| `AiReplyTest`          | AI 私聊回复、群内 @ 回复、@all 双模型回复     |
| `IdGeneratorTest`      | ID 生成                          |
| `WebSocketGatewayTest` | 网关收发                           |
| `SequenceServiceTest`  | 序列号                            |
| `PacketTest`           | 协议包                            |

AI 测试使用 fake `AiClient` 且 `im.ai.enabled=false`，不会调用真实 Ollama。

---

## 12. 演进方向（当前未落地）

以下能力保留为后续演进目标，当前仓库未实现：

- Redis：路由、在线状态、序列号、去重、未读缓存；
- Kafka/RocketMQ：异步 fanout 与推送解耦；
- Elasticsearch：消息搜索；
- MinIO/S3：对象存储；
- `im-gateway` 独立部署；
- APP Protobuf 二进制帧正式接入；
- 分库分表与多端同步精细化。

当前实现优先保证本地一键运行、功能闭环和可验证性。
