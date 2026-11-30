// ===== WebSocket 连接、协议包收发与服务端推送分发 =====
/**
 * 建立 WebSocket 连接；连接建立后发送 LOGIN 包并冲刷待发消息。
 */
function connectWs() {
    if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) {
        return;
    }
    const wsUrl = WS_PROTOCOL + '//' + location.hostname + ':' + WS_PORT + '/ws';
    ws = new WebSocket(wsUrl);
    ws.onopen = () => {
        ws.send(JSON.stringify(buildPacket('LOGIN', {token: token, deviceId: 'WEB-' + Date.now()})));
        flushPendingPackets();
    };
    ws.onmessage = event => {
        const packet = JSON.parse(event.data);
        onPacket(packet);
    };
    ws.onclose = () => {
        console.warn('WebSocket 已断开');
        if (token) {
            setTimeout(connectWs, 2000);
        }
    };
}

/**
 * 构造统一协议包，生成 requestId、timestamp 与客户端头信息。
 */
function buildPacket(cmd, body) {
    return {
        cmd: cmd,
        requestId: 'req-' + Date.now() + '-' + Math.random().toString(36).slice(2),
        timestamp: Date.now(),
        headers: {clientType: 'WEB', clientVersion: '1.0.0'},
        body: body
    };
}

function flushPendingPackets() {
    if (!ws || ws.readyState !== WebSocket.OPEN) {
        return;
    }
    while (pendingPackets.length > 0) {
        ws.send(JSON.stringify(pendingPackets.shift()));
    }
}

function sendPacket(cmd, body) {
    const packet = buildPacket(cmd, body);
    if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify(packet));
        return;
    }
    pendingPackets.push(packet);
    if ((!ws || ws.readyState === WebSocket.CLOSED || ws.readyState === WebSocket.CLOSING) && token) {
        connectWs();
    }
}

function sendAck(msgId, ackType) {
    sendPacket('MSG_ACK', {msgId: msgId, ackType: ackType});
}

/**
 * 服务端推送分发：按 cmd 处理 ACK、消息推送、拉取响应和错误包。
 */
function onPacket(packet) {
    switch (packet.cmd) {
        case 'LOGIN_ACK':
            console.info('登录成功', packet.body);
            break;
        case 'MSG_PUSH':
            appendMessage(packet.body);
            if (packet.body.conversationId === currentConversation) {
                sendAck(packet.body.msgId, 2);
            } else {
                sendAck(packet.body.msgId, 1);
            }
            refreshSidebar().then(() => {
                if (packet.body.conversationId === currentConversation) {
                    clearUnreadForConversation(packet.body.conversationId);
                    renderSidebar();
                }
            });
            break;
        case 'MSG_SEND_ACK':
            confirmOptimisticMessage(packet.body);
            refreshSidebar();
            break;
        case 'MSG_UPDATED':
            applyMessageUpdate(packet.body);
            break;
        case 'TYPING':
            showTyping(packet.body);
            break;
        case 'GROUP_UPDATE':
            refreshSidebar();
            break;
        case 'MSG_PULL_RESP':
            (packet.body.messages || []).forEach(message => {
                appendMessage(message);
                sendAck(message.msgId, 2);
            });
            clearUnreadForConversation(currentConversation);
            renderSidebar();
            break;
        case 'ERROR':
            console.error('服务端错误:', packet.body && packet.body.message);
            break;
        default:
            break;
    }
}