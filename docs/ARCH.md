# 一、设计目标

| 目标 | 说明 |
|---|---|
| 单聊 | 点对点文本、语音、图片、文件消息 |
| 群聊 | 支持多人群聊，采用**写扩散 + 读扩散混合模式** |
| Web 前台 | 直接使用 `HTML + JS + WebSocket`，无需前端构建工具 |
| 管理后台 | Java 后台提供管理接口，同时托管静态 `admin` 页面 |
| APP 扩展 | 协议支持 Protobuf、版本号、自定义消息类型，方便后续移动端接入 |
| 可靠性 | 消息不丢、不重、按会话有序、多端同步 |
| 可扩展性 | 模块边界清晰，业务模块可逐步拆分为独立服务 |

---

# 二、总体架构

```mermaid
flowchart TB
    WEB[Web 客户端<br/>HTML + JS + WebSocket JSON]
    APP[APP 客户端<br/>Protobuf over WebSocket/TCP]
    ADMIN[管理后台<br/>HTML + JS]

    subgraph Deploy[部署形态]
        GW[im-gateway<br/>Netty 长连接网关集群]
        BIZ[im-biz<br/>Spring Boot 业务聚合应用]
        FILE[im-file<br/>文件上传/媒体处理]
        PUSH[im-push<br/>离线推送]
    end

    WEB --> GW
    APP --> GW
    ADMIN --> BIZ

    GW --> BIZ
    BIZ --> REDIS[(Redis<br/>路由/在线/序列号/未读)]
    BIZ --> MQ[(Kafka/RocketMQ<br/>异步 fanout)]
    BIZ --> DB[(MySQL<br/>消息/群组/关系)]
    BIZ --> ES[(Elasticsearch<br/>消息搜索)]
    FILE --> OSS[(MinIO/S3<br/>文件对象存储)]
    MQ --> GW
    MQ --> PUSH
```

部署上建议：

- `im-gateway` 独立部署，可水平扩容，专门扛长连接。
- 业务模块先合并部署为 `im-biz`，降低开发期复杂度。
- `im-file` 和 `im-push` 可以独立，也可以先内嵌在业务应用中。
- Web 和 Admin 静态资源由 Spring Boot 或 Nginx 托管。

---

# 三、Maven 模块划分

推荐父工程 `instant-messaging`，pom 分包名示例 `com.example.im`。

| 模块 | 作用 | 是否独立部署 |
|---|---|---|
| `im-common` | 通用工具、统一返回、错误码、ID 生成、常量 | 否 |
| `im-protocol` | Protobuf 定义、JSON DTO、编解码器 | 否 |
| `im-auth` | 登录、JWT、设备注册、鉴权 | 否，先合并 |
| `im-user` | 用户资料、好友/联系人 | 否，先合并 |
| `im-group` | 群组、成员、角色、扩散策略选择 | 否，先合并 |
| `im-message` | 消息发送、序列号、持久化、ACK、拉取 | 否，先合并 |
| `im-conversation` | 会话列表、未读数、最近消息 | 否，先合并 |
| `im-file` | 图片、语音、文件上传下载、媒体信息提取 | 可独立 |
| `im-push` | 离线推送，APNs/FCM/厂商通道适配 | 可独立 |
| `im-search` | 消息搜索，Elasticsearch 索引与查询 | 可选 |
| `im-infra` | Redis、MQ、数据库、对象存储配置 | 否 |
| `im-gateway` | Netty/WebSocket 长连接网关 | 是 |
| `im-biz` | 业务聚合启动模块，打包成一个 Spring Boot 应用 | 是 |
| `im-admin` | 管理后台接口 + 静态页面 | 可合并到 `im-biz` |
| `im-web` | Web 静态客户端 `HTML + JS` | 静态资源 |

目录结构示例：

