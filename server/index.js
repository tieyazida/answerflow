const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = Number(process.env.HP_PORT || 3220);
const HOST = process.env.HP_HOST || '127.0.0.1';
const DATA_DIR = process.env.HP_DATA || '/opt/harness-personal/data';
const USERS_FILE = path.join(DATA_DIR, 'users.json');
const SECRET_FILE = path.join(DATA_DIR, 'secret.key');
const ISSUE_KEY = process.env.HP_ISSUE_KEY || '';
const ADMIN_KEY = process.env.HP_ADMIN_KEY || '';
const DEEPSEEK_KEY = process.env.HP_DEEPSEEK_KEY || '';
const DEEPSEEK_BASE = (process.env.HP_DEEPSEEK_BASE || 'https://api.deepseek.com').replace(/\/$/, '');

function ensure() { fs.mkdirSync(DATA_DIR, { recursive: true }); if (!fs.existsSync(USERS_FILE)) fs.writeFileSync(USERS_FILE, '{}', 'utf8'); }
function load() { try { ensure(); return JSON.parse(fs.readFileSync(USERS_FILE, 'utf8')) || {}; } catch (e) { return {}; } }
function save(all) { ensure(); fs.writeFileSync(USERS_FILE, JSON.stringify(all, null, 2), 'utf8'); }
function hashPw(pw, salt) { return crypto.scryptSync(String(pw), salt, 32).toString('hex'); }
function verifyPw(pw, rec) { if (!rec || !rec.salt || !rec.hash) return false; const a = Buffer.from(hashPw(pw, rec.salt), 'hex'), b = Buffer.from(rec.hash, 'hex'); return a.length === b.length && crypto.timingSafeEqual(a, b); }
function signToken(username, secret) { const p = Buffer.from(JSON.stringify({ u: username, exp: Date.now() + 30 * 24 * 3600 * 1000 })).toString('base64url'); return p + '.' + crypto.createHmac('sha256', secret).update(p).digest('base64url'); }
function verifyToken(token, secret) { if (typeof token !== 'string') return null; const i = token.indexOf('.'); if (i <= 0) return null; const p = token.slice(0, i), s = token.slice(i + 1); const expect = crypto.createHmac('sha256', secret).update(p).digest('base64url'); if (s.length !== expect.length || !crypto.timingSafeEqual(Buffer.from(s), Buffer.from(expect))) return null; try { const o = JSON.parse(Buffer.from(p, 'base64url').toString('utf8')); if (!o.exp || o.exp < Date.now()) return null; return o; } catch (e) { return null; } }
function weakPw(pw) { return !pw || String(pw).length < 6; }
function getSecret() { try { const s = fs.readFileSync(SECRET_FILE, 'utf8').trim(); if (s) return s; } catch (e) {} const s = crypto.randomBytes(32).toString('hex'); ensure(); fs.writeFileSync(SECRET_FILE, s, { mode: 0o600 }); return s; }
const SECRET_KEY = getSecret();

