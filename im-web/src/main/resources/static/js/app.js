let token = null;
let userId = null;
let ws = null;
let pendingPackets = [];
let users = [];
let groups = [];
let conversationByKey = {};
let unreadByKey = {};
let currentConversation = null;
let currentGroupId = null;
let lastSeqMap = {};
let messagesMap = {};
let seenMessageKeys = {};
let pendingMentionIds = new Set();
let pendingMentionAll = false;
let mentionQueryStart = -1;
let mentionRequestId = 0;
let mentionActiveIndex = 0;
let mentionMembersCache = {};
let collapsedDepartments = new Set();
let departmentKeys = [];
let selectedCreateGroupUserIds = new Set();
let groupCandidateUsers = [];

function $(id) {
    return document.getElementById(id);
}

function escapeHtml(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&#039;');
}

function initial(value) {
    const text = String(value == null ? '' : value).trim();
    return text ? text.charAt(0).toUpperCase() : '?';
}

async function api(path, options) {
    const response = await fetch(path, options);
    const json = await response.json();
    if (json.code !== 0) {
        throw new Error(json.message || '请求失败');
    }
    return json.data;
}

async function login() {
    const username = $('username').value.trim();
    if (!username) {
        alert('请输入用户名');
        return;
    }
    const data = await api('/api/auth/login?username=' + encodeURIComponent(username));
    token = data.token;
    const found = (await api('/api/users')).find(u => u.username === username);
    userId = found.id;
    $('meName').textContent = username + ' (' + userId + ')';
    $('loginPanel').classList.add('hidden');
    $('app').classList.remove('hidden');
    applySectionState();
    loadDepartmentState();
    connectWs();
    await refreshSidebar();
}

async function logout() {
    const currentToken = token;
    token = null;
    if (currentToken) {
        try {
            await api('/api/auth/logout?token=' + encodeURIComponent(currentToken), {method: 'POST'});
        } catch (e) {
            console.warn('登出请求失败', e);
        }
    }
    if (ws) {
        try {
            ws.close();
        } catch (e) { /* 忽略关闭异常 */
        }
        ws = null;
    }
    pendingPackets = [];
    users = [];
    groups = [];
    conversationByKey = {};
    unreadByKey = {};
    currentConversation = null;
    currentGroupId = null;
    lastSeqMap = {};
    messagesMap = {};
    seenMessageKeys = {};
    pendingMentionIds.clear();
    pendingMentionAll = false;
    mentionMembersCache = {};
    selectedCreateGroupUserIds.clear();
    groupCandidateUsers = [];
    $('textInput').value = '';
    closeGroupModal();
    closeGroupManageModal();
    hideMentionPopup();
    $('app').classList.add('hidden');
    $('loginPanel').classList.remove('hidden');
}

function connectWs() {
    if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) {
        return;
    }
    const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = protocol + '//' + location.hostname + ':8081/ws';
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

function p2pKey(otherUserId) {
    return 'U_' + otherUserId;
}

function groupKey(groupId) {
    return 'G_' + groupId;
}

function conversationKey(conversationId) {
    if (!conversationId) {
        return null;
    }
    if (conversationId.startsWith('G_')) {
        return conversationId;
    }
    const parts = conversationId.substring(2).split('_').map(Number);
    return p2pKey(parts[0] === userId ? parts[1] : parts[0]);
}

function clearUnreadForConversation(conversationId) {
    const key = conversationKey(conversationId);
    if (key) {
        unreadByKey[key] = 0;
    }
}

function renderSidebar() {
    renderUsers();
    renderGroups();
}

async function refreshSidebar() {
    const conversations = await api('/api/conversations?userId=' + userId);
    conversationByKey = {};
    unreadByKey = {};
    conversations.forEach(c => {
        const key = c.type === 1 ? p2pKey(c.refId) : groupKey(c.refId);
        conversationByKey[key] = c.id;
        unreadByKey[key] = c.unread || 0;
    });
    await Promise.all([loadUsers(), loadGroups()]);
}

