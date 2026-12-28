# Shared agent layout

Every coding agent in this repository reads the same knowledge and the same policy. The policy names the kinds of
run the team uses, such as an attended session or an unattended worker, and what each may do. What else differs
between two people or two sessions is what each one selects: the run, the harness, the model, and every choice the
policy leaves to each person.

## What lives where

Keep shared files in `.agents/` and harness-specific files in `adapters/<harness>/`. The `/.claude/` and
`/.codex/` directories link to the files Claude and Codex read; Antigravity reads `.agents/` natively and has no
directory of its own.

| Path | Holds | Decided by |
| --- | --- | --- |
| `/AGENTS.md` | Instructions for every agent, whatever its harness or run. Each harness reads it natively | The team |
| `skills/` | One directory per skill with its `SKILL.md`. Codex and Antigravity read it natively; Claude through `/.claude/skills` | The team |
| `hooks/` | Shared hook scripts and their supporting files. Hook settings reach them from `$CLAUDE_PROJECT_DIR` with Claude, from the Git root with Codex, as `sh -c 'exec "$(git rev-parse --show-toplevel)/.agents/hooks/<script>"'`, and by paths relative to `.agents/` with Antigravity | The team |
| `memory/` | The traps sessions met in one area, a file each, read when `AGENTS.md` points to them; no secrets | The team |
| `agents/` | One Markdown file per subagent. Antigravity reads it natively; Cook renders each into `adapters/claude/agents/` and `adapters/codex/agents/`, which `/.claude/agents` and `/.codex/agents` link to | The team |
| `permission/policy.yaml` | Sets of commands and tools and the runs that allow, ask about or deny them. Claude loads the optional `base` from project settings, as does Codex in trusted projects. Antigravity gets it only through `agy --settings` | The team |
| `adapters/<harness>/` | Each harness's settings. Cook renders the base run into `permissions.allow`, `ask` and `deny` and the base run's choices in `claude/settings.json` and `antigravity/settings.json`, its choices in `codex/config.toml`, and `codex/rules/cook.rules`, each only while the policy sets it | Cook |
| `adapters/<harness>/`, every other key and file | Settings such as `permissions.disableBypassPermissionsMode`, `hooks`, `env` and `[mcp_servers]`, written in the harness's own format. Antigravity's hooks go in `.agents/hooks.json` instead | The team |
| `runs/` | An overlay per run but the base for Claude and Antigravity, when the run adds settings, and `runs/README.md`, which gives the command that starts each run and says what it leaves to each person or the machine and what a harness does not enforce | Cook |
| `/.claude/`, `/.codex/` links | Committed, so a fresh clone, a cloud session or CI reads the setup with no cooking | Cook |
| `/.claude/settings.local.json` | Personal preferences and standing approvals | Each person; Cook never writes it |

After editing `permission/policy.yaml`, cook the adapters again with every harness the team uses, using the version in
`cook.lock`:

```sh
./cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=antigravity --harness=claude --harness=codex
```

`./cook help io.github.lmarqs.cookbook:agents:<version>#connect` lists its other parameters, and `./cook --help`
Cook's own options.

## Ways of working

