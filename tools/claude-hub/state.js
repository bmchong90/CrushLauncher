'use strict';
const { createHash } = require('node:crypto');
const { decision } = require('./decision');

// Keep the raw session identifier local. Prefixes alone collide for time-ordered IDs.
function sessionKey(ev) {
  return createHash('sha256').update(JSON.stringify([ev.source || 'claude', ev.sid])).digest('hex').slice(0, 32);
}

// Pure session state machine: no I/O, time is always passed in.
const AGENT_KEEP_MS = 10 * 1000;
const DROP_MS = 6 * 3600 * 1000;
const STALE_WORKING_MS = 10 * 60 * 1000;
const GIT_EVERY_MS = 60 * 1000;
const GIT = new Set(['merged', 'open', 'draft', 'closed', 'committed']);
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
  if (v.set && TASK_STATUS.has(v.set.status)) {
    if (idx(v.set.n)) op.set = { n: v.set.n, status: v.set.status };
    else if (typeof v.set.id === 'string' && v.set.id) op.set = { id: v.set.id.slice(0, 40), status: v.set.status };
  }
  if (typeof v.remove === 'string' && v.remove) op.remove = v.remove.slice(0, 40);
  return Object.keys(op).length ? op : null;
}

// s.tasks is the list, s.ids the parallel TaskCreate ids (assumed "1","2",... in creation order; unknown id = ignored).
function applyTaskOp(s, op) {
  const tasks = s.tasks;
  if (op.set) {
    const i = op.set.id ? s.ids.indexOf(op.set.id) : op.set.n - 1;
    if (tasks[i]) tasks[i].status = op.set.status;
  }
  if (op.remove) { const i = s.ids.indexOf(op.remove); if (i >= 0) { tasks.splice(i, 1); s.ids.splice(i, 1); } }
  if (op.add && tasks.length < MAX_TASKS) { tasks.push({ ...op.add }); s.ids[tasks.length - 1] = String(++s.created); }
  if (op.advance) {
    const a = tasks.find((t) => t.status === 'active');
    if (a) a.status = 'done';
    const p = tasks.find((t) => t.status === 'pending');
    if (p) p.status = 'active';
  }
  for (const n of op.done || []) if (tasks[n - 1]) tasks[n - 1].status = 'done';
  if (op.start && tasks[op.start - 1]) tasks[op.start - 1].status = 'active';
}

// [tool regex, with-detail phrase, bare phrase]; detail is already sanitized by hook.js (basename, pattern, description...).
const LABELS = [
  [/^(Bash|PowerShell)$/, (d) => 'Running: ' + d, 'Running command'],
  [/^(Read|NotebookRead)$/, (d) => 'Reading ' + d, 'Reading file'],
  [/^(Write)$/, (d) => 'Writing ' + d, 'Editing file'],
  [/^(Edit|MultiEdit|NotebookEdit|apply_patch)$/, (d) => 'Editing ' + d, 'Editing file'],
  [/^Grep$/, (d) => 'Searching for "' + d + '"', 'Searching'],
  [/^Glob$/, (d) => 'Finding files ' + d, 'Searching'],
  [/^LS$/, (d) => 'Listing ' + d, 'Searching'],
  [/^WebFetch$/, (d) => 'Fetching ' + d, 'Browsing the web'],
  [/^WebSearch$/, (d) => 'Searching the web: ' + d, 'Browsing the web'],
  [/^(Agent|Task|spawn_agent)$/, (d) => 'Delegating: ' + d, 'Delegating to subagent'],
  [/^(TodoWrite|TaskCreate|TaskUpdate|update_plan|mcp__ccd_turn__update_plan)$/, null, 'Updating tasks'],
];
const clipAct = (s) => (s.length > 60 ? s.slice(0, 59) + '…' : s);
function activityFor(tool, detail) {
  if (!tool) return 'Thinking…';
  const l = LABELS.find(([re]) => re.test(tool));
  if (l) return clipAct(detail && l[1] ? l[1](detail) : l[2]);
  const m = /^mcp__[^_].*?__(.+)$/.exec(tool);
  return 'Using ' + (m ? m[1] : tool).replace(/[^A-Za-z0-9_]/g, '').slice(0, 24);
}

// Codex ids are UUIDv7: the first 8 characters are only a coarse timestamp, so use the random tail instead.
const legacyIdFor = (ev) => (ev.source === 'codex' ? 'cx-' + String(ev.sid).slice(-12) : String(ev.sid).slice(0, 8));

