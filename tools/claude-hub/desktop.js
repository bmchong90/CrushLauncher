'use strict';
// Opt-in local desktop sources. Only lifecycle data and filtered decision fields leave this reader.
const fs = require('node:fs');
const path = require('node:path');
const { Worker, parentPort, workerData } = require('node:worker_threads');
const { sessionKey } = require('./state');
const { decision } = require('./decision');

const HOLD = 12_000;
const QUIET = 10 * 60_000;
const TAIL = 8 * 1024 * 1024;
const HEADER = /^\{"timestamp":"([^"]+)",(?:"ordinal":\d+,)?"type":"(event_msg|response_item)","payload":\{"type":"([a-z_]+)"/;
const START = new Set(['task_started', 'turn_started']);
const END = new Set(['task_complete', 'turn_complete', 'turn_aborted', 'task_aborted']);

function query(file, sql, ...args) {
  const { DatabaseSync } = require('node:sqlite');
  const db = new DatabaseSync(file, { readOnly: true });
  try { return db.prepare(sql).all(...args); } finally { db.close(); }
}

function session(source, sid, folder, state, startedAt, updatedAt, activity, now) {
  const project = path.basename((folder || '').replace(/\\/g, '/')).replace(/[\x00-\x1f\x7f]/g, '').slice(0, 60);
  return { id: sessionKey({ source, sid }), source, project, title: project || 'Workspace', state,
    elapsedMs: state === 'done' ? null : Math.max(0, now - startedAt), updatedAt, activity,
    agents: [], runningAgents: 0, tasks: [], git: null };
}

// A long tool response can displace the turn boundary from the tail, particularly
// after restarting the hub. Scan preceding blocks once, newest boundary first.
function findBoundary(file, before, completeThrough) {
  const fd = fs.openSync(file, 'r');
  const buf = Buffer.alloc(TAIL + 257);
  try {
    while (before > 0) {
      const from = Math.max(0, before - TAIL);
      const length = Math.min(before + 256, completeThrough) - from;
      if (fs.readSync(fd, buf, 0, length, from) !== length) return null;
      let end = Math.min(length, before - from);
      while (end > 0) {
        const offset = buf.lastIndexOf(10, end - 1) + 1;
        if (offset === 0 && from > 0) break;
        const m = HEADER.exec(buf.toString('utf8', offset, Math.min(length, offset + 256)));
        if (m && m[2] === 'event_msg' && (START.has(m[3]) || END.has(m[3]))) {
          const time = Date.parse(m[1]);
          if (Number.isFinite(time)) return START.has(m[3]) ? { start: time } : { end: time };
        }
        end = offset - 1;
      }
      before = from;
    }
  } finally { fs.closeSync(fd); }
  return null;
}

// Async Codex calls return "accepted" as soon as the prompt is displayed. The
// actual answer is a separate structured message, sometimes many tools later.
function trackQuestion(pending, type, buf, start, end) {
  if (end - start > 128 * 1024) return;
  if (type !== 'function_call' && (!pending.size || !['function_call_output', 'message'].includes(type))) return;
  const prefix = buf.toString('utf8', start, Math.min(end, start + 4096));
  if (type === 'function_call' && !/"name"\s*:\s*"request_user_input(?:_async)?"/.test(prefix)) return;
  if (type === 'message' && !prefix.includes('<send_user_message_question_reply>')) return;
  try {
    const p = JSON.parse(buf.toString('utf8', start, end)).payload;
    if (type === 'function_call' && ['request_user_input', 'request_user_input_async'].includes(p.name)) {
      if (typeof p.call_id !== 'string' || !p.call_id || p.call_id.length > 200) return;
      const args = typeof p.arguments === 'string' ? JSON.parse(p.arguments) : p.arguments;
      if (!args?.questions?.length) return;
      pending.set(p.call_id, { async: p.name.endsWith('_async'), decision: decision(p.call_id, args.questions[0]) });
    } else if (type === 'function_call_output' && pending.has(p.call_id)) {
      if (!pending.get(p.call_id).async || !/^\s*\{\s*"accepted"\s*:\s*true\s*\}\s*$/.test(p.output)) pending.delete(p.call_id);
    } else if (type === 'message' && p.role === 'user') {
      for (const part of p.content || []) {
        const match = part.type === 'input_text' && part.text?.trim().match(/^<send_user_message_question_reply>([\s\S]*)<\/send_user_message_question_reply>$/);
        if (!match) continue;
        for (const reply of JSON.parse(match[1])) {
          const [tool, id] = JSON.parse(reply.questionItemId);
          if (tool === 'request_user_input_async') pending.delete(id);
        }
      }
    }
  } catch { /* A malformed or unrelated item cannot close a pending request. */ }
}

