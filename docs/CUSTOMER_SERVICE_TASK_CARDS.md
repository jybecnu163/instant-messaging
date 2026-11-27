# 客服业务群接入任务卡（可执行版）

> 状态：**仅任务规划，暂不落地代码**。  
> 执行前置：确认方案后切换到 CRAFT 模式。  
> 设计依据：`docs/CUSTOMER_SERVICE_DESIGN.md`。

所有命令在 Windows PowerShell 中执行，工作目录为项目根目录：

```powershell
cd d:/IdeaProject/buddy/instant-messaging
```

每张卡末尾的「验收命令」必须返回 `EXIT=0`。

---

## 任务卡 0：环境与基线确认

**目标**：确认 Java、Maven、Node、MySQL 环境可用，当前全量测试通过。

**步骤**：

1. `java -version`
2. `.\mvnw.cmd -v`
3. `node -v`
4. 确认 MySQL 中数据库 `im` 已创建，账号 `root/pass` 可访问。

**验收命令**：

```powershell
.\mvnw.cmd -q validate; Write-Host "EXIT=$LASTEXITCODE"
.\mvnw.cmd -q test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 1：设计文档与任务卡落盘

**目标**：客服业务群方案已进入 `docs/`，后续实施以该文档为准。

**涉及文件**：

- `docs/CUSTOMER_SERVICE_DESIGN.md`
- `docs/CUSTOMER_SERVICE_TASK_CARDS.md`

**验收命令**：

```powershell
Get-Item docs/CUSTOMER_SERVICE_DESIGN.md, docs/CUSTOMER_SERVICE_TASK_CARDS.md; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 2：数据库表结构扩展

**目标**：让 `im_group` 支持客服业务群与幂等业务键。

**涉及文件**：

- `im-infra/src/main/resources/schema.sql`
- `im-infra/src/main/resources/mysql/schema.sql`
- MySQL 增量迁移脚本（如需要）

**新增字段**：

```text
group_type
tenant_id
customer_user_id
biz_type
biz_key
service_status
bot_user_id
closed_at
```

**新增唯一索引**：

```text
uk_im_group_service_key(tenant_id, customer_user_id, biz_type, biz_key)
```

**验收标准**：

- H2 测试脚本可正常建表；
- MySQL 脚本可正常建表；
- 旧的 `NORMAL` 群不受影响；
- 相同业务键不能创建两个有效客服群。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-infra -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 3：Group 领域模型扩展

**目标**：`Group` 与 `GroupService` 能读写客服业务群字段。

**涉及文件**：

- `im-group/src/main/java/com/example/im/group/Group.java`
- `im-group/src/main/java/com/example/im/group/GroupService.java`

**步骤**：

1. `Group` 增加客服字段与 getter/setter；
2. `GROUP_MAPPER` 读取新字段；
3. `createGroup()` 保持普通群行为不变；
4. 新增客服群专用创建方法或参数对象；
5. 增加 `findActiveServiceGroup(...)` 查询方法；
6. 增加 `ensureServiceMember(...)`：
   - 成员不存在则插入；
   - 成员 `status=0` 则恢复；
   - 已存在则忽略。

**验收标准**：

- 普通群创建不受影响；
- 客服群字段可持久化；
- 软删除客户成员后重新进入可恢复。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-group -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 4：认证会话扩展

**目标**：token 不只要映射 userId，还要携带 `role`、`tenantId` 与客服接入上下文。

**涉及文件**：

- `im-auth/src/main/java/com/example/im/auth/AuthService.java`
- `im-auth/src/main/java/com/example/im/auth/AuthController.java`

**步骤**：

1. 引入 `AuthSession` 或等价结构：
   - `userId`
   - `username`
   - `role`
   - `tenantId`
   - `externalUserId`
2. token 映射从 `token -> userId` 升级为 `token -> AuthSession`；
3. 保留现有用户名登录接口；
4. 新增内部签发 token 方法，供客服 bootstrap 使用；
5. 网关登录时写入 `role` 到 Channel 属性，供权限判断。

**验收标准**：

- 原 `/api/auth/login` 行为不变；
- 新 token 能解析出 role；
- 客户 token 不能被识别为内部客服。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-auth -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 5：Ticket 生成与校验组件

**目标**：实现外部系统 ticket 的验签、过期和防重放。

**涉及文件**（建议）：

- `im-biz/src/main/java/com/example/im/cs/TicketService.java`
- `im-biz/src/main/java/com/example/im/cs/TicketClaims.java`
- `im-biz/src/main/java/com/example/im/cs/CsProperties.java`

**步骤**：

