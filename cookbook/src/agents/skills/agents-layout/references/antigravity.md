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
| `.agents/hooks.json` | Lifecycle hooks, natively; the team's |
| `.agents/agents/<name>.md` | Shared subagents, natively (`name`, `description` and the prompt; unknown keys such as `claude` and `codex` are ignored) |
| `.agents/adapters/antigravity/settings.json` | Base-run settings, loaded only when started as `agy --settings .agents/adapters/antigravity/settings.json` |
| `.agents/runs/<run>/antigravity/settings.json` | Full effective settings for `<run>`, loaded only when started as `agy --settings .agents/runs/<run>/antigravity/settings.json` |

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
  start Antigravity with the run's command in `.agents/runs/README.md`, the base run included, whenever the policy
  should apply. Each non-base run's
  `.agents/runs/<run>/antigravity/settings.json` carries the run's full effective decisions and choices (merging the
  base run), so a single `--settings` file enforces the complete run.
- **`approvals`**: `human` sets `agentMode: ""` and `toolPermission: "request-review"`; `auto` sets `agentMode: "auto"`
  (which also turns Antigravity's terminal sandbox on); `none` sets `agentMode: "accept-edits"` and
  `toolPermission: "request-review"` (in headless `-p` mode, workspace edits are approved and any unlisted command, web
  or MCP call that would ask is soft-denied).
- **`contain`**: `harness` sets `enableTerminalSandbox: true`; `external` sets `enableTerminalSandbox: false`.
- **`network`**: Cook writes no setting for either value. Antigravity's terminal sandbox blocks outbound network by
  default, which is what `network: off` asks for. It has no blanket sandbox network toggle for `network: on`; allow
  specific domains with `read_url(<domain>)` allow rules.

## Hooks

The hooks in `.agents/hooks.json` are the team's: `#connect` writes none. Antigravity runs hook commands with the
working directory set to the directory containing `hooks.json` (`.agents/`), so a relative path such as
`./hooks/<script>` works from any subdirectory or worktree. Its `SessionStart` hook takes session context as
`{"injectSteps":[{"systemMessage":{"systemMessage":"..."}}]}`.

Antigravity 1.6.2 has no worktree hook event.
