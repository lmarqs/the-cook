@help('''
Connects each selected harness to the shared agent layout: renders the shared policy's base run into its settings
under `.agents/adapters/<harness>/` and every other run into an overlay under `.agents/runs/`, writes
`.agents/bin/launch`, which starts each run, links the harness's own directory, `.claude/` or `.codex/`, to its settings
and to the shared directories, and runs every script in `.agents/hooks/session-start.d/` when a session starts. With a
`--worktree-*` param, it also has Claude Code create its worktrees under one directory, set them up and tear them down
with the team's scripts. Each harness reads `AGENTS.md` natively and reaches hooks and memory by their paths. The
links are committed, so a fresh clone needs no cooking; Git ignores everything else in the harness directories.

## API

```sh
# A team that uses Claude Code only
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude
# A team that uses Claude Code, Codex and Antigravity
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude --harness=codex --harness=antigravity
# A new repository: the layout and its connection in one invocation
cook io.github.lmarqs.cookbook:agents:<version>#seed io.github.lmarqs.cookbook:agents:<version>#connect \
--harness=claude
# Claude Code's worktrees at .worktrees/<name>, set up and torn down by the team's scripts
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude \
--worktree-setup=.worktrees/setup --worktree-teardown=.worktrees/teardown
# Worktrees on branches named worktree-<name>, each starting at the session's own HEAD, fetching only on request
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude --worktree-branch-prefix=worktree- \
--worktree-base=head --worktree-fetch=never
```

Any `--worktree-*` param writes the worktree hook, and needs `--harness=claude`; the others take their defaults.

| Param | Value | Default |
| --- | --- | --- |
| `--worktree-root` | The directory holding the worktrees, by its path from the repository root | `.worktrees` |
| `--worktree-setup`, `--worktree-teardown` | An executable, by its path from a worktree's root | None: no setup \
or teardown |
| `--worktree-base` | `fresh`, the remote's default branch, or `head`, the `HEAD` of the checkout the session runs in, \
the hook input's `cwd` | `fresh` |
| `--worktree-fetch` | `stale`, fetching the remote once its last fetch is a day old; `always`; or `never` | `stale` |
| `--worktree-remote` | The remote whose default branch `fresh` starts from and `remove` checks against | `origin` |
| `--worktree-branch-prefix` | What a worktree's branch adds before its name, such as `worktree-` | None |

Paths other recipes, launchers and people rely on:

| Path | What it is |
| --- | --- |
| `.agents/adapters/<harness>/` | Each harness's settings; Cook owns only the keys it renders, and the team writes the \
rest |
| `.agents/bin/launch [--print] <run> <claude\\|codex\\|antigravity> [arguments...]` | Starts a run of the policy on a \
harness, with the flags and overlay the run sets and the arguments after the harness passed on; `--print` prints the \
command, one argument per line |
| `.agents/runs/README.md` | What each run leaves to each person or the machine, and what Codex and Antigravity cannot \
enforce |
| `.agents/hooks/session-start.d/<name>.sh` | Session context: each script's standard output reaches every connected \
harness when a session starts, in name order, with the harness name, `claude`, `codex` or `antigravity`, as `$1`. A \
tool recipe writes its script there when the person names a path in it by a parameter of that recipe; the team writes \
its own beside them |
| `.agents/hooks/worktree` | Run as `worktree create` or `worktree remove` with Claude Code's `WorktreeCreate` or \
`WorktreeRemove` input on standard input; `create` prints the worktree's absolute path as its last line. Run as \
`worktree prune [--dry-run] [--older-than=<hours>]` by a person or an agent, never from a hook |
| `.claude/settings.json`, `.claude/skills`, `.claude/agents` | Where Claude Code reads the layout |
| `.codex/config.toml`, `.codex/rules`, `.codex/hooks.json`, `.codex/agents` | Where Codex reads the layout |
| `.agents/hooks.json`, `.agents/adapters/antigravity/settings.json` | Where Antigravity reads hooks and base-run \
settings (passed via `--settings` by the launcher); it reads `AGENTS.md`, `.agents/skills/` and `.agents/agents/` \
natively |

## Consumes

- Claude Code, Codex and Antigravity CLI (`agy`) read what it writes; written for Claude Code 2.1.304, Codex 0.160.1
  and Antigravity CLI 1.5.22, with the session-start hooks tested on Claude Code 2.1.306, and the runs on Claude Code
  2.1.340 to 2.1.341 and codex-cli 0.171.0. The launcher needs `sh`, `git`, `mktemp` and `awk`, Claude Code 2.1.302 or
  later for a run that sets `approvals`, codex-cli 0.171.0 or later, and Antigravity CLI 1.5.22 or later for a run that
  renders settings.
- `.agents/permission/policy.yaml` in the draft, the team's, at version 3: its `sets` name entries, and each of its
  `runs` allows, asks or denies sets and may set `approvals`, `contain` and `network`. The run `base` names renders
  into each harness's settings, which every session loads; every other run into its overlay and the launcher. A choice
  no run sets renders nothing, so each person's settings decide it. A policy of another version, or one Cook could not
  render as written, such as a run looser than the base, is refused, and nothing is written. When absent, the starter
  is seeded, whose base run grants nothing.
- `.agents/agents/*.md` in the draft, the team's: one subagent each, with `name`, `description` and a `claude` and a
  `codex` map in its front matter, then the prompt. A file that breaks this, or a directory there, is refused, and
  nothing is written; the `agents-layout` skill's `references/subagents.md` gives the schema.
- `.agents/hooks/session-start.d/*.sh` at run time, from tool recipes and the team: the dispatcher runs each with `sh`.
  `sh`, `awk` and, for Codex, `git` must be on the path.
- The `--worktree-setup` and `--worktree-teardown` executables at run time, committed by the team; the worktree hook
  needs `sh`, `sed`, `find` and `git`. The worktree hooks are written for Claude Code 2.1.308 and tested with it.
- A file or directory already at a link's path, such as a committed `.codex/config.toml` or `.claude/skills/`, is
  refused, and nothing is written: move its contents where the message says, delete it, and cook again. A link there
  is replaced.
- By hand first: cook `io.github.lmarqs.cookbook:agents:<version>#seed` to create `AGENTS.md` and the policy, and
  edit the policy.

## Produces

| Target | Part | When | Kind |
| --- | --- | --- | --- |
| `.agents/permission/policy.yaml` | Starter policy | Always, when absent | seed |
| `.agents/README.md`, `.agents/<directory>/.gitkeep` | The shared directories | Always, when absent | seed |
| `.agents/hooks/session-start` | The session-start dispatcher, mode 0755 | Always | owned |
| `.agents/adapters/claude/settings.json` | From the base run: `permissions.allow`, `ask` and `deny`, each while it \
has rules; `permissions.disableAutoMode` for `approvals: human`, `permissions.defaultMode` for `approvals: none` and \
`sandbox.enabled` for `contain`, each while the base run sets it | `--harness=claude` and the policy has a base | \
owned |
| `.agents/adapters/claude/settings.json` | `hooks.SessionStart`, running \
`"$CLAUDE_PROJECT_DIR"/.agents/hooks/session-start claude` | `--harness=claude` | owned |
| `.agents/hooks/worktree` | The worktree hook, mode 0755, with the `--worktree-*` settings | A `--worktree-*` \
param | owned |
| `.agents/adapters/claude/settings.json` | `hooks.WorktreeCreate` and `hooks.WorktreeRemove`, running \
`"$CLAUDE_PROJECT_DIR"/.agents/hooks/worktree create` and `... remove` | A `--worktree-*` param | owned |
| `.claude/settings.json` | A link to `../.agents/adapters/claude/settings.json` | `--harness=claude` | link |
| `.agents/runs/<run>/claude/settings.json` | The run's overlay: `permissions.allow`, `ask` and `deny` layered over \
the base, `permissions.disableAutoMode` for `approvals: human` and `sandbox.enabled` for `contain`; the launcher \
passes it with `--settings` | `--harness=claude` and a run, not the base, whose overlay has keys | owned |
| `.claude/skills` | A link to `../.agents/skills`, where Claude finds skills | `--harness=claude` | link |
| `.agents/adapters/claude/agents/<name>.md` | Each subagent in `.agents/agents/`, in Claude Code's format | \
`--harness=claude` and a subagent exists | owned |
| `.claude/agents` | A link to `../.agents/adapters/claude/agents` | `--harness=claude` and a subagent exists | link |
| `.agents/adapters/codex/config.toml` | From the base run: `approval_policy` and `approvals_reviewer` for \
`approvals`, `sandbox_mode` for `contain` and `sandbox_workspace_write.network_access` for `network`, each while the \
base run sets it | `--harness=codex` and the policy has a base | owned |
| `.agents/adapters/codex/hooks.json` | `hooks.SessionStart`: one entry for `startup\\|resume\\|clear` running the \
dispatcher with `codex`, found from the root that `git rev-parse --show-toplevel` prints | `--harness=codex` | owned |
| `.agents/adapters/codex/rules/cook.rules` | The section `commands`: the argument line, one `prefix_rule` per \
prefix entry of the base run's decisions, then a comment per Claude rule, which Codex cannot enforce | \
`--harness=codex` and the base run's decisions hold entries | owned |
| `.agents/runs/<run>/codex/rules/run.rules` | The run's overlay rules, after a line naming the recipe, its arguments \
and the run; the launcher copies it into the run's own Codex home | `--harness=codex` and a run, not the base | owned |
| `.codex/config.toml`, `.codex/hooks.json`, `.codex/rules` | Links to the files of the same names in \
`../.agents/adapters/codex/` | `--harness=codex` | link |
| `.agents/adapters/codex/config.toml`, `.agents/adapters/codex/rules/.gitkeep` | Empty, so the links always resolve | \
`--harness=codex`, when absent and Cook writes nothing into it | seed |
| `.agents/adapters/codex/agents/<name>.toml` | Each subagent in `.agents/agents/`, in Codex's custom agent format | \
`--harness=codex` and a subagent exists | owned |
| `.codex/agents` | A link to `../.agents/adapters/codex/agents` | `--harness=codex` and a subagent exists | link |
| `.agents/adapters/antigravity/settings.json` | From the base run: `permissions.allow`, `ask` and `deny`, each while \
it has rules; `agentMode` and `toolPermission` for `approvals`, and `enableTerminalSandbox` for `contain`, each while \
the base run sets it; passed via `--settings` by the launcher | `--harness=antigravity` and the base run renders \
settings | owned |
| `.agents/hooks.json` | `cook-session-start`: a `SessionStart` command hook running `./hooks/session-start \
antigravity` from `.agents/` | `--harness=antigravity` | owned |
| `.agents/runs/<run>/antigravity/settings.json` | Full effective settings for the run (merging the base run): \
`permissions.allow`, `ask` and `deny`, `agentMode`, `toolPermission` and `enableTerminalSandbox`; passed via \
`--settings` by the launcher | `--harness=antigravity` and a run, not the base, that renders settings | owned |
| `.agents/bin/launch` | The launcher, mode 0755: one case per run and harness | A harness and the policy has \
a run | owned |
| `.agents/runs/README.md` | One entry per run: the choices it leaves to each person, for the base run, or to the \
machine; the sets the base run leaves to each person's mode; with `--harness=codex` or `--harness=antigravity`, the \
Claude rules it does not enforce; and warnings for `network: on` and a base run with `contain: external` | A harness \
and the policy has a run | owned |
| `.gitignore` | The section `harnesses`: the argument line; each selected harness's directory re-included over an \
earlier rule, then its contents ignored except the links above, all committed; and `CLAUDE.md`, `CLAUDE.local.md` and \
`**/.claude/CLAUDE.md`, which would make Claude skip `AGENTS.md` | Always | owned |

Cooking with fewer harnesses removes the outputs of the ones left out, removing a run from the policy removes its
overlays and launcher cases, and cooking without a `--worktree-*` param removes the worktree hook and its keys.

`.claude/` and `.codex/` hold only the links, and the links are committed: a clone, a worktree, a cloud session or a CI
job reads the layout with no cooking and no Cook installed. Everything else a harness writes there for one machine,
such as `.claude/settings.local.json`, stays out of Git, so a file the team shares goes under `.agents/`. The
`agents-layout` skill's `references/design.md` gives the reason and its cost.

Never touches: `AGENTS.md`; every other key in the adapter files, such as the other events under `hooks`, `env`,
`[mcp_servers]` or `permissions.disableBypassPermissionsMode`, which the team writes in the file and cooking keeps;
the scripts in `.agents/hooks/session-start.d/`; the `--worktree-setup` and `--worktree-teardown` executables;
`.claude/settings.local.json` and anything else a harness writes in its own directory.

## Connections

| Contact | Made by |
| --- | --- |
| The layout to each harness | The person, by `--harness` |
| The policy to each harness's settings | Cook, rendering the team's policy |
| A tool's session context to every harness | The person, naming a path in `.agents/hooks/session-start.d/` by a \
parameter of the tool's recipe; the team, writing its own there |
| A run to a harness | The session, launching `.agents/bin/launch <run> <harness>`; the Launching table in \
`.agents/README.md` lists the commands |
| A run's overlay to its harness | Cook, by the flags of the run's case in `.agents/bin/launch` |
| The team's other hooks to each harness | The team, under `hooks` in `.claude/settings.json`, \
`.agents/adapters/codex/hooks.json`, and other top-level keys in `.agents/hooks.json` |
| Shared skills to Claude | Cook, by the `.claude/skills` link |
| Where Claude Code's worktrees go | The person, by `--worktree-root` |
| What makes a new worktree ready to run | The person, by `--worktree-setup`, naming the team's executable |
| What stops and deletes a worktree's local state | The person, by `--worktree-teardown`, naming the team's \
executable |
| Where a new worktree's branch starts | The person, by `--worktree-base` and `--worktree-remote` |

`io.github.lmarqs.cookbook:agents:<version>#seed` creates the layout this recipe connects: cook it first, or before
this recipe in the same invocation. Every cook names every harness the team uses. Scripts in `session-start.d/` are
read when a session starts, so a recipe that writes one can be cooked before or after this one.

## Run-time effects

`.agents/hooks/session-start <harness>` runs every `.agents/hooks/session-start.d/*.sh` with `sh`, in name order, with
the harness name as `$1`, no standard input, and standard error discarded. It joins their standard output and prints
it once as `{"hookSpecificOutput":{"hookEventName":"SessionStart","additionalContext":"<text>"}}` for Claude Code and
Codex, or `{"injectSteps":[{"systemMessage":{"systemMessage":"<text>"}}]}` for Antigravity. It prints nothing when the
directory is missing or the scripts print nothing, and always exits 0. Name a script with a number first, such as
`20-<tool>.sh`, to place it in the order.

`.agents/bin/launch <run> <harness>` works from any directory of the repository or its worktrees. For Claude Code and
Codex, the base run's case starts the harness with only the arguments given, since every session loads its settings;
for Antigravity, plain `agy` does not auto-load `.agents/adapters/antigravity/settings.json`, so every run that renders
settings checks `agy` is at least 1.5.22 and passes `--settings` with the adapter file (base) or overlay file (other
runs). Any other run's case checks the harness's version, then adds a flag for each choice the run sets and its
overlay. Claude Code and Antigravity replace the launcher, through `exec`. For Codex, the launcher builds a Codex home
of its own for the launch, under
`${XDG_STATE_HOME:-~/.local/state}/cook/codex/`: it links the person's `auth.json`, `sessions/`, `AGENTS.md`,
`skills/`, `prompts/` and rule files, each when it exists, copies the person's `config.toml`, trusts the main
checkout, which covers its worktrees, even for a person who declined to trust it, since launching a run is consent to
the project's setup, and copies the run's rules, refusing to start without them. Without an
`auth.json` it warns on standard error and goes on: a login kept in the OS keyring is untested for launched runs.
It keeps the person's Codex home in `COOK_CODEX_BASE`, so a run launched from a run uses the person's login. Codex
runs as a child: `TERM`, `INT` and `HUP` to the launcher reach it as `TERM`, and the home is removed once Codex exits;
a home older than seven days whose launcher has exited is removed at the next launch. `--print` builds no home.
`--version` alone prints each connected harness's version, as a loop runner checks its agent command. The launcher
exits with the harness's code, 2 for a usage error, an unknown run or harness, or a run's missing rules, and 3 when
the harness is missing or older than the run needs.

`.agents/hooks/worktree create` reads `name` from its input; the branch is `<branch-prefix><name>`, and its worktree
`<root>/<branch>`, under the main checkout, the first entry of `git worktree list`. When the hook created that worktree,
it prints its path and does nothing else, as Claude Code does when a name is used again; a worktree whose directory was
deleted is pruned and added again. It marks each worktree it creates with a `cook-worktree` file in the worktree's Git
directory, and exits 1 for a worktree at that path without one. An existing branch is checked out as it is. A new branch
starts, without tracking anything, at the remote's default branch under `fresh`, after fetching as `--worktree-fetch`
says, and at the `HEAD` of the checkout named by the input's `cwd` under `head`. With no remote, or a remote whose
default branch is unknown, it starts at the main checkout's `HEAD`, and the hook says so on standard error. With
`--worktree-setup`, the hook then runs that executable from the worktree's root, with its output on standard error. If
the executable is missing, not executable or fails, the hook removes the worktree, and the branch if it made it, and
exits 1, so Claude Code creates nothing. Otherwise it prints the worktree's path last.

`.agents/hooks/worktree remove` reads `worktree_path`, and exits 1, keeping the worktree, when the hook did not create
it. With `--worktree-teardown`, it runs that executable from the worktree's root; if the executable is missing, not
executable or fails, the hook exits 1 and keeps the worktree. It then removes the worktree and the directories under the
root it leaves empty. It deletes the branch the worktree's path names, whichever branch the worktree had checked out,
once `git cherry` finds every patch on it on the main checkout's `HEAD` or, fetched as `--worktree-fetch` says only when
the branch is not on `HEAD`, on the remote's default branch, so a branch merged, rebased or cherry-picked there counts;
otherwise it keeps the branch and says so on standard error.

A setup or teardown committed on the main checkout's `HEAD` but missing from the worktree is skipped with a line on
standard error: the branch predates it. One missing from the main checkout's `HEAD` too still fails.

`.agents/hooks/worktree prune` goes through `git worktree list` and removes, as `remove` does, each worktree under the
root that the hook created, once it is not locked, does not hold the directory prune runs from, has no file or Git
state changed in the last `--older-than` hours, 24 by default and none with `0`, has no uncommitted or untracked files,
and both its checked-out commit and the branch its path names landed as `remove` checks them. It prints
`worktree: removed <path>`, or `worktree: kept <path>, <reason>` for each worktree the hook created that it keeps, on
standard error, and passes over the others silently. `--dry-run` prints `would remove` in place of removing. It exits 1
when a worktree it would remove stays, such as when its teardown fails, after going through the rest.

A fetch takes only the remote's default branch once `<remote>/HEAD` names it, and the whole remote before. A fetch and
the lookup of the remote's default branch never wait for a password, a passphrase or a host key: they run with
`GIT_TERMINAL_PROMPT=0` and, unless `GIT_SSH_COMMAND`, `GIT_SSH` or `core.sshCommand` names another, with
`ssh -o BatchMode=yes`. Each is stopped after ten seconds. A failed or stopped fetch leaves the branches as last
fetched, and the hook then skips the lookup.

## Re-cooking

Repeat the arguments on the opening line of the `harnesses` section in `.gitignore`, or of the `commands` section in
`cook.rules`, such as `# io.github.lmarqs.cookbook:agents#connect --harness=claude --harness=codex \
--worktree-setup=.worktrees/setup`. Cook again after editing the policy, and after deleting `.claude/` or `.codex/` to
recreate the links. A newer version rewrites the keys, links, files and sections it owns; the team's keys, the scripts
in `session-start.d/` and the seeded files stay as they are. A cook that changes the `hooks.SessionStart` entry in
Codex's `hooks.json` leaves it untrusted for every person until each accepts it again, as Traps says. Under
`cook check`, an overlay, a launcher case, a choice key or `cook.rules` shows as a change once the policy gains the
run, the choice or the rules, until the recipe is cooked again.

## Traps

- Claude Code ignores the project's allow rules in a workspace nobody has trusted (tested on 2.1.341), as a fresh
  container presumably is, and Codex loads `.codex/rules` only in a trusted project: start each once, interactively,
  in the main checkout, and have whatever moves a launch into a container accept the trust before launching.
- A launched Codex run whose person keeps the login in the OS keyring is untested and may start logged out: use file
  storage, `cli_auth_credentials_store = "file"` in `~/.codex/config.toml`, then `codex login`, until the release test
  passes.
- Claude's bypass mode stays available until the team writes `"disableBypassPermissionsMode": "disable"` under
  `permissions` in `.agents/adapters/claude/settings.json`; no `--settings` file lifts it then, and no flag except
  `--setting-sources user`, which skips all project settings. The launcher never starts a run in bypass mode.
- Codex trusts each hook per absolute path of the main checkout's `.codex/hooks.json` and by the entry's hash,
  recorded in `~/.codex/config.toml` and shared by its worktrees, so a new clone runs none of them, the session start
  included, and a cook that changes an entry turns it off for everyone, until each person trusts it again in an
  interactive `codex` in the main checkout, or a run passes `--dangerously-bypass-hook-trust`, as the launcher does
  for every run but the base; Codex prints no warning when it skips them. Worktrees run the main checkout's hook
  list, not their own.
- A `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` in the directory of an `AGENTS.md` or one above makes Claude
  Code skip that `AGENTS.md`. Claude Code older than 2.1.277 reads no `AGENTS.md`.
- Codex rules match shell commands only: a Claude rule, such as `mcp__github__*`, reaches no Codex run, and neither
  MCP calls nor `apply_patch` meet a rule (tested on 0.171.0). `mcp_servers.<id>.disabled_tools`, which the team
  writes in `.agents/adapters/codex/config.toml`, limits MCP tools. `codex exec --ignore-rules` or an untrusted project
  skip the Codex rules, and no setting refuses them.
- With `network: on`, Codex's sandbox reaches a local Docker socket, and so does a person's own
  `sandbox_workspace_write.network_access = true` when a run leaves `network` out (tested on 0.171.0): set it only
  where no socket is reachable.
- A Codex run that sets `contain` ignores a `--sandbox` or `-s` the caller passes, such as ralph-tui's own: the policy
  owns the sandbox, and the launcher drops the flag. A run that leaves `contain` out keeps it.
- The worktree hooks cover only worktrees Claude Code itself creates: a `git worktree add` an agent runs through Bash
  bypasses them, and Codex's own worktrees go where Codex puts them.
- Claude Code keeps the worktrees of subagents and workflows and never runs `WorktreeRemove` for them: run
  `.agents/hooks/worktree prune` to remove the ones that landed. A subagent's worktree with neither commits nor edits
  yet is clean and landed, so only the age tells it is in use: keep prune out of `SessionStart` and other hooks, where
  a second session would remove the worktrees of the first one's running subagents.
- Under `fresh`, a subagent's worktree, which Claude Code 2.1.308 names `agent-<id>`, also starts at the remote's
  default branch, without the session's unpushed commits, as Claude Code's own `worktree.baseRef` `fresh` does:
  `--worktree-base=head` starts it at the `HEAD` of the session's `cwd` instead (tested).
- Claude Code 2.1.308's `ExitWorktree` tool refuses `remove` for a worktree the hook created, even a clean one,
  saying it could not verify the worktree's state, until it is given `discard_changes: true` (tested). Claude Code
  then runs the hook without checking the worktree, so the hook refuses, exiting 1, while the worktree has uncommitted
  or untracked files: commit or stash them, or remove the worktree by hand. `claude --worktree -p` keeps the worktree
  on exit.
- The hook neither reuses nor removes a worktree made another way, such as with `git worktree add` or by a ralph-tui
  run under `<root>/ralph/`: a Claude Code worktree named after one fails to start. Remove such a worktree with
  `git worktree remove`.
- A reused worktree keeps its old tip, and its setup does not run again; Claude Code's own `fresh` reuse resets a
  clean worktree with no commits to the default branch instead.
- A fetch slower than ten seconds, such as the first one of a large remote without `<remote>/HEAD`, is stopped every
  time: run `git fetch <remote>` and `git remote set-head <remote> --auto` once by hand. `--worktree-fetch=never` keeps
  the hook off the network.
- `git cherry` matches patches, so a branch squash-merged, or whose commits changed while being delivered, counts as
  not merged and is kept.
- Once `hooks.WorktreeCreate` is set, Claude Code no longer copies the files `.worktreeinclude` lists: the
  `--worktree-setup` executable copies what a worktree needs.
- `hooks.SessionStart` is Cook's in Claude Code and Codex, `cook-session-start` is Cook's in `.agents/hooks.json` for
  Antigravity, and `hooks.WorktreeCreate` and `hooks.WorktreeRemove` Claude's with a `--worktree-*` param: a hook the
  team writes there is replaced on the next cook. Write a session-start hook as a script in
  `.agents/hooks/session-start.d/` instead.
- Plain `agy` does not auto-load `.agents/adapters/antigravity/settings.json`: start Antigravity through
  `.agents/bin/launch <run> antigravity` so the policy applies. Antigravity also skips `{claude: "..."}` rules and has
  no blanket sandbox network toggle for `network: on`.
- With `core.symlinks` off, as is common on Windows, Git checks the links out as text files.

The `agents-layout` skill's `references/investigate.md` lists more symptoms, with their checks and fixes.
''')
@yield('''
Read `.agents/runs/README.md` for what each run leaves to each person or the machine, and review the rendered
permissions against each harness's permission model. Edit `.agents/permission/policy.yaml` and cook again to update
them; after deleting `.claude/` or `.codex/`, cook again to recreate the links.
''')
import io.github.lmarqs.cookbook.agents.Agents
import io.github.lmarqs.cookbook.agents.Antigravity
import io.github.lmarqs.cookbook.agents.Claude
import io.github.lmarqs.cookbook.agents.Codex

