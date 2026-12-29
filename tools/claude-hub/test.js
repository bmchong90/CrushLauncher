'use strict';
const assert = require('assert');
const http = require('http');
const fs = require('fs');
const os = require('os');
const net = require('net');
const path = require('path');
const { spawn } = require('child_process');
const { createStore, sessionKey } = require('./state');
const { mergeHooks } = require('./setup');
const { banner } = require('./banner');

for (const columns of [40, 52, 80, 120]) {
  const output = banner(47821, true, { isTTY: true, columns, hasColors: () => true });
  const plain = output.replace(/\x1b\[[\d;]*m/g, '');
  assert(plain.includes('Online') && plain.includes('T3 Code'));
  assert(plain.split('\n').every(line => line.length < columns));
  assert(plain.includes(columns >= 49 ? '█████' : 'AGENT HUB'));
}
assert(!banner(47821, false, { isTTY: false }).includes('\n'));

const ev = (event, o = {}) => ({ event, sid: 'abcdef123456', project: 'proj', bg: 0, ...o });
const T = 1e9;
const one = (st, now) => st.snapshot(now).sessions[0];

// git badge: PR state wins, then commits with no PR, then the PR seen earlier
const gitTests = (async () => {
  const { gitState } = require('./git');
  const fake = ({ branch = 'feat', ahead = '1', prs = {}, head = 'aaa' }) => async (cmd, args) => {
    if (cmd === 'gh') return prs[args[2]] ? JSON.stringify({ number: 7, state: 'OPEN', isDraft: false, headRefOid: 'aaa', ...prs[args[2]] }) : null;
    const a = args.slice(4).join(' ');
    if (a === 'branch --show-current') return branch;
    if (a === 'remote get-url origin') return 'git@github.com:o/r.git';
    if (a === 'rev-parse --abbrev-ref origin/HEAD') return 'origin/main';
    if (a === 'rev-parse HEAD') return head;
    return a.startsWith('rev-list') ? ahead : null;
  };
  const is = async (o, known, git) => assert.strictEqual((await gitState('x', known, fake(o))).git, git);
  await is({ branch: null }, null, null); // not a repo
  await is({ prs: { feat: {} } }, null, 'open');
  await is({ prs: { feat: { isDraft: true } } }, null, 'draft');
  await is({ prs: { feat: { state: 'CLOSED' } } }, null, 'closed');
  await is({ prs: { feat: { state: 'MERGED' } } }, null, 'merged');
  await is({ prs: { feat: { state: 'MERGED' } }, head: 'bbb' }, null, 'committed');
  await is({}, null, 'committed');
  await is({ branch: 'main', ahead: '0' }, null, null);
  await is({ branch: 'main', ahead: '0', prs: { 7: { state: 'MERGED' } } }, 7, 'merged');

  const g = createStore();
  g.apply(ev('UserPromptSubmit', { cwd: '/repo' }), T);
  assert.strictEqual(g.gitDue(T).length, 1);
  assert.strictEqual(g.gitDue(T + 1000).length, 0);
  g.apply(ev('Stop'), T + 2000);
  assert.strictEqual(g.gitDue(T + 2000).length, 1);
  g.setGit(one(g, T + 2000).id, { git: 'merged', pr: 7 });
  assert.strictEqual(one(g, T + 3000).git, 'merged');
  assert.ok(!JSON.stringify(g.snapshot(T + 3000)).includes('/repo'));
  const g2 = createStore();
  g2.load(g.dump(), T + 3000);
  assert.strictEqual(one(g2, T + 3000).git, 'merged');
})();

// needs_input -> PreToolUse -> working
let st = createStore();
st.apply(ev('SessionStart'), T);
st.apply(ev('PermissionRequest', { tool: 'Bash' }), T + 1);
assert.strictEqual(one(st, T + 2).state, 'needs_input');
assert.strictEqual(one(st, T + 2).activity, 'Permission: Bash');
st.apply(ev('PreToolUse', { tool: 'Edit' }), T + 3);
assert.strictEqual(one(st, T + 4).state, 'working');
assert.strictEqual(one(st, T + 4).source, 'claude');
assert.ok(!one(st, T + 4).id.includes('abcdef12'));
{
  const multi = createStore();
  for (const source of ['codex', 'claude', 't3']) multi.apply(ev('UserPromptSubmit', { source }), T);
  multi.apply(ev('PermissionRequest', { source: 'codex', sid: 'abcdef129999' }), T + 1);
  const saved = multi.dump();
  assert.strictEqual(new Set(saved.sessions.map(s => s.id)).size, 4);
  const restored = createStore();
  restored.load(saved, T + 2);
  restored.apply(ev('SessionEnd', { source: 'codex' }), T + 3);
  const records = restored.snapshot(T + 4).sessions;
  assert.deepStrictEqual(records.map(s => s.source).sort(), ['claude', 'codex', 't3']);
  assert.strictEqual(records[0].state, 'needs_input');
}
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
// background tasks: a Stop with bg still waiting sends no events, so it must not go stale; a plain working session does
const bgSt = createStore(); bgSt.apply(ev('Stop', { bg: 1 }), T);
assert.strictEqual(one(bgSt, T + 11 * 60000).state, 'working');
const plainSt = createStore(); plainSt.apply(ev('PreToolUse', { tool: 'Edit' }), T);
assert.strictEqual(one(plainSt, T + 11 * 60000).state, 'idle');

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

// titles: arrive late, change, never replaced by the project fallback, survive dump/load
st = createStore();
st.apply(ev('PreToolUse', { tool: 'Bash' }), T); assert.strictEqual(one(st, T + 1).title, 'proj');
st.apply(ev('Stop', { title: 'First title' }), T); assert.strictEqual(one(st, T + 1).title, 'First title');
st.apply(ev('PreToolUse', { tool: 'Bash', title: null }), T); assert.strictEqual(one(st, T + 1).title, 'First title');
st.apply(ev('UserPromptSubmit', { title: 'Renamed' }), T); assert.strictEqual(one(st, T + 1).title, 'Renamed');
const st4 = createStore(); st4.load(JSON.parse(JSON.stringify(st.dump())), T + 1); assert.strictEqual(one(st4, T + 1).title, 'Renamed');

// reordered events: a late PostToolUse full list must not revert a newer advance
st = createStore();
const L = tk(['a', 'active'], ['b', 'pending'], ['c', 'pending']);
st.apply(ev('PreToolUse', { tool: 'TodoWrite', tasks: L, ts: 1 }), T);
st.apply(ev('PostToolUse', { tool: 'TodoWrite', tasks: L, ts: 2 }), T);
st.apply(ev('PreToolUse', { taskOp: { advance: true }, ts: 10 }), T);
st.apply(ev('PostToolUse', { tool: 'TodoWrite', tasks: L, ts: 2 }), T); // stale, arrives last
assert.strictEqual(sts(st), 'dap');
// Post seeds a session that has no tasks yet (Pre was lost, e.g. hub restart)
st = createStore();
st.apply(ev('PostToolUse', { tool: 'TodoWrite', tasks: L }), T);
assert.strictEqual(sts(st), 'app');
// done session keeps tasks until SessionEnd; a new full list replaces
st.apply(ev('PreToolUse', { taskOp: { done: [1, 2, 3] } }), T); st.apply(ev('Stop'), T);
assert.strictEqual(one(st, T + 1).state, 'done'); assert.strictEqual(sts(st), 'ddd');
st.apply(ev('SessionStart'), T); st.apply(ev('UserPromptSubmit'), T); assert.strictEqual(sts(st), 'ddd');
st.apply(ev('PreToolUse', { tasks: tk(['n', 'active']) }), T); assert.strictEqual(sts(st), 'a');
// advance with nothing active starts the first pending; with nothing pending only completes
st = createStore();
st.apply(ev('PreToolUse', { tasks: tk(['a', 'done'], ['b', 'pending'], ['c', 'pending']) }), T);
st.apply(ev('PreToolUse', { taskOp: { advance: true } }), T); assert.strictEqual(sts(st), 'dap');
// partial op on an empty list is a no-op (not a crash)
st = createStore(); st.apply(ev('PreToolUse', { taskOp: { advance: true } }), T); assert.strictEqual(one(st, T + 1).tasks.length, 0);
// TaskCreate/TaskUpdate by string id (assumed "1","2",... in creation order)
st = createStore();
for (const x of ['x', 'y', 'z']) st.apply(ev('PreToolUse', { taskOp: { add: x } }), T);
st.apply(ev('PreToolUse', { taskOp: { set: { id: '2', status: 'active' } } }), T); assert.strictEqual(sts(st), 'pap');
st.apply(ev('PreToolUse', { taskOp: { set: { id: '99', status: 'done' } } }), T); assert.strictEqual(sts(st), 'pap');
st.apply(ev('PreToolUse', { taskOp: { remove: '1' } }), T); assert.strictEqual(sts(st), 'ap');
st.apply(ev('PreToolUse', { taskOp: { set: { id: '3', status: 'done' } } }), T); assert.strictEqual(sts(st), 'ad'); // ids stay stable after a removal
// dump/load round trip; old sessions dropped
const st2 = createStore(); st2.load(JSON.parse(JSON.stringify(st.dump())), T + 1);
assert.deepStrictEqual(one(st2, T + 1).tasks, one(st, T + 1).tasks);
st2.apply(ev('PreToolUse', { taskOp: { set: { id: '2', status: 'done' } } }), T + 2); assert.strictEqual(one(st2, T + 3).tasks[0].status, 'done');
const st3 = createStore(); st3.load(st.dump(), T + 7 * 3600 * 1000); assert.strictEqual(st3.snapshot(T + 7 * 3600 * 1000).sessions.length, 0);
createStore().load({ sessions: [null, { id: 5 }, { id: 'a', updatedAt: 'x' }] }, T);

// activity phrases
st = createStore();
const act2 = (tool, detail) => { st.apply(ev('PreToolUse', { tool, detail }), T + 4); return one(st, T + 4).activity; };
assert.strictEqual(act2('Read', 'a.kt'), 'Reading a.kt');
assert.strictEqual(act2('Edit', 'a.kt'), 'Editing a.kt');
assert.strictEqual(act2('Write', 'a.kt'), 'Writing a.kt');
assert.strictEqual(act2('Grep', 'foo'), 'Searching for "foo"');
assert.strictEqual(act2('Glob', '**/*.kt'), 'Finding files **/*.kt');
assert.strictEqual(act2('Bash', 'Run tests'), 'Running: Run tests');
assert.strictEqual(act2('Bash'), 'Running command');
assert.strictEqual(act2('WebFetch', 'example.com'), 'Fetching example.com');
assert.strictEqual(act2('WebSearch', 'kotlin'), 'Searching the web: kotlin');
assert.strictEqual(act2('Agent', 'Explore code'), 'Delegating: Explore code');
assert.strictEqual(act2('Agent'), 'Delegating to subagent');
assert.strictEqual(act2('TodoWrite', 'x'), 'Updating tasks');
assert.strictEqual(act2('Read', 'z'.repeat(80)).length, 60);
st.apply(ev('SubagentStart', { agentId: 'q', agentType: 'Explore' }), T + 4);
assert.strictEqual(one(st, T + 4).activity, 'Starting Explore agent');
st.apply(ev('SubagentStop', { agentId: 'q' }), T + 4);
assert.strictEqual(one(st, T + 4).activity, 'Thinking…');
st.apply(ev('SubagentStart', { agentId: 'r' }), T + 5);
st.apply(ev('Stop', { bg: 0 }), T + 6);
st.apply(ev('SubagentStop', { agentId: 'r' }), T + 7); // lands after Stop
assert.deepStrictEqual([one(st, T + 7).state, one(st, T + 7).activity], ['done', null]);
st.apply(ev('PostToolUse', { tool: 'Bash' }), T + 8); // late Post from the finished turn
assert.deepStrictEqual([one(st, T + 8).state, one(st, T + 8).activity, one(st, T + 8).elapsedMs], ['done', null, null]);
st.apply(ev('UserPromptSubmit'), T + 10); // turn timer
st.apply(ev('PreToolUse', { tool: 'Bash' }), T + 20);
assert.strictEqual(one(st, T + 95).elapsedMs, 85);
st.apply(ev('Stop', { bg: 0 }), T + 99);
assert.strictEqual(one(st, T + 99).elapsedMs, null);

// hook.js: real payload shapes -> sanitized event (body captured by a tiny local server)
function hookBody(eventName, input, source = 'claude', ...options) {
  return new Promise((resolve) => {
    const srv = http.createServer((rq, rs) => {
      let d = ''; rq.on('data', (c) => (d += c)); rq.on('end', () => { rs.writeHead(204); rs.end(); srv.close(); resolve(JSON.parse(d)); });
    }).listen(0, '127.0.0.1', () => {
      const p = spawn(process.execPath, [path.join(__dirname, 'hook.js'), eventName, source, ...options], { env: { ...process.env, CLAUDE_HUB_PORT: String(srv.address().port) }, stdio: ['pipe', 'ignore', 'ignore'] });
      p.stdin.end(JSON.stringify(input));
    });
  });
}

// Codex: v7 ids made in the same minute stay apart, Interrupt ends the turn and a late Post does not revive it
{
  const st = createStore(), cx = (event, sid, o = {}) => ev(event, { source: 'codex', sid, ...o });
  const A = '0193f1a2-0000-7abc-8def-aaaaaaaaaaaa', B = '0193f1a2-0001-7abc-8def-bbbbbbbbbbbb';
  st.apply(cx('UserPromptSubmit', A), T); st.apply(cx('UserPromptSubmit', B), T); st.apply(ev('SessionStart'), T);
  assert.deepStrictEqual(st.snapshot(T).sessions.map((s) => s.source).sort(), ['claude', 'codex', 'codex']);
  st.apply(cx('PreToolUse', A, { tool: 'apply_patch', detail: 'a.kt' }), T + 1);
  const a = () => st.snapshot(T + 9).sessions.find((s) => s.id === sessionKey({ source: 'codex', sid: A }));
  assert.strictEqual(a().activity, 'Editing a.kt');
  st.apply(cx('Interrupt', A), T + 2); st.apply(cx('PostToolUse', A), T + 3);
  assert.deepStrictEqual([a().state, a().elapsedMs], ['idle', null]);
  st.apply(cx('UserPromptSubmit', A), T + 4); st.apply(cx('PostToolUse', A), T + 5);
  assert.strictEqual(a().state, 'working');
  const again = createStore(); again.load(st.dump(), T + 6);
  assert.strictEqual(again.snapshot(T + 6).sessions.find((s) => s.id === sessionKey({ source: 'codex', sid: A })).source, 'codex');
  st.apply(cx('SessionEnd', B), T + 7);
  assert.strictEqual(st.snapshot(T + 7).sessions.length, 2);
}
// privacy: nothing but project and state is shown or saved
{
  const st = createStore({ privacy: true });
  st.apply(ev('SubagentStart', { title: 'LEAK', agentId: 'z', agentType: 'LEAK' }), T);
  st.apply(ev('PreToolUse', { title: 'LEAK', tool: 'Read', detail: 'LEAK', tasks: [{ text: 'LEAK', status: 'active' }] }), T);
  assert.ok(!JSON.stringify([st.snapshot(T), st.dump()]).includes('LEAK'));
  assert.deepStrictEqual([one(st, T).title, one(st, T).state, st.snapshot(T).allDone], ['proj', 'working', false]);
  st.apply(ev('PreToolUse', { tool: 'AskUserQuestion', preview: { question: 'LEAK' }, cwd: '/LEAK' }), T);
  assert.strictEqual(one(st, T).state, 'needs_input');
  assert.strictEqual(one(st, T).decision, undefined);
  assert.deepStrictEqual(st.gitDue(T), []);
  assert.ok(!JSON.stringify([st.snapshot(T), st.dump()]).includes('LEAK'));
}
{
  const st = createStore();
  st.load({ v: 1, sessions: [{ id: 'cx-aaaaaaaaaaaa', source: 'codex', state: 'working', updatedAt: T }] }, T);
  st.apply(ev('Stop', { source: 'codex', sid: '0193f1a2-0000-7abc-8def-aaaaaaaaaaaa' }), T + 1);
  assert.deepStrictEqual(st.snapshot(T + 1).sessions.map(s => s.state), ['done']);
}
// setup: other hooks survive, ours (old path too) are replaced not doubled, uninstall leaves the rest
{
  const cmd = (e) => 'node "C:/Users/a b/.crushlauncher/claude-hub/app/hook.js" ' + e;
  const mine = { matcher: 'Bash', hooks: [{ type: 'command', command: 'mine' }] };
  const old = { type: 'command', command: 'node C:\\r\\tools\\claude-hub\\hook.js Stop' };
  const cfg = { model: 'x', hooks: { Stop: [mine, { hooks: [old, { type: 'command', command: 'also mine' }] }], Notification: [{ hooks: [old] }] } };
  const next = mergeHooks(cfg, ['Stop'], cmd);
  assert.deepStrictEqual(next.hooks.Stop.map((g) => g.hooks.map((h) => h.command)), [['mine'], ['also mine'], [cmd('Stop')]]);
  assert.ok(!('Notification' in next.hooks) && next.model === 'x');
  assert.deepStrictEqual(mergeHooks(next, ['Stop'], cmd), next);
  assert.deepStrictEqual(mergeHooks(mergeHooks({ a: 1 }, ['Stop'], cmd), [], cmd), { a: 1 });
  assert.throws(() => mergeHooks([], ['Stop'], cmd)); assert.throws(() => mergeHooks({ hooks: { Stop: 1 } }, ['Stop'], cmd));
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
  const question = { ...base, tool_name: 'AskUserQuestion', tool_use_id: 'one',
    tool_input: { questions: [{ question: 'Which view?', options: [{label:'List',description:'private data'},{label:'Grid'}] }] } };
  const questionEvent = await hookBody('PreToolUse', question, 'claude', '--status-only', '--decision-preview');
  assert.deepStrictEqual(questionEvent.preview,{question:'Which view?', options:['List','Grid']});
  assert(!JSON.stringify(questionEvent).includes('private data'));
  assert(!(await hookBody('PreToolUse', question, 'claude', '--status-only')).preview);
  const pending = createStore();
  pending.apply(questionEvent,T);
  assert.equal(one(pending,T).state,'needs_input');
  assert.deepEqual(one(pending,T).decision.options,['List','Grid']);
  assert(!JSON.stringify(pending.dump()).includes('Which view'));
  pending.apply({...questionEvent,event:'PostToolUse',requestKey:'other'},T+1);
  assert.equal(one(pending,T+1).state,'needs_input');
  pending.apply({...questionEvent,event:'PostToolUse'},T+2);
  assert.equal(one(pending,T+2).state,'working');
  assert(!one(pending,T+2).decision);
  pending.apply({...questionEvent,tool:'ExitPlanMode', preview:null},T+3);
  assert.equal(one(pending,T+3).state,'needs_input');
  pending.apply({...questionEvent,event:'PostToolUseFailure',tool:'ExitPlanMode'},T+4);
  assert.equal(one(pending,T+4).state,'working');
  const {preview}=require('./decision');
  for(const label of ['Enter a password', 'C:/private', 'me@example.com', '123456', 'https://example.com']) {
    assert.equal(preview({question:'Pick one',options:['Good',label]}),null);
  }
  const minimal = await hookBody('PreToolUse', { ...base, session_title: 'private', tool_name: 'Bash',
    tool_input: {description: 'private', command: 'private'} }, 'claude', '--status-only');
  assert.equal(minimal.project, 'proj');
  assert.equal(minimal.tool, 'Bash');
  assert(!JSON.stringify(minimal).includes('private'));
  assert(!minimal.cwd && !minimal.tasks && !minimal.detail);
  for (const source of ['codex', 't3', 'chatgpt']) {
    const event = await hookBody('UserPromptSubmit', { ...base, prompt: 'private' }, source);
    assert.strictEqual(event.source, source);
    assert.ok(!JSON.stringify(event).includes('private'));
  }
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
  b = await hookBody('PreToolUse', { ...base, tool_name: 'TaskUpdate', tool_input: { taskId: '3', status: 'in_progress', secret: 'q' } });
  assert.deepStrictEqual(b.taskOp, { set: { id: '3', status: 'active' } }); assert.ok(!JSON.stringify(b).includes('"q"'));
  b = await hookBody('PreToolUse', { ...base, tool_name: 'TaskUpdate', tool_input: { taskId: 3, status: 'deleted' } });
  assert.deepStrictEqual(b.taskOp, { remove: '3' });
  // detail: sanitized per tool, nothing else from tool_input leaks
  const det = async (tool, inp) => (await hookBody('PreToolUse', { ...base, tool_name: tool, tool_input: inp }));
  b = await det('Read', { file_path: 'C:/a/b/secret.txt', offset: 5 }); assert.strictEqual(b.detail, 'secret.txt'); assert.ok(!JSON.stringify(b).includes('C:/a'));
  b = await det('Edit', { file_path: 'C:\\a\\b\\win.kt', old_string: 'LEAK', new_string: 'LEAK2' }); assert.strictEqual(b.detail, 'win.kt'); assert.ok(!JSON.stringify(b).includes('LEAK'));
  assert.strictEqual((await det('Write', { file_path: '/x/y/w.md', content: 'LEAK' })).detail, 'w.md');
  assert.strictEqual((await det('Grep', { pattern: 'p'.repeat(50), path: '/secret/dir' })).detail, 'p'.repeat(31) + '…');
  assert.strictEqual((await det('Glob', { pattern: '**/*.kt', path: '/secret' })).detail, '**/*.kt');
  assert.strictEqual((await det('LS', { path: '/a/b/dir/' })).detail, 'dir');
  b = await det('Bash', { command: 'curl SECRETCMD', description: 'Run unit tests' }); assert.strictEqual(b.detail, 'Run unit tests'); assert.ok(!JSON.stringify(b).includes('SECRETCMD'));
  b = await det('PowerShell', { command: 'rm SECRETCMD' }); assert.ok(!('detail' in b) && !JSON.stringify(b).includes('SECRETCMD'));
  b = await det('WebFetch', { url: 'https://example.com/private/path?q=tok', prompt: 'LEAK' }); assert.strictEqual(b.detail, 'example.com'); assert.ok(!JSON.stringify(b).includes('tok'));
  assert.strictEqual((await det('WebSearch', { query: 'q'.repeat(60) })).detail, 'q'.repeat(39) + '…');
  assert.strictEqual((await det('Agent', { description: 'Explore code', prompt: 'LEAK', subagent_type: 'Explore' })).detail, 'Explore code');
  assert.strictEqual((await det('Task', { subagent_type: 'Plan', prompt: 'LEAK' })).detail, 'Plan');
  assert.ok(!('detail' in (await det('mcp__s__t', { file_path: '/a/b.txt' }))));
  assert.strictEqual((await det('Bash', { description: 'a\nb\u0007c' })).detail, 'a b c');
  assert.ok(!('detail' in (await hookBody('PostToolUse', { ...base, tool_name: 'Read', tool_input: { file_path: '/a/b.txt' } }))));
  // Codex shapes
  const cdx = (tool, inp) => hookBody('PreToolUse', { ...base, tool_name: tool, tool_input: inp }, 'codex');
  b = await cdx('apply_patch', { command: '*** Begin Patch\n*** Update File: /secret/dir/Home.kt\n+LEAK' });
  assert.deepStrictEqual([b.source, b.detail], ['codex', 'Home.kt']); assert.ok(!/LEAK|secret/.test(JSON.stringify(b)));
  b = await cdx('Bash', { command: 'SECRETCMD' }); assert.ok(!('detail' in b) && !JSON.stringify(b).includes('SECRETCMD'));
  assert.deepStrictEqual((await cdx('update_plan', { explanation: 'LEAK', plan: [{ step: 'One', status: 'in_progress' }] })).tasks, tk(['One', 'active']));
  assert.strictEqual((await det('Read', {})).source, 'claude');
  // titles: from the transcript tail on Stop/SessionStart/UserPromptSubmit, newest wins, fallback to session_title, PreToolUse too (a restarted hub learns it at once), none on PostToolUse
  const tf = path.join(os.tmpdir(), 'hub-title-' + process.pid + '.jsonl');
  fs.writeFileSync(tf, JSON.stringify({ type: 'custom-title', customTitle: 'Old name' }) + '\n' + '{"type":"x","pad":"' + 'p'.repeat(70000) + '"}\n' + JSON.stringify({ type: 'custom-title', customTitle: 'New\u0007 name', sessionId: 's' }) + '\n{"type":"user"}\n');
  assert.strictEqual((await hookBody('Stop', { ...base, transcript_path: tf })).title, 'New  name');
  assert.strictEqual((await hookBody('SessionStart', { ...base, transcript_path: tf, session_title: 'Payload' })).title, 'New  name');
  assert.strictEqual((await hookBody('UserPromptSubmit', { ...base, transcript_path: '/nope', session_title: 'Payload' })).title, 'Payload');
  assert.strictEqual((await hookBody('PreToolUse', { ...base, transcript_path: tf, tool_name: 'Bash' })).title, 'New  name');
  assert.ok(!(await hookBody('PostToolUse', { ...base, transcript_path: tf, tool_name: 'Bash' })).title);
  fs.rmSync(tf);
  const port = await new Promise((r) => { const s = net.createServer().listen(0, () => { const p = s.address().port; s.close(() => r(p)); }); });
  const home = fs.mkdtempSync(path.join(os.tmpdir(), 'claude-hub-test-'));
  const hub = spawn(process.execPath, [path.join(__dirname, 'hub.js')], {
    env: { ...process.env, CLAUDE_HUB_PORT: String(port), HOME: home, USERPROFILE: home }, stdio: 'ignore' });
  try {
    const tokenFile = path.join(home, '.crushlauncher', 'claude-hub', 'token');
    for (let i = 0; i < 50; i++) {
      try { await req(port, 'GET', '/status', {}); break; } catch { await new Promise((r) => setTimeout(r, 100)); }
    }
    const secretHdr = { 'Content-Type': 'application/json', 'X-Hub-Secret': fs.readFileSync(path.join(home, '.crushlauncher', 'claude-hub', 'hook-secret'), 'utf8').trim() };
    const body = JSON.stringify({ event: 'UserPromptSubmit', sid: 'zzzzzzzz1', project: 'p', title: 't', bg: 0, ts: 1 });
    assert.strictEqual((await req(port, 'POST', '/event', secretHdr, body)).code, 204);
    // no secret, a wrong one, the TV's token, or a browser: refused
    for (const h of [{}, { 'X-Hub-Secret': 'x' }, { 'X-Hub-Secret': fs.readFileSync(tokenFile, 'utf8').trim() }, { ...secretHdr, Origin: 'https://evil.example' }, { ...secretHdr, 'Sec-Fetch-Site': 'cross-site' }]) {
      assert.strictEqual((await req(port, 'POST', '/event', h, body)).code, 403);
      assert.strictEqual((await req(port, 'POST', '/shutdown', h)).code, 403);
    }
    assert.strictEqual((await req(port, 'POST', '/event', secretHdr, '{"event":1}')).code, 400);
    assert.strictEqual((await req(port, 'GET', '/status', {})).code, 401);
    const token = fs.readFileSync(tokenFile, 'utf8').trim();
    const r = await req(port, 'GET', '/status', { Authorization: 'Bearer ' + token });
    assert.strictEqual(r.code, 200);
    assert.strictEqual(JSON.parse(r.body).sessions[0].state, 'working');
    assert.strictEqual((await req(port, 'GET', '/nope', {})).code, 404);
    // persistence: tasks survive a hub restart (state.json written after ~500 ms)
    const tokenHdr = { Authorization: 'Bearer ' + token };
    const post = (o) => req(port, 'POST', '/event', secretHdr, JSON.stringify({ sid: 'persist01', source: 't3', project: 'p', bg: 0, ts: Date.now(), ...o }));
    await post({ event: 'PreToolUse', tool: 'TodoWrite', tasks: tk(['a', 'active'], ['b', 'pending']) });
    await new Promise((r) => setTimeout(r, 900));
    hub.kill(); await new Promise((r) => hub.once('exit', r));
    assert.ok(fs.existsSync(path.join(home, '.crushlauncher', 'claude-hub', 'state.json')));
    const hub2 = spawn(process.execPath, [path.join(__dirname, 'hub.js')], { env: { ...process.env, CLAUDE_HUB_PORT: String(port), HOME: home, USERPROFILE: home }, stdio: 'ignore' });
    try {
      for (let i = 0; i < 50; i++) { try { await req(port, 'GET', '/status', {}); break; } catch { await new Promise((r) => setTimeout(r, 100)); } }
      await post({ event: 'PreToolUse', taskOp: { advance: true } });
      const s2 = JSON.parse((await req(port, 'GET', '/status', tokenHdr)).body).sessions.find((s) => s.source === 't3');
      assert.deepStrictEqual(s2.tasks, tk(['a', 'done'], ['b', 'active']));
      assert.strictEqual((await req(port, 'POST', '/shutdown', secretHdr)).code, 204);
      await new Promise((r) => (hub2.exitCode !== null ? r() : hub2.once('exit', r)));
      // nothing listening: several hooks at once start exactly one hub, each event arrives, and the session's keys are not passed on
      const env = { ...process.env, CLAUDE_HUB_PORT: String(port), HOME: home, USERPROFILE: home, SOME_API_KEY: 'LEAK' };
      const run = (sid, e = 'UserPromptSubmit') => new Promise((r) => { const p = spawn(process.execPath, [path.join(__dirname, 'hook.js'), e], { env, stdio: ['pipe', 'ignore', 'ignore'] }); p.once('exit', r); p.stdin.end(JSON.stringify({ session_id: sid, cwd: '/x/p' })); });
      await run('ended001', 'SessionEnd');
      await assert.rejects(req(port, 'GET', '/status', {})); // an ending session does not start it
      assert.deepStrictEqual(await Promise.all(['selfst01', 'selfst02', 'selfst03'].map((s) => run(s))), [0, 0, 0]);
      const ids = JSON.parse((await req(port, 'GET', '/status', tokenHdr)).body).sessions.map((s) => s.id);
      for (const s of ['selfst01', 'selfst02', 'selfst03']) assert.ok(ids.includes(sessionKey({ sid: s })), s);
      if (fs.existsSync('/proc')) {
        const hubs = fs.readdirSync('/proc').filter((p) => /^\d+$/.test(p)).filter((p) => { try { return fs.readFileSync(`/proc/${p}/environ`, 'utf8').split('\0').includes('HOME=' + home); } catch { return false; } });
        assert.strictEqual(hubs.length, 1);
        assert.ok(!fs.readFileSync(`/proc/${hubs[0]}/environ`, 'utf8').includes('LEAK'));
      }
    } finally { hub2.kill(); await req(port, 'POST', '/shutdown', secretHdr).catch(() => {}); await new Promise((r) => setTimeout(r, 200)); }
  } finally { hub.kill(); fs.rmSync(home, { recursive: true, force: true }); }
  await gitTests;
  console.log('PASS');
})().catch((e) => { console.error(e); process.exit(1); });
