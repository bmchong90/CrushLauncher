'use strict';
// Pure session state machine: no I/O, time is always passed in.
const AGENT_KEEP_MS = 10 * 1000;
const DROP_MS = 6 * 3600 * 1000;
const STALE_WORKING_MS = 10 * 60 * 1000;
const ORDER = { needs_input: 0, working: 1, done: 2, idle: 3 };
const INPUT_NOTIFS = new Set(['permission_prompt', 'agent_needs_input', 'elicitation_dialog', 'elicitation_url_dialog']);

const MAX_TASKS = 8;
const TASK_STATUS = new Set(['pending', 'active', 'done']);
const idx = (n) => Number.isInteger(n) && n >= 1 && n <= MAX_TASKS;

// Trust-boundary validators (used by hub.js): undefined = absent, null = malformed.
function cleanTasks(v) {
  if (v == null) return undefined;
  if (!Array.isArray(v)) return null;
  return v.slice(0, MAX_TASKS).filter((t) => t && typeof t.text === 'string' && TASK_STATUS.has(t.status))
    .map((t) => ({ text: t.text.slice(0, 60), status: t.status }));
}

function cleanTaskOp(v) {
  if (v == null) return undefined;
  if (typeof v !== 'object' || Array.isArray(v)) return null;
  const op = {};
  if (v.advance === true) op.advance = true;
  if (Array.isArray(v.done)) op.done = v.done.filter(idx).slice(0, MAX_TASKS);
  if (idx(v.start)) op.start = v.start;
  if (typeof v.add === 'string' && v.add) op.add = { text: v.add.slice(0, 60), status: TASK_STATUS.has(v.addStatus) ? v.addStatus : 'pending' };
  if (v.set && idx(v.set.n) && TASK_STATUS.has(v.set.status)) op.set = { n: v.set.n, status: v.set.status };
  return Object.keys(op).length ? op : null;
}

function applyTaskOp(tasks, op) {
  if (op.set) { const t = tasks[op.set.n - 1]; if (t) t.status = op.set.status; }
  if (op.add && tasks.length < MAX_TASKS) tasks.push({ ...op.add });
  if (op.advance) {
    const a = tasks.find((t) => t.status === 'active');
    if (a) a.status = 'done';
    const p = tasks.find((t) => t.status === 'pending');
    if (p) p.status = 'active';
  }
  for (const n of op.done || []) if (tasks[n - 1]) tasks[n - 1].status = 'done';
  if (op.start && tasks[op.start - 1]) tasks[op.start - 1].status = 'active';
}

const LABELS = [
  [/^(Bash|PowerShell)$/, 'Running command'], [/^Read$/, 'Reading file'],
  [/^(Edit|Write|MultiEdit|NotebookEdit)$/, 'Editing file'], [/^(Grep|Glob|LS)$/, 'Searching'],
  [/^(WebFetch|WebSearch)$/, 'Browsing the web'], [/^(Agent|Task)$/, 'Delegating to subagent'],
  [/^(TodoWrite|TaskCreate|TaskUpdate|mcp__ccd_turn__update_plan)$/, 'Updating tasks'],
];
// Generic label from the tool name only: never paths or inputs.
function activityFor(tool) {
  if (!tool) return 'Thinking…';
  const l = LABELS.find(([re]) => re.test(tool));
  if (l) return l[1];
  const m = /^mcp__[^_].*?__(.+)$/.exec(tool);
  return 'Using ' + (m ? m[1] : tool).replace(/[^A-Za-z0-9_]/g, '').slice(0, 24);
}

function createStore() {
  const sessions = new Map();

  function get(ev, now) {
    const id = String(ev.sid).slice(0, 8);
    let s = sessions.get(id);
    if (!s) {
      s = { id, title: ev.project || id, project: ev.project || null, state: 'idle', activity: null, agents: [], tasks: [], updatedAt: now };
      sessions.set(id, s);
    }
    return s;
  }

  function apply(ev, now) {
    if (!ev || !ev.sid || !ev.event) return;
    if (ev.event === 'SessionEnd') { sessions.delete(String(ev.sid).slice(0, 8)); return; }
    const s = get(ev, now);
    if (ev.project) s.project = ev.project;
    if (ev.title) s.title = ev.title;
    s.updatedAt = now;
    // Task lists persist across turns; only a full replace (even empty) or an op changes them.
    if (ev.event === 'PreToolUse' || ev.event === 'PostToolUse') {
      const full = cleanTasks(ev.tasks);
      const op = cleanTaskOp(ev.taskOp);
      if (full) s.tasks = full;
      else if (op) applyTaskOp(s.tasks, op);
    }
    switch (ev.event) {
      case 'SessionStart':
        s.state = 'idle'; s.activity = null; break;
      case 'UserPromptSubmit':
        s.state = 'working'; s.activity = 'Thinking…'; break;
      case 'PreToolUse':
        s.state = 'working'; s.activity = activityFor(ev.tool); break;
      case 'PermissionRequest':
        s.state = 'needs_input'; s.activity = 'Permission: ' + (ev.tool || 'needed'); break;
      case 'PostToolUse':
      case 'PostToolUseFailure':
      case 'PermissionDenied':
        // No hook fires when a prompt is answered; the tool finishing (or being denied) is the first sign.
        s.state = 'working'; s.activity = 'Thinking…'; break;
      case 'Notification':
        if (!INPUT_NOTIFS.has(ev.notifType) || s.state === 'needs_input') break; // keep PermissionRequest's tool name
        s.state = 'needs_input';
        s.activity = ev.notifType === 'permission_prompt' ? 'Permission: ' + (ev.tool || 'needed') : 'Waiting for input';
        break;
      case 'SubagentStart':
        s.agents.push({ id: ev.agentId || String(s.agents.length), type: ev.agentType || 'agent', status: 'running', finishedAt: null });
        break;
      case 'SubagentStop': {
        const a = s.agents.find((x) => x.id === ev.agentId && x.status === 'running');
        if (a) { a.status = 'done'; a.finishedAt = now; }
        break;
      }
      case 'Stop':
      case 'StopFailure':
        if (ev.bg > 0) { s.state = 'working'; s.activity = 'Background tasks'; }
        else { s.state = 'done'; s.activity = null; }
        for (const a of s.agents) if (a.status === 'running') { a.status = 'done'; a.finishedAt = now; }
        break;
    }
  }

  function snapshot(now) {
    const out = [];
    for (const [id, s] of sessions) {
      if (now - s.updatedAt > DROP_MS) { sessions.delete(id); continue; }
      s.agents = s.agents.filter((a) => a.status === 'running' || now - a.finishedAt <= AGENT_KEEP_MS);
      const stale = s.state === 'working' && now - s.updatedAt > STALE_WORKING_MS;
      out.push({
        id: s.id, title: s.title, project: s.project,
        state: stale ? 'idle' : s.state,
        activity: stale ? null : s.activity,
        tasks: s.tasks.map((t) => ({ text: t.text, status: t.status })),
        runningAgents: s.agents.filter((a) => a.status === 'running').length,
        agents: s.agents.map((a) => ({ id: a.id, type: a.type, status: a.status })),
        updatedAt: s.updatedAt,
      });
    }
    out.sort((a, b) => ORDER[a.state] - ORDER[b.state] || b.updatedAt - a.updatedAt);
    const allDone = out.every((s) => s.state !== 'needs_input' && s.state !== 'working' && !s.agents.some((a) => a.status === 'running'));
    return { sessions: out, allDone, serverTime: now };
  }

  return { apply, snapshot };
}

module.exports = { createStore, cleanTasks, cleanTaskOp };
