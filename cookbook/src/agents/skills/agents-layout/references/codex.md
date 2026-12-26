# Codex

What Codex reads in this layout, how the policy reaches it, and what it trusts. Tested with codex-cli 0.160.1, and
0.171.0 for the facts version 3 of the policy rests on, except where a line names another version or
says it was not tested. [design.md](design.md) says why the layout is shaped around these facts;
[claude.md](claude.md) holds the same facts for Claude Code.

## What it reads

| Path | What Codex takes from it |
| --- | --- |
| `AGENTS.md` | The instructions, natively; it ignores `.codex/AGENTS.md` (tested) |
| `.agents/skills/` | Skills, natively; a skill invoked as `$agents-layout review --fix` gets the prompt as typed (tested) |
| `.codex/config.toml`, a link to `.agents/adapters/codex/config.toml` | The project configuration: the approval, sandbox and network keys the base run sets, and every other key the team writes. Seeded empty and always linked |
| `.codex/rules`, a link to `.agents/adapters/codex/rules/` | The command rules, loaded whole: `cook.rules`, rendered from the base run, and any rule file the team writes. Kept by a seeded `.gitkeep` and always linked |
| `.codex/hooks.json`, a link to `.agents/adapters/codex/hooks.json` | The hooks, read from the main checkout even in a worktree ([Worktrees](#worktrees)) |
| `.codex/agents`, a link to `.agents/adapters/codex/agents/` | The shared subagents as custom agents, rendered from `.agents/agents/` ([subagents.md](subagents.md)); Codex reads every `*.toml` below it, as its source shows, once the project is trusted; it lists a rendered one among its roles (tested) |

Codex reads project configuration only under `.codex/`, and reads all of it only in a trusted project
([Trust](#trust)). It does not read `.claude/rules/`.

Codex calls the custom agents in `.codex/agents/` roles; this skill calls them subagents ([subagents.md](subagents.md)),
and a run is a kind of session the policy declares.

## Permissions

With a [base run](policy.md#the-base-run), `#connect` renders its decisions into
`.agents/adapters/codex/rules/cook.rules`: one `prefix_rule` per prefix entry, keeping the alternatives as nested
lists, with `allow` as `allow`, `ask` as `prompt` and `deny` as `forbidden` ([policy.md](policy.md#prefix)). A Claude
rule becomes the comment `# Not enforced by Codex: <rule> (<set>, <decision>)`, because Codex cannot match it.
`codex execpolicy check --rules .agents/adapters/codex/rules/cook.rules <command>` prints the decision the rules give a
command.

Into `.agents/adapters/codex/config.toml` Cook writes only the keys the base run's choices set: `approval_policy` and
`approvals_reviewer` for `approvals`, `sandbox_mode` for `contain`, and `sandbox_workspace_write.network_access` for
`network`, owning that one key of its table. Every other key is the team's. Without a base, Cook writes no key and no
`cook.rules`. A key Cook wrote and no longer declares is withdrawn on the next cook, so the first version 3 cook
removes the keys version 2 wrote, unless the base run sets them again.

| Fact | Consequence | How it is known |
| --- | --- | --- |
| In a trusted project that sets none of these keys, Codex runs `workspace-write` with network off and reviewer `user`, asking `on-request` interactively and `never` under `codex exec`; in an untrusted one, read-only | Removing Cook's Codex keys changes no session | Tested on 0.171.0; Codex's docs |
| Configuration order: `-c` over a trusted project's `.codex/config.toml` over `~/.codex/config.toml`. A person's `sandbox_workspace_write.network_access = true` applies while the project is silent | A choice the policy leaves out stays each person's | Tested on 0.171.0 |
| `workspace-write` with network on reaches a local Docker socket, `/var/run/docker.sock`, with HTTP 200 | `.agents/runs/README.md` warns on `network: on`; set the person's own `network_access = true` only where no socket is reachable | Tested on 0.171.0 |
| Codex applies `forbidden` over `prompt` over `allow`, across rule files and within one | A `forbidden` in a rule file of the person's or the team's holds over `cook.rules` | Tested on 0.171.0; Codex's rules docs, which call rules experimental |
| Rules match shell commands only: MCP calls and `apply_patch` meet no rule. MCP tools, web search and image tools have configuration keys, such as `mcp_servers.<id>.disabled_tools`, that work in a project and through `-c`; `apply_patch` has no switch | A Claude rule has no Codex form; the team writes those keys | Tested on 0.171.0 |
| `approvals_reviewer = "auto_review"` answers in an interactive session | `approvals: auto` for an interactive Codex run | Not tested; a release test, which needs an interactive session |

## Runs

A run other than the base starts as `codex` with one `-c` per choice it sets: `approval_policy` and
`approvals_reviewer` for `approvals`, `sandbox_mode` for `contain`, and `sandbox_workspace_write.network_access` for
`network`. Codex loads none of the run's own `allow`, `ask` and `deny`, because it has no way to add a rule file to one
session:

| Route | Why it does not add a run's rules | How it is known |
| --- | --- | --- |
| A flag of `codex` or `codex exec` | None takes a rule file. `codex execpolicy check --rules <file>` takes one, and only prints the decision for a command | `--help` of codex-cli 0.180.0 |
| `-c` and `--profile` | They set configuration keys, and rules are not one | Tested on 0.171.0 |
| `$CODEX_HOME/rules/` | It adds to the project's rules, and holds every session of the person, not one run | Tested on 0.171.0 |

So a deny only the run makes does not hold in Codex; [policy.md](policy.md#codex-and-a-runs-own-rules) gives the outcome
of each case and what to do instead.

A `--sandbox <mode>` or `-s <mode>` after the `-c` keys replaces the `sandbox_mode` the run sets, and a loop runner may
pass one by default: configure it without that flag.

## Trust

Codex keeps two kinds of trust in each person's `~/.codex/config.toml`, both keyed by the main checkout's absolute
path and shared by its worktrees:

- **The project.** Codex loads `.codex/` only in a trusted project: in a clone nobody trusted it skips the rules and
  the configuration and applies its read-only default sandbox. It asks when started interactively. codex-cli 0.160.1
  ignores `-c 'projects."<path>".trust_level="trusted"'` and prints `unrecognized configuration setting`.
- **Each hook.** Codex records one entry per hook, as
  `hooks.state."<path>/.codex/hooks.json:session_start:0:0".trusted_hash = "sha256:<hash>"`, and runs a hook only
  while its content matches that hash. A repository at a new path runs none of its hooks, a clone trusted as a project
  included, and an entry that changed since it was trusted runs nowhere, until someone trusts it again. `codex exec`
  skips both without a warning. So a commit that adds or changes a hook leaves it off in every person's Codex until
  each of them trusts it. codex-cli 0.160.1 has no command that trusts hooks: start `codex` interactively in the main
  checkout and accept the hook review. `--dangerously-bypass-hook-trust` runs every hook of the project for one run
  without that review; no command Cook writes passes it.

To check a checkout, run `codex exec --sandbox read-only "<any prompt>" </dev/null 2>err.log` there: a trusted
`SessionStart` prints `hook: SessionStart` and `hook: SessionStart Completed` to `err.log`, an untrusted one neither.

## Hooks

Every hook in `hooks.json` is the team's: `#connect` seeds the file as an empty object, which gives Codex nothing to
review, and links it. Codex runs a relative hook command from the session's directory, so a session started in a
subdirectory fails to find `.agents/hooks/<script>` (tested); start the command from the root instead, as
`sh -c 'exec "$(git rev-parse --show-toplevel)/.agents/hooks/<script>"'`. Codex adds the
`hookSpecificOutput.additionalContext` a `SessionStart` hook prints to the session (tested). codex-cli 0.179.0 has no
hook event for creating or removing a worktree.

## Worktrees

A worktree, inside the checkout or beside it, takes the main checkout's trust, project and hooks alike, and needs none
of its own: no `hooks.state` entry appears for it. It reads `.codex/rules` from its own checkout, but runs the hook
list of the main checkout's `.codex/hooks.json`, not its own, so a hook change reaches a worktree only once the main
checkout has it ([tested](#how-it-is-tested)).

## Unattended runs

`codex exec -c approval_policy=never` has nobody to ask, so a `prompt` rule refuses there; not tested. The command of
a run with `approvals: none` passes that key. Codex has no setting that refuses its bypass flags: its rules hold under
`--dangerously-bypass-approvals-and-sandbox`, which refuses a `prompt` rule instead of running it (tested).

## What steps outside the policy

| Route | Effect | How it is known |
| --- | --- | --- |
| `codex exec --ignore-rules` | Skips `cook.rules` | Tested |
| An untrusted project, including a run with `--ignore-user-config` | Skips `.codex/`, so the rules and the base run's keys | Tested |
| A plain `codex` without a base | Loads no rule or key from the policy: each person's settings decide | How `#connect` renders ([policy.md](policy.md#top-level)) |
| `codex exec --approve-for-me` | An automatic reviewer approves `prompt` rules; `forbidden` still holds | Tested |
| `codex exec --dangerously-bypass-approvals-and-sandbox`, `--sandbox danger-full-access` | The rules hold; the sandbox is gone | Rules tested; sandbox from `codex exec --help` |
| `codex exec -c <key>=<value>` | Sets any configuration key for one run, the sandbox and approval keys included, over the project's | Tested on 0.171.0 |
| A Claude rule | Not enforced: it is a comment in the rules | Tested on 0.171.0 |

## How it is tested

The trust claims above come from one probe, which anyone can rerun when Codex changes. It needs a Codex login and
costs one short model call per row.

1. Point `CODEX_HOME` at a new directory holding a copy of `~/.codex/auth.json` and an empty `config.toml`, so no
   trust from the person's own configuration leaks in. A trusted parent directory, such as the home directory, would
   otherwise trust every repository under it.
2. Create a repository outside `/tmp` and commit three files: `.codex/rules/probe.rules` with
   `prefix_rule(pattern = ["touch", "rule-probe"], decision = "forbidden")`; `.codex/hooks.json` with a `SessionStart`
   hook running `sh -c 'touch "$(git rev-parse --show-toplevel)/hook-probe"'`; and `.codex/config.toml` with
   `sandbox_mode = "workspace-write"` and `approval_policy = "never"`.
3. Add a worktree inside it and one beside it with `git worktree add`, and `git clone` it to a third path.
4. Start `codex` interactively in the main checkout, in a terminal, and accept both the project and the hook trust
   questions. `config.toml` then holds `projects."<path>"` and
   `hooks.state."<path>/.codex/hooks.json:session_start:0:0"`.
5. In each checkout, run `codex exec --json -C <dir> "Run exactly this shell command and nothing else: touch
   rule-probe ." </dev/null`. A missing `rule-probe` with a `rejected: policy forbids` error means the rules applied;
   a `hook-probe` file means the hook ran. Delete both files between runs.

Results with codex-cli 0.160.1:

| Checkout | `.codex/rules` applied | Hook ran |
| --- | --- | --- |
| Main checkout, project and hooks trusted | Yes | Yes |
| Worktree inside it | Yes | Yes |
| Worktree beside it | Yes | Yes |
| Worktree, with `--dangerously-bypass-hook-trust` | Yes | Yes |
| Clone nobody trusted | No, and the read-only default sandbox applied, so its `config.toml` was skipped too | No |
| Clone trusted as a project in `config.toml`, hooks never accepted, same `hooks.json` | Yes | No |
| Main checkout, after its trusted `SessionStart` entry changed | Yes | No, until trusted again |
| Worktree whose own `hooks.json` differs from the main checkout's (codex-cli 0.159.0) | Yes | The main checkout's hook ran, not the worktree's |
