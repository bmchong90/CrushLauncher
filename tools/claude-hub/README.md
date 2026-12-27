# claude-hub

Step-by-step setup (install, firewall, TV pairing): `docs/SHIELD_SETUP.md` section 13.

Tiny local hub that shows what your Claude Code and Codex sessions are doing (working, needs input, done) on the TV launcher. No dependencies, Node 22 or newer.

## Privacy

What leaves the PC for the TV (over your home LAN), and nothing else:

- which agent (Claude or Codex), session state, session title (Codex: the project folder name), project folder name, sub-agent type names;
- the text of your task-list items (at most 8 per session, 60 characters each) with their status;
- one short activity phrase per tool call, built from the tool name plus at most one detail (48 characters, control characters stripped): the **basename** of the file for Read/Edit/Write and Codex's `apply_patch` (never the directory), the pattern for Grep (32) and Glob, the folder name for LS, the **description** field of Bash/PowerShell (never the command itself; no description means no detail, which is always the case for Codex), the **hostname** for WebFetch (no path or query), the query for WebSearch (40), the description or type for Agent/Task. Every other tool input is dropped.

No prompts, messages, directory paths, commands, file contents or transcripts are forwarded. The hook forwards to `127.0.0.1` only; the hub accepts events from localhost only.

**Privacy mode** (`node setup.js --privacy on`, `off` to undo): only the agent, project folder name, state and timing are shown and saved.

## Security

- The TV can only read `/status`. Nothing in the hub runs commands, answers prompts or controls an agent.
- `/status` needs the TV's token. It travels as plain HTTP on your network, so someone who can intercept that traffic can read the statuses and reuse the token. Never forward the port on your router.
- `/event` and `/shutdown` need a second secret, `hook-secret`, which never leaves the PC, and refuse anything sent by a web page.
- Hooks run with your account's rights, so setup installs them as a copy outside the repository: an edit or a branch switch there does not change what runs until you run setup again. This does not protect against malware already running as you.
- The hub is started with a minimal environment, without the API keys the session may have.

## Task lists

Full lists (`TodoWrite`, `update_plan` with `items`) replace the list. `update_plan` partials (`advance`, `done`, `start`) are applied to it: advance completes the active step and starts the next pending one (or the first pending if none is active). `TaskCreate`/`TaskUpdate` are best effort: the hub assumes ids are `"1"`, `"2"`, ... in creation order per session, `TaskUpdate` finds the task by that id (unknown id ignored; status `deleted` removes it). Hooks are separate processes and can arrive out of order, so `PostToolUse` only seeds a task list when the session has none. Lists stay until a new full list or `SessionEnd`; finished sessions show on the TV as compact cards without the list.

Sessions are saved (debounced) to `~/.crushlauncher/claude-hub/state.json` (the same fields `/status` shows) and reloaded on start, dropping sessions older than 6 hours, so a hub restart keeps task lists.

## Install

```
node tools/claude-hub/setup.js              # lists the changes, then asks
node tools/claude-hub/setup.js --dry-run    # only lists them
node tools/claude-hub/setup.js --uninstall
```

It copies the hub to `~/.crushlauncher/claude-hub/app`, adds the hooks to `~/.claude/settings.json` and `~/.codex/hooks.json` (`CLAUDE_CONFIG_DIR` and `CODEX_HOME` are respected; other hooks are kept), removes the old `ClaudeHub` scheduled task, and starts the hub. Codex asks you to approve the hooks once: type `/hooks`.

There is no service to run. A hook that finds no hub starts one, detached and without a window, and waits up to 2 seconds for it. `SessionEnd` never starts it. Port 47821 (`CLAUDE_HUB_PORT` to change). Self-check: `node tools/claude-hub/test.js`.

## Pairing

On first start the hub creates a random token at `~/.crushlauncher/claude-hub/token`. On the TV, type `<pc address>:<port>` and the token. `GET /status` needs `Authorization: Bearer <token>`. Delete the token file and restart to rotate it.

## Windows firewall (private profile only)

Run in an elevated PowerShell:

```
New-NetFirewallRule -DisplayName "claude-hub" -Direction Inbound -Protocol TCP -LocalPort 47821 -RemoteAddress <TV_IP> -Profile Private -Action Allow
```

## Hooks

Setup writes them. The command is `node "<app>/hook.js" <Event>`, plus `codex` as the last argument for Codex. The events are listed at the top of `setup.js`.
