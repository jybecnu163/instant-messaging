// ===== REST 封装：统一解析 ApiResult 并抛出业务错误 =====
/**
 * 调用后端 REST 接口，统一检查 ApiResult.code 并返回 data。
 */
async function api(path, options) {
    const config = Object.assign({}, options || {});
    const headers = Object.assign({}, config.headers || {});
    if (token) {
        headers['X-IM-Token'] = token;
    }
    config.headers = headers;
    const response = await fetch(path, config);
    const json = await response.json();
    if (json.code !== 0) {
        throw new Error(json.message || '请求失败');
    }
    return json.data;
}