async function loadUsers() {
    users = await api('/api/users');
    renderUsers();
}

async function loadGroups() {
    groups = await api('/api/groups/mine?userId=' + userId);
    renderGroups();
}

function renderUsers() {
    const search = $('userSearch');
    const keyword = search && search.value ? search.value.trim().toLowerCase() : '';
    const filtered = users.filter(u => {
        if (u.id === userId) {
            return false;
        }
        if (!keyword) {
            return true;
        }
        const name = (u.nickname || u.username || '').toLowerCase();
        const username = String(u.username || '').toLowerCase();
        const department = String(u.department || '未分组').toLowerCase();
        return name.includes(keyword) || username.includes(keyword) || department.includes(keyword);
    });
    if (filtered.length === 0) {
        $('userList').innerHTML = '<div class="empty-hint">无匹配用户</div>';
        return;
    }
    const byDepartment = new Map();
    filtered.forEach(u => {
        const department = u.department || '未分组';
        if (!byDepartment.has(department)) {
            byDepartment.set(department, []);
        }
        byDepartment.get(department).push(u);
    });
    departmentKeys = Array.from(byDepartment.keys());
    const parts = [];
    departmentKeys.forEach((department, index) => {
        const members = byDepartment.get(department);
        const collapsed = collapsedDepartments.has(department);
        parts.push(`<div class="department-head" onclick="toggleDepartment(${index})">` +
            `<span class="department-toggle ${collapsed ? 'collapsed' : ''}">▾</span>` +
            `<span class="department-name">${escapeHtml(department)}</span>` +
            `<span class="department-count">${members.length}</span></div>`);
        members.forEach(u => {
            const key = p2pKey(u.id);
            const unread = unreadByKey[key] || 0;
            const active = conversationByKey[key] === currentConversation ||
                p2pConversationId(u.id) === currentConversation;
            const name = u.nickname || u.username;
            const badge = unread ? `<span class="badge">${unread}</span>` : '';
            parts.push(`<div class="contact-item ${active ? 'active' : ''} ${collapsed ? 'hidden' : ''}" ` +
                `onclick="openP2p(${u.id})">` +
                `<span class="avatar">${escapeHtml(initial(name))}</span>` +
                `<span class="contact-info"><span class="contact-name">${escapeHtml(name)}</span>` +
                `<span class="contact-meta">${escapeHtml(u.phone || '未填写手机号')}</span></span>${badge}</div>`);
        });
    });
    $('userList').innerHTML = parts.join('');
}

function toggleDepartment(index) {
    const department = departmentKeys[index];
    if (!department) {
        return;
    }
    if (collapsedDepartments.has(department)) {
        collapsedDepartments.delete(department);
    } else {
        collapsedDepartments.add(department);
    }
    try {
        localStorage.setItem('im.departments', JSON.stringify(Array.from(collapsedDepartments)));
    } catch (e) {
        // 隐私模式下 localStorage 可能不可用
    }
    renderUsers();
}

function loadDepartmentState() {
    collapsedDepartments = new Set();
    try {
        const raw = localStorage.getItem('im.departments');
        if (raw) {
            JSON.parse(raw).forEach(name => collapsedDepartments.add(name));
        }
    } catch (e) {
        collapsedDepartments = new Set();
    }
}

function renderGroups() {
    const search = $('groupSearch');
    const keyword = search && search.value ? search.value.trim().toLowerCase() : '';
    const filtered = groups.filter(g => !keyword || String(g.name || '').toLowerCase().includes(keyword));
    if (filtered.length === 0) {
        $('groupList').innerHTML = '<div class="empty-hint">无匹配群组</div>';
        return;
    }
    $('groupList').innerHTML = filtered.map(g => {
        const key = groupKey(g.id);
        const unread = unreadByKey[key] || 0;
        const active = currentConversation === key;
        const badge = unread ? `<span class="badge">${unread}</span>` : '';
        return `<div class="contact-item ${active ? 'active' : ''}" onclick="openGroupById('${g.id}')">` +
            `<span class="avatar">${escapeHtml(initial(g.name))}</span>` +
            `<span class="contact-info"><span class="contact-name">${escapeHtml(g.name)}</span>` +
            `<span class="contact-meta">${g.memberCount} 位成员</span></span>${badge}</div>`;
    }).join('');
}

