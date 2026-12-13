# Antigravity

What Antigravity CLI (`agy`) reads in this layout and how the policy reaches it. Written for Antigravity CLI 1.5.22
from its official documentation and schema (`https://antigravity.google/schemas/v1/settings.json`).
[design.md](design.md) says why the layout is shaped around these facts; [claude.md](claude.md) and
[codex.md](codex.md) hold the same facts for Claude Code and Codex.

## What it reads

| Path | What Antigravity takes from it |
| --- | --- |
| `AGENTS.md` | The instructions, natively (cumulative with `GEMINI.md`; `GEMINI.md` does not hide `AGENTS.md`) |
| `.agents/skills/` | Skills, natively |
| `.agents/hooks.json` | Lifecycle hooks, natively; Cook owns only the `cook-session-start` key |
| `.agents/agents/<name>.md` | Shared subagents, natively (`name`, `description` and the prompt; unknown keys such as `claude` and `codex` are ignored) |
| `.agents/adapters/antigravity/settings.json` | Base-run settings, loaded only when started through `.agents/bin/launch <base> antigravity` (`--settings`) |
| `.agents/runs/<run>/antigravity/settings.json` | Full effective settings for `<run>`, passed via `--settings` by `.agents/bin/launch <run> antigravity` |

Antigravity reads `.agents/` natively and has no hidden local directory of its own in the repository, so `#connect`
makes no symlinks and adds no `.gitignore` lines for it.

## Permissions and runs

Antigravity CLI stores persistent settings in `~/.gemini/antigravity-cli/settings.json` and does not auto-load a
committed project `settings.json`. Instead, `agy --settings <file>` layers a JSON settings object over the user's
settings for that session only, without saving it.

- **Command rules**: Each prefix entry in `policy.yaml` becomes `command(<words>)` under `permissions.allow`, `ask` or
  `deny`, matching word-by-word literally on POSIX shells, with `Deny > Ask > Allow`. Claude-only rules
  (`{claude: "..."}`) are skipped and listed in `.agents/runs/README.md`.
- **Base run and non-base runs**: Because plain `agy` does not auto-load `.agents/adapters/antigravity/settings.json`,
  start Antigravity through `.agents/bin/launch <run> antigravity` whenever the policy should apply. Each non-base run's
  `.agents/runs/<run>/antigravity/settings.json` carries the run's full effective decisions and choices (merging the
  base run), so a single `--settings` file enforces the complete run.
- **`approvals`**: `human` sets `agentMode: ""` and `toolPermission: "request-review"`; `auto` sets `agentMode: "auto"`
  (which also turns Antigravity's terminal sandbox on); `none` sets `agentMode: "accept-edits"` and
  `toolPermission: "request-review"` (in headless `-p` mode, workspace edits are approved and any unlisted command, web
  or MCP call that would ask is soft-denied).
- **`contain`**: `harness` sets `enableTerminalSandbox: true`; `external` sets `enableTerminalSandbox: false`.
- **`network`**: Antigravity's terminal sandbox blocks outbound network by default (`network: off`). It has no blanket
  sandbox network toggle for `network: on`; allow specific domains with `read_url(<domain>)` allow rules.

## Hooks

`#connect` owns only the top-level `"cook-session-start"` key in `.agents/hooks.json`, running
`./hooks/session-start antigravity`. Antigravity runs hook commands with the working directory set to the directory
containing `hooks.json` (`.agents/`), so the relative path works from any subdirectory or worktree. When invoked with
`antigravity`, the dispatcher prints `{"injectSteps":[{"systemMessage":{"systemMessage":"..."}}]}`, the protojson
envelope Antigravity's `SessionStart` hook expects. Every other named hook in `.agents/hooks.json` stays the team's.

Antigravity 1.5.22 has no worktree hook events (`--worktree-*` still requires `--harness=claude`).