```text
instant-messaging/
├── pom.xml
├── im-common/
├── im-protocol/
│   └── src/main/proto/im.proto
├── im-auth/
├── im-user/
├── im-group/
├── im-message/
├── im-conversation/
├── im-file/
├── im-push/
├── im-search/
├── im-infra/
├── im-gateway/
├── im-biz/
├── im-admin/
│   └── src/main/resources/static/admin/
└── im-web/
    └── src/main/resources/static/
```

依赖关系：

```text
im-common  <- im-protocol <- 所有业务模块
im-infra   <- 所有需要 Redis/MQ/DB 的模块
im-gateway -> im-protocol, im-common, im-infra
im-biz     -> auth, user, group, message, conversation, file, push, search, admin
```

---

# 四、协议设计

## 1. 统一消息包

为了同时支持 Web JSON 和 APP Protobuf，设计两层协议：

- Web：WebSocket 文本帧，传 JSON。
- APP：WebSocket 二进制帧或 TCP，传 Protobuf。
- 两种协议字段保持一致，网关统一转换成内部对象。

`im-protocol/src/main/proto/im.proto`：

```proto
syntax = "proto3";

package im;
option java_package = "com.example.im.protocol.proto";

enum Cmd {
  CMD_UNSPECIFIED = 0;
  LOGIN = 1;
  MSG_SEND = 2;
  MSG_ACK = 3;
  MSG_PULL = 4;
  MSG_PUSH = 5;
  GROUP_JOIN = 6;
  HEARTBEAT = 7;
}

enum MsgType {
  TEXT = 0;
  IMAGE = 1;
  VOICE = 2;
  FILE = 3;
  CUSTOM = 99;
}

message Packet {
  Cmd cmd = 1;
  string request_id = 2;
  int64 timestamp = 3;
  map<string, string> headers = 4;
  bytes body = 5;
}

message ChatMessage {
  string msg_id = 1;
  string conversation_id = 2;
  int32 conversation_type = 3; // 1=单聊, 2=群聊
  int64 from_user_id = 4;
  int64 to_user_id = 5;
  int64 group_id = 6;
  int64 seq = 7;
  MsgType msg_type = 8;
  string content = 9;
  Attachment attachment = 10;
  int64 created_at = 11;
  map<string, string> extra = 12;
}

message Attachment {
  string url = 1;
  string file_name = 2;
  int64 size = 3;
  string mime_type = 4;
  int32 duration = 5;
  int32 width = 6;
  int32 height = 7;
  string checksum = 8;
}

message SendMessageReq {
  ChatMessage message = 1;
}

message SendMessageResp {
  string msg_id = 1;
  int64 seq = 2;
  int64 created_at = 3;
}

message PullMessageReq {
  string conversation_id = 1;
  int64 last_seq = 2;
  int32 limit = 3;
}

message PullMessageResp {
  repeated ChatMessage messages = 1;
  bool has_more = 2;
}

message AckReq {
  string msg_id = 1;
  string conversation_id = 2;
  int32 ack_type = 3; // 1=已投递, 2=已读
}
```

Web JSON 示例：

```json
{
  "cmd": "MSG_SEND",
  "requestId": "req-1001",
  "headers": {
    "clientType": "WEB",
    "clientVersion": "1.0.0"
  },
  "body": {
    "msgId": "183742918273",
    "conversationId": "G_1001",
    "conversationType": 2,
    "groupId": 1001,
    "msgType": "TEXT",
    "content": "大家好",
    "extra": {}
  }
}
```

APP 扩展点：

- `MsgType.CUSTOM` + `extra` 支持自定义消息。
- `headers.clientType/clientVersion` 支持协议版本控制。
- 后续可新增 `location`、`card`、`redpacket` 等类型，不破坏旧客户端。

---

# 五、群聊混合扩散策略

## 1. 策略定义

群表配置 `fanout_mode` 和 `fanout_threshold`：

