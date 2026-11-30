// ===== 消息搜索：调用后端搜索并跳转到对应会话 =====

async function searchMessages() {
    const input = $('messageSearch');
    const box = $('messageSearchResults');
    if (!input || !box) {
        return;
    }
    const keyword = input.value.trim();
    if (!keyword) {
        box.innerHTML = '';
        return;
    }
    try {
        const hits = await api(`/api/messages/search?userId=${encodeURIComponent(userId)}` +
            `&keyword=${encodeURIComponent(keyword)}&limit=30`);
        box.innerHTML = hits.length
            ? hits.map(hit => `<button type="button" class="search-hit" ` +
                `data-conv="${escapeHtml(hit.conversationId)}" ` +
                `data-name="${escapeHtml(hit.content.slice(0, 24))}">` +
                `<span class="search-hit-name">${escapeHtml(hit.content.slice(0, 40))}</span>` +
                `<span class="search-hit-meta">${escapeHtml(hit.senderId)} · ${escapeHtml(hit.conversationId)}</span>` +
                `</button>`).join('')
            : '<div class="search-empty">没有找到相关消息</div>';
        box.querySelectorAll('.search-hit').forEach(button => {
            button.addEventListener('click', () => {
                openConversation(button.dataset.conv, button.dataset.name);
            });
        });
    } catch (error) {
        box.innerHTML = `<div class="search-empty">${escapeHtml(error.message)}</div>`;
    }
}
