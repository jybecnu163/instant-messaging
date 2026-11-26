# instant-messaging 设计文档

## 1. 设计目标

构建一个支持**单聊**和**多人聊天**的即时通讯系统，消息类型覆盖文本、图片、语音、文件等常规内容。后台使用 Java，Web 前台使用 HTML + JS，同时保留 APP 端通过 Protobuf 接入的扩展能力。

| 目标 | 说明 |
|---|---|
| 单聊 | 点对点文本、语音、图片、文件消息 |
| 群聊 | 采用写扩散 + 读扩散混合模式 |
| Web 前台 | HTML + JS + WebSocket JSON，无前端构建步骤 |
| 管理后台 | Java 提供接口，静态页面由 Spring Boot 托管 |
| APP 扩展 | `im.proto` 定义协议契约，保留 Protobuf 二进制帧入口 |
| 可靠性 | 消息不丢、不重、按会话有序、多端同步 |
| 可运行 | 默认 H2 内存库 + 本地文件存储，无需外部中间件即可启动 |

## 2. 总体架构

```mermaid
flowchart TB
    WEB[Web 客户端<br/>HTML + JS + WebSocket JSON]
    APP[APP 客户端<br/>Protobuf over WebSocket/TCP]
    ADMIN[管理后台<br/>HTML + JS]

    WEB --> GW
    APP --> GW
    ADMIN --> BIZ

    subgraph Process[单进程开发形态]
        GW[im-gateway<br/>Netty WebSocket]
        BIZ[im-biz<br/>Spring Boot 业务聚合]
    end

    GW --> BIZ
    BIZ --> H2[(H2/MySQL<br/>消息/群组/关系)]
    BIZ --> CACHE[(内存/Redis<br/>路由/去重/未读)]
    BIZ --> FILE[(本地/MinIO<br/>文件对象存储)]
```

开发期将所有模块聚合为一个 Spring Boot 进程，网关作为模块嵌入；上线时可将 `im-gateway` 独立部署，业务模块继续聚合或按域拆分。

## 3. 模块划分

| 模块 | 职责 |
|---|---|
| `im-common` | 统一返回、错误码、异常、Snowflake ID、JSON 工具 |
| `im-protocol` | WebSocket 包结构、消息 DTO、`im.proto` 契约 |
| `im-infra` | 数据库初始化、序列号、路由抽象、文件存储抽象 |
| `im-auth` | 登录、token 解析 |
| `im-user` | 用户资料与联系人 |
| `im-group` | 群组、成员、角色、扩散模式决策 |
| `im-conversation` | 会话列表、单聊会话创建 |
| `im-message` | 发送、去重、序列号、持久化、ACK、拉取、fanout |
| `im-file` | 图片、语音、文件上传与访问 |
| `im-push` | 离线推送抽象，默认 Noop |
| `im-search` | 消息搜索抽象，默认 Noop |
| `im-gateway` | Netty WebSocket 长连接、心跳、登录、下行推送 |
| `im-admin` | 管理接口与静态后台页面 |
| `im-web` | Web 聊天静态页面 |
| `im-biz` | 启动入口与配置聚合 |

## 4. 协议设计

统一包结构：

```json
{
  "cmd": "MSG_SEND",
  "requestId": "req-1001",
  "timestamp": 1732600000000,
  "headers": {"clientType": "WEB", "clientVersion": "1.0.0"},
  "body": {}
}
```

核心命令：`LOGIN`、`LOGIN_ACK`、`MSG_SEND`、`MSG_SEND_ACK`、`MSG_PUSH`、`MSG_ACK`、`MSG_PULL`、`MSG_PULL_RESP`、`HEARTBEAT`、`ERROR`。

核心消息字段：`msgId`、`conversationId`、`conversationType`、`fromUserId`、`toUserId`、`groupId`、`seq`、`msgType`、`content`、`attachment`、`extra`。

消息类型：`TEXT`、`IMAGE`、`VOICE`、`FILE`、`CUSTOM`。`CUSTOM` 配合 `extra` 支持 APP 后续扩展。

`im-protocol/src/main/proto/im.proto` 保留 Protobuf 契约；当前 Web 使用 JSON，APP 后续可使用二进制帧，网关按帧类型分流。

## 5. 混合扩散策略

群表字段：`fanout_mode`、`fanout_threshold`。

| 条件 | 模式 | 写库行为 | 读取方式 |
|---|---|---|---|
| 成员数 <= 阈值，默认 200 | 写扩散 | 每个成员写一条 `im_user_inbox` | 从个人收件箱按 seq 拉取 |
| 成员数 > 阈值 | 读扩散 | 只写一条 `im_message` 时间线 | 用 `im_group_cursor.last_seq` 拉群时间线 |
| @某人 / @所有人 | 强制写 inbox | 无论群大小都写目标成员 inbox | 保证触达 |

单聊始终写扩散：发送方和接收方各写一条 inbox，便于多端同步和刷新后恢复。

群成员数越过阈值时，更新 `im_group.fanout_mode`，并以当前会话最大 seq 初始化新成员的 `im_group_cursor.last_seq`。

## 6. 核心表

- `im_user`：用户
- `im_device`：设备与同步位点
- `im_group`：群信息、扩散模式、阈值
- `im_group_member`：群成员与角色
- `im_conversation`：会话元数据
- `im_sequence`：会话序列号
- `im_message`：消息时间线，唯一键 `(conversation_id, seq)`
- `im_user_inbox`：用户收件箱，写扩散目标
- `im_group_cursor`：读扩散游标
- `im_attachment`：附件元数据

会话 ID 规则：单聊 `P_{minUserId}_{maxUserId}`，群聊 `G_{groupId}`。

## 7. 可靠性设计

1. **去重**：客户端带 `msgId`，服务端内存去重，后续可替换为 Redis。
2. **顺序**：会话内 seq 由 `im_sequence` 原子递增，数据库唯一键兜底。
3. **ACK**：`delivered` 和 `read` 分开记录。
4. **补消息**：客户端带 `lastSeq` 调用 `MSG_PULL`。
5. **多端**：`im_device.last_msg_seq` 记录每台设备位点。
6. **离线**：NoopPushService 记录日志，后续接 APNs/FCM/厂商通道。

## 8. 文件与媒体

上传接口返回 url、文件名、大小、MIME。图片记录宽高，语音记录时长，文件记录 checksum。默认本地存储在 `data/files`，通过 `/files/**` 访问；生产可切换 MinIO/S3 + CDN。

## 9. 管理后台

提供用户、群组、消息审计、配置查看接口，静态页面位于 `/admin/`。可查看在线用户、群成员数、扩散模式阈值。

## 10. 技术栈与运行方式

- Java 17 / Spring Boot 3.3.5 / Maven
- Netty WebSocket
- H2 内存库，DDL 由 `schema.sql` 自动初始化
- JdbcTemplate
- 本地文件存储
- Web 静态资源由 Spring Boot 托管

运行：

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

访问：

- Web 聊天：`http://localhost:8080/`
- 管理后台：`http://localhost:8080/admin/`
- WebSocket：`ws://localhost:8081/ws`
