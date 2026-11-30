# 平台能力补齐任务单（12 项，可依次独立完成）

执行原则：按顺序执行；每张卡完成追加 `docs/PLATFORM_GAPS_EXECUTION_LOG.md`；不 push。

---

## 卡 1：统一鉴权与越权防护
- 文件：`im-auth/**`、`im-common/AuthContext.java`、`im-admin/AdminController.java`、`application.yml`（含 test）
- 步骤：过滤器全局拦截 `/api/**`（白名单 `/api/auth/login`、`/api/cs/embed/bootstrap`、`/actuator/**`）；token TTL；ADMIN 角色与 `admin-users` 配置；`assertSameUser` 对所有角色生效；新增 `assertAdmin`；管理接口校验 ADMIN。
- 验收：`.\mvnw.cmd -q -pl im-auth,im-admin -am test`

## 卡 2：离线推送闭环
- 文件：`im-infra/route/**`、`im-message/**`、`im-push/**`、`im-message/pom.xml`
- 步骤：`RouteRegistry.onlineDeviceCount`；fanout 对离线成员调用 `PushService`；新增按配置启用的 WebhookPushService。
- 验收：`.\mvnw.cmd -q -pl im-message -am test`

## 卡 3：消息搜索
- 文件：`im-search/**`、`im-web/**`
- 步骤：数据库搜索服务 + `/api/messages/search`；前端搜索入口。
- 验收：`.\mvnw.cmd -q -pl im-search -am test` + JS 语法检查

## 卡 4：消息撤回与编辑
- 文件：两份 `schema.sql`、`im-message/**`、`im-protocol/**`、`im-web/**`
- 步骤：消息表新增字段；`recall/edit` REST；`MSG_UPDATED` 下行事件；前端就地更新。
- 验收：`.\mvnw.cmd -q -pl im-message -am test` + JS 语法检查

## 卡 5：在线状态、输入中与已读回执展示
- 文件：`im-gateway/**`、`im-message/**`、`im-web/**`
- 步骤：在线状态 REST；`TYPING` 广播；已读人数 REST；前端展示。
- 验收：`.\mvnw.cmd -q -pl im-gateway,im-message -am test` + JS 语法检查

## 卡 6：多端与重启一致性
- 文件：两份 `schema.sql`、`im-auth/**`、`im-message/**`、`im-conversation/**`、`im-web/**`
- 步骤：去重、token、会话位点落库；前端打开会话先同步服务端位点。
- 验收：`.\mvnw.cmd -q -pl im-auth,im-message,im-conversation -am test` + JS 语法检查

## 卡 7：文件上传与访问安全
- 文件：`im-file/**`、`im-biz/config/FileWebConfig.java`、`im-web/**`、两份 `schema.sql`（无需新表）
- 步骤：上传鉴权与校验 + SHA-256；下载改受控接口；前端文件 URL 携带 token。
- 验收：`.\mvnw.cmd -q -pl im-file -am test` + JS 语法检查

## 卡 8：客服工作台与会话生命周期
- 文件：`im-group/**`、`im-biz/cs/**`、`im-web/**`
- 步骤：服务群关闭/分配/转接；最小工作台页面。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test` + JS 语法检查

## 卡 9：满意度评价
- 文件：两份 `schema.sql`、`im-biz/cs/**`、`im-web/**`
- 步骤：评分表；客户提交接口；嵌入端评价按钮。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test` + JS 语法检查

## 卡 10：业务知识接入
- 文件：两份 `schema.sql`、`im-biz/cs/**`、`im-biz/ai/**`
- 步骤：知识表 + 管理接口；AI 提示词注入命中知识与业务卡片。
- 验收：`.\mvnw.cmd -q -pl im-biz -am test`

## 卡 11：基础设施演进能力
- 文件：`im-gateway/**`、`im-admin/**`、`docs/INFRA_EVOLUTION.md`
- 步骤：独立网关启动入口；基础设施能力报告接口；适配器演进文档。
- 验收：`.\mvnw.cmd -q -pl im-gateway,im-admin -am test`

## 卡 12：平台治理与限流
- 文件：`im-user/**`、`im-admin/**`、`im-auth/**`、`im-protocol/**`、`im-gateway/**`
- 步骤：用户禁用/启用、踢下线、群解散、消息审计；登录/发消息/上传限流。
- 验收：`.\mvnw.cmd -q test`

## 收尾
- 全量测试 + 全量 JS 语法检查 + 最终日志。
- 顺序：1 → 2 → … → 12 → 收尾。
