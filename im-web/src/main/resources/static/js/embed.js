// ===== 外部客户嵌入模式 =====
/**
 * 页面加载入口：带 ticket 参数时调用 bootstrap 进入客户模式；
 * 无 ticket 时保持内部客服原有登录流程不受影响。
 */
async function initEmbedMode() {
    const ticket = new URLSearchParams(location.search).get('ticket');
    if (!ticket) {
        return;
    }
    try {
        const data = await api('/api/cs/embed/bootstrap?ticket=' + encodeURIComponent(ticket));
        token = data.token;
        userId = Number(data.userId);
        currentRole = data.role || 'CUSTOMER';
        embedMode = true;
        embedRoles = data;

        // 客户模式只保留当前客服群，不加载内部用户列表与群组列表。
        // 仅注入当前会话相关成员，供消息发送者显示身份（管理员/客服/机器人）。
        users = buildEmbedUsers(data);
        groups = [{id: data.groupId, name: data.groupName, description: '', memberCount: 0}];
        conversationByKey = {};
        unreadByKey = {};

        document.body.classList.add('embed-mode');
        $('meName').textContent = data.username + '（客户）';
        $('embedCloseBtn').classList.remove('hidden');
        const notice = data.notice;
        if (notice) {
            $('embedNotice').textContent = notice;
            $('embedNotice').classList.toggle('bot-mode', data.agentMode === 'BOT');
            $('embedNotice').classList.remove('hidden');
        }
        $('loginPanel').classList.add('hidden');
        $('app').classList.remove('hidden');

        connectWs();
        openConversation(data.conversationId, data.groupName);
    } catch (e) {
        showEmbedError(e && e.message ? e.message : '客服会话初始化失败');
    }
}

/**
 * 客户评价当前服务会话。
 */
async function rateEmbedService() {
    if (!currentGroupId) {
        return;
    }
    const score = prompt('请为本次服务打分（1-5 分）', '5');
    if (!score) {
        return;
    }
    const value = Number(score);
    if (!Number.isInteger(value) || value < 1 || value > 5) {
        alert('请输入 1 到 5 的整数');
        return;
    }
    const comment = prompt('补充评价（选填）', '') || '';
    try {
        await api(`/api/cs/groups/${currentGroupId}/rating?userId=${encodeURIComponent(userId)}` +
            `&score=${value}&comment=${encodeURIComponent(comment)}`, {method: 'POST'});
        alert('感谢您的评价');
    } catch (error) {
        alert(error.message);
    }
}

/**
 * 生成聊天头身份摘要：群主/管理员、智能助手与在线客服分别标注。
 */
function buildRoleSummary(data) {
    const parts = [];
    if (data.ownerName) {
        parts.push('群主/管理员：' + data.ownerName);
    }
    if (data.agentMode === 'BOT') {
        parts.push('智能助手：' + (data.botName || 'Qwen 智能助手'));
    } else if (data.assignedAgentName) {
        parts.push('在线客服：' + data.assignedAgentName);
    }
    return parts.map(value => escapeHtml(value)).join(' · ');
}

/**
 * 构造客户模式可见成员：客户本人、群主/管理员、机器人、分配到的在线客服。
 * 群主使用“管理员”身份标识，与真正的接待客服区分；群成员结构本身不变。
 */
function buildEmbedUsers(data) {
    const labels = data.roleLabels || {};
    const list = [];
    if (data.ownerId) {
        list.push({
            id: Number(data.ownerId),
            username: data.ownerName || '群管理员',
            nickname: (data.ownerName || '群管理员') + '（' + (labels.OWNER || '管理员') + '）',
            department: labels.OWNER || '管理员'
        });
    }
    if (data.botUserId) {
        list.push({
            id: Number(data.botUserId),
            username: data.botName || '智能助手',
            nickname: data.botName || '智能助手',
            department: labels.BOT || '智能助手'
        });
    }
    if (data.assignedAgentId) {
        list.push({
            id: Number(data.assignedAgentId),
            username: data.assignedAgentName || '在线客服',
            nickname: (data.assignedAgentName || '在线客服') + '（' + (labels.AGENT || '在线客服') + '）',
            department: data.department || labels.AGENT || '在线客服'
        });
    }
    list.push({
        id: Number(data.userId),
        username: data.username,
        nickname: data.username + '（客户）',
        department: labels.CUSTOMER || '客户'
    });
    return list;
}

/**
 * ticket 校验失败时展示错误，不进入聊天界面。
 */
function showEmbedError(message) {
    $('app').classList.add('hidden');
    $('loginPanel').classList.remove('hidden');
    const hint = $('loginPanel').querySelector('.hint');
    if (hint) {
        hint.textContent = message;
        hint.style.color = '#c0392b';
    } else {
        alert(message);
    }
}

/**
 * 关闭嵌入弹窗：断开连接并通知父页面。
 */
function closeEmbed() {
    if (ws) {
        try {
            ws.close();
        } catch (e) { /* 忽略关闭异常 */ }
        ws = null;
    }
    token = null;
    if (window.parent && window.parent !== window) {
        window.parent.postMessage({type: 'IM_CLOSE'}, '*');
    } else {
        window.close();
    }
}

window.addEventListener('DOMContentLoaded', initEmbedMode);
