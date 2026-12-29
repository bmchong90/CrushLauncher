'use strict';
// Claude Code hook: forwards state-only events to the local hub. Never prints, never fails.
const http = require('http');
const path = require('path');
const fs = require('fs');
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
    const id = String(inp.taskId == null ? '' : inp.taskId).slice(0, 40);
    if (!id) return null;
    if (inp.status === 'deleted') return { taskOp: { remove: id } };
    return S[inp.status] ? { taskOp: { set: { id, status: S[inp.status] } } } : null;
  }
  return null;
}

// One short human-readable string per tool call, chosen by tool name; null = none. Never paths or raw commands.
const clip = (v, n) => {
  if (typeof v !== 'string') return null;
  const s = v.replace(/[\u0000-\u001f\u007f]/g, ' ').trim();
  return (s.length > n ? s.slice(0, n - 1) + '…' : s) || null; // ellipsis so a cut reads as a cut on the TV
};
const base = (v) => (typeof v === 'string' ? clip(v.replace(/\\/g, '/').replace(/\/+$/, '').split('/').pop(), 48) : null);
function detailFor(name, inp) {
  if (!inp || typeof inp !== 'object') return null;
  if (/^(Read|NotebookRead|Edit|MultiEdit|Write|NotebookEdit)$/.test(name)) return base(inp.file_path || inp.notebook_path);
  if (name === 'Grep') return clip(inp.pattern, 32);
  if (name === 'Glob') return clip(inp.pattern, 48);
  if (name === 'LS') return base(inp.path);
  if (name === 'Bash' || name === 'PowerShell') return clip(inp.description, 48);
  if (name === 'WebFetch') { try { return clip(new URL(String(inp.url)).hostname, 48); } catch { return null; } }
  if (name === 'WebSearch') return clip(inp.query, 40);
  if (name === 'Agent' || name === 'Task') return clip(inp.description, 48) || clip(inp.subagent_type, 48);
  return null;
}

// Current session title: newest custom-title/ai-title line in the last 64 KB of the transcript (only on a few events).
function transcriptTitle(file) {
  try {
    const fd = fs.openSync(file, 'r');
    try {
      const size = fs.fstatSync(fd).size, n = Math.min(size, 65536), buf = Buffer.alloc(n);
      fs.readSync(fd, buf, 0, n, size - n);
      const lines = buf.toString('utf8').split('\n');
      for (let j = lines.length - 1; j >= 0; j--) {
        if (!/"(custom|ai)-title"/.test(lines[j])) continue;
        try { const o = JSON.parse(lines[j]); const t = clip(o.customTitle || o.aiTitle, 60); if (t) return t; } catch { /* cut-off first line */ }
      }
    } finally { fs.closeSync(fd); }
  } catch { /* no transcript */ }
  return null;
}

process.on('uncaughtException', () => process.exit(0));
let raw = '';
process.stdin.on('data', (c) => { raw += c; });
process.stdin.on('end', () => {
  try {
    const i = JSON.parse(raw);
    const source = process.argv[3] || 'claude';
    const statusOnly = process.argv.includes('--status-only');
    const common = {
      source,
      event: process.argv[2],
      sid: i.session_id,
      project: i.cwd ? path.basename(String(i.cwd).replace(/\\/g, '/')) : null,
      tool: statusOnly && !/^(Read|Edit|Write|Grep|Glob|Bash|PowerShell|WebFetch|WebSearch|Agent|Task|TodoWrite|AskUserQuestion|ExitPlanMode)$/.test(i.tool_name) ? null : i.tool_name || null,
      agentId: i.agent_id || null,
      agentType: statusOnly ? null : i.agent_type || null,
      notifType: i.notification_type || null,
      bg: (i.background_tasks || []).length,
      ts: Date.now(),
    };
    if (i.tool_use_id) common.requestKey = i.tool_use_id;
    if (process.argv.includes('--decision-preview') && i.tool_name === 'AskUserQuestion' &&
        ['PreToolUse', 'PermissionRequest'].includes(common.event)) {
      common.preview = require('./decision').preview(i.tool_input?.questions?.[0]);
    }
    const body = JSON.stringify(statusOnly ? common : {
      ...common,
      cwd: typeof i.cwd === 'string' ? i.cwd : null, // for the hub's git badge; never sent to the TV
      title: (source === 'claude' && ['SessionStart', 'UserPromptSubmit', 'Stop', 'PreToolUse'].includes(process.argv[2]) && typeof i.transcript_path === 'string' && transcriptTitle(i.transcript_path)) || clip(i.session_title, 60),
      ...(process.argv[2] === 'PreToolUse' && detailFor(i.tool_name, i.tool_input) ? { detail: detailFor(i.tool_name, i.tool_input) } : {}),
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
