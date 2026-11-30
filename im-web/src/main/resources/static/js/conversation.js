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
    const ratingButton = embedMode && currentGroupId
        ? '<button class="header-action" onclick="rateEmbedService()">评价服务</button>' : '';
    $('chatHeader').innerHTML =
        `<span class="avatar header-avatar">${escapeHtml(initial(name))}</span>` +
        `<span><div class="header-title">${escapeHtml(name)}</div>` +
        `<div class="header-sub">会话 ID：${escapeHtml(conversationId)}</div>` +
        (roleSummary ? `<div class="header-roles">${roleSummary}</div>` : '') +
        (description ? `<div class="header-desc">群说明：${escapeHtml(description)}</div>` : '') +
        `</span>` + manageButton + ratingButton;
    clearUnreadForConversation(conversationId);
    renderSidebar();
    if (!messagesMap[conversationId]) {
        messagesMap[conversationId] = [];
    }
    renderMessages();
    loadServerCursor(conversationId).then(serverSeq => {
        if (conversationId !== currentConversation) {
            return;
        }
        const seq = Math.max(lastSeqMap[conversationId] || 0, serverSeq);
        updateLastSeq(conversationId, seq);
        sendPacket('MSG_PULL', {conversationId: conversationId, lastSeq: seq, limit: 100});
    });
    loadReadStatus(conversationId);
    updatePresenceLabel(conversationId);
}

/**
 * 从服务端取回会话位点，换设备/刷新页面时从上次位置继续。
 */
async function loadServerCursor(conversationId) {
    try {
        const data = await api(`/api/conversations/cursor?userId=${encodeURIComponent(userId)}` +
            `&conversationId=${encodeURIComponent(conversationId)}`);
        return Number(data.lastSeq) || 0;
    } catch (error) {
        return 0;
    }
}

/**
 * 加载我对当前会话消息的已读人数，并在消息气泡上展示。
 */
async function loadReadStatus(conversationId) {
    try {
        const status = await api(`/api/messages/read-status?userId=${encodeURIComponent(userId)}` +
            `&conversationId=${encodeURIComponent(conversationId)}`);
        if (conversationId === currentConversation) {
            readStatusMap = status || {};
            renderMessages();
        }
    } catch (error) {
        console.warn('加载已读状态失败', error);
    }
}

/**
 * 会话头部展示单聊对象的在线设备数。
 */
async function updatePresenceLabel(conversationId) {
    let label = $('presenceLabel');
    if (!label) {
        label = document.createElement('span');
        label.id = 'presenceLabel';
        label.className = 'presence-label';
        $('chatHeader').appendChild(label);
    }
    label.textContent = '';
    if (conversationId.startsWith('G_')) {
        return;
    }
    const parts = conversationId.substring(2).split('_');
    const peer = Number(parts[0]) === Number(userId) ? parts[1] : parts[0];
    try {
        const online = await api(`/api/presence/online?userIds=${encodeURIComponent(peer)}`);
        if (conversationId === currentConversation) {
            label.textContent = Number(online[peer]) > 0 ? '● 在线' : '○ 离线';
        }
    } catch (error) {
        console.warn('加载在线状态失败', error);
    }
}

/**
 * 输入中提示：3 秒未再次收到上报则自动消失。
 */
function showTyping(payload) {
    if (!payload || !currentGroupId || String(payload.groupId) !== String(currentGroupId)) {
        return;
    }
    const indicator = $('typingIndicator');
    if (!indicator) {
        return;
    }
    const key = String(payload.userId);
    if (payload.typing) {
        typingUsers[key] = Date.now() + 3000;
    } else {
        delete typingUsers[key];
    }
    const active = Object.keys(typingUsers).filter(k => typingUsers[k] > Date.now());
    indicator.textContent = active.length ? `${displayName(Number(active[0]))} 正在输入…` : '';
    indicator.classList.toggle('hidden', active.length === 0);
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
 * 撤回 / 编辑 / 输入中状态更新：就地修改本地消息并重新渲染。
 */
function applyMessageUpdate(payload) {
    if (!payload || !payload.msgId) {
        return;
    }
    const conversationId = payload.conversationId || currentConversation;
    const list = messagesMap[conversationId] || [];
    const message = list.find(m => m.msgId === payload.msgId
        || messageKey(m) === payload.msgId
        || (m.extra && m.extra.clientMsgId === payload.msgId));
    if (!message) {
        return;
    }
    if (payload.recalled) {
        message.recalled = true;
    }
    if (payload.edited) {
        message.edited = true;
    }
    message.content = payload.content;
    message.extra = Object.assign({}, message.extra, {edited: !!payload.edited, recalled: !!payload.recalled});
    if (conversationId === currentConversation) {
        renderMessages();
    }
}

function recallMessage(msgId) {
    if (msgId) {
        sendPacket('MSG_RECALL', {msgId: msgId});
    }
}

function editMessage(msgId) {
    const text = prompt('编辑消息');
    if (msgId && text && text.trim()) {
        sendPacket('MSG_EDIT', {msgId: msgId, content: text.trim()});
    }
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
            body = `<img src="${escapeHtml(fileUrl(m.attachment.url))}" alt="图片">`;
        } else if (m.msgType === 'VOICE' && m.attachment) {
            body = `<audio controls src="${escapeHtml(fileUrl(m.attachment.url))}"></audio><div>${escapeHtml(m.attachment.fileName || '语音')}</div>`;
        } else if (m.msgType === 'FILE' && m.attachment) {
            body = `<a href="${escapeHtml(fileUrl(m.attachment.url))}" target="_blank">${escapeHtml(m.attachment.fileName || '文件')}</a>`;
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
        const actionHtml = mine && m.msgId && !m.optimistic && !m.recalled
            ? `<div class="msg-actions">` +
                `<button type="button" class="msg-action" data-action="edit" data-msg="${escapeHtml(m.msgId)}">编辑</button>` +
                `<button type="button" class="msg-action" data-action="recall" data-msg="${escapeHtml(m.msgId)}">撤回</button>` +
                `</div>`
            : '';
        parts.push(`<div class="msg ${mine ? 'mine' : ''}">` +
            `<span class="msg-avatar">${escapeHtml(initial(sender))}</span>` +
            `<div class="msg-content"><div class="meta">${escapeHtml(sender)} · ${time}` +
            `${m.edited ? ' · 已编辑' : ''}` +
            `${mine && readStatusMap[m.msgId] > 0 ? ' · 已读 ' + readStatusMap[m.msgId] : ''}</div>` +
            `<div class="bubble">${body}</div>${actionHtml}${suggestionHtml}</div></div>`);
    });
    container.innerHTML = parts.join('');
    container.querySelectorAll('.msg-action').forEach(button => {
        button.addEventListener('click', () => {
            if (button.dataset.action === 'recall') {
                recallMessage(button.dataset.msg);
            } else {
                editMessage(button.dataset.msg);
            }
        });
    });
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