@param(value = ['harness'], choices = ['claude', 'codex', 'antigravity'], many = true, sorted = true,
    doc = 'Harnesses to connect to the shared layout')
    String[] harness
@param(value = ['worktree-root'], default = [], path = true,
    doc = "The directory, from the repository root, holding Claude Code's worktrees; .worktrees by default")
    String worktreeRoot
@param(value = ['worktree-setup'], default = [], path = true,
    doc = 'An executable, by its path from a worktree root, that the worktree hook runs in each worktree it creates')
    String worktreeSetup
@param(value = ['worktree-teardown'], default = [], path = true,
    doc = 'An executable, by its path from a worktree root, that the worktree hook runs before removing a worktree')
    String worktreeTeardown
@param(value = ['worktree-base'], choices = ['fresh', 'head'], default = [],
    doc = "Where a new worktree's branch starts: fresh, the remote's default branch, by default, or head")
    String worktreeBase
@param(value = ['worktree-fetch'], choices = ['stale', 'always', 'never'], default = [],
    doc = 'When the worktree hook fetches the remote: stale, a day after its last fetch, by default, always or never')
    String worktreeFetch
@param(value = ['worktree-remote'], default = [],
    doc = 'The remote whose default branch the worktree hook uses; origin by default')
    String worktreeRemote
@param(value = ['worktree-branch-prefix'], default = [],
    doc = "What a worktree's branch adds before its name, such as worktree-; nothing by default")
    String worktreeBranchPrefix

@recipe(arguments = true) String cookedWith
@ingredient(Agents) def agents
@ingredient(Claude) def claude
@ingredient(Codex) def codex
@ingredient(Antigravity) def antigravity

def selected = [claude, codex, antigravity].findAll { it.name in harness }
agents.seedLayout()
agents.permit(selected, cookedWith)
agents.connect(selected)
agents.worktrees(selected, [root: worktreeRoot, setup: worktreeSetup, teardown: worktreeTeardown, base: worktreeBase,
  fetch: worktreeFetch, remote: worktreeRemote, 'branch-prefix': worktreeBranchPrefix])
agents.ignoreLocalDirectories(selected, cookedWith)
