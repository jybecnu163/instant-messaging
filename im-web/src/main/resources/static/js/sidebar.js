// ===== 侧栏会话、用户与群组渲染 =====
function renderSidebar() {
    renderUsers();
    renderGroups();
}

/**
 * 刷新侧栏数据：会话映射、未读数、用户列表与群组列表。
 */
async function refreshSidebar() {
    if (embedMode) {
        return;
    }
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

/**
 * 渲染用户列表：按部门分组，支持搜索、折叠和手机号展示。
 */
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

/**
 * 渲染群组列表：支持按群名搜索，群 ID 使用字符串避免精度丢失。
 */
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