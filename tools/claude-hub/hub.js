'use strict';
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { redact, createStore, cleanTasks, cleanTaskOp } = require('./state');
const { gitState } = require('./git');
const { banner } = require('./banner');

const dir = path.join(os.homedir(), '.crushlauncher', 'claude-hub');
const tokenFile = path.join(dir, 'token');
const port = Number(process.env.CLAUDE_HUB_PORT) || 47821;
const LOCAL = new Set(['127.0.0.1', '::1', '::ffff:127.0.0.1']);

fs.mkdirSync(dir, { recursive: true });
if (!fs.existsSync(tokenFile)) fs.writeFileSync(tokenFile, crypto.randomBytes(32).toString('hex'), { mode: 0o600 });
const token = Buffer.from(fs.readFileSync(tokenFile, 'utf8').trim());
// Second secret, for the hooks only: it never leaves this PC, unlike the TV's token.
const secretFile = path.join(dir, 'hook-secret');
try { fs.writeFileSync(secretFile, crypto.randomBytes(32).toString('hex'), { mode: 0o600, flag: 'wx' }); } catch { /* exists */ }
const secret = Buffer.from(fs.readFileSync(secretFile, 'utf8').trim());
let privacy = false;
try { privacy = JSON.parse(fs.readFileSync(path.join(dir, 'config.json'), 'utf8')).privacy === true; } catch (e) { if (e.code !== 'ENOENT') privacy = true; /* unreadable: show less, not more */ }

const store = createStore({ privacy });
const desktop = process.argv.includes('--desktop');
const withDesktop = desktop ? require('./desktop').desktopReader(os.homedir()) : snapshot => snapshot;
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
const STR = ['source', 'event', 'sid', 'project', 'title', 'tool', 'agentId', 'agentType', 'notifType', 'detail', 'requestKey'];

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
  if (ev.source != null && !['claude', 'codex', 't3', 'chatgpt'].includes(ev.source)) return null;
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
  if (ev.tool === 'AskUserQuestion') ev.preview = require('./decision').preview(o.preview);
  return ev;
}

// Runs only while the TV is polling, at most once a minute per session.
function refreshGit() {
  for (const t of store.gitDue(Date.now())) {
    gitState(t.cwd, t.pr).then((r) => { store.setGit(t.id, r); save(); }).catch(() => {});
  }
}

function same(value, want) {
  const given = Buffer.from(String(value || ''));
  return want.length > 0 && given.length === want.length && crypto.timingSafeEqual(given, want);
}
const authed = (req) => same((/^Bearer (.+)$/.exec(req.headers.authorization || '') || [])[1], token);
// Hooks and setup only: this PC, no browser (a page's request carries Origin or Sec-Fetch-*), and the hook secret.
const trusted = (req) => LOCAL.has(req.socket.remoteAddress) && !req.headers.origin && !req.headers['sec-fetch-site'] && same(req.headers['x-hub-secret'], secret);

const server = http.createServer(async (req, res) => {
  const end = (code, body) => { res.writeHead(code, body ? { 'Content-Type': 'application/json' } : {}); res.end(body); };
  const url = req.url.split('?')[0];
  if (req.method === 'POST' && url === '/event') {
    if (!trusted(req)) return end(403);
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
  } else if (req.method === 'POST' && url === '/shutdown') { // setup.js replaces a running hub
    if (!trusted(req)) return end(403);
    res.on('finish', () => process.exit(0));
    end(204);
  } else if (req.method === 'GET' && url === '/status') {
    if (!authed(req)) return end(401);
    const snapshot = store.snapshot(Date.now());
    let response;
    try { response = await withDesktop(snapshot); } catch { response = snapshot; }
    if (privacy && desktop) response = { ...response, sessions: response.sessions.map(redact) };
    end(200, JSON.stringify(response));
    refreshGit(); // the answer shows up on the next poll
  } else end(404);
});
server.on('error', (e) => { console.error(e.message); process.exit(1); }); // usually another hub already has the port
server.listen(port, '0.0.0.0', () => console.log(banner(port, desktop)));
