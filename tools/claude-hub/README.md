# claude-hub

Step-by-step setup (install, firewall, TV pairing): `docs/SHIELD_SETUP.md` section 13.

Tiny local hub that shows what your Claude Code and Codex sessions are doing (working, needs input, done) on the TV launcher. No dependencies, Node 22 or newer.

## Activity sidebar

Open Settings → Home → Top bar → Activity. From the Settings icon on Home, press Right to enter the sidebar. Up and Down browse sessions. Left or Back returns to the bar. OK hides the sidebar temporarily. Press Right from Settings to bring it back. Debug builds also have a Preview control in Activity for trying sample sessions without a live hub. After all work finishes the sidebar closes on the first poll after a ten-second hold, unless you are browsing it.

Claude Code hooks remain the default. A compatible local event producer can pass an optional source argument, for example `node tools/claude-hub/hook.js PreToolUse codex`, with the same hook payload on stdin. The allowed source names are `claude`, `codex`, `t3` and `chatgpt`. These labels do not automatically connect those apps. Only the Claude hook reads Claude transcript titles. The hub derives an opaque session key from the source and full session ID. Older data without a source is treated as Claude Code.

## Activity over other apps

Under Settings → Home → Top bar → Activity, choose **Preview overlay** to see a local
sample. To use it over another app, pair the hub, enable **Show sessions**, and allow
Crush Launcher to display over other apps. Return to Home once after granting access.

- **Smart** is the default with permission. Decisions stay until resolved and take priority.
  A transition from active work to done appears for about eight seconds.
- **Always on** shows each working source and session count once. The compact
  island then holds the source icons side by side with a slight overlap and
  three blue dots. Multiple pending decisions still rotate.
- **Hidden** stops overlay monitoring and leaves the Home sidebar available.

The expanded island and Home sidebar pair the T3 logo with “Code” alongside
the other source wordmarks. Only the T3 logo remains in the compact island.
New decisions get two soft amber
pulses around the floating island. The yellow
exclamation mark stays inside the decision pill until the request clears. Cycling
through existing requests does not restart the pulses. With system animations
disabled, the outline stays still.

After each source has shown its label for 4.4 seconds, the island shrinks to the
source logo and a status icon. An outlined exclamation mark means input is needed,
three blue dots mean work is running, and a checkmark means work finished. With
motion enabled, the checkmark draws in and “Done” pulses once. A new request or
status change brings the labels back.

While browsing Activity, press Right from any session or Up from the first session
to reach the three dots. Press OK to open the overlay menu. Up and Down move the
highlight, and the checkmark shows the saved choice. OK applies it, while Back or
Left cancels. The menu and Settings share the same preference.

**Decision preview** in Activity settings controls how much of a structured
question appears. Reading time starts after expansion and ranges from 6 to 15
seconds based on the visible question and choices. **With choices** shows the question and up to two supplied
option labels. **Question** hides the options. **Status only** keeps the compact
alert. The top-right window ignores remote and touch input. Answer in the desktop app.
Android or a foreground app can suppress overlays.
Monitoring runs as a foreground service with a low-importance notification. It does not
request access to the screen, playback or input. Returning to Crush removes the overlay.
After an in-place launcher update, Crush automatically resumes monitoring if
the hub is paired, Show sessions is enabled, Smart or Always on is selected,
and Android still allows the overlay. It leaves the foreground app open.

## Optional desktop monitoring

For a local Windows account with Codex Desktop and T3 Code, start the hub with
`node tools/claude-hub/hub.js --desktop` (Node 24). Start this before opening an agent session. The hook installer defaults to hooks only. A standalone runtime needs
`hub.js`, `banner.js`, `desktop.js`, `decision.js`, `git.js`, `state.js` and `hook.js` together. Refresh those copies and
restart the hub when updating a standalone installation.

The interactive terminal shows the AGENT HUB banner after the listener starts. Keep the
terminal open while using the feed. Redirected output uses a single status line.

The hub samples local metadata on authenticated TV polls. It opens the Codex thread index
and T3 projection database read-only. For Codex it scans event headers in the local session
files, using their timestamps and lifecycle types. It tracks structured
`request_user_input` and `request_user_input_async` calls. For asynchronous calls,
an acknowledgement leaves the request open until the matching reply or turn end.
The reader skips subagents. If a long
turn began before the initial 8 MiB sample, it searches backwards for the last turn boundary
and resumes incremental reads. T3 uses its own run, project, tool type and pending request records.
For Codex launched by T3, the hub also reads Codex lifecycle markers if the T3 run data lags.
It uses T3's native thread reference to combine the two under T3 Code, with a Codex detail
and priority for pending T3 requests. These
are private application formats and can change with updates. Ordinary chat text and
shell commands do not trigger a question. Desktop samples stay in memory. Work with
no updates for ten minutes expires, except pending T3 requests and pending Codex
questions, which can stay visible for up to six hours of Codex inactivity.
Completion is visible briefly. Missing databases do not prevent
the remaining sources from working. ChatGPT needs a separate producer.

For Claude Code, append `claude --status-only` after the event argument in each hook
command for project and state reporting without transcript titles, tool details, git lookup
or task text. AskUserQuestion and ExitPlanMode trigger an alert. Add
`--decision-preview` to PreToolUse and PermissionRequest to include filtered
AskUserQuestion fields. To disable desktop monitoring, remove `--desktop` and restart the hub.
Run `node tools/claude-hub/desktop.test.js` for isolated fixture checks and
`node tools/claude-hub/test.js` for hook and HTTP tests.

## Privacy for full-detail hooks

The hub can return a structured question (up to 96 characters) and up to two
labels (38 characters each) for pending requests over the paired LAN connection.
TV settings control display. These fields can still reach the TV in status-only
display mode. The filter drops likely secrets, paths and contact details, but
cannot detect every private reference. Decision text is excluded from the hub's
saved session state. Desktop readers and Claude's decision flag use the same filter.

Full-detail hooks can also send the following fields.

- source, opaque session key, timing, session state, session title, project folder name, sub-agent IDs and type names;
- one git word per session: `merged`, `open`, `draft`, `closed` (its pull request) or `committed` (commits, no PR);
- the text of your task-list items (at most 8 per session, 60 characters each) with their status;
- one short activity phrase per tool call, built from the tool name plus at most one detail (48 characters, control characters stripped): the **basename** of the file for Read/Edit/Write (never the directory), the pattern for Grep (32) and Glob, the folder name for LS, the **description** field of Bash/PowerShell (never the command itself; no description means no detail), the **hostname** for WebFetch (no path or query), the query for WebSearch (40), the description or type for Agent/Task. Every other tool input is dropped.

For the git word the hook also gives the local hub the session's folder path, which stays in the hub's memory and never reaches the TV. The hub then runs `git` there and `gh pr view` (only if `gh` is installed and signed in), at most once a minute per session while the TV is polling.

The hook sends events only to `127.0.0.1`. It omits user messages, raw commands, file contents and transcripts.

**Privacy mode** (`node setup.js --privacy on`, `off` to undo): only the agent, project folder name, state and timing are shown and saved.

## Security

- The TV can only read `/status`. The hub can query Git and GitHub for badges. The TV cannot run commands, answer prompts or control an agent.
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
