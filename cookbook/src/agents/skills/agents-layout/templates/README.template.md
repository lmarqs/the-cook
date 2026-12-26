# Shared agent layout

Every coding agent in this repository reads the same knowledge and the same policy. The policy names the kinds of
run the team uses, such as an attended session or an unattended worker, and what each may do. What else differs
between two people or two sessions is what each one selects: the run, the harness, the model, and every choice the
policy leaves to each person. If installed, the `agents-layout` skill explains how to adopt, change and troubleshoot
the layout.

## What lives where

Keep shared files in `.agents/` and harness-specific files in `adapters/<harness>/`. Cook links `/.claude/` or
`/.codex/` when you connect Claude or Codex. Antigravity reads `.agents/` natively.

| Path | Holds | Decided by |
| --- | --- | --- |
| `/AGENTS.md` | Instructions for every agent, whatever its harness or run. Each harness reads it natively | The team |
| `skills/` | One directory per skill with its `SKILL.md`. Codex and Antigravity read it natively; Claude through `/.claude/skills` | The team |
| `hooks/` | Shared hook scripts and their supporting files. Hook settings reach them from `$CLAUDE_PROJECT_DIR` with Claude, from the Git root with Codex, as `sh -c 'exec "$(git rev-parse --show-toplevel)/.agents/hooks/<script>"'`, and by paths relative to `.agents/` with Antigravity | The team |
| `memory/` | The traps sessions met in one area, a file each, read when `AGENTS.md` points to them; no secrets | The team |
| `agents/` | One Markdown file per subagent. Antigravity reads it natively. For connected Claude and Codex, Cook renders subagents into `adapters/<harness>/agents/` and links them from the harness directory | The team |
| `permission/policy.yaml` | Sets of commands and tools and the runs that allow, ask about or deny them. Claude loads the optional `base` from project settings, as does Codex in trusted projects. Antigravity gets it through the launcher | The team |
| `adapters/<harness>/` | Each harness's settings. Cook renders the base run into `permissions.allow`, `ask` and `deny` and the base run's choices in `claude/settings.json` and `antigravity/settings.json`, its choices in `codex/config.toml`, and `codex/rules/cook.rules`, each only while the policy sets it | Cook |
| `adapters/<harness>/`, every other key and file | Settings such as `permissions.disableBypassPermissionsMode`, `hooks`, `env` and `[mcp_servers]`, written in the harness's own format. Antigravity's hooks go in `.agents/hooks.json` | The team |
| `runs/` | One overlay per run but the base, for each harness, and `runs/README.md`, which says what each run leaves to each person or the machine | Cook |
| `bin/launch` | The launcher, which starts a run with its overlay and the flags for the choices it sets | Cook |
| `/.claude/`, `/.codex/` links | Committed, so a fresh clone, a cloud session or CI reads the setup with no cooking | Cook |
| `/.claude/settings.local.json` | Personal preferences and standing approvals | Each person; Cook never writes it |

After editing `permission/policy.yaml`, use the version in `cook.lock` and one `--harness` flag per harness the team
uses. The example includes all three.

```sh
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=antigravity --harness=claude --harness=codex
```

`cook help io.github.lmarqs.cookbook:agents:<version>#connect` lists its other parameters, and `cook --help`
Cook's own options.

## Ways of working

| Axis | Examples | Chosen | Lives in |
| --- | --- | --- | --- |
| Run | attended, worker, reviewer | Per session. Use the launcher for any run, including Antigravity's base run | `runs` in `permission/policy.yaml`, rendered to `adapters/` for the base and `runs/<run>/` for the others |
| Approvals, containment, network | who answers a prompt; the harness sandbox or a container; network on or off | By a run that sets them; otherwise by each person or machine | A run's `approvals`, `contain` and `network`, or [personal settings](#personal-settings) |
| Harness | Claude, Codex, Antigravity | Per person or loop runner | `adapters/<harness>/` |
| Model | Opus, Sonnet, GPT | Per person, or per entry in a loop runner | Personal settings, the runner's configuration or `--model`, never the policy |

## Launching

