'use strict';
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { createStore, cleanTasks, cleanTaskOp } = require('./state');
const { gitState } = require('./git');

const dir = path.join(os.homedir(), '.crushlauncher', 'claude-hub');
const tokenFile = path.join(dir, 'token');
const port = Number(process.env.CLAUDE_HUB_PORT) || 47821;
const LOCAL = new Set(['127.0.0.1', '::1', '::ffff:127.0.0.1']);

fs.mkdirSync(dir, { recursive: true });
if (!fs.existsSync(tokenFile)) fs.writeFileSync(tokenFile, crypto.randomBytes(32).toString('hex'), { mode: 0o600 });
const token = Buffer.from(fs.readFileSync(tokenFile, 'utf8').trim());

const store = createStore();
const stateFile = path.join(dir, 'state.json');
try { store.load(JSON.parse(fs.readFileSync(stateFile, 'utf8')), Date.now()); } catch { /* none or corrupt: start empty */ }
let saveTimer = null;
function save() { // debounced, atomic (tmp + rename)
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    try { fs.writeFileSync(stateFile + '.tmp', JSON.stringify(store.dump())); fs.renameSync(stateFile + '.tmp', stateFile); } catch { /* best effort */ }
  }, 500);
}
const STR = ['event', 'sid', 'project', 'title', 'tool', 'agentId', 'agentType', 'notifType', 'detail'];

function clean(o) {
  if (!o || typeof o !== 'object') return null;
  const ev = {};
  for (const k of STR) {
    const v = o[k];
    if (v == null) { ev[k] = null; continue; }
    if (typeof v !== 'string') return null;
    ev[k] = v.replace(/[\u0000-\u001f\u007f]/g, ' ').slice(0, k === 'detail' ? 48 : 120);
  }
  if (!ev.event || !ev.sid) return null;
  for (const k of ['bg', 'ts']) {
    if (o[k] != null && (typeof o[k] !== 'number' || !isFinite(o[k]))) return null;
  }
  ev.tasks = cleanTasks(o.tasks);
  ev.taskOp = cleanTaskOp(o.taskOp);
  if (ev.tasks === null || ev.taskOp === null) return null;
  // local drive or POSIX path only: a UNC path would make git reach out over the network
  ev.cwd = typeof o.cwd === 'string' && o.cwd.length <= 1024 && path.isAbsolute(o.cwd) && !/^[\\/]{2}/.test(o.cwd) ? o.cwd : null;
  ev.bg = o.bg || 0;
  ev.ts = o.ts || 0;
  return ev;
}

// Runs only while the TV is polling, at most once a minute per session.
function refreshGit() {
  for (const t of store.gitDue(Date.now())) {
    gitState(t.cwd, t.pr).then((r) => { store.setGit(t.id, r); save(); }).catch(() => {});
  }
}

function authed(req) {
  const m = /^Bearer (.+)$/.exec(req.headers.authorization || '');
  if (!m) return false;
  const given = Buffer.from(m[1]);
  return given.length === token.length && crypto.timingSafeEqual(given, token);
}

http.createServer((req, res) => {
  const end = (code, body) => { res.writeHead(code, body ? { 'Content-Type': 'application/json' } : {}); res.end(body); };
  const url = req.url.split('?')[0];
  if (req.method === 'POST' && url === '/event') {
    if (!LOCAL.has(req.socket.remoteAddress)) return end(403);
    let size = 0; const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > 16384) { end(413); req.destroy(); return; }
      chunks.push(c);
    });
    req.on('end', () => {
      if (res.writableEnded) return;
      let ev;
      try { ev = clean(JSON.parse(Buffer.concat(chunks).toString('utf8'))); } catch { ev = null; }
      if (!ev) return end(400);
      store.apply(ev, Date.now());
      save();
      end(204);
    });
  } else if (req.method === 'GET' && url === '/status') {
    if (!authed(req)) return end(401);
    end(200, JSON.stringify(store.snapshot(Date.now())));
    refreshGit(); // the answer shows up on the next poll
  } else end(404);
}).listen(port, '0.0.0.0', () => console.log('claude-hub listening on port ' + port));