// privacy: only project, state and timing are shown or saved.
function createStore({ privacy = false } = {}) {
  const sessions = new Map();

  function get(ev, now) {
    const id = sessionKey(ev);
    let s = sessions.get(id);
    if (!s) {
      s = { id, source: ev.source || 'claude', title: ev.project || 'Untitled session', project: ev.project || null, state: 'idle', activity: null, agents: [], tasks: [], ids: [], created: 0, updatedAt: now };
      sessions.set(id, s);
    }
    return s;
  }

  function apply(ev, now) {
    if (!ev || !ev.sid || !ev.event) return;
    if (ev.event === 'UserPromptSubmit' && ev.agentId) return; // a subagent's prompt is not a new turn
    // Migrate the short Claude and Codex keys used by the previous hook installer.
    if (!ev.source || ev.source === 'claude' || ev.source === 'codex') {
      const legacy = legacyIdFor(ev);
      const prev = sessions.get(legacy);
      if (prev && prev.source === (ev.source || 'claude')) {
        sessions.delete(legacy);
        prev.id = sessionKey(ev);
        if (!sessions.has(prev.id)) sessions.set(prev.id, prev);
      }
    }
    if (ev.event === 'SessionEnd') { sessions.delete(sessionKey(ev)); return; }
    const s = get(ev, now);
    if (ev.project) s.project = ev.project;
    if (ev.title) s.title = ev.title;
    if (!privacy && ev.cwd) s.cwd = ev.cwd;
    if (ev.event === 'Stop') s.gitAt = 0; // a finished turn may have committed or merged: look again now
    s.updatedAt = now;
    // Task lists persist across turns; only a full replace (even empty) or an op changes them.
    if (ev.event === 'PreToolUse' || ev.event === 'PostToolUse') {
      const full = cleanTasks(ev.tasks);
      const op = cleanTaskOp(ev.taskOp);
      // Hooks are separate processes, so a Post can land after a newer Pre (its full list would revert it):
      // Post only seeds a session that has no tasks yet.
      if (ev.event === 'PostToolUse' && s.tasks.length) { /* ignore */ }
      else if (full) { s.tasks = full; s.ids = full.map((_, i) => String(i + 1)); s.created = full.length; }
      else if (op) applyTaskOp(s, op);
    }
    // turn timer: starts when work begins from rest, ends with the turn
    const resting = s.state !== 'working' && s.state !== 'needs_input';
    const late = ev.event === 'PostToolUse' || ev.event === 'PostToolUseFailure' || ev.event === 'PermissionDenied';
    // Hooks are separate processes: a Post from the finished turn can land after Stop and must not revive it.
    if (late && (s.state === 'done' || s.interrupted)) return;
    if (ev.event === 'UserPromptSubmit' || ev.event === 'PreToolUse') s.interrupted = false;
    const question = ev.tool === 'AskUserQuestion' || ev.tool === 'ExitPlanMode';
    if (s.state === 'needs_input' && s.questionTool && (late || ev.event === 'PreToolUse')) {
      if (late && (s.requestKey && ev.requestKey ? s.requestKey !== ev.requestKey : ev.tool && s.questionTool !== ev.tool)) return;
      if (!late && !question) return;
    }
    if (ev.event === 'UserPromptSubmit' || (resting && ev.event === 'PreToolUse')) s.startedAt = now;
    switch (ev.event) {
      case 'SessionStart':
        s.state = 'idle'; s.activity = null; break;
      case 'UserPromptSubmit':
        s.state = 'working'; s.activity = 'Thinking…'; break;
      case 'PreToolUse':
        if (question) {
          s.questionTool = ev.tool;
          s.requestKey = ev.requestKey;
          s.decision = decision(ev.requestKey || now, ev.preview);
          s.state = 'needs_input';
          s.activity = ev.tool === 'ExitPlanMode' ? 'Review plan in Claude' : 'Reply in Claude';
          break;
        }
        s.state = 'working'; s.activity = activityFor(ev.tool, ev.detail); break;
      case 'PermissionRequest':
        if (s.questionTool && s.state === 'needs_input') break;
        s.decision = decision(ev.requestKey || now, ev.preview);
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
        s.activity = clipAct('Starting ' + (ev.agentType || 'agent') + ' agent');
        break;
      case 'SubagentStop': {
        const a = s.agents.find((x) => x.id === ev.agentId && x.status === 'running');
        if (a) { a.status = 'done'; a.finishedAt = now; }
        // Stop already closed the agents; a late SubagentStop must not put "Thinking…" on a finished session.
        if (s.state === 'working' && !s.agents.some((x) => x.status === 'running')) s.activity = 'Thinking…';
        break;
      }
      case 'Interrupt': // Codex only: the user stopped the turn
        s.state = 'idle'; s.activity = null; s.startedAt = null; s.interrupted = true;
        for (const a of s.agents) if (a.status === 'running') { a.status = 'done'; a.finishedAt = now; }
        break;
      case 'Stop':
      case 'StopFailure':
        if (ev.bg > 0) { s.state = 'working'; s.activity = 'Background tasks'; }
        else { s.state = 'done'; s.activity = null; s.startedAt = null; }
        for (const a of s.agents) if (a.status === 'running') { a.status = 'done'; a.finishedAt = now; }
        break;
    }
    if (s.state !== 'needs_input') {
      delete s.questionTool;
      delete s.requestKey;
      delete s.decision;
    }
  }


  function snapshot(now) {
    const out = [];
    for (const [id, s] of sessions) {
      if (now - s.updatedAt > DROP_MS) { sessions.delete(id); continue; }
      s.agents = s.agents.filter((a) => a.status === 'running' || now - a.finishedAt <= AGENT_KEEP_MS);
      const stale = s.state === 'working' && s.activity !== 'Background tasks' && now - s.updatedAt > STALE_WORKING_MS;
      out.push({
        id: s.id, source: s.source, title: s.title, project: s.project,
        state: stale ? 'idle' : s.state,
        ...(s.state === 'needs_input' && s.decision ? { decision: s.decision } : {}),
        activity: stale ? null : s.activity,
        elapsedMs: !stale && s.startedAt && (s.state === 'working' || s.state === 'needs_input') ? now - s.startedAt : null,
        tasks: s.tasks.map((t) => ({ text: t.text, status: t.status })),
        runningAgents: s.agents.filter((a) => a.status === 'running').length,
        agents: s.agents.map((a) => ({ id: a.id, type: a.type, status: a.status })),
        git: s.git || null,
        updatedAt: s.updatedAt,
      });
    }
    out.sort((a, b) => ORDER[a.state] - ORDER[b.state] || b.updatedAt - a.updatedAt);
    const allDone = out.every((s) => s.state !== 'needs_input' && s.state !== 'working' && !s.agents.some((a) => a.status === 'running'));
    return { sessions: privacy ? out.map(redact) : out, allDone, serverTime: now };
  }

  // Sessions whose git badge is older than a minute; marks them as being checked.
  function gitDue(now) {
    const due = [];
    for (const s of sessions.values()) {
      if (!s.cwd || now - (s.gitAt || 0) < GIT_EVERY_MS) continue;
      s.gitAt = now;
      due.push({ id: s.id, cwd: s.cwd, pr: s.pr || null });
    }
    return due;
  }
  function setGit(id, r) {
    const s = sessions.get(id);
    if (s) { s.git = r.git; s.pr = r.pr; }
  }

  // Persistence: only the fields the snapshot already shows (plus task ids).
  function dump() {
    return { v: 2, sessions: [...sessions.values()].map(s => privacy ? redact(s) : s).map((s) => ({ id: s.id, source: s.source, title: s.title, project: s.project, state: s.state, activity: s.activity,
      tasks: s.tasks, ids: s.ids, created: s.created, agents: s.agents, startedAt: s.startedAt, git: s.git, pr: s.pr, updatedAt: s.updatedAt })) };
  }
  function load(d, now) {
    if (!d || !Array.isArray(d.sessions)) return;
    for (const x of d.sessions) {
      if (!x || typeof x.id !== 'string' || !Number.isFinite(x.updatedAt) || now - x.updatedAt > DROP_MS) continue;
      const tasks = cleanTasks(x.tasks) || [];
      const ids = tasks.map((_, i) => (typeof (x.ids || [])[i] === 'string' ? x.ids[i] : String(i + 1)));
      sessions.set(x.id, { id: x.id, source: x.source || 'claude', title: String(x.title || x.id).slice(0, 120), project: typeof x.project === 'string' ? x.project.slice(0, 120) : null,
        state: x.state in ORDER ? x.state : 'idle', activity: typeof x.activity === 'string' ? x.activity.slice(0, 120) : null,
        git: GIT.has(x.git) ? x.git : null, pr: Number.isInteger(x.pr) ? x.pr : null,
        agents: [], tasks, ids, created: Number.isInteger(x.created) ? x.created : tasks.length,
        startedAt: Number.isFinite(x.startedAt) ? x.startedAt : null, updatedAt: x.updatedAt });
    }
  }

  return { apply, snapshot, dump, load, gitDue, setGit };
}

// Whitelist fields so new desktop and hook details cannot leak through privacy mode.
function redact(s) {
  return { id: s.id, source: s.source, title: s.project || s.source, project: s.project, state: s.state,
    elapsedMs: s.elapsedMs, startedAt: s.startedAt, updatedAt: s.updatedAt,
    activity: null, tasks: [], agents: [], runningAgents: 0 };
}

module.exports = { redact, createStore, cleanTasks, cleanTaskOp, sessionKey };
