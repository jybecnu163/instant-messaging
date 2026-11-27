# 可依次执行的任务卡（当前实现版）

所有命令在 Windows PowerShell 中执行，工作目录为项目根目录：

```powershell
cd d:/IdeaProject/buddy/instant-messaging
```

每张卡末尾的「验收命令」必须返回 `EXIT=0`。由于 Maven 包装脚本在部分 PowerShell 环境下不会把外部进程退出码直接映射到工具返回值，统一使用 `; Write-Host "EXIT=$LASTEXITCODE"` 显式检查。

---

## 任务卡 0：环境确认与父工程

**目标**：Java 17+、Maven 包装脚本、父工程模块声明可用。

**步骤**：

1. `java -version`
2. `.\mvnw.cmd -v`
3. 父 `pom.xml` 已声明 15 个模块。
4. 前端语法检查需要 Node.js 环境。

**验收命令**：

```powershell
.\mvnw.cmd -q validate; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 1：设计文档与任务卡

**目标**：当前实现版设计文档和任务卡落盘。

**涉及文件**：

- `docs/ARCH.md`
- `docs/DESIGN.md`
- `docs/TASK_CARDS.md`

**验收命令**：

```powershell
Get-Item docs/ARCH.md, docs/DESIGN.md, docs/TASK_CARDS.md; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 2：公共模块与协议模块

**目标**：统一返回、错误码、ID 生成、JSON 工具、协议 DTO、`im.proto`。

**涉及文件**：`im-common/**`、`im-protocol/**`

**当前要点**：

- `ChatMessage.extra` 为 `Map<String, Object>`；
- `SendMessageResp` 包含 `clientMsgId`；
- `Cmd` 包含 `LOGIN`、`MSG_SEND`、`MSG_PULL`、`MSG_ACK`、`MSG_PUSH`、`GROUP_UPDATE` 等 12 个枚举值。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-protocol -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 3：基础设施、表结构与默认数据

**目标**：MySQL 初始化脚本、H2 测试脚本、22 个默认用户、10 个默认群组、AI 用户与群成员初始化。

**涉及文件**：`im-infra/**`

**当前要点**：

- MySQL 运行脚本：`im-infra/src/main/resources/mysql/schema.sql`、`im-infra/src/main/resources/mysql/data.sql`；
- H2 测试脚本仍为 `classpath:schema.sql`、`classpath:data.sql`；
- `im_user` 含 `department`、`phone`；
- `im_group` 含 `description`；
- 用户 ID 1–22，其中 21=`llama`、22=`qwen`；
- AI 用户已加入全部 10 个默认群并初始化 `im_group_cursor`；
- 群组 ID 1001–1010。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-infra -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 4：认证、用户、会话、登出

**目标**：登录、登出、查询用户、建立单聊会话、查询会话列表和未读数。

**涉及文件**：`im-auth/**`、`im-user/**`、`im-conversation/**`

**当前要点**：

- `GET /api/auth/login?username=alice`
- `POST /api/auth/logout?token=...`
- 用户列表支持部门、手机号；
- 前端登出后清空 token、关闭 WebSocket、返回登录页。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-conversation -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 5：消息闭环、未读与 @提醒

**目标**：单聊、群聊写扩散、群聊读扩散、去重、序列号、ACK、按 `lastSeq` 拉取、@某人、@全体成员。

**涉及文件**：`im-message/**`

**当前要点**：

- 乐观消息使用 `clientMsgId` 关联回执；
- `lastSeqMap` 只记录服务端确认过的 seq；
- 当前会话 ACK 使用 `ackType=2`，其他会话使用 `ackType=1`；
- @提醒写入 `extra.mentions` / `extra.mentionAll`；
- 读扩散群 @目标会写 inbox；
- `MessageServiceTest` 当前 7 个测试。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-message -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 6：群组管理与群说明

**目标**：建群、加人、移除、解散、群成员列表、群说明、搜索选人。

**涉及文件**：`im-group/**`

**当前要点**：

- `POST /api/groups` 支持 `ownerId`、`name`、`description`、`threshold`；
- 群主不可被移出；
- 只有群主可移除成员和解散群组，其他成员只能加人；删除接口通过 `operatorId` 在服务端二次校验；
- 移除成员为软删除 `status=0`；
- 解散群组清理关联表；
- 群聊候选列表显示 `用户名（部门）`。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-group -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 7：长连接网关

**目标**：Netty WebSocket 网关、登录、心跳、JSON 文本帧、下行推送。

**涉及文件**：`im-gateway/**`

**当前要点**：

- 默认端口 `8081`，路径 `/ws`；
- `PacketDispatcher` 处理 `LOGIN`、`MSG_SEND`、`MSG_PULL`、`MSG_ACK`、`HEARTBEAT`；
- 下行推送由 `SessionManager` 下发 `MSG_PUSH`。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-gateway -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 8：Web 前台交互

**目标**：登录/登出、会话、消息、日期分隔、多行输入、部门折叠、搜索、@选人、群管理、群说明显示、附件上传。

**涉及文件**：`im-web/**`

**当前要点**：

- 静态资源为 `index.html`、`css/app.css` 与 `js/` 下 11 个职责独立的模块文件；
- 用户按部门折叠、搜索，显示手机号；
- 群组折叠、搜索；
- 新建群组支持群说明；
- 群管理支持搜索与成员操作；
- @候选支持上下键、回车、部门显示与“@全体成员”；
- 聊天头部显示群说明；
- 消息列表按日期分隔。