function p2pConversationId(otherUserId) {
    const min = Math.min(userId, otherUserId);
    const max = Math.max(userId, otherUserId);
    return 'P_' + min + '_' + max;
}

function openP2p(otherUserId) {
    const key = p2pKey(otherUserId);
    const conversationId = conversationByKey[key] || p2pConversationId(otherUserId);
    const other = users.find(u => u.id === otherUserId);
    openConversation(conversationId, other ? (other.nickname || other.username) : String(otherUserId));
}

function openGroupById(groupId) {
    const group = groups.find(g => String(g.id) === String(groupId));
    if (!group) {
        console.error('未找到群组', groupId);
        return;
    }
    openConversation(groupKey(group.id), group.name);
}

function openConversation(conversationId, name) {
    currentConversation = conversationId;
    currentGroupId = conversationId.startsWith('G_') ? conversationId.substring(2) : null;
    pendingMentionIds.clear();
    pendingMentionAll = false;
    const group = currentGroupId
        ? groups.find(g => String(g.id) === String(currentGroupId))
        : null;
    const description = group && group.description ? group.description : '';
    const manageButton = currentGroupId
        ? '<button class="header-action" onclick="openGroupManageModal()">群管理</button>' : '';
    $('chatHeader').innerHTML =
        `<span class="avatar header-avatar">${escapeHtml(initial(name))}</span>` +
        `<span><div class="header-title">${escapeHtml(name)}</div>` +
        `<div class="header-sub">会话 ID：${escapeHtml(conversationId)}</div>` +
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

function displayName(fromUserId) {
    if (fromUserId === userId) {
        return '我';
    }
    const user = users.find(u => u.id === Number(fromUserId));
    return user ? (user.nickname || user.username) : String(fromUserId);
}

function displayNameWithDepartment(userIdValue) {
    const user = users.find(u => Number(u.id) === Number(userIdValue));
    const name = user ? (user.nickname || user.username) : String(userIdValue);
    const department = user && user.department ? user.department : '未分组';
    return name + '（' + department + '）';
}

function matchesUserKeyword(user, keyword) {
    if (!keyword) {
        return true;
    }
    const text = [
        user.nickname || '',
        user.username || '',
        user.department || '未分组',
        displayNameWithDepartment(user.id)
    ].join(' ').toLowerCase();
    return text.includes(keyword);
}

function mentionDisplayName(user) {
    return String(user.id) === 'all' ? '@全体成员' : '@' + displayNameWithDepartment(user.id);
}

function messageKey(message) {
    const extra = message.extra || {};
    return extra.clientMsgId || message.msgId;
}

function sortMessages(list) {
    list.sort((a, b) => {
        const timeA = Number(a.createdAt || 0);
        const timeB = Number(b.createdAt || 0);
        return timeA === timeB ? (a.seq || 0) - (b.seq || 0) : timeA - timeB;
    });
}

function pad2(value) {
    return value < 10 ? '0' + value : String(value);
}

function dateKey(timestamp) {
    const date = new Date(Number(timestamp || 0));
    return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate());
}

function dateLabel(timestamp) {
    const key = dateKey(timestamp);
    if (key === dateKey(Date.now())) {
        return '今天';
    }
    if (key === dateKey(Date.now() - 86400000)) {
        return '昨天';
    }
    return key;
}

