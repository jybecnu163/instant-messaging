// ===== 外部商城前端：登录、商品/订单浏览、转 IM 客服会话 =====
let mallToken = null;
let mallUsername = '';
let currentPage = 'products';

function $(id) {
    return document.getElementById(id);
}

/**
 * 统一调用商城 REST 接口并解析 ApiResult。
 */
async function api(path, options) {
    const config = Object.assign({}, options || {});
    const headers = Object.assign({}, config.headers || {});
    if (mallToken) {
        headers['X-Mall-Token'] = mallToken;
    }
    config.headers = headers;
    const response = await fetch(path, config);
    const json = await response.json();
    if (json.code !== 0) {
        throw new Error(json.message || '请求失败');
    }
    return json.data;
}

async function login() {
    $('loginError').textContent = '';
    try {
        const username = $('loginUser').value.trim();
        const password = $('loginPass').value;
        const data = await api('/api/login?username=' + encodeURIComponent(username)
            + '&password=' + encodeURIComponent(password), {method: 'POST'});
        mallToken = data.token;
        mallUsername = data.nickname || data.username;
        $('currentUser').textContent = mallUsername;
        $('loginPanel').classList.add('hidden');
        $('app').classList.remove('hidden');
        await loadProducts();
    } catch (e) {
        $('loginError').textContent = e.message;
    }
}

function logout() {
    mallToken = null;
    mallUsername = '';
    closeChat();
    $('app').classList.add('hidden');
    $('loginPanel').classList.remove('hidden');
}

function showPage(name) {
    currentPage = name;
    ['products', 'product-detail', 'orders', 'order-detail'].forEach(page => {
        $('page-' + page).classList.add('hidden');
    });
    $('page-' + name).classList.remove('hidden');
    $('navProducts').classList.toggle('active', name === 'products' || name === 'product-detail');
    $('navOrders').classList.toggle('active', name === 'orders' || name === 'order-detail');
    if (name === 'products') {
        loadProducts();
    } else if (name === 'orders') {
        loadOrders();
    }
}

async function loadProducts() {
    const products = await api('/api/products?token=' + encodeURIComponent(mallToken));
    $('productList').innerHTML = products.map(p => `
        <div class="product-card">
            <div class="thumb">${p.emoji || '📦'}</div>
            <div class="name">${escapeHtml(p.name)}</div>
            <div class="category">${escapeHtml(p.category)}</div>
            <div class="price">¥${p.price}</div>
            <div class="actions">
                <button class="btn-secondary" onclick="showProductDetail('${p.id}')">查看详情</button>
                <button onclick="openImEntry('/api/products/${p.id}/im-entry', '售前客服')">转售前会话</button>
            </div>
        </div>`).join('');
}

async function showProductDetail(id) {
    const p = await api('/api/products/' + id + '?token=' + encodeURIComponent(mallToken));
    $('productDetail').innerHTML = `
        <h3>${p.emoji || '📦'} ${escapeHtml(p.name)}</h3>
        <div class="detail-row"><span>商品编号</span><span>${escapeHtml(p.id)}</span></div>
        <div class="detail-row"><span>分类</span><span>${escapeHtml(p.category)}</span></div>
        <div class="detail-row"><span>价格</span><span>¥${p.price}</span></div>
        <div class="detail-row"><span>描述</span><span>${escapeHtml(p.description)}</span></div>
        <button onclick="openImEntry('/api/products/${p.id}/im-entry', '售前客服')">转售前会话</button>`;
    showPage('product-detail');
}

async function loadOrders() {
    const orders = await api('/api/orders?token=' + encodeURIComponent(mallToken));
    $('orderList').innerHTML = orders.map(o => `
        <tr>
            <td>${escapeHtml(o.orderNo)}</td>
            <td>${escapeHtml(o.productName)}</td>
            <td>¥${o.amount}</td>
            <td><span class="status-tag">${escapeHtml(o.status)}</span></td>
            <td>${escapeHtml(o.createdAt)}</td>
            <td>
                <button class="btn-secondary" onclick="showOrderDetail('${o.id}')">详情</button>
                <button onclick="openImEntry('/api/orders/${o.id}/im-entry', '售后客服')">转售后会话</button>
            </td>
        </tr>`).join('');
}

async function showOrderDetail(id) {
    const o = await api('/api/orders/' + id + '?token=' + encodeURIComponent(mallToken));
    $('orderDetail').innerHTML = `
        <h3>订单 ${escapeHtml(o.orderNo)}</h3>
        <div class="detail-row"><span>商品</span><span>${escapeHtml(o.productName)}</span></div>
        <div class="detail-row"><span>金额</span><span>¥${o.amount}</span></div>
        <div class="detail-row"><span>状态</span><span>${escapeHtml(o.status)}</span></div>
        <div class="detail-row"><span>下单时间</span><span>${escapeHtml(o.createdAt)}</span></div>
        <button onclick="openImEntry('/api/orders/${o.id}/im-entry', '售后客服')">转售后会话</button>`;
    showPage('order-detail');
}

/**
 * 打开 IM 客服弹窗：先向商城后端申请 ticket，再用 iframe 加载 IM 嵌入模式。
 */
async function openImEntry(entryPath, title) {
    try {
        const data = await api(entryPath + '?token=' + encodeURIComponent(mallToken));
        $('chatTitle').textContent = title + ' · 专属会话';
        $('chatFrame').src = data.url;
        $('chatModal').classList.remove('hidden');
    } catch (e) {
        alert('打开客服会话失败：' + e.message);
    }
}

function closeChat() {
    $('chatModal').classList.add('hidden');
    $('chatFrame').src = 'about:blank';
}

function escapeHtml(value) {
    return String(value == null ? '' : value)
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&#039;');
}

// IM 嵌入页关闭时通知父页面
window.addEventListener('message', event => {
    if (event.data && event.data.type === 'IM_CLOSE') {
        closeChat();
    }
});