| 模式 | 条件 | 写库行为 | 客户端读取 |
|---|---|---|---|
| 写扩散 | 群成员数 `<= 阈值`，例如 200 | 给每个成员写一条 `im_user_inbox` | 从个人收件箱按 seq 读 |
| 读扩散 | 群成员数 `> 阈值` | 只写一条 `im_message` 群时间线 | 用 `im_group_cursor.last_seq` 拉群时间线 |
| 特殊消息 | @某人、@所有人、系统通知 | 无论群大小都写目标成员 inbox | 保证触达 |

阈值建议做成配置：

```yaml
im:
  group:
    write-diffusion-threshold: 200
    large-group-push-aggregation: true
```

## 2. 群消息发送流程

```mermaid
sequenceDiagram
    participant A as 发送方
    participant GW as 接入网关
    participant MSG as 消息服务
    participant DB as MySQL
    participant R as Redis
    participant MQ as MQ
    participant W as Fanout Worker
    participant B as 接收方网关

    A->>GW: MSG_SEND(groupId, msgId, type, content)
    GW->>MSG: 鉴权后转发
    MSG->>MSG: 生成会话 seq
    MSG->>DB: 写入 im_message 一条时间线消息
    MSG->>R: 读取群成员数/扩散模式

    alt 小群写扩散
        MSG->>DB: 批量写 im_user_inbox
        MSG->>MQ: 发送 fanout 任务，key=userId
    else 大群读扩散
        MSG->>DB: 更新/依赖 im_group_cursor
        MSG->>MQ: 发送轻量通知，key=userId
    end

    MQ->>W: 消费 fanout 任务
    W->>R: 查询 userId -> gatewayId
    W->>B: gRPC/RPC 下发 MSG_PUSH
    B-->>A: 发送回执
    B-->>接收方: 推送消息或新消息通知
```

## 3. 为什么这样设计

- 小群写扩散：每个成员都有自己的 inbox，未读数、已读状态、多端同步实现简单。
- 大群读扩散：一条消息只存一份，避免成员数乘以消息数导致存储和写入爆炸。
- 混合模式：兼顾小群体验和大群性能。
- @消息单独写 inbox：即使大群也能保证被 @ 的人一定收到。

## 4. 群模式切换

当群成员从 199 增长到 201 时：

1. 群表 `fanout_mode` 从 `WRITE` 改为 `READ`。
2. 以当前最大 `im_user_inbox.seq` 初始化每个成员的 `im_group_cursor.last_seq`。
3. 后续消息只写时间线，不再写 inbox。
4. 历史消息仍然可以通过 inbox 或时间线查询。

---

# 六、数据库设计

## 1. 核心表

