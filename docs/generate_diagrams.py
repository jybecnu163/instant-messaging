from PIL import Image, ImageDraw, ImageFont
from math import atan2, cos, sin, pi
import os

DOCS = os.path.dirname(os.path.abspath(__file__))
FONT = "C:/Windows/Fonts/msyh.ttc"
FONT_BOLD = "C:/Windows/Fonts/msyhbd.ttc"
SCALE = 2

COLORS = {
    "bg": "#F7F9FC",
    "grid": "#E8ECF2",
    "ink": "#1F2937",
    "muted": "#6B7280",
    "primary": "#2563EB",
    "primary_light": "#DBEAFE",
    "green": "#059669",
    "green_light": "#D1FAE5",
    "purple": "#7C3AED",
    "purple_light": "#EDE9FE",
    "orange": "#EA580C",
    "orange_light": "#FFEDD5",
    "red": "#DC2626",
    "red_light": "#FEE2E2",
    "gray_light": "#FFFFFF",
    "border": "#CBD5E1",
}


def font(size, bold=False):
    return ImageFont.truetype(FONT_BOLD if bold else FONT, size * SCALE)


def wrap(draw, text, f, max_width):
    max_width *= SCALE
    result = []
    for paragraph in text.split("\n"):
        current = ""
        for ch in paragraph:
            trial = current + ch
            if draw.textlength(trial, font=f) <= max_width or not current:
                current = trial
            else:
                result.append(current)
                current = ch
        result.append(current)
    return result


