@help('''
Connects each selected harness to the shared agent layout: renders the shared policy's base run into its settings
under `.agents/adapters/<harness>/` and every other run into an overlay under `.agents/runs/`, whose `README.md` gives
the command that starts each run, and links the harness's own directory, `.claude/` or `.codex/`, to its settings and
to the shared directories. Codex can load no overlay: in a trusted project it enforces the base run's command
prefixes, whichever run is started. It writes no hook: the hooks in each harness's settings are the team's. Each
harness reads `AGENTS.md` natively and reaches hooks and memory by their paths. The links are committed, so a fresh
clone needs no cooking; Git ignores everything else in the harness directories.

## API

```sh
# A team that uses Claude Code only
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude
# A team that uses Claude Code, Codex and Antigravity
cook io.github.lmarqs.cookbook:agents:<version>#connect --harness=claude --harness=codex --harness=antigravity
# A new repository: the layout and its connection in one invocation
cook io.github.lmarqs.cookbook:agents:<version>#seed io.github.lmarqs.cookbook:agents:<version>#connect \
--harness=claude
```

Paths other recipes, loop runners and people rely on:

| Path | What it is |
| --- | --- |
| `.agents/adapters/<harness>/` | Each harness's settings; Cook owns only the keys it renders, and the team writes the \
rest |
| `.agents/runs/README.md` | The command that starts each run on each harness, what the run leaves to each person or \
the machine, and what Codex and Antigravity do not enforce |
| `.claude/settings.json`, `.claude/skills`, `.claude/agents` | Where Claude Code reads the layout |
| `.codex/config.toml`, `.codex/rules`, `.codex/hooks.json`, `.codex/agents` | Where Codex reads the layout |
| `.agents/hooks.json`, `.agents/adapters/antigravity/settings.json` | Where Antigravity reads hooks and base-run \
settings (passed with `--settings`); it reads `AGENTS.md`, `.agents/skills/` and `.agents/agents/` \
natively |

## Consumes

- Claude Code, Codex and Antigravity CLI (`agy`) read what it writes; written for Claude Code 2.1.304, Codex 0.160.1
  and Antigravity CLI 1.5.22, with the runs tested on Claude Code 2.1.340 to 2.1.341 and codex-cli 0.171.0. A
  run that sets `approvals` needs Claude Code 2.1.302 or later, and one that renders settings Antigravity CLI 1.5.22 or
  later. Nothing checks the version when a run starts.
- `.agents/permission/policy.yaml` in the draft, the team's, at version 3: its `sets` name entries, and each of its
  `runs` allows, asks or denies sets and may set `approvals`, `contain` and `network`. The run `base` names renders
  into each harness's settings, which Claude Code loads in every session, Codex in a trusted project and Antigravity
  by its command; every other run into its overlay and its command. A choice
  no run sets renders nothing, so each person's settings decide it. A policy of another version, or one Cook could not
  render as written, such as a run looser than the base, is refused, and nothing is written. When absent, the starter
  is seeded, whose base run grants nothing.
- `.agents/agents/*.md` in the draft, the team's: one subagent each, with `name`, `description` and a `claude` and a
  `codex` map in its front matter, then the prompt. A file that breaks this, or a directory there, is refused, and
  nothing is written; the `agents-layout` skill's `references/subagents.md` gives the schema.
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
| `.agents/adapters/claude/settings.json` | From the base run: `permissions.allow`, `ask` and `deny`, each while it \
has rules; `permissions.disableAutoMode` for `approvals: human`, `permissions.defaultMode` for `approvals: none` and \
`sandbox.enabled` for `contain`, each while the base run sets it | `--harness=claude` and the policy has a base | \
owned |
| `.claude/settings.json` | A link to `../.agents/adapters/claude/settings.json` | `--harness=claude` | link |
| `.agents/runs/<run>/claude/settings.json` | The run's overlay: `permissions.allow`, `ask` and `deny` layered over \
the base, `permissions.disableAutoMode` for `approvals: human` and `sandbox.enabled` for `contain`; the run's command \
passes it with `--settings` | `--harness=claude` and a run, not the base, whose overlay has keys | owned |
| `.claude/skills` | A link to `../.agents/skills`, where Claude finds skills | `--harness=claude` | link |
| `.agents/adapters/claude/agents/<name>.md` | Each subagent in `.agents/agents/`, in Claude Code's format | \
`--harness=claude` and a subagent exists | owned |
| `.claude/agents` | A link to `../.agents/adapters/claude/agents` | `--harness=claude` and a subagent exists | link |
| `.agents/adapters/codex/config.toml` | From the base run: `approval_policy` and `approvals_reviewer` for \
`approvals`, `sandbox_mode` for `contain` and `sandbox_workspace_write.network_access` for `network`, each while the \
base run sets it | `--harness=codex` and the policy has a base | owned |
| `.agents/adapters/codex/rules/cook.rules` | The section `commands`: the argument line, one `prefix_rule` per \
prefix entry of the base run's decisions, then a comment per Claude rule, which Codex cannot enforce | \
`--harness=codex` and the base run's decisions hold entries | owned |
| `.codex/config.toml`, `.codex/hooks.json`, `.codex/rules` | Links to the files of the same names in \
`../.agents/adapters/codex/` | `--harness=codex` | link |
| `.agents/adapters/claude/settings.json` | An empty object, so the link always resolves | `--harness=claude`, when \
absent and Cook writes nothing into it | seed |
| `.agents/adapters/codex/config.toml`, `.agents/adapters/codex/hooks.json`, `.agents/adapters/codex/rules/.gitkeep` | \
Empty, `hooks.json` an empty object, so the links always resolve | `--harness=codex`, when absent and Cook writes \
nothing into it | seed |
| `.agents/adapters/codex/agents/<name>.toml` | Each subagent in `.agents/agents/`, in Codex's custom agent format | \
`--harness=codex` and a subagent exists | owned |
| `.codex/agents` | A link to `../.agents/adapters/codex/agents` | `--harness=codex` and a subagent exists | link |
| `.agents/adapters/antigravity/settings.json` | From the base run: `permissions.allow`, `ask` and `deny`, each while \
it has rules; `agentMode` and `toolPermission` for `approvals`, and `enableTerminalSandbox` for `contain`, each while \
the base run sets it; passed with `--settings` | `--harness=antigravity` and the base run renders \
settings | owned |
| `.agents/runs/<run>/antigravity/settings.json` | Full effective settings for the run (merging the base run): \
`permissions.allow`, `ask` and `deny`, `agentMode`, `toolPermission` and `enableTerminalSandbox`; passed with \
`--settings` | `--harness=antigravity` and a run, not the base, that renders settings | owned |
| `.agents/runs/README.md` | One entry per run: the command that starts it on each harness; the choices left to \
each person, for the base run, or to the machine; the choices taken from the base run; the sets the base run leaves to \
each person's mode; with `--harness=codex`, the commands each other run decides otherwise than the rules Codex loads; \
with `--harness=codex` or `--harness=antigravity`, the Claude rules it does not enforce; and warnings for a choice \
that does not reach a harness, `network: on` and a base run with `contain: external` | \
A harness and the policy has a run | owned |
| `.gitignore` | The section `harnesses`: the argument line; each selected harness's directory re-included over an \
earlier rule, then its contents ignored except the links above, all committed; and `CLAUDE.md`, `CLAUDE.local.md` and \
`**/.claude/CLAUDE.md`, which would make Claude skip `AGENTS.md` | Always | owned |

Cooking with fewer harnesses removes the outputs of the ones left out, and removing a run from the policy removes its
overlays and its entry in `.agents/runs/README.md`.

`.claude/` and `.codex/` hold only the links, and the links are committed: a clone, a worktree, a cloud session or a CI
job reads the layout with no cooking and no Cook installed. Everything else a harness writes there for one machine,
such as `.claude/settings.local.json`, stays out of Git, so a file the team shares goes under `.agents/`. The
`agents-layout` skill's `references/design.md` gives the reason and its cost.

Never touches: `AGENTS.md`; every other key in the adapter files, such as `hooks`, `env`, `[mcp_servers]` or
`permissions.disableBypassPermissionsMode`, which the team writes in the file and cooking keeps; `.agents/hooks.json`;
`.claude/settings.local.json` and anything else a harness writes in its own directory.

## Connections

| Contact | Made by |
| --- | --- |
| The layout to each harness | The person, by `--harness` |
| The policy to each harness's settings | Cook, rendering the team's policy |
| A run to a harness | The session, by the run's command in `.agents/runs/README.md` |
| A run's overlay to its harness | The run's command, which names the overlay's path |
| A run's own rules to Codex | Nobody: Codex loads no rule file for one session |
| The team's hooks to each harness | The team, under `hooks` in `.agents/adapters/claude/settings.json` and \
`.agents/adapters/codex/hooks.json`, and in `.agents/hooks.json` |
| Shared skills to Claude | Cook, by the `.claude/skills` link |

`io.github.lmarqs.cookbook:agents:<version>#seed` creates the layout this recipe connects: cook it first, or before
this recipe in the same invocation. Every cook names every harness the team uses.

## Run-time effects

None: the recipe installs no script. For Claude Code and Codex, the base run's command is the harness alone, since every
session loads its settings, in Codex only once the person trusts the project. Plain `agy` loads no project settings, so
Antigravity's base run passes the adapter file with `--settings` too. Any other run's command adds a flag for each
choice the run sets and, for Claude Code and Antigravity, its overlay, by a path relative to the repository root: start
it there.

## Re-cooking

Repeat the arguments on the opening line of the `harnesses` section in `.gitignore`, or of the `commands` section in
`cook.rules`, such as `# io.github.lmarqs.cookbook:agents#connect --harness=claude --harness=codex`. Cook again after
editing the policy, and after deleting `.claude/` or `.codex/` to recreate the links. A newer version rewrites the
keys, links, files and sections it owns; the team's keys and the seeded files stay as they are. A release up to 15
wrote a session-start hook for every harness and, with a `--worktree-*` param, Claude Code's worktree hooks: cooking a
newer one removes them and their scripts, and keeps the team's hooks. A script the team put in
`.agents/hooks/session-start.d/` stays and stops running: call it from a `SessionStart` hook of the team's own, in the
format each harness reads, which the `agents-layout` skill describes. `cook update` refuses a `--worktree-*` argument
the lock records, so cook with the `--harness` arguments alone, and
`io.github.lmarqs.cookbook:orca:<version>#worktrees` to have Orca run the setup and teardown.

A release up to 16 wrote `.agents/bin/launch` and, per run, `.agents/runs/<run>/codex/rules/run.rules`: cooking a
newer one removes both. Upgrade in this order, in one commit:

1. When `cook.lock` lists `io.github.lmarqs.cookbook:ralph#ralph-tui`, run
   `cook discard io.github.lmarqs.cookbook:ralph#ralph-tui`. No newer release has that recipe, and cooked with
   `--worker-run` it needs the launcher, so `cook check` fails while the lock keeps it. The discard leaves the seeded
   `.ralph-tui/config.toml` and prompts to the team.
2. Cook this recipe.
3. Replace each call to the launcher, such as in a loop runner's configuration, with the run's command from the new
   `.agents/runs/README.md`.
4. Refresh `.agents/README.md`, which was seeded once and still names the launcher: the rows `permission/policy.yaml`,
   `runs/` and `bin/launch` under What lives where, the row Run under Ways of working, and the sections Launching and
   Loop runners. `templates/README.template.md` of the `agents-layout` skill at the newer release holds their text.
   The opening comment of `.agents/permission/policy.yaml` and the generated files line of `AGENTS.md` may name the
   launcher too.

What the launcher did and nothing does now: load a run's own
rules into Codex, trust the project and its hooks for a Codex run, drop a caller's `--sandbox`, and check the
harness's version. Once no launched Codex run is left, delete the homes it built,
`${XDG_STATE_HOME:-~/.local/state}/cook/codex/`.

Under `cook check`, an overlay, a run's command, a choice key or `cook.rules` shows as a change once the policy gains
the run, the choice or the rules, until the recipe is cooked again.

## Traps

- Claude Code ignores the project's allow rules in a workspace nobody has trusted (tested on 2.1.341), as a fresh
  container presumably is, and Codex loads `.codex/rules` only in a trusted project: start each once, interactively,
  in the main checkout, and have whatever moves a launch into a container accept the trust before launching.
- Codex enforces none of the decisions a run other than the base makes: no flag of `codex` or `codex exec` loads a
  rule file for one session, and `-c` and `--profile` add no rule (tested on 0.171.0). A set the base allows and the
  run denies runs in Codex. `.agents/runs/README.md` names these decisions under each run. To stop a command in every
  Codex run, deny it by a prefix in the base run; otherwise only the run's containment limits it. A Claude rule never
  reaches Codex or Antigravity, from any run.
- Claude's bypass mode stays available until the team writes `"disableBypassPermissionsMode": "disable"` under
  `permissions` in `.agents/adapters/claude/settings.json`; no `--settings` file lifts it then, and no flag except
  `--setting-sources user`, which skips all project settings. No run's command uses bypass mode.
- Codex trusts each hook per absolute path of the main checkout's `.codex/hooks.json` and by the entry's hash,
  recorded in `~/.codex/config.toml` and shared by its worktrees, so a new clone runs none of the team's hooks, and a
  change to an entry turns it off for everyone, until each person trusts it again in an interactive `codex` in the main
  checkout; Codex prints no warning when it skips them. Worktrees run the main checkout's hook list, not their own.
- A `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` in the directory of an `AGENTS.md` or one above makes Claude
  Code skip that `AGENTS.md`. Claude Code older than 2.1.277 reads no `AGENTS.md`.
- Codex rules match shell commands only: a Claude rule, such as `mcp__github__*`, reaches no Codex run, and neither
  MCP calls nor `apply_patch` meet a rule (tested on 0.171.0). `mcp_servers.<id>.disabled_tools`, which the team
  writes in `.agents/adapters/codex/config.toml`, limits MCP tools. `codex exec --ignore-rules` or an untrusted project
  skip the Codex rules, and no setting refuses them.
- With `network: on`, Codex's sandbox reaches a local Docker socket, and so does a person's own
  `sandbox_workspace_write.network_access = true` when a run leaves `network` out (tested on 0.171.0): set it only
  where no socket is reachable.
- A `--sandbox` or `-s` added to a Codex command replaces the sandbox the run's `contain` sets, and a loop runner may
  add one by default: configure the runner without it.
- Plain `agy` does not load `.agents/adapters/antigravity/settings.json`: start it as
  `agy --settings .agents/adapters/antigravity/settings.json` so the policy applies. Antigravity also skips
  `{claude: "..."}` rules and has no blanket sandbox network toggle for `network: on`.
- With `core.symlinks` off, as is common on Windows, Git checks the links out as text files.

The `agents-layout` skill's `references/investigate.md` lists more symptoms, with their checks and fixes.
''')
@yield('''
Read `.agents/runs/README.md` for the command that starts each run, what the run leaves to each person or the machine,
and what a harness does not enforce, and review the rendered permissions against each harness's permission model. Edit
`.agents/permission/policy.yaml` and cook again to update them; after deleting `.claude/` or `.codex/`, cook again to
recreate the links.
''')
import io.github.lmarqs.cookbook.agents.Agents
import io.github.lmarqs.cookbook.agents.Antigravity
import io.github.lmarqs.cookbook.agents.Claude
import io.github.lmarqs.cookbook.agents.Codex

@param(value = ['harness'], choices = ['claude', 'codex', 'antigravity'], many = true, sorted = true,
    doc = 'Harnesses to connect to the shared layout')
    String[] harness

@recipe(arguments = true) String cookedWith
@ingredient(Agents) def agents
@ingredient(Claude) def claude
@ingredient(Codex) def codex
@ingredient(Antigravity) def antigravity

def selected = [claude, codex, antigravity].findAll { it.name in harness }
agents.seedLayout()
agents.permit(selected, cookedWith)
agents.connect(selected)
agents.ignoreLocalDirectories(selected, cookedWith)
