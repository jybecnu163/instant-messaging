# 基础设施演进说明

当前版本采用「接口抽象 + 本地实现」：不依赖 Redis/MQ/ES/对象存储即可运行，所有可替换点都有明确契约。`/api/admin/infrastructure` 会实时报告当前模式。

## 1. 路由与在线状态（Redis）

- 契约：`im-infra/infra/route/RouteRegistry`（注册、注销、gatewayIds、onlineDeviceCount）。
- 现状：`InMemoryRouteRegistry`，单实例有效，重启丢失。
- 演进：实现 `RedisRouteRegistry`，使用 Hash 存 `userId -> deviceId -> gatewayId`，过期时间由心跳续期。多实例部署时按 gatewayId 转发。

## 2. 消息可靠投递（MQ）

- 契约：消息先落 `im_message` 与 `im_user_inbox`，`MessageService.pull()` 以 seq 拉取，天然可重放。
- 现状：同步 fanout + WebSocket 推送，离线走 `PushService`。
- 演进：把 `MessageEventSink`/`MessageSink` 实现换成 MQ producer，网关作为 consumer 推送；保留 seq 位点做幂等。

## 3. 消息搜索（Elasticsearch）

- 契约：`im-search/MessageIndexer.index()` 与 `MessageSearchService.search()`。
- 现状：数据库 LIKE + 会话成员权限过滤。
- 演进：binlog/MQ 同步到 ES，按 `tenantId + conversationId` 分片，查询后仍需用 DB 做权限二次校验。

## 4. 文件存储（S3/MinIO）

- 契约：`im-infra/infra/storage/StorageService.save()` 返回 `StoredObject`。
- 现状：`LocalStorageService` 本地磁盘，`/files/{objectKey}` 受控下载。
- 演进：实现对象存储版本，返回预签名 URL；下载接口的 objectKey 白名单校验保留。

## 5. 独立网关与二进制协议

- `im-gateway/GatewayApplication` 已是独立启动入口，只依赖 auth/infra/protocol/message/group。
- `im.proto` 已定义包结构；当前 `im-protocol` 使用 JSON。演进时新增 `ProtobufCodec` 或按 `Packet.headers.codec` 切换，无需改业务层。

## 6. 部署顺序建议

1. 多实例 + Redis 路由（解决在线状态与推送路由）；
2. MQ 替换 fanout（解决跨实例推送与削峰）；
3. ES 与对象存储（解决搜索与文件容量）；
4. Protobuf（解决带宽成本，收益相对最低）。