1. 配置 `shared-secret`、`ticket-ttl-seconds`；
2. 实现 base64url + HMAC-SHA256 验签；
3. 校验 `exp`；
4. 校验 `nonce` 未使用；
5. 校验 `role=CUSTOMER`；
6. 校验必要 claims 不为空。

**验收标准**：

- 正确 ticket 通过；
- 错误签名拒绝；
- 过期 ticket 拒绝；
- 重复 nonce 拒绝。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 6：客服群 find-or-create 服务

**目标**：按业务键幂等创建/复用客服群。

**涉及文件**（建议）：

- `im-biz/src/main/java/com/example/im/cs/ServiceGroupService.java`

**步骤**：

1. 接收 ticket claims；
2. 按 `tenantId + customerUserId + bizType + bizKey` 查询 `ACTIVE` 群；
3. 找到：
   - 调用 `ensureServiceMember()` 恢复客户；
   - 返回原群；
4. 未找到：
   - 生成群名：
     - `PRODUCT`：用户昵称 + 商品名 + 咨询；
     - `ORDER`：用户昵称 + 订单号 + 服务；
   - 群名截断到 128 字符；
   - 创建 `SERVICE` 群；
   - 设置 owner 为配置的服务账号；
   - 加入客户；
   - 加入客服或机器人；
5. 返回 `groupId` / `conversationId` / `groupName`。

**验收标准**：

- 同一业务键重复调用返回同一群；
- 不同订单返回不同群；
- 客户不会成为群主；
- 群名自动生成。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 7：客服在线判断与分配

**目标**：根据 `bizType` 选择售前/售后人员，无在线人员时走机器人。

**涉及文件**（建议）：

- `im-biz/src/main/java/com/example/im/cs/AgentPresenceService.java`
- `im-biz/src/main/java/com/example/im/cs/AgentSelector.java`

**步骤**：

1. `PRODUCT` → 售前部门；
2. `ORDER` → 售后部门；
3. 查询部门内用户；
4. 通过 `SessionManager.onlineDevices(userId)` 判断在线；
5. MVP 使用轮询选择一个在线客服；
6. 无在线客服时返回配置机器人；
7. 配置不存在或用户不存在时抛出明确异常。

**验收标准**：

- 有在线客服时选择客服；
- 无在线客服时返回机器人；
- 部门配置错误有明确异常；
- 不影响普通用户登录与在线统计。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 8：客服 bootstrap 接口

**目标**：外部 iframe 一次请求完成登录、建群/复用群和会话返回。

**涉及文件**（建议）：

- `im-biz/src/main/java/com/example/im/cs/CustomerServiceController.java`

**接口**：

```text
GET /api/cs/embed/bootstrap?ticket=xxx
```

**返回内容**：

```text
token
userId
username
role=CUSTOMER
groupId
conversationId
groupName
serviceStatus
botMode
embedMode=true
```

**步骤**：

1. 验 ticket；
2. 签发 IM token；
3. 调用 find-or-create；
4. 判断客服/机器人；
5. 组装响应；
6. 记录客服会话访问日志。

**验收标准**：

- 合法 ticket 一次性返回所有前端启动数据；
- 非法 ticket 返回明确错误码；
- 客户 token 的 role 为 `CUSTOMER`。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 9：客服群机器人兜底回复

**目标**：无人工客服在线时，客户普通消息也能触发 AI 回复。

**涉及文件**：

- `im-message/src/main/java/com/example/im/message/AiReplyListener.java`
- `im-group/src/main/java/com/example/im/group/Group.java`
- `im-group/src/main/java/com/example/im/group/GroupService.java`

**步骤**：

1. `AiReplyListener` 读取消息所属群；
2. 如果 `groupType=SERVICE`；
3. 且 `serviceStatus=ACTIVE`；
4. 且 `botUserId` 不为空；
5. 且发送者是 `customerUserId`；
6. 且无在线人工客服；
7. 则将 `botUserId` 加入 AI 回复目标集合；
8. 保留现有 @AI / @all 规则。

**验收标准**：

- 普通群行为不变；
- 客服群无人工时机器人自动回复；
- 客服群有人工时不自动插话，除非被 @；
- 不产生 AI 自我循环。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 10：外部客户前端模式

**目标**：外部弹窗只展示聊天所需 UI。

**涉及文件**（建议）：

- `im-web/src/main/resources/static/index.html`
- `im-web/src/main/resources/static/css/app.css`
- `im-web/src/main/resources/static/js/embed.js`
- `im-web/src/main/resources/static/js/conversation.js`

**步骤**：

