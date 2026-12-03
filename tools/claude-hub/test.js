'use strict';
const assert = require('assert');
const http = require('http');
const fs = require('fs');
const os = require('os');
const net = require('net');
const path = require('path');
const { spawn } = require('child_process');
const { createStore } = require('./state');

const ev = (event, o = {}) => ({ event, sid: 'abcdef123456', project: 'proj', bg: 0, ...o });
const T = 1e9;
const one = (st, now) => st.snapshot(now).sessions[0];

// needs_input -> PreToolUse -> working
let st = createStore();
st.apply(ev('SessionStart'), T);
st.apply(ev('PermissionRequest', { tool: 'Bash' }), T + 1);
assert.strictEqual(one(st, T + 2).state, 'needs_input');
assert.strictEqual(one(st, T + 2).activity, 'Permission: Bash');
st.apply(ev('PreToolUse', { tool: 'Edit' }), T + 3);
assert.strictEqual(one(st, T + 4).state, 'working');
assert.strictEqual(one(st, T + 4).id, 'abcdef12');

// approved prompt clears on PostToolUse; denied on PermissionDenied; notification keeps tool name
st.apply(ev('PermissionRequest', { tool: 'Bash' }), T + 4);
st.apply(ev('Notification', { notifType: 'permission_prompt' }), T + 4);
assert.strictEqual(one(st, T + 4).activity, 'Permission: Bash');
st.apply(ev('PostToolUse', { tool: 'Bash' }), T + 4);
assert.strictEqual(one(st, T + 4).state, 'working');
st.apply(ev('Notification', { notifType: 'elicitation_dialog' }), T + 4);
assert.strictEqual(one(st, T + 4).activity, 'Waiting for input');
st.apply(ev('PermissionDenied', { tool: 'Bash' }), T + 4);
assert.strictEqual(one(st, T + 4).state, 'working');
st.apply(ev('Notification', { notifType: 'idle_prompt' }), T + 4);
assert.strictEqual(one(st, T + 4).state, 'working');

// Stop bg 0 -> done; bg>0 -> working; allDone
st.apply(ev('Stop'), T + 5);
assert.strictEqual(one(st, T + 6).state, 'done');
assert.strictEqual(st.snapshot(T + 6).allDone, true);
st.apply(ev('Stop', { bg: 2 }), T + 7);
assert.strictEqual(one(st, T + 8).activity, 'Background tasks');
assert.strictEqual(st.snapshot(T + 8).allDone, false);
assert.strictEqual(createStore().snapshot(T).allDone, true);
st.apply(ev('UserPromptSubmit'), T + 9);
st.apply(ev('StopFailure'), T + 9);
assert.strictEqual(one(st, T + 9).state, 'done');

// subagent dropped 10s after finishing
st = createStore();
st.apply(ev('SubagentStart', { agentId: 'a1', agentType: 'x' }), T);
assert.strictEqual(st.snapshot(T).allDone, false);
st.apply(ev('SubagentStop', { agentId: 'a1' }), T + 1000);
assert.strictEqual(one(st, T + 5000).agents.length, 1);
assert.strictEqual(one(st, T + 12000).agents.length, 0);

// stale working -> idle; very old dropped
st = createStore();
st.apply(ev('UserPromptSubmit'), T);
assert.strictEqual(one(st, T + 11 * 60 * 1000).state, 'idle');
assert.strictEqual(st.snapshot(T + 7 * 3600 * 1000).sessions.length, 0);

// sort order
st = createStore();
st.apply(ev('SessionStart', { sid: 'idle0000' }), T);
st.apply(ev('Stop', { sid: 'done0000' }), T + 1);
st.apply(ev('UserPromptSubmit', { sid: 'work0000' }), T + 2);
st.apply(ev('PermissionRequest', { sid: 'need0000' }), T + 3);
assert.deepStrictEqual(st.snapshot(T + 4).sessions.map((s) => s.state), ['needs_input', 'working', 'done', 'idle']);

// integration
function req(port, method, p, headers, body) {
  return new Promise((resolve, reject) => {
    const r = http.request({ host: '127.0.0.1', port, path: p, method, headers }, (res) => {
      let d = ''; res.on('data', (c) => (d += c)); res.on('end', () => resolve({ code: res.statusCode, body: d }));
    });
    r.on('error', reject); r.end(body);
  });
}
(async () => {
  const port = await new Promise((r) => { const s = net.createServer().listen(0, () => { const p = s.address().port; s.close(() => r(p)); }); });
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'claude-hub-test-'));
  const hub = spawn(process.execPath, [path.join(__dirname, 'hub.js')], {
    env: { ...process.env, CLAUDE_HUB_PORT: String(port), HOME: home, USERPROFILE: home }, stdio: 'ignore' });
  try {
    const tokenFile = path.join(home, '.crushlauncher', 'claude-hub', 'token');
    for (let i = 0; i < 50; i++) {
      try { await req(port, 'GET', '/status', {}); break; } catch { await new Promise((r) => setTimeout(r, 100)); }
    }
    const body = JSON.stringify({ event: 'UserPromptSubmit', sid: 'zzzzzzzz1', project: 'p', title: 't', bg: 0, ts: 1 });
    assert.strictEqual((await req(port, 'POST', '/event', { 'Content-Type': 'application/json' }, body)).code, 204);
    assert.strictEqual((await req(port, 'POST', '/event', {}, '{"event":1}')).code, 400);
    assert.strictEqual((await req(port, 'GET', '/status', {})).code, 401);
    const token = fs.readFileSync(tokenFile, 'utf8').trim();
    const r = await req(port, 'GET', '/status', { Authorization: 'Bearer ' + token });
    assert.strictEqual(r.code, 200);
    assert.strictEqual(JSON.parse(r.body).sessions[0].state, 'working');
    assert.strictEqual((await req(port, 'GET', '/nope', {})).code, 404);
  } finally { hub.kill(); fs.rmSync(home, { recursive: true, force: true }); }
  console.log('PASS');
})().catch((e) => { console.error(e); process.exit(1); });
