// ===== @提醒候选、键盘选择与 extra 参数注入 =====
function mentionDisplayName(user) {
    return String(user.id) === 'all' ? '@全体成员' : '@' + displayNameWithDepartment(user.id);
}

function hideMentionPopup() {
    $('mentionPopup').classList.add('hidden');
    mentionQueryStart = -1;
}

function handleInputChange() {
    autoResizeInput();
    updateMentionPopup();
    notifyTyping();
}

/**
 * 输入框键盘处理：候选浮层打开时支持上下键选择与回车选中，否则回车发送。
 */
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

/**
 * 根据光标前的 @关键词刷新候选浮层，并过滤群成员 / @all。
 */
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

/**
 * 选中 @候选：普通成员写入 pendingMentionIds，@all 写入 pendingMentionAll。
 */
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