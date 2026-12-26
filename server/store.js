const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const DATA_DIR = process.env.HP_DATA || '/opt/harness-personal/data';
const USERS_FILE = path.join(DATA_DIR, 'users.json');
const TOKEN_TTL_MS = 30 * 24 * 3600 * 1000;

function ensure() { fs.mkdirSync(DATA_DIR, { recursive: true }); if (!fs.existsSync(USERS_FILE)) fs.writeFileSync(USERS_FILE, '{}', 'utf8'); }
function load() { try { ensure(); return JSON.parse(fs.readFileSync(USERS_FILE, 'utf8')) || {}; } catch (e) { return {}; } }
function save(all) { ensure(); fs.writeFileSync(USERS_FILE, JSON.stringify(all, null, 2), 'utf8'); }
function hashPw(pw, salt) { return crypto.scryptSync(String(pw), salt, 32).toString('hex'); }
function verifyPw(pw, rec) {
  if (!rec || !rec.salt || !rec.hash) return false;
  const h = hashPw(pw, rec.salt);
  const a = Buffer.from(h, 'hex'), b = Buffer.from(rec.hash, 'hex');
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}
function signToken(username, secret) {
  const payload = JSON.stringify({ u: username, exp: Date.now() + TOKEN_TTL_MS });
  const p = Buffer.from(payload).toString('base64url');
  const s = crypto.createHmac('sha256', secret).update(p).digest('base64url');
  return p + '.' + s;
}
function verifyToken(token, secret) {
  if (typeof token !== 'string') return null;
  const i = token.indexOf('.');
  if (i <= 0) return null;
  const p = token.slice(0, i), s = token.slice(i + 1);
  const expect = crypto.createHmac('sha256', secret).update(p).digest('base64url');
  if (s.length !== expect.length || !crypto.timingSafeEqual(Buffer.from(s), Buffer.from(expect))) return null;
  try { const o = JSON.parse(Buffer.from(p, 'base64url').toString('utf8')); if (!o.exp || o.exp < Date.now()) return null; return o; } catch (e) { return null; }
}
function weakPw(pw) { return !pw || String(pw).length < 6; }

module.exports = { crypto, fs, path, DATA_DIR, USERS_FILE, load, save, hashPw, verifyPw, signToken, verifyToken, weakPw };