function updateLastSeq(conversationId, seq) {
    if (!seq) {
        return;
    }
    lastSeqMap[conversationId] = Math.max(lastSeqMap[conversationId] || 0, Number(seq));
}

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
        if (m.msgType === 'IMAGE' && m.attachment) {
            body = `<img src="${escapeHtml(m.attachment.url)}" alt="图片">`;
        } else if (m.msgType === 'VOICE' && m.attachment) {
            body = `<audio controls src="${escapeHtml(m.attachment.url)}"></audio><div>${escapeHtml(m.attachment.fileName || '语音')}</div>`;
        } else if (m.msgType === 'FILE' && m.attachment) {
            body = `<a href="${escapeHtml(m.attachment.url)}" target="_blank">${escapeHtml(m.attachment.fileName || '文件')}</a>`;
        } else {
            body = escapeHtml(m.content);
        }
        parts.push(`<div class="msg ${mine ? 'mine' : ''}">` +
            `<span class="msg-avatar">${escapeHtml(initial(sender))}</span>` +
            `<div class="msg-content"><div class="meta">${escapeHtml(sender)} · ${time}</div>` +
            `<div class="bubble">${body}</div></div></div>`);
    });
    container.innerHTML = parts.join('');
    container.scrollTop = container.scrollHeight;
}

function sendAck(msgId, ackType) {
    sendPacket('MSG_ACK', {msgId: msgId, ackType: ackType});
}

function newClientMsgId() {
    return 'web-' + Date.now() + '-' + Math.random().toString(36).slice(2);
}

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

function autoResizeInput() {
    const input = $('textInput');
    if (!input) {
        return;
    }
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 120) + 'px';
}

function hideMentionPopup() {
    $('mentionPopup').classList.add('hidden');
    mentionQueryStart = -1;
}

function handleInputChange() {
    autoResizeInput();
    updateMentionPopup();
}

function handleInputKeydown(event) {
    const popup = $('mentionPopup');
    const items = popup.querySelectorAll('.mention-item');

    if (event.key === 'Escape') {
        hideMentionPopup();
        return;
    }
    if (!popup.classList.contains('hidden') && items.length > 0) {
        if (event.key === 'ArrowDown') {
            event.preventDefault();
            setMentionActive((mentionActiveIndex + 1) % items.length);
            return;
        }
        if (event.key === 'ArrowUp') {
            event.preventDefault();
            setMentionActive((mentionActiveIndex - 1 + items.length) % items.length);
            return;
        }
        if (event.key === 'Enter' && !event.shiftKey) {
            event.preventDefault();
            items[mentionActiveIndex].click();
            return;
        }
    }
    if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        sendText();
    }
}

function setMentionActive(index) {
    const items = $('mentionPopup').querySelectorAll('.mention-item');
    if (items.length === 0) {
        return;
    }
    mentionActiveIndex = Math.max(0, Math.min(index, items.length - 1));
    items.forEach((item, i) => item.classList.toggle('active', i === mentionActiveIndex));
    items[mentionActiveIndex].scrollIntoView({block: 'nearest'});
}

async function loadMentionCandidates() {
    if (!currentGroupId) {
        return users.filter(u => u.id !== userId);
    }
    if (!mentionMembersCache[currentGroupId]) {
        const members = await api('/api/groups/' + currentGroupId + '/members');
        const memberIds = new Set(members.map(m => Number(m.userId)));
        mentionMembersCache[currentGroupId] = users.filter(u => u.id !== userId && memberIds.has(Number(u.id)));
    }
    const allCandidate = {id: 'all', username: 'all', nickname: '全体成员', department: '群成员'};
    return [allCandidate].concat(mentionMembersCache[currentGroupId]);
}