A run is a kind of session that `permission/policy.yaml` declares under `runs`. Start one through the launcher, which
adds the flags and the overlay in `runs/<run>/` the run sets; arguments after the harness, such as `--model <model>`,
pass through to it. `--print` before the run prints the command instead of running it. `runs/README.md` lists each
run and what it leaves to each person or the machine.

Use the command for a harness connected in this repository.

| Harness | Command |
| --- | --- |
| Claude | `.agents/bin/launch <run> claude [arguments...]` |
| Codex | `.agents/bin/launch <run> codex [arguments...]` |
| Antigravity | `.agents/bin/launch <run> antigravity [arguments...]` |

A plain `claude` or `codex` session uses the base run's project settings and each person's own settings. Codex
requires project trust. Launched Claude and Codex runs add their overlays. For Antigravity, the launcher passes
the base settings or the selected run's full settings to `agy`. For example, with a
run `worker` that sets `approvals: none` and `contain: external`, `.agents/bin/launch worker claude -p "<task>"` runs
inside the container it was started in, with Claude's sandbox off, and refuses every command the run does not allow.

Claude applies the project's allow rules only in a workspace someone has trusted, so start `claude` here once,
interactively, before relying on unattended runs. Codex loads `.codex/rules` only in a trusted project. A fresh
container is a workspace nobody has trusted. The transport that starts a launch in a container or jail sets up
Claude and Codex trust as needed and supplies the run's egress rules. Claude and Codex use the main checkout's trust
in worktrees, including Codex hook trust. Claude also reads the main checkout's `.claude/settings.local.json` there.
Codex trusts each hook as it was when accepted: after a cook or a pull changes `.codex/hooks.json`, start `codex` here
interactively and accept the hook review again, or Codex skips the changed hooks without a message.

## Loop runners

A loop runner, which runs agents over a series of tasks, often in worktrees, can rely on the paths above: `AGENTS.md`,
the links in `.claude/` and `.codex/`, `runs/README.md` and `bin/launch`. Cooking keeps them where they are.

- Set the runner's command to `.agents/bin/launch <run> <harness>` with the run its workers should be, such as
  `worker`, and leave the coordinator, if it has one, in a plain session or its own run. The run's `approvals: none`
  makes a worker refuse whatever would ask, instead of waiting for a person.
- The launcher never passes Claude's or Codex's bypass flags. Many runners pass them by default when they start a
  harness themselves; Claude refuses them while `adapters/claude/settings.json` has
  `"disableBypassPermissionsMode": "disable"` under `permissions`, a key the team writes. Codex keeps its rules under
  its bypass flag, but `--ignore-rules`, `--ignore-user-config` and a clone nobody trusted skip them, and
  `--approve-for-me` lets a reviewer approve the asks; configure Codex runners without them.
- How a worktree becomes runnable and how one is removed are in the Worktrees line of `/AGENTS.md`'s Quick
  reference.

## Personal settings

Each person customizes in their harness's own settings, never in this directory. A choice the policy leaves out, for
a plain session or a launched run, is decided there. `.claude/settings.local.json` holds one person's settings for
this project; Claude writes "don't ask again" approvals there. `~/.claude/settings.json`, `~/.codex/config.toml` and
`~/.gemini/antigravity-cli/settings.json` hold a person's settings for every project. This README recommends no value; for example, a person who wants Claude's
auto mode writes, in `~/.claude/settings.json`:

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
`approvals`, `contain` or `network` overrides the person's value for that run.

Claude reads an `AGENTS.md` only while no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` exists in its
directory or one above; any of them makes it skip that `AGENTS.md`. `.gitignore` keeps them out of commits, so none
reaches the team, but a local one still takes effect for whoever has it. Reading `AGENTS.md` needs Claude Code 2.1.277 or later.

This directory sets what the team shares, not what a person may do. A personal `allow` does not outrank a team `ask`
or `deny`, but anyone can still override the shared setup on their machine: `claude --setting-sources user` skips the
project's settings, the bypass refusal included, and `codex exec --ignore-rules` skips the rules. An organization that
must fix a rule or containment for everyone uses the harnesses' managed settings, outside the repository.
