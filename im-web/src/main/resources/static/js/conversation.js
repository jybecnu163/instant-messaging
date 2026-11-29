// ===== 会话打开、未读清理与拉取位点维护 =====
/**
 * 打开会话：设置当前会话与群 ID、渲染聊天头、清未读并按 lastSeq 拉取消息。
 */
function openConversation(conversationId, name) {
    currentConversation = conversationId;
    currentGroupId = conversationId.startsWith('G_') ? conversationId.substring(2) : null;
    pendingMentionIds.clear();
    pendingMentionAll = false;
    const group = currentGroupId
        ? groups.find(g => String(g.id) === String(currentGroupId))
        : null;
    const description = group && group.description ? group.description : '';
    const manageButton = currentGroupId && !embedMode
        ? '<button class="header-action" onclick="openGroupManageModal()">群管理</button>' : '';
    const roleSummary = embedMode && embedRoles ? buildRoleSummary(embedRoles) : '';
    $('chatHeader').innerHTML =
        `<span class="avatar header-avatar">${escapeHtml(initial(name))}</span>` +
        `<span><div class="header-title">${escapeHtml(name)}</div>` +
        `<div class="header-sub">会话 ID：${escapeHtml(conversationId)}</div>` +
        (roleSummary ? `<div class="header-roles">${roleSummary}</div>` : '') +
        (description ? `<div class="header-desc">群说明：${escapeHtml(description)}</div>` : '') +
        `</span>` + manageButton;
    clearUnreadForConversation(conversationId);
    renderSidebar();
    if (!messagesMap[conversationId]) {
        messagesMap[conversationId] = [];
    }
    renderMessages();
    sendPacket('MSG_PULL', {conversationId: conversationId, lastSeq: lastSeqMap[conversationId] || 0, limit: 100});
}

function clearUnreadForConversation(conversationId) {
    const key = conversationKey(conversationId);
    if (key) {
        unreadByKey[key] = 0;
    }
}

function updateLastSeq(conversationId, seq) {
    if (!seq) {
        return;
    }
    lastSeqMap[conversationId] = Math.max(lastSeqMap[conversationId] || 0, Number(seq));
}

/**
 * 用服务端回执确认乐观消息：替换 msgId/seq/createdAt 并推进 lastSeq。
 */
function confirmOptimisticMessage(response) {
    if (!response || !response.clientMsgId || !currentConversation) {
        return;
    }
    const list = messagesMap[currentConversation] || [];
    const message = list.find(m => messageKey(m) === response.clientMsgId);
    if (!message || message.confirmed) {
        return;
    }
    message.msgId = response.msgId;
    message.seq = response.seq;
    message.createdAt = response.createdAt;
    message.confirmed = true;
    delete message.optimistic;
    updateLastSeq(currentConversation, response.seq);
    sortMessages(list);
    renderMessages();
}

/**
 * 追加消息到本地会话：按 clientMsgId / msgId 去重，并只记录服务端确认的 seq。
 */
function appendMessage(message) {
    if (!message || !message.conversationId) {
        return;
    }
    const cid = message.conversationId;
    if (!messagesMap[cid]) {
        messagesMap[cid] = [];
    }
    const list = messagesMap[cid];
    const key = messageKey(message);
    const existing = list.find(m => messageKey(m) === key);
    if (existing) {
        if (!existing.confirmed && !message.optimistic && message.seq) {
            existing.msgId = message.msgId;
            existing.seq = message.seq;
            existing.createdAt = message.createdAt || existing.createdAt;
            existing.confirmed = true;
            delete existing.optimistic;
            updateLastSeq(cid, message.seq);
            sortMessages(list);
            if (cid === currentConversation) {
                renderMessages();
            }
        }
        return;
    }
    seenMessageKeys[key] = true;
    list.push(message);
    if (!message.optimistic) {
        updateLastSeq(cid, message.seq);
    }
    sortMessages(list);
    if (cid === currentConversation) {
        renderMessages();
    }
}