def box(draw, x, y, w, h, title, lines="", fill=None, outline=None,
        title_color=None, text_color=None, title_size=20, text_size=15):
    x, y, w, h = [int(v * SCALE) for v in (x, y, w, h)]
    fill = fill or COLORS["gray_light"]
    outline = outline or COLORS["border"]
    title_color = title_color or COLORS["ink"]
    text_color = text_color or COLORS["ink"]

    draw.rounded_rectangle((x, y, x + w, y + h), radius=14 * SCALE,
                           fill=fill, outline=outline, width=2 * SCALE)

    tf = font(title_size, True)
    nf = font(text_size)
    draw.text((x + 16 * SCALE, y + 12 * SCALE), title, font=tf, fill=title_color)

    wrapped = wrap(draw, lines, nf, w / SCALE - 32) if lines else []
    max_lines = max(1, int((h / SCALE - 48 - 12) // (text_size + 5)))
    wrapped = wrapped[:max_lines]
    ty = y + 44 * SCALE
    for line in wrapped:
        draw.text((x + 16 * SCALE, ty), line, font=nf, fill=text_color)
        ty += (text_size + 5) * SCALE


def arrow(draw, points, color=None, width=3, dash=False):
    color = color or COLORS["primary"]
    pts = [(int(x * SCALE), int(y * SCALE)) for x, y in points]
    if dash:
        for i in range(len(pts) - 1):
            x1, y1 = pts[i]
            x2, y2 = pts[i + 1]
            length = ((x2 - x1) ** 2 + (y2 - y1) ** 2) ** 0.5
            step = 16 * SCALE
            for d in range(0, int(length), step * 2):
                t1 = d / length
                t2 = min((d + step) / length, 1)
                draw.line((x1 + (x2 - x1) * t1, y1 + (y2 - y1) * t1,
                           x1 + (x2 - x1) * t2, y1 + (y2 - y1) * t2),
                          fill=color, width=width * SCALE)
    else:
        draw.line(pts, fill=color, width=width * SCALE, joint="curve")

    x1, y1 = pts[-2]
    x2, y2 = pts[-1]
    angle = atan2(y2 - y1, x2 - x1)
    size = 10 * SCALE
    p1 = (x2, y2)
    p2 = (x2 - size * cos(angle - pi / 6), y2 - size * sin(angle - pi / 6))
    p3 = (x2 - size * cos(angle + pi / 6), y2 - size * sin(angle + pi / 6))
    draw.polygon([p1, p2, p3], fill=color)


def label(draw, x, y, text, size=14, color=None):
    color = color or COLORS["muted"]
    draw.text((int(x * SCALE), int(y * SCALE)), text,
              font=font(size), fill=color)


def new_canvas(width, height, title, subtitle):
    img = Image.new("RGB", (width * SCALE, height * SCALE), COLORS["bg"])
    draw = ImageDraw.Draw(img)
    for x in range(0, width, 40):
        draw.line((x * SCALE, 0, x * SCALE, height * SCALE), fill=COLORS["grid"], width=SCALE)
    for y in range(0, height, 40):
        draw.line((0, y * SCALE, width * SCALE, y * SCALE), fill=COLORS["grid"], width=SCALE)
    draw.text((48 * SCALE, 28 * SCALE), title, font=font(30, True), fill=COLORS["ink"])
    draw.text((48 * SCALE, 72 * SCALE), subtitle, font=font(16), fill=COLORS["muted"])
    draw.line((48 * SCALE, 104 * SCALE, (width - 48) * SCALE, 104 * SCALE),
              fill=COLORS["border"], width=2 * SCALE)
    return img, draw


def finish(img, path):
    img = img.resize((img.width // SCALE, img.height // SCALE), Image.Resampling.LANCZOS)
    img.save(path, "PNG", optimize=True)
    print(path)


def architecture():
    img, d = new_canvas(
        2000, 1250,
        "instant-messaging 系统架构（当前实现）",
        "运行时 MySQL；测试 H2；Netty WebSocket 嵌入 im-biz；AI 调用本地 Ollama")

    # 外部入口
    box(d, 90, 150, 330, 150, "Web 客户端",
        "index.html + js/*.js\n单聊 / 群聊 / @提醒 / 群管理 / AI 角色",
        COLORS["primary_light"], COLORS["primary"], COLORS["primary"])
    box(d, 90, 340, 330, 140, "管理后台",
        "admin/index.html\n只读展示配置、用户、群组",
        COLORS["primary_light"], COLORS["primary"], COLORS["primary"])

    # im-biz 容器
    box(d, 520, 140, 990, 820, "im-biz 单进程 Spring Boot 应用",
        "聚合启动所有业务模块；im.gateway.enabled=true 时内嵌 Netty 网关",
        "#FFFFFF", COLORS["border"], COLORS["ink"], COLORS["muted"], 22, 15)

    # 接入层
    box(d, 560, 230, 430, 120, "接入层",
        "REST API  :8080\nNetty WebSocket  :8081  /ws",
        COLORS["green_light"], COLORS["green"], COLORS["green"])
    box(d, 1020, 230, 450, 120, "协议与公共层",
        "im-protocol  Packet / ChatMessage / im.proto\nim-common  统一返回 / 异常 / ID / JSON",
        COLORS["green_light"], COLORS["green"], COLORS["green"])

    # 业务层
    box(d, 560, 390, 910, 250, "业务模块",
        "im-auth  im-user  im-group  im-conversation  im-message\n"
        "im-file  im-push  im-search  im-admin  im-gateway\n"
        "im-infra  DDL / 序列号 / 路由抽象",
        COLORS["purple_light"], COLORS["purple"], COLORS["purple"])

    # AI 层
    box(d, 560, 680, 440, 180, "AI 自动回复（im-biz/ai）",
        "AiReplyEvent → AiReplyListener(@Async)\n"
        "OllamaClient → /api/chat\n"
        "llama(21) / qwen(22)",
        COLORS["orange_light"], COLORS["orange"], COLORS["orange"])
    box(d, 1030, 680, 440, 180, "消息核心（im-message）",
        "去重 → 会话解析 → seq → 落库\n"
        "fanout → ACK → pull\n"
        "@提醒 / @all 解析",
        COLORS["orange_light"], COLORS["orange"], COLORS["orange"])

    # 存储与外部依赖
    box(d, 520, 1020, 300, 140, "MySQL",
        "localhost:3306/im\nroot / pass\n10 张业务表",
        COLORS["red_light"], COLORS["red"], COLORS["red"])
    box(d, 860, 1020, 300, 140, "本地文件",
        "./data/files\n图片 / 语音 / 附件",
        COLORS["red_light"], COLORS["red"], COLORS["red"])
    box(d, 1200, 1020, 310, 140, "Ollama",
        "localhost:11434\nllama3.1:8b\nqwen3-coder:30b",
        COLORS["red_light"], COLORS["red"], COLORS["red"])

    # 箭头
    arrow(d, [(420, 225), (560, 270)], COLORS["primary"])
    arrow(d, [(420, 410), (560, 430)], COLORS["primary"])
    arrow(d, [(775, 350), (775, 390)], COLORS["green"])
    arrow(d, [(1245, 350), (1245, 390)], COLORS["green"])
    arrow(d, [(775, 640), (775, 680)], COLORS["purple"])
    arrow(d, [(1245, 640), (1245, 680)], COLORS["purple"])
    arrow(d, [(780, 860), (670, 1020)], COLORS["red"])
    arrow(d, [(1010, 860), (1010, 1020)], COLORS["red"])
    arrow(d, [(1000, 770), (1200, 1090)], COLORS["orange"])
    arrow(d, [(1200, 770), (1355, 1020)], COLORS["orange"])

    label(d, 430, 205, "HTTP REST", 14, COLORS["primary"])
    label(d, 430, 390, "HTTP", 14, COLORS["primary"])
    label(d, 630, 970, "JDBC", 14, COLORS["red"])
    label(d, 1030, 970, "HTTP", 14, COLORS["orange"])

    label(d, 90, 1190,
          "说明：Redis / MQ / Elasticsearch / MinIO / 独立网关当前未接入，属于演进方向。",
          14, COLORS["muted"])

    finish(img, os.path.join(DOCS, "system-architecture.png"))


def execution_flow():
    img, d = new_canvas(
        2000, 1650,
        "核心执行流程（消息发送 / 推送 / AI 自动回复）",
        "以 WebSocket MSG_SEND 为例；HTTP /api/messages/send 汇入同一入口")

    # 主链路左侧
    box(d, 90, 150, 300, 110, "用户 / Web 前端",
        "输入消息 → 乐观消息(seq=0)\nclientMsgId 关联回执",
        COLORS["primary_light"], COLORS["primary"], COLORS["primary"])
    box(d, 470, 150, 300, 110, "PacketDispatcher",
        "解析 LOGIN / MSG_SEND\nMSG_PULL / MSG_ACK",
        COLORS["green_light"], COLORS["green"], COLORS["green"])
    box(d, 850, 150, 340, 110, "MessageService.send",
        "统一发送入口\n由网关鉴权后的 userId 调用",
        COLORS["purple_light"], COLORS["purple"], COLORS["purple"])

    arrow(d, [(390, 205), (470, 205)], COLORS["primary"])
    arrow(d, [(770, 205), (850, 205)], COLORS["green"])
    label(d, 390, 175, "MSG_SEND", 13, COLORS["muted"])

    # 步骤容器
    box(d, 90, 310, 1100, 430, "消息落库前处理",
        "", "#FFFFFF", COLORS["border"], COLORS["ink"], COLORS["muted"], 21, 15)

    steps = [
        (130, 380, "1 去重", "clientMsgId\n命中直接返回旧回执"),
        (420, 380, "2 会话解析", "单聊 P_{min}_{max}\n群聊 G_{id} + 成员校验"),
        (710, 380, "3 分配 seq", "im_sequence\n会话内单调递增"),
        (1000, 380, "4 写消息", "im_message\n附件写 im_attachment"),
        (130, 570, "5 更新会话", "conversationService.touch\nlast_msg_seq / updated_at"),
        (420, 570, "6 fanout", "写 inbox / 游标\n触发 MSG_PUSH"),
        (710, 570, "7 回执", "SendMessageResp\nclientMsgId / msgId / seq"),
        (1000, 570, "8 发布事件", "AiReplyEvent\nAFTER_COMMIT"),
    ]
    for x, y, t, l in steps:
        box(d, x, y, 260, 155, t, l,
            COLORS["primary_light"], COLORS["primary"], COLORS["primary"], title_size=17)

    arrow(d, [(1020, 260), (260, 310)], COLORS["purple"])
    arrow(d, [(390, 455), (420, 455)], COLORS["primary"])
    arrow(d, [(680, 455), (710, 455)], COLORS["primary"])
    arrow(d, [(970, 455), (1000, 455)], COLORS["primary"])
    arrow(d, [(1130, 535), (260, 570)], COLORS["primary"], dash=True)
    arrow(d, [(390, 645), (420, 645)], COLORS["primary"])
    arrow(d, [(680, 645), (710, 645)], COLORS["primary"])
    arrow(d, [(970, 645), (1000, 645)], COLORS["primary"])

    # fanout 分支
    box(d, 90, 800, 520, 180, "单聊 / 写扩散群",
        "给相关用户写 im_user_inbox\n在线设备收到 MSG_PUSH",
        COLORS["green_light"], COLORS["green"], COLORS["green"])
    box(d, 650, 800, 540, 180, "读扩散群",
        "只写群时间线；更新 im_group_cursor\n@某人写 inbox；@all 展开全体成员",
        COLORS["green_light"], COLORS["green"], COLORS["green"])
    arrow(d, [(550, 725), (350, 800)], COLORS["green"])
    arrow(d, [(850, 725), (920, 800)], COLORS["green"])

    # 回执 / ACK / 补包
    box(d, 90, 1040, 520, 170, "回执与乐观消息确认",
        "MSG_SEND_ACK → confirmOptimisticMessage\n替换 msgId / seq / createdAt",
        COLORS["purple_light"], COLORS["purple"], COLORS["purple"])
    box(d, 650, 1040, 540, 170, "ACK 与补包",
        "当前会话 ackType=2；其他会话 ackType=1\nMSG_PULL 按 lastSeq 补齐历史消息",
        COLORS["purple_light"], COLORS["purple"], COLORS["purple"])
    arrow(d, [(960, 725), (350, 1040)], COLORS["purple"], dash=True)
    arrow(d, [(960, 725), (920, 1040)], COLORS["purple"], dash=True)

    # AI 右侧
    box(d, 1260, 310, 650, 150, "AiReplyListener（@Async / AFTER_COMMIT）",
        "过滤 AI 自己发出的消息，避免循环\n判断目标：私聊接收方 / 群内 @llama / @qwen / @all",
        COLORS["orange_light"], COLORS["orange"], COLORS["orange"])
    box(d, 1260, 520, 650, 150, "OllamaClient",
        "role=qwen → qwen3-coder:30b\n其他 → llama3.1:8b\nPOST http://localhost:11434/api/chat",
        COLORS["orange_light"], COLORS["orange"], COLORS["orange"])
    box(d, 1260, 730, 650, 150, "AI 自动回复",
        "messageService.send(aiId, reply)\n以 AI 用户身份写回会话并复用 fanout / push",
        COLORS["orange_light"], COLORS["orange"], COLORS["orange"])
    box(d, 1260, 940, 650, 150, "用户看到回复",
        "私聊：llama / qwen 自动回复\n群聊：被 @ 后 AI 在群内回复",
        COLORS["green_light"], COLORS["green"], COLORS["green"])

    arrow(d, [(1130, 645), (1260, 385)], COLORS["orange"])
    arrow(d, [(1585, 460), (1585, 520)], COLORS["orange"])
    arrow(d, [(1585, 670), (1585, 730)], COLORS["orange"])
    arrow(d, [(1585, 880), (1585, 940)], COLORS["orange"])
    label(d, 1150, 340, "AFTER_COMMIT", 13, COLORS["orange"])

    label(d, 90, 1280,
          "要点：乐观消息 seq=0，lastSeqMap 只记录服务端确认 seq；群聊 ACK 会推进读扩散游标。",
          14, COLORS["muted"])
    label(d, 90, 1315,
          "AI 回复是独立异步链路，Ollama 不可用时返回友好提示，不阻塞用户消息发送。",
          14, COLORS["muted"])

    finish(img, os.path.join(DOCS, "execution-flow.png"))


architecture()
execution_flow()
