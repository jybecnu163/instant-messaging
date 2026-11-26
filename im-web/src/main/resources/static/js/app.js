let token = null;
let userId = null;
let ws = null;
let pendingPackets = [];
let users = [];
let groups = [];
let conversationByKey = {};
let unreadByKey = {};
let currentConversation = null;
let lastSeqMap = {};
let messagesMap = {};
let seenMessageKeys = {};

function $(id) { return document.getElementById(id); }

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
  if (json.code !== 0) { throw new Error(json.message || '请求失败'); }
  return json.data;
}

async function login() {
  const username = $('username').value.trim();
  if (!username) { alert('请输入用户名'); return; }
  const data = await api('/api/auth/login?username=' + encodeURIComponent(username));
  token = data.token;
  const found = (await api('/api/users')).find(u => u.username === username);
  userId = found.id;
  $('meName').textContent = username + ' (' + userId + ')';
  $('loginPanel').classList.add('hidden');
  $('app').classList.remove('hidden');
  connectWs();
  await refreshSidebar();
}

function connectWs() {
  if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) { return; }
  const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const wsUrl = protocol + '//' + location.hostname + ':8081/ws';
  ws = new WebSocket(wsUrl);
  ws.onopen = () => {
    ws.send(JSON.stringify(buildPacket('LOGIN', { token: token, deviceId: 'WEB-' + Date.now() })));
    flushPendingPackets();
  };
  ws.onmessage = event => {
    const packet = JSON.parse(event.data);
    onPacket(packet);
  };
  ws.onclose = () => {
    console.warn('WebSocket 已断开');
    if (token) { setTimeout(connectWs, 2000); }
  };
}

function buildPacket(cmd, body) {
  return {
    cmd: cmd,
    requestId: 'req-' + Date.now() + '-' + Math.random().toString(36).slice(2),
    timestamp: Date.now(),
    headers: { clientType: 'WEB', clientVersion: '1.0.0' },
    body: body
  };
}