// Parse event headers and selected decision records from complete JSONL lines.
function readTurn(file, previous, stat) {
  const old = previous && previous.ino === stat.ino && previous.offset <= stat.size ? previous : null;
  const from = Math.max(old?.offset || 0, stat.size - TAIL);
  const skipped = from > (old?.offset || 0);
  const next = { ...(skipped ? null : old), ino: stat.ino, offset: from, pending: new Map(old?.pending) };
  if (from === stat.size) return next;
  const buf = Buffer.alloc(stat.size - from);
  const fd = fs.openSync(file, 'r');
  let n;
  try { n = fs.readSync(fd, buf, 0, buf.length, from); } finally { fs.closeSync(fd); }
  let start = 0;
  for (let end; (end = buf.indexOf(10, start)) >= 0 && end < n; start = end + 1) {
    next.offset = from + end + 1;
    if (!start && skipped) continue;
    const line = buf.toString('utf8', start, Math.min(end, start + 256));
    const match = HEADER.exec(line);
    if (!match) continue;
    const [, stamp, kind, type] = match;
    const time = Date.parse(stamp);
    if (!Number.isFinite(time)) continue;
    next.latest = time;
    if (kind === 'event_msg') {
      if (START.has(type)) {
        next.pending.clear();
        next.start = time; next.end = null; next.activity = null;
      } else if (END.has(type)) {
        next.pending.clear();
        next.end = time; next.activity = null;
      }
    } else if (!next.end) {
      trackQuestion(next.pending, type, buf, start, end);
      if (type === 'function_call' || type === 'custom_tool_call') next.activity = 'Using a tool';
      else if (type === 'web_search_call') next.activity = 'Searching the web';
      else if (type === 'reasoning' || type.endsWith('_output')) next.activity = null;
    }
  }
  if (skipped && !next.start && !next.end && next.offset > from) {
    Object.assign(next, findBoundary(file, from, next.offset));
    next.latest ??= next.end || next.start;
  }
  return next;
}

function t3ThreadIds(home) {
  try {
    const links = query(path.join(home, '.t3', 'userdata', 'statev2.sqlite'), `
      SELECT p.thread_id, json_extract(p.payload_json, '$.nativeThreadRef.nativeId') AS native_id
      FROM orchestration_v2_projection_provider_threads p
      JOIN orchestration_v2_projection_threads t USING(thread_id)
      WHERE p.provider='codex' AND t.archived_at IS NULL AND t.deleted_at IS NULL
      ORDER BY p.updated_at`);
    return new Map(links.map(r => [r.native_id, r.thread_id]));
  } catch { return new Map(); }
}

function codexSessions(home, cache, now) {
  const dir = path.join(home, '.codex');
  const root = fs.realpathSync(path.join(dir, 'sessions'));
  const rows = query(path.join(dir, 'state_5.sqlite'),
    "SELECT id, cwd, rollout_path, updated_at, originator FROM threads WHERE archived=0 AND source IN ('vscode','cli') " +
    "AND updated_at >= ? ORDER BY updated_at DESC LIMIT 32",
    Math.floor(now / 1000) - 86400);
  const live = [];
  let links;
  const keep = new Set();
  for (const row of rows) {
    try {
      const file = row.rollout_path.replace(/^\\\\\?\\/, '');
      if (!file.endsWith('.jsonl') || !file.startsWith(root + path.sep) ||
          !fs.realpathSync(file).startsWith(root + path.sep)) continue;
      const stat = fs.statSync(file);
      // Windows can defer mtime updates until the writer closes its handle.
      if (now - Math.max(row.updated_at * 1000, stat.mtimeMs) > 6 * 3600_000 && !cache.has(file)) continue;
      const turn = readTurn(file, cache.get(file), stat);
      cache.set(file, turn);
      keep.add(file);
      const viaT3 = /^T3/i.test(row.originator);
      // T3 owns the request lifecycle for its own runs.
      const request = !viaT3 && !turn.end && turn.pending.values().next().value?.decision;
      if ((!turn.start && !turn.end) || now - turn.latest > (request ? 6 * 3600_000 : QUIET) || (turn.end && now - turn.end > HOLD)) continue;
      if (viaT3) links ??= t3ThreadIds(home);
      const id = viaT3 ? links.get(row.id) || row.id : row.id;
      const activity = viaT3 ? ['Codex', turn.activity].filter(Boolean).join(' · ') : turn.activity;
      const item = session(viaT3 ? 't3' : 'codex', id, row.cwd, turn.end ? 'done' : request ? 'needs_input' : 'working',
        turn.start, turn.end || turn.latest, request ? 'Reply in Codex' : activity, now);
      if (request) item.decision = request;
      live.push(item);
    } catch { /* a thread can be archived while being read */ }
  }
  for (const file of cache.keys()) if (!keep.has(file)) cache.delete(file);
  return live;
}