function send(res, status, obj) { const body = JSON.stringify(obj); res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Content-Length': Buffer.byteLength(body) }); res.end(body); }
function readBody(req) { return new Promise((resolve) => { let data = ''; req.on('data', (c) => { data += c; if (data.length > 8 * 1024 * 1024) data = data.slice(0, 8 * 1024 * 1024); }); req.on('end', () => { try { resolve(data ? JSON.parse(data) : {}); } catch (e) { resolve(null); } }); }); }
function auth(req) { const h = req.headers['authorization'] || ''; const t = h.startsWith('Bearer ') ? h.slice(7).trim() : ''; if (!t) return null; const o = verifyToken(t, SECRET_KEY); if (!o) return null; const all = load(); if (!all[o.u]) return null; return { user: o.u, all }; }

function callModel(body) {
  return new Promise((resolve, reject) => {
    const payload = JSON.stringify(body);
    const url = new URL(DEEPSEEK_BASE + '/chat/completions');
    const lib = url.protocol === 'https:' ? require('https') : require('http');
    const req = lib.request(url, { method: 'POST', headers: { 'Content-Type': 'application/json', 'Authorization': 'Bearer ' + DEEPSEEK_KEY, 'Content-Length': Buffer.byteLength(payload) }, timeout: 120000 }, (r) => {
      let data = ''; r.on('data', (c) => { data += c; });
      r.on('end', () => { if (r.statusCode >= 200 && r.statusCode < 300) { try { resolve(JSON.parse(data)); } catch (e) { reject(new Error('bad upstream json')); } } else reject(new Error('upstream HTTP ' + r.statusCode + ' ' + data.slice(0, 300))); });
    });
    req.on('timeout', () => req.destroy(new Error('upstream timeout'))); req.on('error', reject); req.end(payload);
  });
}

// 估算一次调用的扣费（元）：按上游 usage token 计费，简单固定单价
const PRICE_INPUT = 1 / 1000000;   // 1 元 / 百万 input token
const PRICE_OUTPUT = 2 / 1000000;  // 2 元 / 百万 output token
function costOf(usage) { const inTok = Number(usage && usage.prompt_tokens || 0), outTok = Number(usage && usage.completion_tokens || 0); return Math.round((inTok * PRICE_INPUT + outTok * PRICE_OUTPUT) * 10000) / 10000; }

const srv = http.createServer(async (req, res) => {
  const u = new URL(req.url, 'http://localhost');
  const p = u.pathname;
  try {
    if (p === '/api/health') return send(res, 200, { ok: true, name: 'harness-personal', time: Date.now() });
    const body = req.method === 'POST' ? await readBody(req) : {};
    if (body === null) return send(res, 400, { ok: false, error: 'bad json' });

    if (p === '/api/register' && req.method === 'POST') {
      const user = String(body.username || '').trim(), pw = String(body.password || '');
      if (!/^[A-Za-z0-9_.-]{3,32}$/.test(user)) return send(res, 400, { ok: false, error: '用户名需为3-32位字母数字_.-' });
      if (weakPw(pw)) return send(res, 400, { ok: false, error: '密码至少6位' });
      const all = load();
      if (all[user]) return send(res, 409, { ok: false, error: '用户名已存在' });
      const salt = crypto.randomBytes(16).toString('hex');
      all[user] = { salt, hash: hashPw(pw, salt), balance: 0, createdAt: Date.now() };
      save(all);
      return send(res, 200, { ok: true, username: user, token: signToken(user, SECRET_KEY) });
    }
    if (p === '/api/issue' && req.method === 'POST') {
      const key = String(body.key || '');
      if (!ISSUE_KEY || key !== ISSUE_KEY) return send(res, 403, { ok: false, error: '发放口令不正确' });
      const user = String(body.username || '').trim(), pw = String(body.password || '');
      if (!/^[A-Za-z0-9_.-]{3,32}$/.test(user)) return send(res, 400, { ok: false, error: '用户名需为3-32位字母数字_.-' });
      if (weakPw(pw)) return send(res, 400, { ok: false, error: '密码至少6位' });
      const all = load();
      const salt = crypto.randomBytes(16).toString('hex');
      const balance = body.balance !== undefined ? Number(body.balance) || 0 : 0;
      all[user] = { salt, hash: hashPw(pw, salt), balance, createdAt: Date.now() };
      save(all);
      return send(res, 200, { ok: true, username: user, balance });
    }
    if (p === '/api/login' && req.method === 'POST') {
      const user = String(body.username || '').trim(), pw = String(body.password || '');
      const all = load();
      if (!all[user] || !verifyPw(pw, all[user])) return send(res, 401, { ok: false, error: '用户名或密码错误' });
      return send(res, 200, { ok: true, username: user, token: signToken(user, SECRET_KEY) });
    }
    if (p === '/api/me' && req.method === 'GET') {
      const a = auth(req); if (!a) return send(res, 401, { ok: false, error: '未登录' });
      const rec = a.all[a.user];
      return send(res, 200, { ok: true, username: a.user, balance: Number(rec.balance || 0), createdAt: rec.createdAt });
    }
    if (p === '/api/change-password' && req.method === 'POST') {
      const a = auth(req); if (!a) return send(res, 401, { ok: false, error: '未登录' });
      const oldPw = String(body.oldPassword || ''), newPw = String(body.newPassword || '');
      if (weakPw(newPw)) return send(res, 400, { ok: false, error: '新密码至少6位' });
      if (!verifyPw(oldPw, a.all[a.user])) return send(res, 403, { ok: false, error: '原密码错误' });
      const salt = crypto.randomBytes(16).toString('hex');
      a.all[a.user].salt = salt; a.all[a.user].hash = hashPw(newPw, salt);
      save(a.all);
      return send(res, 200, { ok: true });
    }
    if (p === '/api/admin/balance' && req.method === 'POST') {
      const key = String(body.key || '');
      if (!ADMIN_KEY || key !== ADMIN_KEY) return send(res, 403, { ok: false, error: '管理员口令不正确' });
      const user = String(body.username || '').trim();
      const all = load();
      if (!all[user]) return send(res, 404, { ok: false, error: '用户不存在' });
      if (body.set !== undefined) all[user].balance = Math.max(0, Number(body.set) || 0);
      else all[user].balance = Math.max(0, Number(all[user].balance || 0) + (Number(body.add) || 0));
      save(all);
      return send(res, 200, { ok: true, username: user, balance: all[user].balance });
    }
    if (p === '/api/admin/users' && req.method === 'GET') {
      const key = u.searchParams.get('key') || '';
      if (!ADMIN_KEY || key !== ADMIN_KEY) return send(res, 403, { ok: false, error: '管理员口令不正确' });
      const all = load();
      const list = Object.keys(all).map((k) => ({ username: k, balance: Number(all[k].balance || 0), createdAt: all[k].createdAt }));
      return send(res, 200, { ok: true, users: list });
    }
    if (p === '/api/solve' && req.method === 'POST') {
      const a = auth(req); if (!a) return send(res, 401, { ok: false, error: '未登录' });
      const rec = a.all[a.user];
      const bal = Number(rec.balance || 0);
      if (bal <= 0) return send(res, 402, { ok: false, error: '余额不足，请联系管理员充值' });
      if (!DEEPSEEK_KEY) return send(res, 500, { ok: false, error: '服务器未配置模型密钥' });
      const b = body || {};
      const outBody = { model: b.model || 'deepseek-chat', messages: b.messages || [], temperature: typeof b.temperature === 'number' ? b.temperature : 0 };
      try {
        const resp = await callModel(outBody);
        // 重新加载用户数据并扣费（避免并发用旧引用覆盖）
        const all2 = load();
        if (all2[a.user]) {
          const cost = costOf(resp.usage);
          all2[a.user].balance = Math.max(0, Math.round((Number(all2[a.user].balance || 0) - cost) * 10000) / 10000);
          save(all2);
        }
        return send(res, 200, { ok: true, response: resp, balance: Number((load()[a.user] || {}).balance || 0) });
      } catch (e) {
        return send(res, 502, { ok: false, error: String(e && e.message || e) });
      }
    }
    send(res, 404, { ok: false, error: 'not found' });
  } catch (e) {
    send(res, 500, { ok: false, error: String(e && e.message || e) });
  }
});
srv.listen(PORT, HOST, () => console.log('harness-personal listening on ' + HOST + ':' + PORT));