```sql
CREATE TABLE im_user (
  id BIGINT PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  nickname VARCHAR(64),
  avatar VARCHAR(255),
  status TINYINT DEFAULT 1,
  created_at DATETIME NOT NULL
) ENGINE=InnoDB;

CREATE TABLE im_device (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  device_id VARCHAR(128) NOT NULL,
  device_type VARCHAR(32) NOT NULL,
  push_token VARCHAR(255),
  last_msg_seq BIGINT DEFAULT 0,
  status TINYINT DEFAULT 1,
  UNIQUE KEY uk_user_device (user_id, device_id)
) ENGINE=InnoDB;

CREATE TABLE im_group (
  id BIGINT PRIMARY KEY,
  name VARCHAR(128) NOT NULL,
  owner_id BIGINT NOT NULL,
  member_count INT DEFAULT 0,
  fanout_mode TINYINT DEFAULT 1 COMMENT '1=写扩散 2=读扩散',
  fanout_threshold INT DEFAULT 200,
  created_at DATETIME NOT NULL
) ENGINE=InnoDB;

CREATE TABLE im_group_member (
  group_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  role TINYINT DEFAULT 0 COMMENT '0=成员 1=管理员 2=群主',
  status TINYINT DEFAULT 1,
  joined_at DATETIME NOT NULL,
  PRIMARY KEY (group_id, user_id),
  KEY idx_user_group (user_id, group_id)
) ENGINE=InnoDB;

CREATE TABLE im_conversation (
  id VARCHAR(64) PRIMARY KEY COMMENT '单聊 P_min_max, 群聊 G_groupId',
  type TINYINT NOT NULL COMMENT '1=单聊 2=群聊',
  ref_id BIGINT NOT NULL COMMENT '单聊为对方userId, 群聊为groupId',
  last_msg_seq BIGINT DEFAULT 0,
  updated_at DATETIME NOT NULL
) ENGINE=InnoDB;

CREATE TABLE im_message (
  id BIGINT PRIMARY KEY,
  conversation_id VARCHAR(64) NOT NULL,
  seq BIGINT NOT NULL,
  sender_id BIGINT NOT NULL,
  msg_type TINYINT NOT NULL,
  content TEXT,
  attachment JSON,
  extra JSON,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uk_conv_seq (conversation_id, seq),
  KEY idx_conv_created (conversation_id, created_at)
) ENGINE=InnoDB;

CREATE TABLE im_user_inbox (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  conversation_id VARCHAR(64) NOT NULL,
  msg_id BIGINT NOT NULL,
  seq BIGINT NOT NULL,
  delivered TINYINT DEFAULT 0,
  is_read TINYINT DEFAULT 0,
  created_at DATETIME NOT NULL,
  UNIQUE KEY uk_user_msg (user_id, msg_id),
  KEY idx_user_conv_seq (user_id, conversation_id, seq)
) ENGINE=InnoDB;

CREATE TABLE im_group_cursor (
  user_id BIGINT NOT NULL,
  group_id BIGINT NOT NULL,
  last_seq BIGINT DEFAULT 0,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (user_id, group_id)
) ENGINE=InnoDB;

CREATE TABLE im_attachment (
  id BIGINT PRIMARY KEY,
  msg_id BIGINT NOT NULL,
  file_name VARCHAR(255),
  object_key VARCHAR(512) NOT NULL,
  url VARCHAR(512) NOT NULL,
  size BIGINT NOT NULL,
  mime_type VARCHAR(128),
  duration INT DEFAULT 0,
  width INT DEFAULT 0,
  height INT DEFAULT 0,
  checksum VARCHAR(64),
  created_at DATETIME NOT NULL,
  KEY idx_msg (msg_id)
) ENGINE=InnoDB;
```

## 2. 分库分表预留

初期不需要分表，但设计上按以下 key 预留：

| 表 | 分片键 | 原因 |
|---|---|---|
| `im_message` | `conversation_id` | 同一会话消息落一起，方便按 seq 查询 |
| `im_user_inbox` | `user_id` | 用户收件箱按用户聚合 |
| `im_group_cursor` | `user_id` | 用户维度更新 cursor |

---

# 七、缓存与 MQ 设计

## 1. Redis Key 设计

| Key | 类型 | 用途 |
|---|---|---|
| `im:route:{userId}` | String/Hash | 用户所在网关节点 |
| `im:online:{userId}` | String | 在线状态，带 TTL |
| `im:heartbeat:{userId}:{deviceId}` | String | 设备心跳 |
| `im:seq:{conversationId}` | String | 会话序列号，`INCR` |
| `im:dedupe:{userId}:{clientMsgId}` | String | 消息去重 |
| `im:unread:{userId}:{conversationId}` | String | 未读数 |
| `im:group:members:{groupId}` | Set/Hash | 群成员缓存 |
| `im:group:mode:{groupId}` | String | 扩散模式缓存 |

序列号策略：

```text
Redis INCR im:seq:{conversationId} 生成 seq
MySQL uk_conv_seq(conversation_id, seq) 做最终唯一性兜底
```

## 2. MQ Topic 设计