function t3Sessions(home, now) {
  const file = path.join(home, '.t3', 'userdata', 'statev2.sqlite');
  const rows = query(file, `
    SELECT r.thread_id, r.run_id, r.provider, r.status, r.requested_at, r.completed_at, p.workspace_root,
      (SELECT kind FROM orchestration_v2_projection_runtime_requests a
       WHERE a.thread_id=r.thread_id AND a.resolved_at IS NULL AND a.status IN ('pending','open','requested')
       AND a.created_at >= r.requested_at
       ORDER BY a.created_at DESC LIMIT 1) AS waiting,
      i.updated_at AS latest, i.type AS step
    FROM orchestration_v2_projection_runs r
    JOIN orchestration_v2_projection_threads t ON t.thread_id=r.thread_id
    LEFT JOIN projection_projects p ON p.project_id=json_extract(t.payload_json,'$.projectId')
    LEFT JOIN orchestration_v2_projection_turn_items i ON i.turn_item_id =
      (SELECT last.turn_item_id FROM orchestration_v2_projection_turn_items last
       WHERE last.thread_id=r.thread_id AND last.run_id=r.run_id ORDER BY last.ordinal DESC LIMIT 1)
    WHERE t.archived_at IS NULL AND t.deleted_at IS NULL
      AND (r.completed_at IS NULL OR r.completed_at >= ? OR EXISTS (
        SELECT 1 FROM orchestration_v2_projection_runtime_requests a
        WHERE a.thread_id=r.thread_id AND a.resolved_at IS NULL
          AND a.status IN ('pending','open','requested') AND a.created_at >= r.requested_at))
      AND r.ordinal=(SELECT MAX(r2.ordinal) FROM orchestration_v2_projection_runs r2 WHERE r2.thread_id=r.thread_id)
    ORDER BY r.requested_at DESC LIMIT 32`, new Date(now - HOLD).toISOString());
  const live = [];
  for (const row of rows) {
    const start = Date.parse(row.requested_at);
    const end = Date.parse(row.completed_at);
    const updated = end || Date.parse(row.latest) || start;
    if (!start || (!row.waiting && now - updated > (end ? HOLD : QUIET))) continue;
    if (['rolled_back', 'interrupted', 'failed', 'cancelled'].includes(row.status)) continue;
    // T3 can complete a run before the user answers its outstanding question.
    // In that case require both a pending request and a matching waiting item.
    if (end && row.waiting) {
      let waiting = false;
      try {
        waiting = query(file, `SELECT 1 FROM orchestration_v2_projection_runtime_requests a
          JOIN orchestration_v2_projection_turn_items i ON a.thread_id=i.thread_id
            AND i.run_id=? AND i.status='waiting' AND json_extract(i.payload_json,'$.requestId')=a.runtime_request_id
          WHERE a.thread_id=? AND a.resolved_at IS NULL AND a.status IN ('pending','open','requested')
            AND a.created_at>=? LIMIT 1`, row.run_id, row.thread_id, row.requested_at).length > 0;
      } catch { /* Older databases cannot confirm a completed run's outstanding question. */ }
      if (!waiting) {
        if (now - end > HOLD) continue;
        row.waiting = null;
      }
    }
    const state = row.waiting ? 'needs_input' : end ? 'done' : 'working';
    const step = { command_execution: 'Running a command', web_search: 'Searching the web',
      dynamic_tool: 'Using a tool', file_change: 'Editing files', subagent: 'Running a subagent' }[row.step];
    const activity = row.waiting ? (row.waiting === 'user_input' ? 'Reply in T3' : 'Review in T3') : end ? null : step || null;
    const detail = row.provider === 'codex' ? ['Codex', activity].filter(Boolean).join(' · ') : activity;
    const item = session('t3', row.thread_id, row.workspace_root, state, start, updated, detail, now);
    if (state === 'needs_input') {
      try {
        const [request] = query(file, `
          SELECT a.runtime_request_id AS id, json_extract(i.payload_json, '$.questions[0]') AS question
          FROM orchestration_v2_projection_runtime_requests a
          LEFT JOIN orchestration_v2_projection_turn_items i ON i.thread_id=a.thread_id AND i.run_id=?
            AND i.type='user_input_request' AND json_extract(i.payload_json, '$.requestId')=a.runtime_request_id
          WHERE a.thread_id=? AND a.resolved_at IS NULL AND a.status IN ('pending','open','requested')
            AND a.created_at >= ? ORDER BY a.created_at DESC LIMIT 1`, row.run_id, row.thread_id, row.requested_at);
        if (request) item.decision = decision(request.id, JSON.parse(request.question || 'null'));
      } catch { /* Older schemas still get the compact alert. */ }
    }
    live.push(item);
  }
  return live;
}

