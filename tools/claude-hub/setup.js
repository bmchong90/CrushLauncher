'use strict';
// Installs the hub: copies it out of the repo, adds the Claude Code and Codex hooks, removes the old scheduled task, starts it.
//   node setup.js [--yes] [--dry-run] [--privacy on|off] [--uninstall]
const fs = require('fs');
const os = require('os');
const path = require('path');
const http = require('http');
const readline = require('readline');
const { spawnSync } = require('child_process');

const home = os.homedir();
const dir = path.join(home, '.crushlauncher', 'claude-hub');
const app = path.join(dir, 'app');
const port = Number(process.env.CLAUDE_HUB_PORT) || 47821;
const FILES = ['hub.js', 'state.js', 'hook.js', 'git.js', 'banner.js', 'decision.js', 'desktop.js'];
const CLAUDE_EVENTS = ['SessionStart', 'SessionEnd', 'UserPromptSubmit', 'PreToolUse', 'PostToolUse', 'PostToolUseFailure', 'PermissionRequest',
  'PermissionDenied', 'Notification', 'SubagentStart', 'SubagentStop', 'Stop', 'StopFailure'];
const CODEX_EVENTS = ['SessionStart', 'SessionEnd', 'UserPromptSubmit', 'PreToolUse', 'PostToolUse', 'PermissionRequest', 'SubagentStart',
  'SubagentStop', 'Stop', 'Interrupt'];
const OURS = /claude-hub[\\/](?:app[\\/])?hook\.js/;

/** [config] with our hooks added (or only removed when [events] is empty). Every other hook and setting is kept as it is. */
function mergeHooks(config, events, commandFor) {
  if (!config || typeof config !== 'object' || Array.isArray(config)) throw new Error('not a JSON object');
  if (config.hooks != null && (typeof config.hooks !== 'object' || Array.isArray(config.hooks))) throw new Error('"hooks" is not an object');
  const hooks = {};
  for (const [event, groups] of Object.entries(config.hooks || {})) {
    if (!Array.isArray(groups)) { hooks[event] = groups; continue; }
    const kept = groups.map((g) => {
      if (!g || !Array.isArray(g.hooks) || !g.hooks.some((h) => h && OURS.test(h.command))) return g;
      const rest = g.hooks.filter((h) => !(h && OURS.test(h.command)));
      return rest.length ? { ...g, hooks: rest } : null;
    }).filter(Boolean);
    if (kept.length || !groups.length) hooks[event] = kept;
  }
  for (const e of events) {
    if (hooks[e] != null && !Array.isArray(hooks[e])) throw new Error('hooks.' + e + ' is not a list');
    hooks[e] = [...(hooks[e] || []), { hooks: [{ type: 'command', command: commandFor(e), timeout: 10 }] }];
  }
  const out = { ...config, hooks };
  if (!Object.keys(hooks).length) delete out.hooks;
  return out;
}

function readConfig(file) {
  let text;
  try { text = fs.readFileSync(file, 'utf8'); } catch (e) { if (e.code === 'ENOENT') return { text: null, json: {} }; throw e; }
  return { text, json: text.trim() ? JSON.parse(text.replace(/^\uFEFF/, '')) : {} };
}

function writeConfig(file, before, json) {
  fs.mkdirSync(path.dirname(file), { recursive: true });
  if (before != null) fs.writeFileSync(file + '.before-claude-hub', before, { mode: 0o600 }); // settings can hold keys
  const real = fs.existsSync(file) ? fs.realpathSync(file) : file; // keep a symlinked settings file a symlink
  const mode = before != null ? fs.statSync(real).mode : 0o600;
  fs.writeFileSync(real + '.tmp', JSON.stringify(json, null, 2) + '\n', { mode });
  fs.renameSync(real + '.tmp', real);
}

function call(method, p, headers) {
  return new Promise((resolve) => {
    const r = http.request({ host: '127.0.0.1', port, path: p, method, headers, timeout: 1500 }, (res) => { res.resume(); res.on('end', () => resolve(res.statusCode)); });
    r.on('timeout', () => r.destroy());
    r.on('error', () => resolve(0)); // 0: nothing there
    r.end();
  });
}
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

/** Stops a running hub; true when the port is free afterwards. */
async function stopHub() {
  if (!(await call('GET', '/status'))) return true;
  let secret = '';
  try { secret = fs.readFileSync(path.join(dir, 'hook-secret'), 'utf8').trim(); } catch { /* a hub from before the secret */ }
  await call('POST', '/shutdown', { 'X-Hub-Secret': secret });
  await wait(300);
  if (await call('GET', '/status') && process.platform === 'win32') { // the old hub has no /shutdown: only node processes running claude-hub's hub.js
    spawnSync('powershell', ['-NoProfile', '-Command', "Get-CimInstance Win32_Process -Filter \"Name='node.exe'\" | Where-Object { $_.CommandLine -match 'claude-hub[\\\\/](app[\\\\/])?hub\\.js' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }"], { windowsHide: true });
    await wait(500);
  }
  return !(await call('GET', '/status'));
}

