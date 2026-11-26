# 可依次执行的任务卡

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

**验收命令**：

```powershell
.\mvnw.cmd -q validate; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 1：设计文档与任务卡

**目标**：设计文档和可依次执行的任务卡落盘。

**涉及文件**：

- `docs/DESIGN.md`
- `docs/TASK_CARDS.md`

**验收命令**：

```powershell
Get-Item docs/DESIGN.md
Get-Item docs/TASK_CARDS.md
Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 2：公共模块与协议模块

**目标**：统一返回、错误码、ID 生成、JSON 工具、协议 DTO、`im.proto`。

**涉及文件**：`im-common/**`、`im-protocol/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-protocol -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 3：基础设施与数据库初始化

**目标**：H2 表结构、演示数据、序列号服务、路由抽象、文件存储抽象。

**涉及文件**：`im-infra/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-infra -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 4：认证、用户、会话

**目标**：可登录、查询用户、建立单聊会话、查询会话列表和未读数。

**涉及文件**：`im-auth/**`、`im-user/**`、`im-conversation/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-conversation -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 5：消息闭环与群聊混合扩散

**目标**：单聊、群聊写扩散、群聊读扩散、去重、序列号、ACK、按 `lastSeq` 拉取。

**涉及文件**：`im-message/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-message -am test; Write-Host "EXIT=$LASTEXITCODE"
```

**通过标准**：`MessageServiceTest` 中三个测试全部通过：单聊、写扩散群聊、读扩散群聊。

---

## 任务卡 6：长连接网关

**目标**：Netty WebSocket 网关、登录、心跳、JSON 文本帧、APP 二进制帧入口、下行推送。

**涉及文件**：`im-gateway/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-gateway -am test; Write-Host "EXIT=$LASTEXITCODE"
```

---

## 任务卡 7：文件、图片、语音与 Web 前台

**目标**：上传接口、本地文件存储、Web 页面登录、单聊/群聊、文本/图片/语音/文件消息。

**涉及文件**：`im-file/**`、`im-web/**`

**验收命令**：

```powershell
.\mvnw.cmd -q -pl im-file -am test; Write-Host "EXIT=$LASTEXITCODE"
```

手工验证：

```powershell
.\mvnw.cmd -pl im-biz -am spring-boot:run
```

浏览器打开 `http://localhost:8080/`，分别用 `alice`、`bob` 登录，互发文本、图片、文件。

---

## 任务卡 8：管理后台、推送与搜索占位

**目标**：管理后台页面和接口，离线推送与搜索抽象占位。

**涉及文件**：`im-admin/**`、`im-push/**`、`im-search/**`

**验收命令**：

```powershell
.\mvnw.cmd -q test; Write-Host "EXIT=$LASTEXITCODE"
```

手工验证：打开 `http://localhost:8080/admin/`。

---

## 任务卡 9：整体验收

**目标**：全模块编译、测试、打包、jar 启动、HTTP 接口与 WebSocket 端口可用。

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

- **端口 8080/8081 被占用**：结束占用进程，或修改 `im-biz/src/main/resources/application.yml`
- **找不到 mvn**：使用 `.\mvnw.cmd`，脚本会优先查找本地缓存 Maven
- **H2 表不存在**：确认 `spring.sql.init.mode=always`
- **WebSocket 登录失败**：先调用 `/api/auth/login?username=alice` 获取 token
- **`/admin/` 404**：确认 `FileWebConfig.addViewControllers` 已配置 `/admin/` 转发
