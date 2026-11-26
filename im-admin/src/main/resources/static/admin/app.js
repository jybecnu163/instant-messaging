async function api(path) {
  const response = await fetch(path);
  const json = await response.json();
  if (json.code !== 0) { throw new Error(json.message || '请求失败'); }
  return json.data;
}

function esc(value) {
  return String(value == null ? '' : value).replace(/[&<>"']/g, c =>
    ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#039;'}[c]));
}

async function load() {
  const config = await api('/api/admin/config');
  document.getElementById('config').textContent = JSON.stringify(config, null, 2);

  const users = await api('/api/admin/users');
  document.getElementById('users').innerHTML = users.map(u =>
    `<div>${esc(u.id)} - ${esc(u.username)} - ${esc(u.nickname)}</div>`).join('');

  const groups = await api('/api/admin/groups');
  document.getElementById('groups').innerHTML = groups.map(g =>
    `<div>${esc(g.id)} - ${esc(g.name)} - ${g.memberCount}人 - 模式:${g.fanoutMode === 1 ? '写扩散' : '读扩散'} - 阈值:${g.fanoutThreshold}</div>`).join('');
}

load().catch(e => alert(e.message));
