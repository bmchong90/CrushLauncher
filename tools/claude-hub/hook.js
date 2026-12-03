'use strict';
// Claude Code hook: forwards state-only events to the local hub. Never prints, never fails.
const http = require('http');
const path = require('path');
const port = Number(process.env.CLAUDE_HUB_PORT) || 47821;
const S = { pending: 'pending', in_progress: 'active', completed: 'done' };
const idx = (n) => Number.isInteger(n) && n >= 1 && n <= 8;
const text = (v) => (typeof v === 'string' && v.trim() ? v.trim().slice(0, 60) : null);

// Only task text/status ever leaves here; null = nothing to forward.
function taskPart(event, name, inp) {
  if (!inp || typeof inp !== 'object') return null;
  const list = (arr, key) => {
    if (!Array.isArray(arr)) return null;
    const out = arr.slice(0, 8).map((t) => (t && text(t[key]) && S[t.status] ? { text: text(t[key]), status: S[t.status] } : null)).filter(Boolean);
    return arr.length && !out.length ? null : out; // all malformed -> nothing; a real empty list clears
  };
  if (name === 'TodoWrite') { const t = list(inp.todos, 'content'); return t && { tasks: t }; }
  if (name === 'mcp__ccd_turn__update_plan') {
    const t = list(inp.items, 'content');
    if (t) return { tasks: t };
    if (event !== 'PreToolUse') return null; // partial ops are not idempotent: send once
    const op = {};
    if (inp.advance === true) op.advance = true;
    if (Array.isArray(inp.done)) op.done = inp.done.filter(idx).slice(0, 8);
    if (idx(inp.start)) op.start = inp.start;
    return Object.keys(op).length ? { taskOp: op } : null;
  }
  if (event !== 'PreToolUse') return null;
  if (name === 'TaskCreate') {
    const t = text(inp.subject) || text(inp.description);
    return t ? { taskOp: { add: t, addStatus: S[inp.status] || 'pending' } } : null;
  }
  if (name === 'TaskUpdate') {
    const n = Number(inp.taskId);
    return idx(n) && S[inp.status] ? { taskOp: { set: { n, status: S[inp.status] } } } : null;
  }
  return null;
}

process.on('uncaughtException', () => process.exit(0));
let raw = '';
process.stdin.on('data', (c) => { raw += c; });
process.stdin.on('end', () => {
  try {
    const i = JSON.parse(raw);
    const body = JSON.stringify({
      event: process.argv[2],
      sid: i.session_id,
      project: i.cwd ? path.basename(String(i.cwd).replace(/\\/g, '/')) : null,
      title: i.session_title || null,
      tool: i.tool_name || null,
      agentId: i.agent_id || null,
      agentType: i.agent_type || null,
      notifType: i.notification_type || null,
      bg: (i.background_tasks || []).length,
      ts: Date.now(),
      ...(taskPart(process.argv[2], i.tool_name, i.tool_input)),
    });
    const req = http.request({ host: '127.0.0.1', port, path: '/event', method: 'POST', timeout: 800,
      headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) } },
      (res) => { res.resume(); res.on('end', () => process.exit(0)); });
    req.on('timeout', () => { req.destroy(); process.exit(0); });
    req.on('error', () => process.exit(0));
    req.end(body);
  } catch { process.exit(0); }
});
process.stdin.on('error', () => process.exit(0));
