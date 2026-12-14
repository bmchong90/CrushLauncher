# claude-hub

Step-by-step setup (scheduled task, firewall, hooks, TV pairing): `docs/SHIELD_SETUP.md` section 13.

Tiny local hub that shows what your Claude Code sessions are doing (working, needs input, done) on the TV launcher. No dependencies, Node 24.

## Privacy

What leaves the PC for the TV (over your home LAN), and nothing else:

- session state, session title, project folder name, sub-agent type names;
- one git word per session: `merged`, `open`, `draft`, `closed` (its pull request) or `committed` (commits, no PR);
- the text of your task-list items (at most 8 per session, 60 characters each) with their status;
- one short activity phrase per tool call, built from the tool name plus at most one detail (48 characters, control characters stripped): the **basename** of the file for Read/Edit/Write (never the directory), the pattern for Grep (32) and Glob, the folder name for LS, the **description** field of Bash/PowerShell (never the command itself; no description means no detail), the **hostname** for WebFetch (no path or query), the query for WebSearch (40), the description or type for Agent/Task. Every other tool input is dropped.

For the git word the hook also gives the local hub the session's folder path, which stays in the hub's memory and never reaches the TV. The hub then runs `git` there and `gh pr view` (only if `gh` is installed and signed in), at most once a minute per session while the TV is polling.

No prompts, messages, commands, file contents or transcripts are forwarded, and no directory path reaches the TV. The hook forwards to `127.0.0.1` only; the hub accepts events from localhost only.

## Task lists

Full lists (`TodoWrite`, `update_plan` with `items`) replace the list. `update_plan` partials (`advance`, `done`, `start`) are applied to it: advance completes the active step and starts the next pending one (or the first pending if none is active). `TaskCreate`/`TaskUpdate` are best effort: the hub assumes ids are `"1"`, `"2"`, ... in creation order per session, `TaskUpdate` finds the task by that id (unknown id ignored; status `deleted` removes it). Hooks are separate processes and can arrive out of order, so `PostToolUse` only seeds a task list when the session has none. Lists stay until a new full list or `SessionEnd`; finished sessions show on the TV as compact cards without the list.

Sessions are saved (debounced) to `~/.crushlauncher/claude-hub/state.json` (the same fields `/status` shows) and reloaded on start, dropping sessions older than 6 hours, so a hub restart keeps task lists.

## Run

```
node tools/claude-hub/hub.js
```

Port defaults to 47821 (`CLAUDE_HUB_PORT` to change). Self-check: `node tools/claude-hub/test.js`.

On Windows it runs as scheduled task `ClaudeHub`. `schtasks /End` does not stop node, so restart by killing the hub's node process and then `schtasks /Run /TN ClaudeHub`.

## Pairing

On first start the hub creates a random token at `~/.crushlauncher/claude-hub/token`. On the TV, type `<pc address>:<port>` and the token. `GET /status` needs `Authorization: Bearer <token>`. Delete the token file and restart to rotate it.

## Windows firewall (private profile only)

Run in an elevated PowerShell:

```
New-NetFirewallRule -DisplayName "claude-hub" -Direction Inbound -Protocol TCP -LocalPort 47821 -RemoteAddress <TV_IP> -Profile Private -Action Allow
```

## Hooks

Add to the `hooks` section of your Claude Code settings, one entry per event: `SessionStart`, `SessionEnd`, `UserPromptSubmit`, `PreToolUse`, `PostToolUse`, `PostToolUseFailure`, `PermissionRequest`, `PermissionDenied`, `Notification`, `SubagentStart`, `SubagentStop`, `Stop`, `StopFailure`.

```json
"Stop": [
  { "hooks": [ { "type": "command", "command": "node <PATH_TO_REPO>/tools/claude-hub/hook.js Stop" } ] }
]
```

Use the event name as the last argument each time.
