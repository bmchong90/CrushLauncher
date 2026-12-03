'use strict';
// Claude Code hook: forwards state-only events to the local hub. Never prints, never fails.
const http = require('http');
const path = require('path');
const port = Number(process.env.CLAUDE_HUB_PORT) || 47821;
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