function desktopFeed(home) {
  const cache = new Map(), sources = new Map();
  let last = -Infinity;
  return (snapshot) => {
    const now = snapshot.serverTime;
    if (now - last >= 1000) {
      last = now;
      for (const [source, read] of [['codex', () => codexSessions(home, cache, now)], ['t3', () => t3Sessions(home, now)]]) {
        try { sources.set(source, { at: now, sessions: read() }); }
        catch { /* keep the last good sample briefly through a busy or missing database */ }
      }
    }
    const fresh = [...sources.values()].filter(s => now - s.at <= 15_000);
    return merge(snapshot, fresh.flatMap(s => s.sessions));
  };
}

function merge(snapshot, desktop) {
  const sessions = new Map(snapshot.sessions.map(s => [s.id, s]));
  for (const s of desktop) {
    const hook = sessions.get(s.id);
    if (!hook || (hook.state !== 'needs_input' && (s.state === 'needs_input' || hook.updatedAt < s.updatedAt))) {
      sessions.set(s.id, s);
    }
  }
  const list = [...sessions.values()];
  return { ...snapshot, sessions: list, allDone: list.every(s => s.state !== 'working' && s.state !== 'needs_input' && !s.runningAgents) };
}

// Never run synchronous SQLite or session file reads on the HTTP event loop.
// Share one in-flight read across polls and keep the last sample through brief stalls.
function desktopReader(home) {
  let worker, pending, last;
  function refresh(now) {
    if (pending) return pending;
    if (last && now - last.serverTime < 1000) return Promise.resolve();
    if (!worker) {
      worker = new Worker(__filename, { workerData: { home }, execArgv: ['--disable-warning=ExperimentalWarning'] });
      worker.on('error', () => { /* the exit handler permits a retry on the next poll */ });
      worker.unref();
    }
    pending = new Promise(resolve => {
      const finish = () => {
        worker.off('exit', failed);
        worker.off('message', received);
        pending = null;
        resolve();
      };
      const failed = () => { finish(); worker = null; };
      const received = sample => { last = sample; finish(); };
      worker.once('message', received);
      worker.once('exit', failed);
      worker.postMessage(now);
    });
    return pending;
  }
  return async snapshot => {
    const now = snapshot.serverTime;
    let timer;
    // The first poll after playback may need to read several long sessions. Give it
    // extra time when there's no fresh fallback, still below the TV's 3s timeout.
    const budget = last && now - last.serverTime <= 15_000 ? 450 : 1800;
    await Promise.race([refresh(now), new Promise(resolve => { timer = setTimeout(resolve, budget); })]);
    clearTimeout(timer);
    return last && now - last.serverTime <= 15_000 ? merge(snapshot, last.sessions) : snapshot;
  };
}

if (parentPort && workerData?.home) {
  const read = desktopFeed(workerData.home);
  parentPort.on('message', serverTime => parentPort.postMessage(read({ serverTime, sessions: [] })));
}

module.exports = { desktopFeed, desktopReader, codexSessions, t3Sessions };
