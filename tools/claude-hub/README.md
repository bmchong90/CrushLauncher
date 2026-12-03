# claude-hub

Tiny local hub that shows what your Claude Code sessions are doing (working, needs input, done) on the TV launcher. No dependencies, Node 24.

## Privacy

Only session state, session title, project folder name, a generic activity label (such as "Thinking…" or "Running command", derived from the tool name only), sub-agent names and the text of your task-list items (plan/todo steps, at most 8 per session, each cut to 60 characters, with its status) leave the PC for the TV. Nothing else from tool input is ever forwarded: no prompts, messages, file paths, commands or transcripts. The hook forwards to `127.0.0.1` only; the hub accepts events from localhost only.

## Run

```
node tools/claude-hub/hub.js
```

Port defaults to 47821 (`CLAUDE_HUB_PORT` to change). Self-check: `node tools/claude-hub/test.js`.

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