function flushPendingPackets() {
  if (!ws || ws.readyState !== WebSocket.OPEN) { return; }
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

function p2pKey(otherUserId) { return 'U_' + otherUserId; }
function groupKey(groupId) { return 'G_' + groupId; }

function conversationKey(conversationId) {
  if (!conversationId) { return null; }
  if (conversationId.startsWith('G_')) { return conversationId; }
  const parts = conversationId.substring(2).split('_').map(Number);
  return p2pKey(parts[0] === userId ? parts[1] : parts[0]);
}

function clearUnreadForConversation(conversationId) {
  const key = conversationKey(conversationId);
  if (key) { unreadByKey[key] = 0; }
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
  $('userList').innerHTML = users.filter(u => u.id !== userId).map(u => {
    const key = p2pKey(u.id);
    const unread = unreadByKey[key] || 0;
    const active = conversationByKey[key] === currentConversation ||
      p2pConversationId(u.id) === currentConversation;
    const name = u.nickname || u.username;
    const badge = unread ? `<span class="badge">${unread}</span>` : '';
    return `<div class="contact-item ${active ? 'active' : ''}" onclick="openP2p(${u.id})">` +
      `<span class="avatar">${escapeHtml(initial(name))}</span>` +
      `<span class="contact-info"><span class="contact-name">${escapeHtml(name)}</span>` +
      `<span class="contact-meta">单聊</span></span>${badge}</div>`;
  }).join('');
}

function renderGroups() {
  $('groupList').innerHTML = groups.map(g => {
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
  $('chatHeader').innerHTML =
    `<span class="avatar header-avatar">${escapeHtml(initial(name))}</span>` +
    `<span><div class="header-title">${escapeHtml(name)}</div>` +
    `<div class="header-sub">会话 ID：${escapeHtml(conversationId)}</div></span>`;
  clearUnreadForConversation(conversationId);
  renderSidebar();
  if (!messagesMap[conversationId]) {
    messagesMap[conversationId] = [];
  }
  renderMessages();
  sendPacket('MSG_PULL', { conversationId: conversationId, lastSeq: lastSeqMap[conversationId] || 0, limit: 100 });
}

function displayName(fromUserId) {
  if (fromUserId === userId) { return '我'; }
  const user = users.find(u => u.id === Number(fromUserId));
  return user ? (user.nickname || user.username) : String(fromUserId);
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

function updateLastSeq(conversationId, seq) {
  if (!seq) { return; }
  lastSeqMap[conversationId] = Math.max(lastSeqMap[conversationId] || 0, Number(seq));
}

function confirmOptimisticMessage(response) {
  if (!response || !response.clientMsgId || !currentConversation) { return; }
  const list = messagesMap[currentConversation] || [];
  const message = list.find(m => messageKey(m) === response.clientMsgId);
  if (!message || message.confirmed) { return; }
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
  if (!message || !message.conversationId) { return; }
  const cid = message.conversationId;
  if (!messagesMap[cid]) { messagesMap[cid] = []; }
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
      if (cid === currentConversation) { renderMessages(); }
    }
    return;
  }
  seenMessageKeys[key] = true;
  list.push(message);
  if (!message.optimistic) { updateLastSeq(cid, message.seq); }
  sortMessages(list);
  if (cid === currentConversation) { renderMessages(); }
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
  container.innerHTML = list.map(m => {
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
    return `<div class="msg ${mine ? 'mine' : ''}">` +
      `<span class="msg-avatar">${escapeHtml(initial(sender))}</span>` +
      `<div class="msg-content"><div class="meta">${escapeHtml(sender)} · ${time}</div>` +
      `<div class="bubble">${body}</div></div></div>`;
  }).join('');
  container.scrollTop = container.scrollHeight;
}

function sendAck(msgId, ackType) {
  sendPacket('MSG_ACK', { msgId: msgId, ackType: ackType });
}

function newClientMsgId() {
  return 'web-' + Date.now() + '-' + Math.random().toString(36).slice(2);
}

function baseMessage() {
  if (!currentConversation) { throw new Error('请先选择会话'); }
  const group = currentConversation.startsWith('G_');
  const message = {
    msgId: newClientMsgId(),
    conversationId: currentConversation,
    conversationType: group ? 2 : 1,
    msgType: 'TEXT',
    content: '',
    extra: { clientMsgId: '' }
  };
  message.extra.clientMsgId = message.msgId;
  if (group) {
    message.groupId = currentConversation.substring(2);
  } else {
    const parts = currentConversation.substring(2).split('_').map(Number);
    message.toUserId = parts[0] === userId ? parts[1] : parts[0];
  }
  return message;
}

function sendText() {
  const input = $('textInput');
  const text = input.value.trim();
  if (!text) { return; }
  const message = baseMessage();
  message.content = text;
  appendMessage({
    msgId: message.msgId, conversationId: currentConversation, seq: 0,
    fromUserId: userId, msgType: 'TEXT', content: text, createdAt: Date.now(),
    extra: message.extra, optimistic: true, confirmed: false
  });
  sendPacket('MSG_SEND', message);
  input.value = '';
}

async function sendPickedFile() {
  const input = $('fileInput');
  const file = input.files && input.files[0];
  if (!file) { return; }
  const form = new FormData();
  form.append('file', file);
  if (file.type.startsWith('audio/')) {
    const answer = prompt('语音时长（秒）', '5');
    form.append('duration', String(Number(answer || 0)));
  }
  const uploaded = await api('/api/files/upload', { method: 'POST', body: form });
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
  const options = users.filter(u => u.id !== userId).map(u =>
    `<label><input type="checkbox" value="${u.id}">${escapeHtml(u.nickname || u.username)}</label>`).join('');
  $('groupUserOptions').innerHTML = options || '<span class="hint">暂无其他用户</span>';
  $('groupModal').classList.remove('hidden');
}

function closeGroupModal() {
  $('groupModal').classList.add('hidden');
}

async function submitCreateGroup() {
  const name = $('groupName').value.trim();
  if (!name) { alert('请输入群名称'); return; }
  const selected = Array.from(document.querySelectorAll('#groupUserOptions input:checked'))
    .map(input => Number(input.value));
  const created = await api('/api/groups', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ownerId: userId, name: name, threshold: 2 })
  });
  for (const memberId of selected) {
    await api('/api/groups/' + created.groupId + '/members?userId=' + memberId, { method: 'POST' });
  }
  $('groupName').value = '';
  closeGroupModal();
  await refreshSidebar();
  openConversation(created.conversationId, name);
}