**验收命令**：

```powershell
node -e "const fs=require('fs'),cp=require('child_process');const d='im-web/src/main/resources/static/js';for(const f of fs.readdirSync(d).filter(x=>x.endsWith('.js'))){cp.execFileSync(process.execPath,['--check',d+'/'+f],{stdio:'inherit'})}console.log('ALL_JS_OK')"; Write-Host "EXIT=$LASTEXITCODE"
```

手工验证：

```powershell
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

浏览器打开 `http://localhost:8080/`，分别用 `alice`、`bob`、`llama` 登录验证私聊、群聊和 AI 回复。

---

## 任务卡 9：AI 自动回复

**目标**：`llama` 与 `qwen` 两个 AI 角色，私聊自动回复，群内 @ 自动回复。

**涉及文件**：`im-biz/src/main/java/com/example/im/ai/**`、`im-message/**`、`application.yml`

**当前要点**：

- AI 用户 ID 21/22；
- 模型分别为 `llama3.1:8b`、`qwen3-coder:30b`；
- Ollama 地址默认 `http://localhost:11434`；
- `MessageService.send` 发布 `AiReplyEvent`；
- `AiReplyListener` 在事务提交后异步处理；
- 群聊支持 `mentions`、`mentionAll`、`@llama`、`@qwen`；
- AI 自己发出的消息不会再次触发回复；
- 测试使用 fake `AiClient`，不访问真实 Ollama。

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-biz -am test; Write-Host "EXIT=$LASTEXITCODE"
```

手工验证前置条件：

```powershell
ollama list
```

确认存在 `llama3.1:8b` 与 `qwen3-coder:30b`，且 Ollama 服务已启动。

---

## 任务卡 10：管理后台、推送与搜索占位

**目标**：管理后台只读页面和接口，离线推送与搜索抽象占位。

**涉及文件**：`im-admin/**`、`im-push/**`、`im-search/**`

**当前要点**：

- `/api/admin/users`
- `/api/admin/groups`
- `/api/admin/config`
- `/admin/` 静态页面只读展示；
- `im-push`、`im-search` 当前为抽象占位。

**验收命令**：

```powershell
.\mvnw.cmd -q test; Write-Host "EXIT=$LASTEXITCODE"
```

手工验证：打开 `http://localhost:8080/admin/`。

---

## 任务卡 11：整体验收

**目标**：全模块编译、测试、打包、jar 启动、HTTP 接口与 WebSocket 端口可用。

**当前测试规模**：7 个测试类，23 个 `@Test`。

**验收命令**：

```powershell
.\mvnw.cmd -q clean package; Write-Host "EXIT=$LASTEXITCODE"
```

启动验证：

```powershell
$p = Start-Process -FilePath java -ArgumentList @('-jar','im-biz/target/im-biz-1.0.0-SNAPSHOT.jar') -PassThru
Start-Sleep -Seconds 10
try {
  (Invoke-WebRequest -UseBasicParsing 'http://localhost:8080/actuator/health').StatusCode
  (Invoke-WebRequest -UseBasicParsing 'http://localhost:8080/api/users').StatusCode
  (Invoke-WebRequest -UseBasicParsing 'http://localhost:8080/admin/').StatusCode
  Test-NetConnection -ComputerName localhost -Port 8081 -InformationLevel Quiet
} finally {
  Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
}
```

**通过标准**：HTTP 接口均返回 200，8081 端口连通。

---

## 常用排错

- **端口 8080/8081 被占用**：结束占用进程，或修改 `im-biz/src/main/resources/application.yml`。
- **找不到 mvn**：使用 `.\mvnw.cmd`。
- **MySQL 连接失败**：确认数据库 `im` 已创建、账号 `root/pass` 可用、3306 端口连通。
- **MySQL 表不存在**：确认 `spring.sql.init.mode=always` 且配置指向 `classpath:mysql/schema.sql` / `classpath:mysql/data.sql`。
- **测试中 H2 表不存在**：确认 `im-biz/src/test/resources/application.yml` 存在且 `spring.sql.init.mode=always`。
- **WebSocket 登录失败**：先调用 `/api/auth/login?username=alice` 获取 token。
- **`/admin/` 404**：确认 `FileWebConfig` 已配置 `/admin/` 转发。
- **群聊只看到自己消息**：检查 `lastSeqMap` 是否被乐观消息污染；乐观消息必须使用 `seq=0`。
- **群聊未读不清除**：确认当前会话 ACK 使用 `ackType=2`，读扩散群 ACK 会推进 `im_group_cursor.last_seq`。
- **@AI 没反应**：
  1. 确认 `im.ai.enabled=true`；
  2. 确认 AI 仍是群成员；
  3. 确认前端选择了 @候选或输入了 `@llama` / `@qwen` / `@all`；
  4. 确认 Ollama 服务与模型可用。
- **AI 回复内容一直是“AI 服务暂时不可用”**：本机 Ollama 未启动、模型未安装或端口不是 `11434`。
- **登出后仍自动重连**：确认前端登出时先清空 `token` 再关闭 WebSocket。
- **群说明不显示**：确认 `im_group.description` 已落库，且前端 `groups` 已通过 `/api/groups/mine` 刷新。
