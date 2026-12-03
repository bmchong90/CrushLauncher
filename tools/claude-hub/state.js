'use strict';
// Pure session state machine: no I/O, time is always passed in.
const AGENT_KEEP_MS = 10 * 1000;
const DROP_MS = 6 * 3600 * 1000;
const STALE_WORKING_MS = 10 * 60 * 1000;
const ORDER = { needs_input: 0, working: 1, done: 2, idle: 3 };
const INPUT_NOTIFS = new Set(['permission_prompt', 'agent_needs_input', 'elicitation_dialog', 'elicitation_url_dialog']);

function createStore() {
  const sessions = new Map();

  function get(ev, now) {
    const id = String(ev.sid).slice(0, 8);
    let s = sessions.get(id);
    if (!s) {
      s = { id, title: ev.project || id, project: ev.project || null, state: 'idle', activity: null, agents: [], updatedAt: now };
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
    switch (ev.event) {
      case 'SessionStart':
        s.state = 'idle'; s.activity = null; break;
      case 'UserPromptSubmit':
        s.state = 'working'; s.activity = null; break;
      case 'PreToolUse':
        s.state = 'working'; s.activity = ev.tool || null; break;
      case 'PermissionRequest':
        s.state = 'needs_input'; s.activity = 'Permission: ' + (ev.tool || 'needed'); break;
      case 'PostToolUse':
      case 'PostToolUseFailure':
      case 'PermissionDenied':
        // No hook fires when a prompt is answered; the tool finishing (or being denied) is the first sign.
        s.state = 'working'; s.activity = null; break;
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

module.exports = { createStore };