| Axis | Examples | Chosen | Lives in |
| --- | --- | --- | --- |
| Run | attended, worker, reviewer | Per session, by [its command](#launching) | `runs` in `permission/policy.yaml`, rendered to `adapters/` for the base and `runs/<run>/` for the others |
| Approvals, containment, network | who answers a prompt; the harness sandbox or a container; network on or off | By a run that sets them; otherwise by each person or machine | A run's `approvals`, `contain` and `network`, or [personal settings](#personal-settings) |
| Harness | Claude, Codex, Antigravity | Per person or loop runner | `adapters/<harness>/` |
| Model | Opus, Sonnet, GPT | Per person, or per entry in a loop runner | Personal settings, the runner's configuration or `--model`, never the policy |

## Launching

A run is a kind of session that `permission/policy.yaml` declares under `runs`. `runs/README.md` gives the command that
starts each run on each connected harness, and says what the run leaves to each person or the machine and what a harness
does not enforce. Start it from the repository root: the paths in it are relative to that root. Further arguments, such
as `--model <model>`, go at its end.

| Harness | The base run | Any other run |
| --- | --- | --- |
| Claude | `claude` | `claude` with a flag for the approvals the run sets, and `--settings` with its overlay when it has one |
| Codex | `codex` | `codex` with one `-c` per choice the run sets. Codex enforces the base run's prefixes, and nothing the run adds: a command the base allows and the run denies runs |
| Antigravity | `agy --settings .agents/adapters/antigravity/settings.json`, because plain `agy` does not load that file; `agy` alone when the run renders no settings | `agy --settings` with the run's own file, when it has one |

For example, this starts Claude in a run `worker` that sets `approvals: none` and `contain: external`:

```sh
claude --permission-mode dontAsk --settings .agents/runs/worker/claude/settings.json -p "<task>"
```

It runs inside the container it was started in, with Claude's sandbox off, and refuses every command the run does not
allow.

Claude applies the project's allow rules only in a workspace someone has trusted, so start `claude` here once,
interactively, before relying on unattended runs. Codex loads `.codex/rules` only in a trusted project. A fresh
container is a workspace nobody has trusted: whatever moves a launch into a container or jail, the transport, accepts
each harness's trust before any launch, and supplies the egress rules the run needs. Cook writes neither. A worktree of
this clone, inside it or beside it, needs no setup of its own: the layout is committed, Claude and Codex take its trust
from this checkout, Codex's hook trust included, and Claude reads this checkout's `.claude/settings.local.json` there.
Codex trusts each hook as it was when accepted: after a cook or a pull changes `.codex/hooks.json`, start `codex` here
interactively and accept the hook review again, or Codex skips the changed hooks without a message.

## Loop runners

A loop runner, which runs agents over a series of tasks, often in worktrees, can rely on the paths above: `AGENTS.md`,
the links in `.claude/` and `.codex/`, and `runs/README.md`. Cooking keeps them where they are.

- Set the runner's command to the one `runs/README.md` gives for the run its workers should be, such as `worker`, and
  leave the coordinator, if it has one, in a plain session or its own run. The run's `approvals: none`
  makes a worker refuse whatever would ask, instead of waiting for a person.
- No command there passes Claude's or Codex's bypass flags. Many runners pass them by default when they start a
  harness themselves; Claude refuses them while `adapters/claude/settings.json` has
  `"disableBypassPermissionsMode": "disable"` under `permissions`, a key the team writes. Codex keeps its rules under
  its bypass flag, but `--ignore-rules`, `--ignore-user-config` and a clone nobody trusted skip them, and
  `--approve-for-me` lets a reviewer approve the asks; configure Codex runners without them,
  and without `--sandbox`, which replaces the sandbox the run sets.
- How a worktree becomes runnable and how one is removed are in the Worktrees line of `/AGENTS.md`'s Quick
  reference.

## Personal settings

Each person customizes in their harness's own settings, never in this directory. A choice the policy leaves out, for a
plain session or any other run, is decided there. `.claude/settings.local.json` holds one person's settings for this
project; Claude writes "don't ask again" approvals there. `~/.claude/settings.json`, `~/.codex/config.toml` and
`~/.gemini/antigravity-cli/settings.json` hold a person's settings for every project. This README recommends no value;
for example, a person who wants Claude's auto mode writes, in `~/.claude/settings.json`:

```json
{
  "permissions": { "defaultMode": "auto" }
}
```

Claude takes `auto` and `bypassPermissions` only from user or managed settings, never from a project's. A person who
wants Codex's automatic reviewer and network in its sandbox writes, in `~/.codex/config.toml`:

```toml
approvals_reviewer = "auto_review"

[sandbox_workspace_write]
network_access = true
```

Codex's sandbox with network on reaches a local Docker socket: set it only where none is reachable. A run that sets
`approvals`, `contain` or `network` overrides the person's Codex value for that run.

Claude reads an `AGENTS.md` only while no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` exists in its
directory or one above; any of them makes it skip that `AGENTS.md`. `.gitignore` keeps them out of commits, so none
reaches the team, but a local one still takes effect for whoever has it. Reading `AGENTS.md` needs Claude Code 2.1.277 or later.

This directory sets what the team shares, not what a person may do. A personal `allow` does not outrank a team `ask`
or `deny`, but anyone can still override the shared setup on their machine: `claude --setting-sources user` skips the
project's settings, the bypass refusal included, and `codex exec --ignore-rules` skips the rules. An organization that
must fix a rule or containment for everyone uses the harnesses' managed settings, outside the repository.