async function updateMentionPopup() {
    const input = $('textInput');
    const caret = input.selectionStart;
    const before = input.value.substring(0, caret);
    const match = before.match(/(?:^|\s)@([^\s@]*)$/);
    if (!match) {
        hideMentionPopup();
        return;
    }
    mentionQueryStart = caret - match[1].length - 1;
    const keyword = match[1].toLowerCase();
    const requestId = ++mentionRequestId;
    const candidates = await loadMentionCandidates();
    if (requestId !== mentionRequestId) {
        return;
    }
    const filtered = candidates.filter(u => matchesUserKeyword(u, keyword));
    const popup = $('mentionPopup');
    if (filtered.length === 0) {
        popup.innerHTML = '<div class="mention-empty">无匹配成员</div>';
    } else {
        popup.innerHTML = filtered.map(u => {
            const label = mentionDisplayName(u);
            const avatarText = String(u.id) === 'all' ? '全' : initial(u.nickname || u.username);
            return `<div class="mention-item" onclick="selectMention('${u.id}')">` +
                `<span class="avatar">${escapeHtml(avatarText)}</span>` +
                `<span>${escapeHtml(label)}</span></div>`;
        }).join('');
    }
    popup.classList.remove('hidden');
    mentionActiveIndex = 0;
    setMentionActive(0);
}

function selectMention(selectUserId) {
    const input = $('textInput');
    if (mentionQueryStart < 0) {
        return;
    }
    const isAll = String(selectUserId) === 'all';
    const user = isAll ? null : users.find(u => Number(u.id) === Number(selectUserId));
    if (!isAll && !user) {
        return;
    }
    const caret = input.selectionStart;
    const before = input.value.substring(0, mentionQueryStart);
    const after = input.value.substring(caret);
    const insert = isAll ? '@全体成员 ' : '@' + (user.nickname || user.username) + ' ';
    input.value = before + insert + after;
    const position = before.length + insert.length;
    input.setSelectionRange(position, position);
    if (isAll) {
        pendingMentionAll = true;
    } else {
        pendingMentionIds.add(Number(user.id));
    }
    hideMentionPopup();
    autoResizeInput();
    input.focus();
}

function toggleSection(section) {
    const list = $(section + 'List');
    const toggle = $(section + 'Toggle');
    if (!list || !toggle) {
        return;
    }
    const collapsed = !list.classList.contains('hidden');
    list.classList.toggle('hidden', collapsed);
    const search = $(section + 'Search');
    if (search) {
        search.classList.toggle('hidden', collapsed);
    }
    toggle.classList.toggle('collapsed', collapsed);
    try {
        localStorage.setItem('im.section.' + section, collapsed ? '1' : '0');
    } catch (e) {
        // 隐私模式下 localStorage 可能不可用
    }
}

function applySectionState() {
    ['user', 'group'].forEach(section => {
        let collapsed = false;
        try {
            collapsed = localStorage.getItem('im.section.' + section) === '1';
        } catch (e) {
            collapsed = false;
        }
        const list = $(section + 'List');
        const toggle = $(section + 'Toggle');
        if (!list || !toggle) {
            return;
        }
        list.classList.toggle('hidden', collapsed);
        const search = $(section + 'Search');
        if (search) {
            search.classList.toggle('hidden', collapsed);
        }
        toggle.classList.toggle('collapsed', collapsed);
    });
}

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

function openGroupModal() {
    selectedCreateGroupUserIds = new Set();
    const search = $('groupUserSearch');
    if (search) {
        search.value = '';
    }
    $('groupDescription').value = '';
    renderGroupUserOptions();
    $('groupModal').classList.remove('hidden');
}

function renderGroupUserOptions() {
    const search = $('groupUserSearch');
    const keyword = search && search.value ? search.value.trim().toLowerCase() : '';
    const filtered = users.filter(u =>
        Number(u.id) !== Number(userId) && matchesUserKeyword(u, keyword));
    $('groupUserOptions').innerHTML = filtered.map(u =>
        `<label><input type="checkbox" value="${u.id}" ${selectedCreateGroupUserIds.has(Number(u.id)) ? 'checked' : ''} ` +
        `onchange="toggleCreateGroupUser('${u.id}', this.checked)">${escapeHtml(displayNameWithDepartment(u.id))}</label>`
    ).join('') || '<span class="hint">无匹配用户</span>';
}

function toggleCreateGroupUser(memberId, checked) {
    const id = Number(memberId);
    if (checked) {
        selectedCreateGroupUserIds.add(id);
    } else {
        selectedCreateGroupUserIds.delete(id);
    }
}

