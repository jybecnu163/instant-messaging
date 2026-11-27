# instant-messaging 设计文档（当前实现版）

> 本文描述当前仓库已落地的设计与实现。早期规划中的 Redis、MQ、Elasticsearch、MinIO、独立网关部署等不在当前运行链路中。

---

## 1. 设计目标

| 目标     | 当前落地方式                                             |
|--------|----------------------------------------------------|
| 单聊     | 文本、图片、语音、文件，按 `P_{minUserId}_{maxUserId}` 建立会话     |
| 群聊     | 写扩散 + 读扩散混合模式，默认阈值 2                               |
| Web 前台 | 原生 `HTML + CSS + 模块化 JS`，无前端构建工具                   |
| 本地可运行  | MySQL 数据库、本地文件存储、Netty WebSocket 嵌入启动；测试使用 H2 内存库  |
| 消息可靠性  | `clientMsgId` 去重、服务端 seq、乐观消息确认、ACK、按 `lastSeq` 补包 |
| 群管理    | 群说明、成员列表、加人、移除、解散                                  |
| @提醒    | 选人浮层、键盘导航、@某人、@全体成员                                |
| AI 角色  | `llama`、`qwen` 两个 AI 用户，调用本地 Ollama 自动回复           |
| APP 扩展 | `im.proto` 保留契约，当前 Web 使用 JSON                     |

---

## 2. 当前架构

```mermaid
flowchart TB
    WEB[Web 客户端]
    ADMIN[管理后台]

    subgraph IM[im-biz 单进程]
        REST[REST API 8080]
        WS[Netty WebSocket 8081]
        CORE[业务模块]
        AI[AI 自动回复]
    end

    DB[(MySQL)]
    FS[(本地文件)]
    OLLAMA[(本地 Ollama)]

    WEB --> REST
    WEB --> WS
    ADMIN --> REST
    REST --> CORE
    WS --> CORE
    CORE --> DB
    CORE --> FS
    CORE --> AI
    AI --> OLLAMA
```

关键取舍：

- 开发期所有模块聚合为一个 Spring Boot 应用，避免外部中间件依赖。
- 网关通过 `im.gateway.enabled` 控制，默认嵌入启动。
- AI 不是独立模块，放在 `im-biz/src/main/java/com/example/im/ai/`。
- 当前没有 Redis、MQ、ES；去重、序列号、未读、路由均使用内存或数据库表实现。
- 运行时数据库为 MySQL；测试通过 `im-biz/src/test/resources/application.yml` 切换到 H2 内存库。

---

## 3. 模块职责

| 模块                      | 当前职责                                          |
|-------------------------|-----------------------------------------------|
| `im-common`             | 统一返回、错误码、异常、ID、JSON                           |
| `im-protocol`           | Packet、ChatMessage、SendMessageResp、`im.proto` |
| `im-infra`              | DDL/DML、序列号、文件存储抽象                            |
| `im-auth`               | 登录、内存 token、登出                                |
| `im-user`               | 用户、部门、手机号                                     |
| `im-group`              | 群、成员、群说明、扩散模式                                 |
| `im-conversation`       | 会话列表、未读                                       |
| `im-message`            | 发送、去重、落库、ACK、拉取、fanout、AI 事件                  |
| `im-file`               | 上传与访问                                         |
| `im-push` / `im-search` | 抽象占位                                          |
| `im-gateway`            | Netty WebSocket 与下行推送                         |
| `im-admin`              | 只读管理接口和静态页面                                   |
| `im-web`                | Web 静态页面                                      |
| `im-biz`                | 启动聚合、配置、AI 自动回复                               |

---

## 4. 消息模型

### 4.1 会话 ID

- 单聊：`P_{minUserId}_{maxUserId}`
- 群聊：`G_{groupId}`

群 ID 由雪花算法生成，位数较大；前端所有群 ID 使用字符串传递，避免 JS Number 精度丢失。

### 4.2 ChatMessage 扩展字段

`extra` 为 `Map<String, Object>`，当前使用：

| key           | 类型          | 说明        |
|---------------|-------------|-----------|
| `clientMsgId` | String      | 前端乐观消息 ID |
| `mentions`    | Array<Long> | 被 @ 用户列表  |
| `mentionAll`  | Boolean     | 是否 @全体成员  |

### 4.3 乐观消息

前端发送时：

1. 创建本地消息，`seq: 0`、`optimistic: true`、`confirmed: false`；
2. 发送 `MSG_SEND`；
3. 收到 `MSG_SEND_ACK` 后用 `clientMsgId` 找到本地消息；
4. 替换为服务端 `msgId`、`seq`、`createdAt`；
5. `lastSeqMap` 只记录服务端确认过的 seq。

这解决了早期使用 `Date.now()` 污染 `lastSeqMap` 导致群聊只看到自己消息的问题。

---

## 5. 群聊与未读

### 5.1 混合扩散

| 模式  | 条件        | 写库                    | 读取                        |
|-----|-----------|-----------------------|---------------------------|
| 写扩散 | 成员数 <= 阈值 | 每个成员写 `im_user_inbox` | 查个人收件箱                    |
| 读扩散 | 成员数 > 阈值  | 只写 `im_message`       | 查群时间线 + `im_group_cursor` |
| @提醒 | 任意模式      | 目标用户写 inbox           | 保证提醒触达                    |

当前默认阈值配置为 `2`，默认 10 个群均为读扩散模式。

### 5.2 未读处理

- 当前会话收到 `MSG_PUSH`：发送 `ackType=2`，更新已读；
- 非当前会话收到推送：发送 `ackType=1`，仅更新投递状态；
- `ack()` 从 `im_message` 反查会话与 seq，而不是只依赖 `im_user_inbox`；
- 读扩散群 ACK 后推进 `im_group_cursor.last_seq`；
- 缺少游标时按 0 处理，避免异常。

