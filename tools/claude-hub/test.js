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
assert.strictEqual(one(st, T + 4).activity, 'Editing file');
assert.strictEqual(one(st, T + 4).runningAgents, 0);

// status words
const act = (e, tool) => { st.apply(ev(e, { tool }), T + 4); return one(st, T + 4).activity; };
assert.strictEqual(act('UserPromptSubmit'), 'Thinking…');
assert.strictEqual(act('PreToolUse', 'PowerShell'), 'Running command');
assert.strictEqual(act('PostToolUse', 'Bash'), 'Thinking…');
for (const [t, w] of [['Read', 'Reading file'], ['Glob', 'Searching'], ['WebSearch', 'Browsing the web'], ['Task', 'Delegating to subagent'],
  ['TodoWrite', 'Updating tasks'], ['mcp__ccd_turn__update_plan', 'Updating tasks'], ['mcp__srv__do-thing!', 'Using dothing'], ['Weird/Tool', 'Using WeirdTool']]) assert.strictEqual(act('PreToolUse', t), w);
assert.strictEqual(act('PreToolUse', 'mcp__s__' + 'x'.repeat(40)), 'Using ' + 'x'.repeat(24));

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

// tasks
const tk = (...a) => a.map((x) => ({ text: x[0], status: x[1] }));
const sts = (st) => one(st, T + 1).tasks.map((t) => t.status[0]).join('');
st = createStore();
st.apply(ev('PreToolUse', { tool: 'TodoWrite', tasks: tk(['a', 'done'], ['b', 'active'], ['c', 'pending'], ['d', 'pending']) }), T);
assert.strictEqual(sts(st), 'dapp');
st.apply(ev('PreToolUse', { taskOp: { advance: true } }), T); assert.strictEqual(sts(st), 'ddap');
st.apply(ev('PreToolUse', { taskOp: { done: [3] } }), T); assert.strictEqual(sts(st), 'dddp');
st.apply(ev('PreToolUse', { taskOp: { start: 4 } }), T); assert.strictEqual(sts(st), 'ddda');
st.apply(ev('PreToolUse', { taskOp: { advance: true } }), T); assert.strictEqual(sts(st), 'dddd');
st.apply(ev('PreToolUse', { taskOp: { add: 'e' } }), T); assert.strictEqual(sts(st), 'ddddp');
st.apply(ev('PreToolUse', { taskOp: { set: { n: 5, status: 'active' } } }), T); assert.strictEqual(sts(st), 'dddda');
// persists across turns, Stop and non-tool events; malformed ignored; empty replace clears
st.apply(ev('UserPromptSubmit'), T); st.apply(ev('Stop'), T);
st.apply(ev('PreToolUse', { tasks: 'junk', taskOp: { done: ['x', 99], start: 0 } }), T);
st.apply(ev('Notification', { tasks: tk(['z', 'done']) }), T);
assert.strictEqual(sts(st), 'dddda');
st.apply(ev('PreToolUse', { tasks: [] }), T); assert.strictEqual(one(st, T + 1).tasks.length, 0);
// cap and truncation
st.apply(ev('PreToolUse', { tasks: Array.from({ length: 12 }, () => ({ text: 'x'.repeat(100), status: 'pending' })).concat([{ text: 5, status: 'bad' }]) }), T);
assert.strictEqual(one(st, T + 1).tasks.length, 8);
assert.strictEqual(one(st, T + 1).tasks[0].text.length, 60);
st.apply(ev('SessionEnd'), T); assert.strictEqual(st.snapshot(T + 1).sessions.length, 0);

// hook.js: real payload shapes -> sanitized event (body captured by a tiny local server)
function hookBody(eventName, input) {
  return new Promise((resolve) => {
    const srv = http.createServer((rq, rs) => {
      let d = ''; rq.on('data', (c) => (d += c)); rq.on('end', () => { rs.writeHead(204); rs.end(); srv.close(); resolve(JSON.parse(d)); });
    }).listen(0, '127.0.0.1', () => {
      const p = spawn(process.execPath, [path.join(__dirname, 'hook.js'), eventName], { env: { ...process.env, CLAUDE_HUB_PORT: String(srv.address().port) }, stdio: ['pipe', 'ignore', 'ignore'] });
      p.stdin.end(JSON.stringify(input));
    });
  });
}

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
  const base = { session_id: 'sess1234', cwd: '/x/proj' };
  let b = await hookBody('PreToolUse', { ...base, tool_name: 'TodoWrite', tool_input: { file_path: '/secret', todos: [{ content: 'Do it', status: 'in_progress', activeForm: 'Doing' }, { content: 'Next', status: 'pending' }] } });
  assert.deepStrictEqual(b.tasks, tk(['Do it', 'active'], ['Next', 'pending']));
  assert.ok(!JSON.stringify(b).includes('secret') && !('activeForm' in b.tasks[0]));
  b = await hookBody('PreToolUse', { ...base, tool_name: 'mcp__ccd_turn__update_plan', tool_input: { items: [{ content: 'A', status: 'completed' }] } });
  assert.deepStrictEqual(b.tasks, tk(['A', 'done']));
  b = await hookBody('PreToolUse', { ...base, tool_name: 'mcp__ccd_turn__update_plan', tool_input: { advance: true, done: [1, 'x'], start: 2, command: 'rm -rf' } });
  assert.deepStrictEqual(b.taskOp, { advance: true, done: [1], start: 2 });
  assert.ok(!b.tasks && !JSON.stringify(b).includes('rm'));
  b = await hookBody('PostToolUse', { ...base, tool_name: 'mcp__ccd_turn__update_plan', tool_input: { advance: true } });
  assert.ok(!b.taskOp, 'partials only on PreToolUse');
  b = await hookBody('PreToolUse', { ...base, tool_name: 'TodoWrite', tool_input: { todos: 'bad' } });
  assert.ok(!b.tasks && !b.taskOp);
  b = await hookBody('PreToolUse', { ...base, tool_name: 'Bash', tool_input: { command: 'secret', todos: [{ content: 'x', status: 'pending' }] } });
  assert.ok(!b.tasks && !JSON.stringify(b).includes('secret'));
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
