// ===== 客服工作台：服务群列表、关闭与分配 =====

let wbGroups = [];
let wbSelectedGroupIds = new Set(); // 多选：选中的群 ID
let wbUserMap = {};                 // userId -> user，用于展示成员姓名
let wbMemberMap = {};               // groupId -> 非管理员成员列表

async function workbenchLogin() {
    const username = $('wbUser').value.trim();
    try {
        const response = await fetch('/api/auth/login?username=' + encodeURIComponent(username));
        const json = await response.json();
        if (json.code !== 0) {
            throw new Error(json.message);
        }
        token = json.data.token;
        $('wbError').textContent = '';

        // 补充当前用户 ID（供 operatorId 使用）与用户表（供成员姓名展示）
        const allUsers = await api('/api/users');
        const me = allUsers.find(u => u.username === username);
        if (me) {
            userId = me.id;
        }
        wbUserMap = {};
        allUsers.forEach(u => {
            wbUserMap[Number(u.id)] = u;
        });

        await loadWorkbenchGroups();
    } catch (error) {
        $('wbError').textContent = error.message;
    }
}

async function loadWorkbenchGroups() {
    if (!token) {
        $('wbError').textContent = '请先登录';
        return;
    }
    try {
        const status = $('wbStatus').value;
        wbGroups = await api('/api/cs/workbench/groups' +
            (status ? '?status=' + encodeURIComponent(status) : ''));

        // 并行拉取每个群的成员（用于“群成员（非管理员）”列）
        wbMemberMap = {};
        await Promise.all(wbGroups.map(async group => {
            wbMemberMap[group.id] = await loadGroupMembers(group);
        }));

        // 清理已不在列表中的选中项
        const validIds = new Set(wbGroups.map(g => g.id));
        Array.from(wbSelectedGroupIds).forEach(id => {
            if (!validIds.has(id)) {
                wbSelectedGroupIds.delete(id);
            }
        });

        renderWorkbenchRows();
    } catch (error) {
        $('wbError').textContent = error.message;
    }
}

async function loadGroupMembers(group) {
    try {
        const members = await api('/api/groups/' + group.id + '/members');
        return members.filter(m => !isGroupAdmin(m, group));
    } catch (e) {
        return [];
    }
}

/**
 * 管理员判定：role === 1，或与群 ownerId 一致。
 */
function isGroupAdmin(member, group) {
    if (Number(member.role) === 1) {
        return true;
    }
    if (group && group.ownerId != null &&
        Number(group.ownerId) === Number(member.userId)) {
        return true;
    }
    return false;
}

function memberDisplayName(userIdValue) {
    const user = wbUserMap[Number(userIdValue)];
    if (!user) {
        return String(userIdValue);
    }
    return user.nickname || user.username || String(userIdValue);
}

function renderWorkbenchRows() {
    const wrap = document.querySelector('.workbench-table-wrap');
    const scrollTop = wrap ? wrap.scrollTop : 0;

    $('wbRows').innerHTML = wbGroups.map(group => {
        const closed = group.serviceStatus === 'CLOSED';
        const checked = wbSelectedGroupIds.has(group.id);
        const members = wbMemberMap[group.id] || [];
        const memberTags = members.length
            ? members.map(m =>
                `<span class="wb-member-tag">${escapeHtml(memberDisplayName(m.userId))}</span>`).join('')
            : '<span class="hint">无</span>';
        return `<tr class="${checked ? 'selected' : ''}" onclick="toggleWorkbenchGroup(${group.id})">` +
            `<td class="wb-checkbox-cell">` +
            `<input type="checkbox" ${checked ? 'checked' : ''} ` +
            `onclick="event.stopPropagation()" ` +
            `onchange="toggleWorkbenchGroup(${group.id}, this.checked)">` +
            `</td>` +
            `<td>${escapeHtml(group.name)}</td>` +
            `<td>${escapeHtml(group.bizType || '')}</td>` +
            `<td>${escapeHtml(group.bizKey || '')}</td>` +
            `<td>${closed ? '已结束' : '服务中'}</td>` +
            `<td class="wb-member-list">${memberTags}</td>` +
            `<td>${closed ? '' :
                `<button onclick="closeWorkbenchGroup(${group.id}, event)">结束会话</button>`}</td>` +
            `</tr>`;
    }).join('');

    if (wrap) {
        wrap.scrollTop = scrollTop;
    }
    updateSelectedInfo();
    updateSelectAllState();
}

/**
 * checked 为 undefined 时按“切换”处理；显式传入则按值处理。
 */
function toggleWorkbenchGroup(groupId, checked) {
    const id = Number(groupId);
    const shouldCheck = typeof checked === 'boolean'
        ? checked
        : !wbSelectedGroupIds.has(id);
    if (shouldCheck) {
        wbSelectedGroupIds.add(id);
    } else {
        wbSelectedGroupIds.delete(id);
    }
    renderWorkbenchRows();
}

/**
 * 全选：只对“服务中”的会话生效。
 */
function toggleSelectAll(checked) {
    wbSelectedGroupIds = new Set();
    if (checked) {
        wbGroups.forEach(g => {
            if (g.serviceStatus !== 'CLOSED') {
                wbSelectedGroupIds.add(g.id);
            }
        });
    }
    renderWorkbenchRows();
}

function updateSelectAllState() {
    const selectAll = $('wbSelectAll');
    if (!selectAll) {
        return;
    }
    const activeIds = wbGroups
        .filter(g => g.serviceStatus !== 'CLOSED')
        .map(g => g.id);
    const selectedActive = activeIds.filter(id => wbSelectedGroupIds.has(id));
    selectAll.checked = activeIds.length > 0 && selectedActive.length === activeIds.length;
    selectAll.indeterminate = selectedActive.length > 0 && selectedActive.length < activeIds.length;
}

function updateSelectedInfo() {
    const el = $('wbSelectedInfo');
    if (!el) {
        return;
    }
    el.textContent = wbSelectedGroupIds.size > 0
        ? `已选中 ${wbSelectedGroupIds.size} 个会话`
        : '';
}

async function closeWorkbenchGroup(groupId, event) {
    if (event) {
        event.stopPropagation();
    }
    try {
        await api(`/api/cs/workbench/groups/${groupId}/close?operatorId=${encodeURIComponent(userId || 1)}`,
            {method: 'POST'});
        await loadWorkbenchGroups();
    } catch (error) {
        $('wbError').textContent = error.message;
    }
}

async function assignWorkbenchAgent() {
    if (wbSelectedGroupIds.size === 0) {
        $('wbError').textContent = '请先选择会话';
        return;
    }
    const agentId = $('wbAgentId').value.trim();
    if (!agentId) {
        $('wbError').textContent = '请输入客服 ID';
        return;
    }
    $('wbError').textContent = '';

    const results = [];
    for (const groupId of Array.from(wbSelectedGroupIds)) {
        try {
            await api(`/api/cs/workbench/groups/${groupId}/assign?agentId=${encodeURIComponent(agentId)}` +
                `&operatorId=${encodeURIComponent(userId || 1)}`, {method: 'POST'});
            results.push({groupId, ok: true});
        } catch (error) {
            results.push({groupId, ok: false, message: error.message});
        }
    }

    const failed = results.filter(r => !r.ok);
    if (failed.length > 0) {
        $('wbError').textContent = '部分分配失败：' +
            failed.map(f => `#${f.groupId} ${f.message}`).join('; ');
    } else {
        wbSelectedGroupIds.clear();
    }
    await loadWorkbenchGroups();
}