1. 页面加载检测 `ticket` 参数；
2. 调用 `/api/cs/embed/bootstrap?ticket=...`；
3. 按返回结果设置 `token`、`userId`、`embedMode`；
4. 隐藏侧栏、用户列表、群组列表、新建群组按钮；
5. 隐藏“群管理”按钮；
6. 自动打开返回的 `conversationId`；
7. 添加关闭按钮，并 `postMessage({type:'IM_CLOSE'})` 给父页面。

**验收标准**：

- 客户模式无群管理入口；
- 客户模式只看到当前客服群；
- 内部页面不受影响；
- 重复进入打开同一会话。

**验收命令**：

```powershell
node -e "const fs=require('fs'),cp=require('child_process');const d='im-web/src/main/resources/static/js';for(const f of fs.readdirSync(d).filter(x=>x.endsWith('.js'))){cp.execFileSync(process.execPath,['--check',d+'/'+f],{stdio:'inherit'})}console.log('ALL_JS_OK')"; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 11：服务端权限兜底

**目标**：客户即使绕过前端，也不能执行群管理操作。

**涉及文件**：

- `im-group/src/main/java/com/example/im/group/GroupController.java`
- `im-group/src/main/java/com/example/im/group/GroupService.java`
- `im-message` / `im-conversation` 相关接口

**步骤**：

1. 群管理接口读取当前 token 的 role；
2. `role=CUSTOMER` 禁止：
   - 建普通群；
   - 添加成员；
   - 移除成员；
   - 解散群；
   - 修改群说明；
3. 客户只能：
   - 拉取自己所在会话；
   - 发送消息到自己所在会话；
   - ACK 自己的消息；
4. 内部客服权限保持现状。

**验收标准**：

- 伪造客户调用管理接口返回 `FORBIDDEN`；
- 客户不能访问其他客户群；
- 内部客服功能不回退。

**验收命令**：

```powershell
.\mvnw.cmd -q test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 12：新增测试

**目标**：覆盖客服接入核心链路。

**测试类建议**：

| 测试类 | 覆盖点 |
|---|---|
| `TicketServiceTest` | 验签、过期、nonce 重放 |
| `ServiceGroupServiceTest` | find-or-create、客户恢复、群名生成 |
| `CustomerServiceIntegrationTest` | bootstrap 全链路 |
| `CustomerPermissionTest` | 客户越权拦截 |
| `ServiceBotFallbackTest` | 无客服时机器人回复 |

**验收标准**：

- 测试全部通过；
- AI 测试不访问真实 Ollama；
- 外部身份测试不依赖真实业务系统。

**验收命令**：

```powershell
.\mvnw.cmd -q test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 13：手工端到端验收

**目标**：模拟外部业务系统完整流程。

**步骤**：

1. 启动应用；
2. 准备一个合法 ticket；
3. 浏览器打开：

```text
http://localhost:8080/?ticket=<合法ticket>
```

4. 验证自动进入客户模式；
5. 验证群名为“用户 + 商品名/订单号”；
6. 再次打开同一 ticket 或同一业务键 ticket，确认回到同一群；
7. 用内部客服账号打开现有 IM 页面；
8. 验证客服能看到该群和群管理按钮；
9. 让客服离线，客户再发消息，确认机器人回复；
10. 客户尝试手动调用群管理接口，确认被拒绝。

**验收命令**：

```powershell
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

---

## 任务卡 14：整体验收与打包

**目标**：全模块编译、测试、打包通过。

**验收命令**：

```powershell
.\mvnw.cmd -q clean package; Write-Host "EXIT=$LASTEXITCODE"
```

**通过标准**：

- Maven 全量测试通过；
- 前端所有 JS 语法检查通过；
- MySQL 初始化脚本可执行；
- H2 测试环境不受影响；
- 外部客户模式与内部客服模式均验证通过。

---

## 常见排错

- **ticket 校验失败**：确认共享密钥一致、时间未过期、nonce 未重复使用。
- **重复建群**：检查唯一索引是否存在，业务键是否一致。
- **客户再次进入不是原群**：检查 `service_status`、`tenant_id`、`customer_user_id`、`biz_type`、`biz_key` 是否完全匹配。
- **客户仍看到群管理按钮**：检查 bootstrap 返回 `embedMode`、`role` 和前端隐藏逻辑。
- **客户能调用管理接口**：检查服务端是否按 token role 拦截，而不是只依赖前端隐藏。
- **机器人不回复**：检查 `group_type=SERVICE`、`bot_user_id`、在线客服判断和 AI 监听器规则。
- **内部客服看不到群**：确认客服已加入群成员表，且部门配置匹配。
- **MySQL 建表失败**：确认已执行新增字段和唯一索引迁移。