| Topic | Partition Key | 消费者 | 用途 |
|---|---|---|---|
| `im-message-send` | `conversationId` | 消息服务 | 保证会话内发送顺序 |
| `im-message-fanout` | `userId` | Fanout Worker | 按用户维度下发，保证用户消息顺序 |
| `im-push-notify` | `userId` | 推送服务 | 离线推送 |
| `im-message-index` | `messageId` | 搜索服务 | 写入 Elasticsearch |

---

# 八、消息可靠性设计

## 1. 去重

客户端每次发送带 `msgId`：

```text
im:dedupe:{userId}:{msgId} = 1, TTL 24h
```

服务端收到重复消息直接返回已有的 `msgId + seq`。

## 2. ACK

```text
客户端收到 MSG_PUSH -> 回 MSG_ACK(delivered)
用户查看消息       -> 回 MSG_ACK(read)
```

单聊更新 `im_user_inbox.delivered/is_read`。  
写扩散群聊更新 `im_user_inbox`。  
读扩散群聊更新 `im_group_cursor.last_seq`。

## 3. 断线重连同步

客户端保存本地 `lastSeq`，重连后发送：

```json
{
  "cmd": "MSG_PULL",
  "body": {
    "conversationId": "G_1001",
    "lastSeq": 87213,
    "limit": 100
  }
}
```

服务端根据扩散模式拉取：

- 单聊 / 写扩散群：查 `im_user_inbox where seq > lastSeq`。
- 读扩散群：查 `im_message where conversationId = ? and seq > lastSeq`。

## 4. 多端同步

每台设备在 `im_device.last_msg_seq` 保存自己的同步位点。  
手机已读不代表 PC 已读，因此已读状态按 `userId + deviceId` 区分，群聊展示“已读 N 人”时以用户维度聚合。

---

# 九、文本、语音、图片、文件处理

## 1. 文本文字

直接存 `im_message.content`，支持纯文本或 JSON 富文本。

## 2. 图片

流程：

```text
Web/APP -> POST /api/file/image -> 对象存储 -> 返回 url
        -> MSG_SEND(IMAGE, attachment.url)
```

图片消息：

```json
{
  "msgType": "IMAGE",
  "content": "[图片]",
  "attachment": {
    "url": "https://cdn.xxx.com/im/2026/11/abc.jpg",
    "fileName": "abc.jpg",
    "size": 204800,
    "mimeType": "image/jpeg",
    "width": 1080,
    "height": 1920,
    "checksum": "md5..."
  }
}
```

## 3. 语音

Web 可以使用 `MediaRecorder` 录制 `webm/ogg`，APP 可使用 `aac/m4a`。  
服务端接收后保存对象存储，提取时长写入 `duration`。

```json
{
  "msgType": "VOICE",
  "content": "[语音]",
  "attachment": {
    "url": "https://cdn.xxx.com/im/2026/11/voice.m4a",
    "duration": 8,
    "mimeType": "audio/mp4"
  }
}
```

## 4. 文件

文件消息与语音类似，重点记录：

- `fileName`
- `size`
- `mimeType`
- `checksum`
- `objectKey`
- `url`

大文件建议使用分片上传和断点续传，后续可扩展 multipart upload。

---

# 十、Web 前台、管理后台与 APP 扩展

## 1. Web 前台

模块 `im-web`，纯静态资源：

```text
im-web/src/main/resources/static/
├── index.html
├── css/
│   └── app.css
└── js/
    ├── ws.js
    ├── login.js
    ├── conversation.js
    ├── chat.js
    └── upload.js
```

功能：

- 登录
- 会话列表
- 单聊窗口
- 群聊窗口
- 文本输入
- 图片上传
- 文件上传
- 语音录制
- 未读提醒
- ACK 与已读回执

Web 使用 JSON over WebSocket，不需要 Protobuf 构建工具。

## 2. Java 管理后台

模块 `im-admin`：

