// ===== 群聊创建与群管理（含群主权限控制） =====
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

// ===== 群管理 =====

/**
 * 判断当前登录用户是否为当前群组的群主。
 * 前端仅用于控制入口展示，真正的权限校验在服务端完成。
 */
function amIGroupOwner() {
    const group = groups.find(g => String(g.id) === String(currentGroupId));
    return Boolean(group && Number(group.ownerId) === Number(userId));
}

async function openGroupManageModal() {
    if (!currentGroupId) {
        return;
    }
    $('groupManageModal').classList.remove('hidden');
    const group = groups.find(g => String(g.id) === String(currentGroupId));
    $('groupManageTitle').textContent = group ? group.name + ' - 群管理' : '群管理';

    // 是否群主（群主才能移出成员 / 解散群组）
    const isOwner = Boolean(group && Number(group.ownerId) === Number(userId));

    // 解散群组属于群主专属操作，非群主直接隐藏入口
    const dissolveBtn = $('dissolveGroupBtn');
    if (dissolveBtn) {
        dissolveBtn.classList.toggle('hidden', !isOwner);
        dissolveBtn.disabled = !isOwner;
    }

    const members = await api('/api/groups/' + currentGroupId + '/members');
    const memberIds = new Set(members.map(m => Number(m.userId)));
    $('groupMemberList').innerHTML = members.map(m => {
        const label = displayNameWithDepartment(m.userId);
        const owner = group && Number(group.ownerId) === Number(m.userId);
        if (owner) {
            return `<div class="member-row">` +
                `<span class="avatar">${escapeHtml(initial(label))}</span>` +
                `<span class="member-name">${escapeHtml(label)}</span>` +
                `<span class="member-role">群主</span>` +
                `</div>`;
        }
        // 普通成员只能查看成员列表并添加成员，不展示移出按钮
        const removeButton = isOwner
            ? `<button class="danger" onclick="removeGroupMember('${m.userId}')">移出</button>`
            : '';
        return `<div class="member-row">` +
            `<span class="avatar">${escapeHtml(initial(label))}</span>` +
            `<span class="member-name">${escapeHtml(label)}</span>` +
            removeButton +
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

/**
 * 移除成员：前端先拦截非群主操作，请求中携带 operatorId 供服务端二次校验。
 */
async function removeGroupMember(memberId) {
    if (!amIGroupOwner()) {
        alert('仅群主可移出成员');
        return;
    }
    if (!confirm('确定将该用户移出群组？')) {
        return;
    }
    await api('/api/groups/' + currentGroupId + '/members/' + memberId +
        '?operatorId=' + userId, {method: 'DELETE'});
    await refreshSidebar();
    await openGroupManageModal();
}

/**
 * 解散群聊：仅群主可执行，成功后清空当前会话并刷新侧栏。
 */
async function dissolveCurrentGroup() {
    if (!amIGroupOwner()) {
        alert('仅群主可解散群组');
        return;
    }
    if (!confirm('确定解散该群组？此操作不可恢复。')) {
        return;
    }
    await api('/api/groups/' + currentGroupId + '?operatorId=' + userId, {method: 'DELETE'});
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