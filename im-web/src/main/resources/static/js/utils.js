// ===== DOM / 字符串 =====
function $(id) {
    return document.getElementById(id);
}

/**
 * HTML 转义，所有动态渲染到 innerHTML 的文本都必须经过此方法。
 */
function escapeHtml(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&#039;');
}

/**
 * 文件 URL 附加 token，供 img/audio/a 标签通过受控下载接口访问。
 */
function fileUrl(url) {
    if (!url || !token) {
        return url || '';
    }
    return url + (url.includes('?') ? '&' : '?') + 'token=' + encodeURIComponent(token);
}

function initial(value) {
    const text = String(value == null ? '' : value).trim();
    return text ? text.charAt(0).toUpperCase() : '?';
}

// ===== 会话 key =====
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

function p2pConversationId(otherUserId) {
    const min = Math.min(userId, otherUserId);
    const max = Math.max(userId, otherUserId);
    return 'P_' + min + '_' + max;
}

// ===== 显示名 =====
function displayName(fromUserId) {
    if (fromUserId === userId) {
        return '我';
    }
    const user = users.find(u => u.id === Number(fromUserId));
    return user ? (user.nickname || user.username) : String(fromUserId);
}

/**
 * 返回“用户名（部门）”格式，无部门时归入“未分组”。
 */
function displayNameWithDepartment(userIdValue) {
    const user = users.find(u => Number(u.id) === Number(userIdValue));
    const name = user ? (user.nickname || user.username) : String(userIdValue);
    const department = user && user.department ? user.department : '未分组';
    return name + '（' + department + '）';
}

/**
 * 用户搜索过滤：昵称、用户名、部门与带部门显示名任一命中即可。
 */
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

// ===== 消息 =====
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

function newClientMsgId() {
    return 'web-' + Date.now() + '-' + Math.random().toString(36).slice(2);
}

// ===== 时间 =====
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

// ===== 输入框 =====
function autoResizeInput() {
    const input = $('textInput');
    if (!input) {
        return;
    }
    input.style.height = 'auto';
    input.style.height = Math.min(input.scrollHeight, 120) + 'px';
}