```text
im-admin/src/main/java/com/example/im/admin/
├── AdminApplication.java
├── controller/
│   ├── UserAdminController.java
│   ├── GroupAdminController.java
│   ├── MessageAuditController.java
│   └── SystemConfigController.java
└── resources/static/admin/
    ├── index.html
    └── app.js
```

管理功能：

- 用户管理
- 群组管理
- 群成员管理
- 消息审计
- 敏感词配置
- 文件管理
- 在线用户查看
- 扩散阈值配置
- 推送配置

技术可选：

```text
Spring Boot + Spring Security + MyBatis-Plus
```

## 3. APP 扩展

APP 端走同一套网关：

- 使用 Protobuf 二进制帧。
- `headers.clientType = APP`。
- `headers.clientVersion` 做版本控制。
- 支持 `CUSTOM` 消息类型。
- 支持厂商推送 token 注册。
- 使用 `im_device` 维护每台设备同步位点。

---

# 十一、核心类设计

## 1. 网关

```text
im-gateway/src/main/java/com/example/im/gateway/
├── GatewayServer.java
├── WebSocketInitializer.java
├── handler/
│   ├── AuthHandler.java
│   ├── HeartbeatHandler.java
│   ├── TextFrameHandler.java
│   └── BinaryFrameHandler.java
├── session/
│   ├── SessionManager.java
│   └── LocalChannelGroup.java
├── route/
│   └── RouteRegistry.java
└── rpc/
    └── DownlinkRpcServer.java
```

关键职责：

| 类 | 职责 |
|---|---|
| `GatewayServer` | 启动 Netty/WebSocket 服务 |
| `AuthHandler` | 握手后校验 token |
| `HeartbeatHandler` | 心跳、超时断开 |
| `TextFrameHandler` | Web JSON 协议解析 |
| `BinaryFrameHandler` | APP Protobuf 协议解析 |
| `SessionManager` | 维护 `userId -> ChannelGroup` |
| `RouteRegistry` | 写 Redis 路由，网关上下线感知 |
| `DownlinkRpcServer` | 接收 Fanout Worker 的下发请求 |

## 2. 消息服务

```text
im-message/src/main/java/com/example/im/message/
├── controller/
│   └── MessageController.java
├── service/
│   ├── MessageService.java
│   ├── SequenceService.java
│   ├── MessageStore.java
│   ├── DedupeService.java
│   ├── AckService.java
│   └── PullMessageService.java
├── fanout/
│   ├── FanoutService.java
│   ├── WriteDiffusionStrategy.java
│   └── ReadDiffusionStrategy.java
└── task/
    └── FanoutWorker.java
```

关键职责：

| 类 | 职责 |
|---|---|
| `MessageService` | 发送入口，编排校验、去重、落库、扩散 |
| `SequenceService` | 生成会话内 seq |
| `DedupeService` | 基于 Redis 去重 |
| `MessageStore` | 写 `im_message` |
| `WriteDiffusionStrategy` | 小群/单聊写 inbox |
| `ReadDiffusionStrategy` | 大群写 cursor 并通知 |
| `FanoutWorker` | 消费 MQ，调用网关 RPC |
| `AckService` | 处理 delivered/read |
| `PullMessageService` | 按 lastSeq 拉消息 |

## 3. 群组服务

```text
im-group/src/main/java/com/example/im/group/
├── service/
│   ├── GroupService.java
│   ├── GroupMemberService.java
│   └── FanoutModeResolver.java
└── enums/
    └── FanoutModeEnum.java
```

`FanoutModeResolver` 根据：

```text
memberCount <= fanout_threshold -> WRITE_DIFFUSION
memberCount >  fanout_threshold -> READ_DIFFUSION
```

并返回策略 Bean。

---

# 十二、代码落地路线

建议按以下阶段实现。

## 阶段 1：基础工程与协议

产出：

- 父 `pom.xml`
- `im-common`
- `im-protocol`
- `im.proto`
- JSON 与 Protobuf DTO
- 统一返回与错误码
- Snowflake ID 生成器