---

## 6. 群组管理

当前支持：

- 新建群组：群名称、群说明、选人；
- 新建与添加成员列表支持搜索；
- 用户名显示格式：`用户名（部门）`，无部门显示 `用户名（未分组）`；
- 群成员列表；所有成员都可加人，只有群主可移除成员和解散群组；
- 前端隐藏无权限入口，服务端 `GroupService` 再次校验 `operatorId` 必须为群主；
- 群主不能被移出；
- 移除成员采用软删除 `status=0`，并清理游标和收件箱；
- 解散群组清理成员、游标、收件箱、序列号、会话与群记录。

群说明存入 `im_group.description`，并在聊天窗口顶部显示。

---

## 7. @提醒设计

前端：

- 输入 `@` 弹出候选浮层；
- 群聊候选包含群成员与“@全体成员”；
- 支持按昵称、用户名、部门搜索；
- 支持上下键选择、回车选中；
- 候选名称为 `用户名（部门）`；
- 选中后写入 `pendingMentionIds` 或 `pendingMentionAll`；
- 发送时写入 `extra.mentions` / `extra.mentionAll`。

后端：

- `MessageFanoutService.parseMentions` 读取 `extra_json`；
- @某人在读扩散群中写目标用户 inbox；
- @all 展开为所有群成员；
- AI 回复监听器也复用这些字段判断是否需要 AI 响应。

---

## 8. AI 自动回复设计

### 8.1 角色

- ID 21：`llama`，模型 `llama3.1:8b`
- ID 22：`qwen`，模型 `qwen3-coder:30b`

两者作为普通用户出现在用户列表中，部门为“AI 助手”，已加入全部默认群组。

### 8.2 触发

`MessageService.send` 在事务提交后发布 `AiReplyEvent`。`AiReplyListener` 异步处理：

- 单聊：接收方是 AI 用户时触发；
- 群聊：`mentions` 包含 AI、`mentionAll`、内容包含 `@llama` / `@qwen` 时触发；
- 校验 AI 仍是群成员；
- 过滤 AI 自己发出的消息，避免循环。

### 8.3 回复

- `OllamaClient` 用 `RestClient` 调用本地 `/api/chat`；
- `role=qwen` 使用 qwen 模型，否则使用 llama 模型；
- prompt 截断到 4000 字符；
- 回复通过 `messageService.send(aiId, reply)` 写回，复用正常消息链路；
- Ollama 不可用时返回友好提示，不阻塞用户发送。

### 8.4 配置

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

测试中使用 fake `AiClient` 并关闭 `im.ai.enabled`，避免真实网络调用。

---

## 9. 登录与登出

- 登录接口返回 token，服务端保存在内存 `ConcurrentHashMap`；
- WebSocket 登录包携带 token；
- 登出接口清理服务端 token；
- 前端登出先清空本地 token，再关闭 WebSocket，防止自动重连；
- 登出后清空本地用户、群组、会话、消息、提醒状态并返回登录页。

---

## 10. 数据设计

当前 10 张表：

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

新增或关键字段：

- `im_user.department`：部门；
- `im_user.phone`：手机号；
- `im_group.description`：群说明；
- `im_message.extra_json`：扩展信息，承载 @提醒与客户端消息 ID。

默认数据：

- 用户 22 个，ID 1–22；
- 群组 10 个，ID 1001–1010；
- AI 用户加入全部默认群组并初始化游标。

---

## 11. Web 交互设计

当前 UI 能力：

- 左侧“我的状态”紧凑显示，并提供登出按钮；
- 用户按部门分组、可折叠、可搜索；
- 用户列表显示手机号；
- 群组可折叠、可搜索；
- 新建群组支持群说明与搜索选人；
- 群管理支持成员搜索；
- 消息列表按日期分隔；
- 输入框自动增高，多行显示；
- @候选支持键盘导航与部门显示；
- 聊天头部显示群说明；
- AI 用户与其他用户一样展示，可私聊或群内 @。

折叠状态使用 `localStorage` 保存。

---

## 12. 运行与验证

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

运行前需准备 MySQL 数据库 `im`，账号 `root` / 密码 `pass`。应用启动时会执行 `classpath:mysql/schema.sql` 与 `classpath:mysql/data.sql` 完成建表和种子数据初始化。

访问：

- Web：`http://localhost:8080/`
- Admin：`http://localhost:8080/admin/`
- WebSocket：`ws://localhost:8081/ws`

AI 功能需要：

- Ollama 运行在 `http://localhost:11434`；
- 已安装 `llama3.1:8b` 与 `qwen3-coder:30b`。

当前测试共 23 个 `@Test`，覆盖消息、群聊、@提醒、群说明、群主权限、AI 回复等核心链路。

---

## 13. 当前限制与后续演进

当前限制：

- token、去重、在线路由均为进程内内存，重启即失效；
- 未接 Redis / MQ，异步 fanout 由同步逻辑 + Spring Event 模拟；
- 未接对象存储，文件存本地；
- APP Protobuf 仅保留契约，未正式接入；
- 管理后台为只读展示。

后续可演进：

1. Redis 承载路由、在线、去重、未读缓存；
2. MQ 承载 fanout 与推送解耦；
3. MinIO/S3 替代本地文件；
4. Elasticsearch 接入消息搜索；
5. `im-gateway` 独立部署；
6. APP Protobuf 二进制帧正式接入；
7. 多端同步位点精细化。

这些是演进方向，不改变当前实现行为。