function closeGroupModal() {
    $('groupModal').classList.add('hidden');
}

async function submitCreateGroup() {
    const name = $('groupName').value.trim();
    if (!name) {
        alert('请输入群名称');
        return;
    }
    const description = $('groupDescription').value.trim();
    const selected = Array.from(selectedCreateGroupUserIds);
    const created = await api('/api/groups', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({ownerId: userId, name: name, description: description, threshold: 2})
    });
    for (const memberId of selected) {
        await api('/api/groups/' + created.groupId + '/members?userId=' + memberId, {method: 'POST'});
    }
    $('groupName').value = '';
    $('groupDescription').value = '';
    selectedCreateGroupUserIds.clear();
    closeGroupModal();
    await refreshSidebar();
    openConversation(created.conversationId, name);
}

async function openGroupManageModal() {
    if (!currentGroupId) {
        return;
    }
    $('groupManageModal').classList.remove('hidden');
    const group = groups.find(g => String(g.id) === String(currentGroupId));
    $('groupManageTitle').textContent = group ? group.name + ' - 群管理' : '群管理';

    const members = await api('/api/groups/' + currentGroupId + '/members');
    const memberIds = new Set(members.map(m => Number(m.userId)));
    $('groupMemberList').innerHTML = members.map(m => {
        const label = displayNameWithDepartment(m.userId);
        const owner = group && Number(group.ownerId) === Number(m.userId);
        return `<div class="member-row">` +
            `<span class="avatar">${escapeHtml(initial(label))}</span>` +
            `<span class="member-name">${escapeHtml(label)}</span>` +
            (owner ? '<span class="member-role">群主</span>'
                : `<button class="danger" onclick="removeGroupMember('${m.userId}')">移出</button>`) +
            `</div>`;
    }).join('');

    groupCandidateUsers = users.filter(u =>
        Number(u.id) !== Number(userId) && !memberIds.has(Number(u.id)));
    const candidateSearch = $('groupCandidateSearch');
    if (candidateSearch) {
        candidateSearch.value = '';
    }
    renderGroupCandidates();
}

function renderGroupCandidates() {
    const search = $('groupCandidateSearch');
    const keyword = search && search.value ? search.value.trim().toLowerCase() : '';
    const filtered = groupCandidateUsers.filter(u => matchesUserKeyword(u, keyword));
    $('groupCandidateList').innerHTML = filtered.map(u =>
            `<div class="candidate-row"><span class="avatar">${escapeHtml(initial(u.nickname || u.username))}</span>` +
            `<span class="candidate-name">${escapeHtml(displayNameWithDepartment(u.id))}</span>` +
            `<button onclick="addGroupMember('${u.id}')">添加</button></div>`).join('')
        || `<span class="hint">${keyword ? '无匹配用户' : '暂无可添加用户'}</span>`;
}

function closeGroupManageModal() {
    $('groupManageModal').classList.add('hidden');
}

async function addGroupMember(memberId) {
    await api('/api/groups/' + currentGroupId + '/members?userId=' + memberId, {method: 'POST'});
    await refreshSidebar();
    await openGroupManageModal();
}

async function removeGroupMember(memberId) {
    if (!confirm('确定将该用户移出群组？')) {
        return;
    }
    await api('/api/groups/' + currentGroupId + '/members/' + memberId, {method: 'DELETE'});
    await refreshSidebar();
    await openGroupManageModal();
}

async function dissolveCurrentGroup() {
    if (!confirm('确定解散该群组？此操作不可恢复。')) {
        return;
    }
    await api('/api/groups/' + currentGroupId, {method: 'DELETE'});
    closeGroupManageModal();
    if (messagesMap[currentConversation]) {
        delete messagesMap[currentConversation];
    }
    currentConversation = null;
    currentGroupId = null;
    $('chatHeader').innerHTML = '<span class="header-placeholder">请选择一个会话</span>';
    $('messageList').innerHTML = '';
    await refreshSidebar();
}