async function main(argv) {
  const has = (f) => argv.includes(f);
  const uninstall = has('--uninstall');
  const dry = has('--dry-run');
  const at = argv.indexOf('--privacy');
  const privacy = at < 0 ? null : argv[at + 1];
  const known = new Set(['--yes', '--dry-run', '--uninstall', '--privacy']);
  const bad = argv.find((a, i) => !known.has(a) && !(at >= 0 && i === at + 1));
  if (bad || (privacy !== null && privacy !== 'on' && privacy !== 'off')) {
    console.error('Usage: node setup.js [--yes] [--dry-run] [--privacy on|off] [--uninstall]');
    return 2;
  }

  const hook = path.join(app, 'hook.js').replace(/\\/g, '/');
  const targets = [
    { name: 'Claude Code', dir: process.env.CLAUDE_CONFIG_DIR || path.join(home, '.claude'), file: 'settings.json', events: CLAUDE_EVENTS, cmd: (e) => `node "${hook}" ${e}` },
    { name: 'Codex', dir: process.env.CODEX_HOME || path.join(home, '.codex'), file: 'hooks.json', events: CODEX_EVENTS, cmd: (e) => `node "${hook}" ${e} codex` },
  ];
  const plan = [];
  for (const t of targets) {
    if (!fs.existsSync(t.dir)) { console.log(`- ${t.name}: not found on this PC, skipped (run setup again after installing it)`); continue; }
    const file = path.join(t.dir, t.file);
    let cur, next;
    try { cur = readConfig(file); next = mergeHooks(cur.json, uninstall ? [] : t.events, t.cmd); } catch (e) {
      console.error(`Could not read ${file}: ${e.message}\nNothing was changed. Fix that file, then run setup again.`);
      return 1;
    }
    if (JSON.stringify(next) === JSON.stringify(cur.json)) { console.log(`- ${t.name}: no change to ${file}`); continue; }
    plan.push({ ...t, file, before: cur.text, next });
    console.log(uninstall ? `- ${t.name}: remove the hub's hooks from ${file}` : `- ${t.name}: add hooks to ${file} for ${t.events.join(', ')}\n    ${t.cmd('<event>')}`);
  }
  console.log(uninstall ? `- Stop the hub and delete ${app}` : `- Copy the hub to ${app} and start it without a window`);
  if (process.platform === 'win32') console.log('- Remove the old ClaudeHub sign-in task, if there is one');
  if (privacy) console.log(`- Privacy mode: ${privacy}`);
  console.log('Other hooks and settings are kept; each edited file gets a .before-claude-hub copy.');
  if (dry) return 0;
  if (!has('--yes')) {
    const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
    const a = await new Promise((r) => { rl.question('Go ahead? [y/N] ', r); rl.on('close', () => r('')); });
    rl.close();
    if (!/^y(es)?$/i.test(a.trim())) { console.log('Nothing was changed.'); return 0; }
  }

  let ok = true;
  if (process.platform === 'win32' && spawnSync('schtasks', ['/Query', '/TN', 'ClaudeHub'], { windowsHide: true }).status === 0
    && spawnSync('schtasks', ['/Delete', '/TN', 'ClaudeHub', '/F'], { windowsHide: true }).status !== 0) {
    ok = false;
    console.log('\nThe old sign-in task (the one with the window) needs admin rights to remove. In an elevated PowerShell run:\n  Unregister-ScheduledTask ClaudeHub -Confirm:$false');
  }
  if (!(await stopHub())) {
    console.error(`\nSomething is still using port ${port} (an older hub?). Close it, then run setup again. No hooks were changed.`);
    return 1;
  }
  if (!uninstall) {
    fs.mkdirSync(app, { recursive: true });
    for (const f of FILES) fs.copyFileSync(path.join(__dirname, f), path.join(app, f));
    if (privacy) fs.writeFileSync(path.join(dir, 'config.json'), JSON.stringify({ privacy: privacy === 'on' }) + '\n');
  }
  for (const t of plan) writeConfig(t.file, t.before, t.next);
  if (uninstall) {
    fs.rmSync(app, { recursive: true, force: true });
    console.log(`\nRemoved. Your pairing token is still in ${dir}; delete that folder to forget it.\nFirewall rule (elevated PowerShell): Remove-NetFirewallRule -DisplayName claude-hub`);
    return ok ? 0 : 1;
  }
  fs.rmSync(path.join(dir, 'starting'), { force: true });
  require(path.join(app, 'hook.js')).startHub();
  let up = 0;
  for (let i = 0; i < 30 && !up; i++) { await wait(100); up = await call('GET', '/status'); }
  if (!up) { console.error('\nThe hub did not start. Run this to see why: node "' + path.join(app, 'hub.js') + '"'); return 1; }
  console.log(`\nThe hub is running on port ${port}. Sessions started from now on report to it, and start it when it is not running.`);
  if (plan.some((t) => t.name === 'Codex')) console.log('Codex: open it, type /hooks and approve the new hooks once.');
  if (process.platform === 'win32' && spawnSync('netsh', ['advfirewall', 'firewall', 'show', 'rule', 'name=claude-hub'], { windowsHide: true }).status !== 0) {
    console.log(`Firewall: no "claude-hub" rule yet. In an elevated PowerShell run (with your TV's address):\n  New-NetFirewallRule -DisplayName "claude-hub" -Direction Inbound -Protocol TCP -LocalPort ${port} -RemoteAddress <TV_IP> -Profile Private -Action Allow\nIf Windows asks whether to allow Node, choose Cancel: this rule is narrower.`);
  }
  console.log(`TV token: in ${path.join(dir, 'token')} (unchanged if the TV was already paired).`);
  return ok ? 0 : 1;
}

module.exports = { mergeHooks };
if (require.main === module) main(process.argv.slice(2)).then((c) => { process.exitCode = c; }, (e) => { console.error(e.message); process.exitCode = 1; });
