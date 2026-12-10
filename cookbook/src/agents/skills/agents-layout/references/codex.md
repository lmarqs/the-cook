# Codex

What Codex reads in this layout, how the policy reaches it, and what it trusts. Tested with codex-cli 0.160.1, and
0.171.0 for the facts version 3 of the policy and the launcher rest on, except where a line names another version or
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
| Codex applies `forbidden` over `prompt` over `allow`, across rule files and within one | The base and an overlay layer as for Claude | Tested on 0.171.0; Codex's rules docs, which call rules experimental |
| Rules match shell commands only: MCP calls and `apply_patch` meet no rule. MCP tools, web search and image tools have configuration keys, such as `mcp_servers.<id>.disabled_tools`, that work in a project and through `-c`; `apply_patch` has no switch | A Claude rule has no Codex form; the team writes those keys | Tested on 0.171.0 |
| `approvals_reviewer = "auto_review"` answers in an interactive session | `approvals: auto` for an interactive Codex run | Not tested; a release test, which needs an interactive session |

## Runs and the launcher's Codex home

A run other than the base needs rules the base does not have, and Codex has one way to add them: `$CODEX_HOME/rules/`
adds to the project's rules, while `-c` and `--profile` cannot add rules (tested on 0.171.0). So Cook renders each such
run's overlay to `.agents/runs/<run>/codex/rules/run.rules`, and `.agents/bin/launch <run> codex` builds a Codex home
for that one launch.

### The launcher's Codex home

| Step | What the launcher does | Why |
| --- | --- | --- |
| Where | A new directory per launch, `${XDG_STATE_HOME:-~/.local/state}/cook/codex/<run>.XXXXXX` | Parallel runs, such as a loop runner's workers, never share one |
| Login | Links the person's `auth.json` when it exists; otherwise warns on standard error and goes on | A login kept in the OS keyring has none, and whether a launched run finds it is untested: until the release test passes, use file storage, `cli_auth_credentials_store = "file"`, for launched runs |
| Sessions | Links the person's `sessions/`, creating it first, and not `history.jsonl` | Two homes sharing `sessions/` write cleanly, a dangling `sessions` link loses every rollout silently, and `codex exec` writes no history (tested on 0.171.0) |
| Instructions | Links the person's `AGENTS.md`, `skills/` and `prompts/`, each when it exists | A launched run keeps the person's own instructions, skills and prompts, as a plain `codex` does |
| Configuration | Copies the person's `config.toml`, which carries `cli_auth_credentials_store` for a keyring login, without its table for the main checkout, then adds that table with `trust_level = "trusted"` | Codex trusts a worktree when its own path or the main checkout's is trusted (tested on 0.171.0); a person who declined to trust the project has `trust_level = "untrusted"` there, under which Codex skips `.codex/` and `cook.rules`, the base run's denies included. Launching a run is consent to the project's setup, so the launch trusts it even for that person; their own Codex outside the launcher stays untrusted |
| Rules | Copies the run's `run.rules` into the home's `rules/` as `cook-run.rules`, and links each of the person's own rule files beside it; refuses to start, with exit code 2, when `run.rules` is missing | A composed home authenticates and applies both rule sets (tested on 0.171.0), so a person's `forbidden` still holds, and a rule Codex saves during the run lands in the person's file; without `run.rules` the run would start with the base's grants and none of its own denies |
| Nesting | Keeps the person's home in `COOK_CODEX_BASE` | A run that launches another links the person's login, not its own |
| Cleanup | Removes the home when Codex exits, keeping Codex's exit code if that fails; at each launch, removes homes older than 7 days whose launcher, recorded in `launcher.pid`, has exited | A home keeps its age while Codex writes through its links, so a sweep by age alone would delete a long run's home mid-run; a child Codex 0.171.0 leaves behind, such as a plugin marketplace sync, can still be writing into the home |
| Signals | Runs Codex as a child and forwards TERM, INT and HUP to it as TERM | `sh` starts a background job with INT ignored (tested), so cancelling a run or losing an ssh connection stops Codex |

Every launch but the base's passes `--dangerously-bypass-hook-trust`, so the project's hooks run in a home that holds
no hook trust ([Trust](#trust)), and one `-c` per choice the run sets. For a run that sets `contain`, the launcher drops
a caller's `--sandbox <mode>`, `--sandbox=<mode>` and `-s <mode>`, which would override the `sandbox_mode` the policy
sets: ralph-tui 0.12 always passes `--sandbox`. With ralph-tui's arguments, `exec --json --sandbox workspace-write -`,
a run with `contain: external` ran `danger-full-access` (tested on 0.171.0). A run that leaves `contain` out keeps it.
The launcher checks codex-cli is at least 0.171.0, the tested version. `--print` builds no home and prints only the
command.

Tested on 0.171.0 with a real Codex: TERM to the launcher while Codex ran a command stopped Codex and the command
within 0.2 s and removed the home; a prompt piped to the launcher reached `codex exec -`; and a Codex run launched
inside another, in a linked worktree, linked the person's login through `COOK_CODEX_BASE`, answered, and refused both
the project's and the run's `forbidden` commands. Not tested, a release test: whether a person whose login is in the
OS keyring starts a launched run logged in. Codex may key the keyring entry by `CODEX_HOME`, which is new for each
launch (inference), so use file storage for launched runs until that test passes.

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
  skips both without a warning. So a cook that changes `hooks.SessionStart`, such as the first one in a repository
  whose team had its own entry, turns the session start off in every person's Codex until each of them trusts it
  again. codex-cli 0.160.1 has no command that trusts hooks: start `codex` interactively in the main checkout and
  accept the hook review. `--dangerously-bypass-hook-trust` runs the hooks for one run.

To check a checkout, run `codex exec --sandbox read-only "<any prompt>" </dev/null 2>err.log` there, without the
bypass flag: a trusted `SessionStart` prints `hook: SessionStart` and `hook: SessionStart Completed` to `err.log`, an
untrusted one neither.

## Hooks

`#connect` owns `hooks.SessionStart` in `hooks.json`. Codex runs a relative hook command from the session's
directory, so a session started in a subdirectory fails to find `.agents/hooks/session-start` (tested); the command
starts from `git rev-parse --show-toplevel` instead, runs the dispatcher with the argument `codex`, and Codex adds the
`additionalContext` it prints to the session (tested). codex-cli 0.160.1 has no hook event for creating or removing a
worktree. Every other event under `hooks` is the team's.

## Worktrees

A worktree, inside the checkout or beside it, takes the main checkout's trust, project and hooks alike, and needs none
of its own: no `hooks.state` entry appears for it. It reads `.codex/rules` from its own checkout, but runs the hook
list of the main checkout's `.codex/hooks.json`, not its own, so a hook change reaches a worktree only once the main
checkout has it ([tested](#how-it-is-tested)).

## Unattended runs

`codex exec -c approval_policy=never` has nobody to ask, so a `prompt` rule refuses there; not tested. A launched run
with `approvals: none` gets exactly that flag. Codex has no setting that refuses its bypass flags: its rules hold under
`--dangerously-bypass-approvals-and-sandbox`, which refuses a `prompt` rule instead of running it (tested), and the
launcher never passes it.

## What steps outside the policy

| Route | Effect | How it is known |
| --- | --- | --- |
| `codex exec --ignore-rules` | Skips `cook.rules` and the run's rules | Tested |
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
