// ===== 文本 / 附件消息构造与发送 =====
/**
 * 构造消息骨架：区分单聊 / 群聊，写入 clientMsgId 与 @提醒参数。
 */
function baseMessage() {
    if (!currentConversation) {
        throw new Error('请先选择会话');
    }
    const group = currentConversation.startsWith('G_');
    const message = {
        msgId: newClientMsgId(),
        conversationId: currentConversation,
        conversationType: group ? 2 : 1,
        msgType: 'TEXT',
        content: '',
        extra: {clientMsgId: ''}
    };
    message.extra.clientMsgId = message.msgId;
    if (group) {
        message.groupId = currentConversation.substring(2);
    } else {
        const parts = currentConversation.substring(2).split('_').map(Number);
        message.toUserId = parts[0] === userId ? parts[1] : parts[0];
    }
    if (pendingMentionIds.size > 0) {
        message.extra.mentions = Array.from(pendingMentionIds);
        pendingMentionIds.clear();
    }
    if (group && pendingMentionAll) {
        message.extra.mentionAll = true;
    }
    pendingMentionAll = false;
    return message;
}

/**
 * 发送文本消息：先生成乐观消息，再发送 MSG_SEND；根据最终文本判断 @all。
 */
function sendText() {
    const input = $('textInput');
    const text = input.value.trim();
    if (!text) {
        pendingMentionAll = false;
        return;
    }
    pendingMentionAll = Boolean(currentGroupId) && /@全体成员|@all\b/i.test(text);
    const message = baseMessage();
    message.content = text;
    appendMessage({
        msgId: message.msgId, conversationId: currentConversation, seq: 0,
        fromUserId: userId, msgType: 'TEXT', content: text, createdAt: Date.now(),
        extra: message.extra, optimistic: true, confirmed: false
    });
    sendPacket('MSG_SEND', message);
    input.value = '';
    autoResizeInput();
}

let typingTimer = null;
let lastTypingSent = 0;

/**
 * 输入中状态：每秒最多上报一次「正在输入」，停止 2 秒后上报结束。
 */
function notifyTyping() {
    if (!currentGroupId || !token) {
        return;
    }
    const now = Date.now();
    if (now - lastTypingSent > 1000) {
        sendPacket('TYPING', {groupId: currentGroupId, typing: true});
        lastTypingSent = now;
    }
    clearTimeout(typingTimer);
    typingTimer = setTimeout(() => {
        sendPacket('TYPING', {groupId: currentGroupId, typing: false});
        lastTypingSent = 0;
    }, 2000);
}

/**
 * 点击追问建议：作为普通客户消息发送，继续走既有 AI 回复链路。
 */
function sendSuggestedQuestion(question) {
    const text = typeof question === 'string' ? question.trim() : '';
    if (!text || !currentConversation) {
        return;
    }
    const message = baseMessage();
    message.content = text;
    appendMessage({
        msgId: message.msgId, conversationId: currentConversation, seq: 0,
        fromUserId: userId, msgType: 'TEXT', content: text, createdAt: Date.now(),
        extra: message.extra, optimistic: true, confirmed: false
    });
    sendPacket('MSG_SEND', message);
}

/**
 * 上传并发送附件消息，图片 / 语音 / 文件共用此流程。
 */
async function sendPickedFile() {
    const input = $('fileInput');
    const file = input.files && input.files[0];
    if (!file) {
        return;
    }
    const form = new FormData();
    form.append('file', file);
    if (file.type.startsWith('audio/')) {
        const answer = prompt('语音时长（秒）', '5');
        form.append('duration', String(Number(answer || 0)));
    }
    const uploaded = await api('/api/files/upload', {method: 'POST', body: form});
    pendingMentionAll = false;
    const message = baseMessage();
    message.msgType = uploaded.msgType;
    message.content = '[' + uploaded.msgType + ']';
    message.attachment = {
        url: uploaded.url, fileName: uploaded.fileName, size: uploaded.size,
        mimeType: uploaded.mimeType, duration: uploaded.duration,
        width: uploaded.width, height: uploaded.height, checksum: uploaded.checksum
    };
    appendMessage({
        msgId: message.msgId, conversationId: currentConversation, seq: 0,
        fromUserId: userId, msgType: message.msgType, content: message.content,
        createdAt: Date.now(), attachment: message.attachment, extra: message.extra,
        optimistic: true, confirmed: false
    });
    sendPacket('MSG_SEND', message);
    input.value = '';
}