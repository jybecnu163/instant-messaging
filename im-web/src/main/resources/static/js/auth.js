// ===== 登录与登出流程 =====
/**
 * 登录流程：获取 token、加载当前用户、初始化本地状态并建立 WebSocket 连接。
 */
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

/**
 * 登出流程：先清本地 token 防止自动重连，再失效服务端 token、关闭连接并清空状态。
 */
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
        } catch (e) { /* 忽略关闭异常 */ }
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
    suggestionsMap = {};
    usedSuggestions.clear();
    readStatusMap = {};
    typingUsers = {};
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