## 阶段 2：长连接网关

产出：

- Netty WebSocket 服务
- 登录鉴权
- 心跳
- 本地 Session 管理
- Redis 路由注册
- JSON/Protobuf 编解码
- 下行推送 RPC

## 阶段 3：单聊闭环

产出：

- 数据库表初始化
- 序列号生成
- 消息发送
- inbox 写入
- ACK
- 按 `lastSeq` 拉取
- Web 最小聊天页面

验收标准：

```text
两个浏览器可以登录、互发文本、刷新后按 seq 补消息、显示未读数
```

## 阶段 4：图片、文件、语音

产出：

- `im-file`
- 上传接口
- MinIO/S3 适配
- 图片/语音/文件消息
- Web 上传 UI

验收标准：

```text
可以发送图片、文件、语音消息，接收方展示文件卡片或播放器
```

## 阶段 5：群聊混合模式

产出：

- `im-group`
- 建群、加人、退群
- 扩散策略
- 写扩散 inbox
- 读扩散 cursor
- 大群通知聚合
- @消息特殊触达

验收标准：

```text
小群按 inbox 正常收消息；大群按 cursor 拉取；@某人可以单独触达
```

## 阶段 6：MQ、离线推送与管理后台

产出：

- Kafka/RocketMQ 接入
- Fanout Worker
- 离线推送接口
- APNs/FCM/厂商通道抽象
- `im-admin` 管理接口和页面

## 阶段 7：APP 协议与搜索

产出：

- APP Protobuf 接入文档
- 设备注册与 push token
- 消息搜索
- 监控告警

---

# 十三、配置示例

`application.yml` 示例：

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/im?useUnicode=true&characterEncoding=utf8
    username: root
    password: root

  redis:
    host: localhost
    port: 6379

im:
  gateway:
    websocket-port: 8081
    heartbeat-seconds: 30
    route-ttl-seconds: 90
  group:
    write-diffusion-threshold: 200
  file:
    storage: minio
    endpoint: http://localhost:9000
    bucket: im-files
  mq:
    topic-message-send: im-message-send
    topic-message-fanout: im-message-fanout
    topic-push-notify: im-push-notify
```

---

# 十四、关键取舍与风险

| 风险 | 处理方案 |
|---|---|
| 大群消息推送风暴 | 大群只推新消息通知，不逐条强推内容；@消息单独触达 |
| seq 依赖 Redis 丢失 | DB 唯一键 `uk_conv_seq` 兜底 |
| 写扩散批量写入慢 | 批量 insert + MQ 异步 fanout |
| 读扩散未读计算复杂 | `im_group_cursor.last_seq` + Redis 未读缓存 |
| 多端已读不一致 | 按设备保存 `last_msg_seq`，按用户聚合已读 |
| 消息乱序 | MQ partition key 用 `conversationId` 或 `userId` |
| 重复消息 | `msgId + userId` 幂等去重 |
| APP 协议兼容 | Protobuf optional 字段 + `extra` map + 版本号 |

---

# 十五、最终建议落地形态

第一期建议实现：

```text
1 个 Netty 网关
1 个 Spring Boot 业务应用
1 个 Web 静态客户端
1 个 Admin 静态后台
MySQL + Redis + MinIO
Kafka 可选，先可以用 Spring Event/线程池模拟，后续替换
```

第二期再引入：

```text
Kafka fanout
离线推送
APP Protobuf
Elasticsearch 搜索
分库分表
```

这样既能快速看到效果，又不会把项目一开始就做得过重。

---

如果你认可这份设计，我可以继续按这个方案输出更细的落地内容，例如：

1. 父 `pom.xml` 和所有模块 `pom.xml`
2. 数据库完整 DDL
3. `im.proto` 完整文件
4. Netty WebSocket 网关核心代码
5. 消息服务和混合扩散策略代码
6. Web `HTML + JS` 聊天页面
7. 管理后台页面和接口