function renderMessages() {
    const list = messagesMap[currentConversation] || [];
    const container = $('messageList');
    if (list.length === 0) {
        container.innerHTML = '<div class="empty-state">' +
            '<div class="empty-mark">IM</div>' +
            '<p>还没有消息，发送第一条消息开始聊天</p></div>';
        return;
    }
    const parts = [];
    let lastDateKey = null;
    list.forEach(m => {
        const currentDateKey = dateKey(m.createdAt);
        if (currentDateKey !== lastDateKey) {
            parts.push('<div class="date-divider"><span>' +
                escapeHtml(dateLabel(m.createdAt)) + '</span></div>');
            lastDateKey = currentDateKey;
        }
        const mine = m.fromUserId === userId;
        const sender = displayName(m.fromUserId);
        const time = m.createdAt ? new Date(m.createdAt).toLocaleTimeString() : '';
        let body = '';
        if (m.msgType === 'CUSTOM' && m.extra && m.extra.card) {
            body = renderBusinessCard(m.extra.card);
        } else if (m.msgType === 'IMAGE' && m.attachment) {
            body = `<img src="${escapeHtml(m.attachment.url)}" alt="图片">`;
        } else if (m.msgType === 'VOICE' && m.attachment) {
            body = `<audio controls src="${escapeHtml(m.attachment.url)}"></audio><div>${escapeHtml(m.attachment.fileName || '语音')}</div>`;
        } else if (m.msgType === 'FILE' && m.attachment) {
            body = `<a href="${escapeHtml(m.attachment.url)}" target="_blank">${escapeHtml(m.attachment.fileName || '文件')}</a>`;
        } else {
            body = escapeHtml(m.content);
        }
        const suggestions = m.extra && Array.isArray(m.extra.suggestions)
            ? m.extra.suggestions.filter(q => typeof q === 'string' && q.trim()).slice(0, 3)
            : [];
        const suggestionKey = messageKey(m);
        if (suggestions.length > 0) {
            suggestionsMap[suggestionKey] = suggestions;
        }
        const suggestionHtml = suggestions.length > 0
            ? `<div class="suggestion-list">${suggestions.map((q, i) =>
                `<button type="button" class="suggestion-btn" data-suggestion-key="${escapeHtml(suggestionKey)}" ` +
                `data-suggestion-index="${i}"${usedSuggestions.has(suggestionKey) ? ' disabled' : ''}>` +
                `${escapeHtml(q)}</button>`).join('')}</div>`
            : '';
        parts.push(`<div class="msg ${mine ? 'mine' : ''}">` +
            `<span class="msg-avatar">${escapeHtml(initial(sender))}</span>` +
            `<div class="msg-content"><div class="meta">${escapeHtml(sender)} · ${time}</div>` +
            `<div class="bubble">${body}</div>${suggestionHtml}</div></div>`);
    });
    container.innerHTML = parts.join('');
    container.querySelectorAll('.suggestion-btn').forEach(button => {
        button.addEventListener('click', () => {
            const questions = suggestionsMap[button.dataset.suggestionKey] || [];
            const question = questions[Number(button.dataset.suggestionIndex)];
            if (button.disabled || !question) {
                return;
            }
            button.disabled = true;
            usedSuggestions.add(button.dataset.suggestionKey);
            sendSuggestedQuestion(question);
        });
    });
    container.scrollTop = container.scrollHeight;
}

/**
 * 渲染业务卡片消息：extra.card 由商城 ticket 携带，含 cardType/title/fields。
 */
function renderBusinessCard(card) {
    if (!card || typeof card !== 'object') {
        return '';
    }
    const typeLabel = card.cardType === 'ORDER' ? '订单'
        : card.cardType === 'PRODUCT' ? '商品' : '信息';
    const title = card.title || typeLabel + '信息';
    const fields = Array.isArray(card.fields) ? card.fields : [];
    const rows = fields.map(field => {
        const label = field && field.label != null ? String(field.label) : '';
        const value = field && field.value != null ? String(field.value) : '';
        return `<div class="biz-card-row"><span class="biz-card-label">${escapeHtml(label)}</span>` +
            `<span class="biz-card-value">${escapeHtml(value)}</span></div>`;
    }).join('');
    return `<div class="biz-card">` +
        `<div class="biz-card-head"><span class="biz-card-tag">${escapeHtml(typeLabel)}</span>` +
        `<span class="biz-card-title">${escapeHtml(title)}</span></div>` +
        (rows ? `<div class="biz-card-body">${rows}</div>` : '') +
        `</div>`;
}