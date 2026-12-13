# Why the layout is shaped this way

Read this before changing the layout or arguing against one of its rules. Each decision states what it gains and what
it costs. The harness facts a decision rests on, with the versions they were tested with, are in
[claude.md](claude.md), [codex.md](codex.md) and [antigravity.md](antigravity.md).

## Axes

Two sessions in the same repository can differ in eight ways. The layout fixes the first two for everyone, lets the
policy name the third per kind of run, and leaves the rest to each run or person.

| Axis | Examples | Decided | Lives in |
| --- | --- | --- | --- |
| Knowledge | Instructions, skills, hook scripts, traps by area | By the team, in review | `AGENTS.md`, `.agents/skills/`, `hooks/`, `memory/` |
| Policy | Which sets each run allows, asks about or denies | By the team, in review | `.agents/permission/policy.yaml`, rendered to `.agents/adapters/` and `.agents/runs/` |
| Run | An attended session, an unattended worker, a reviewer | Per session: plain `claude` or `codex`, or `.agents/bin/launch <run>` | `runs` in the policy |
| Harness | Claude Code, Codex, Antigravity | Per person, or per entry in a loop runner | Which program is started |
| Approvals, containment, network | Who answers a prompt; the harness sandbox or a container; network on or off | By a run that sets them; otherwise each person or machine | The run's choices, or personal settings |
| Model | Any the harness offers | Per person, or per entry in a loop runner | Personal settings, the runner's configuration or `--model` |
| Environment | Machine, container, credentials, egress | Per machine, or by the organization | The kitchen's transport, managed settings, the machine |
| Person | Theme, default mode, standing approvals, personal notes | Each person | `.claude/settings.local.json`, `~/.claude/settings.json`, `~/.codex/config.toml`, `~/.gemini/antigravity-cli/settings.json` |

Committed: knowledge, the policy, and Cook's rendering of it. Chosen per run or person: everything else. The test for
a new shared setting is the same: if two people in the team could reasonably want different values, it is not shared,
or it is a run's choice the team writes for that run.

## One AGENTS.md, and no notes for one harness

Both harnesses read the root `AGENTS.md` natively, so one file reaches every agent. Claude Code reads it from 2.1.277,
when no `CLAUDE.md` takes its place.

Notes for one harness would split the knowledge: what one harness is told, another is not. Codex has no file of its
own to hold them (it ignores `.codex/AGENTS.md`, tested), and Claude's `.claude/rules/` would put team files into a
directory that otherwise holds only links. A rule worth writing is worth giving to every agent; a rule that matters
only for some tasks fits a skill, which both harnesses load on demand.

`CLAUDE.md`, `.claude/CLAUDE.md` and `CLAUDE.local.md` are ignored, because any of them makes Claude skip `AGENTS.md`
(tested, including `CLAUDE.local.md`). The cost: a person cannot keep notes for this repository alone in Claude
without hiding the team's.

## Three places for a file

| Place | Path | Holds |
| --- | --- | --- |
| Shared directory | `.agents/<directory>/` | What any harness can use: `skills/`, `hooks/`, `memory/`, `agents/` and `permission/policy.yaml` |
| Adapter | `.agents/adapters/<harness>/` | That harness's own files, committed: the renders, which Cook writes from `.agents/`, and what the team writes in the harness's format |
| Harness directory | `.claude/`, `.codex/` | Links into the two places above; every other file there is personal, and ignored |

Who owns each file is in [the owners table](../SKILL.md#owners).

A file goes in the first place that fits. Knowledge any agent can use is written once, under `.agents/`. A setting
only one harness understands is written in that harness's format, in its adapter.

The adapters exist because a harness's own files need a home that is committed and not ignored. Some are shared
between Cook and the team: `claude/settings.json` holds the permissions Cook renders beside the hooks and `env` the
team writes, and Cook owns only the keys it renders ([Cook owns only the keys it
renders](#cook-owns-only-the-keys-it-renders)). Others are the team's alone, such as the settings file a loop runner
passes its Codex worker. Writing them directly into `.claude/` and `.codex/` would mean a `!` line in `.gitignore`
for each one, and would give up ignoring those directories by default
([Links and adapters are committed](#links-and-adapters-are-committed)).

Cook's rule stops at these places. Other files or directories a project keeps under `.agents/`, such as review notes
or templates, are the project's, and the layout check does not report them.

## Links only where a harness reads a fixed path

| Harness | Link | Because |
| --- | --- | --- |
| Claude | `.claude/settings.json` | Claude reads project settings only there |
| Claude | `.claude/skills`, `.claude/agents` | Claude finds skills and subagents only there; it does not read `.agents/skills` (tested) |
| Codex | `.codex/config.toml`, `.codex/rules`, `.codex/hooks.json`, `.codex/agents` | Codex reads project configuration and custom agents only there |

Codex reads `AGENTS.md` and `.agents/skills/` natively, and Antigravity reads `AGENTS.md`, `.agents/skills/`,
`.agents/agents/` and `.agents/hooks.json` natively, so neither needs links for them;
[claude.md](claude.md#what-it-reads), [codex.md](codex.md#what-it-reads) and [antigravity.md](antigravity.md#what-it-reads)
list what each harness reads. Hook scripts
and memory files are reached by their paths from the repository root, so neither harness needs a link for them. Each
link is one more thing to break, so there is no link a harness does not need.

## Links and adapters are committed

A fresh clone, a cloud session or a CI job works with no cooking: the links and the rendered settings are in the
repository. The review of a policy change shows exactly what each harness will enforce, because the rendered rules
are in the same diff.

Ignoring `.claude/` and `.codex/` whole, and cooking the links in each checkout, would move six links out of Git and
nothing else: Claude Code and Codex read only their own directories, so the links must exist, and the adapters stay
committed either way. Every clone, worktree, loop runner's worker, cloud session and CI job would then need Cook and a
setup step before its first session. One that skips it runs the harness with none of the team's permissions, hooks
or skills, and with Claude's bypass mode allowed, and nothing warns. `cook.lock` would record links that a clean
checkout lacks, so `cook check` fails in CI.

The cost: generated files can drift from the policy and can conflict in a merge. Both are fixed the same way: resolve
`policy.yaml`, then cook `#connect` again. Windows checks links out as text files unless `core.symlinks` is on.

The rest of `.claude/` and `.codex/` stays ignored: `/.claude/*` plus one `!` line per link. The harnesses write
personal and per-machine files there, and ignoring the directory by default keeps them out of commits whatever their
names become. The section opens each harness with `!/.claude/`, because git cannot re-include a file whose parent
directory a rule above excludes, such as a team's own `.claude/`. A rule below the section or in a global excludes
file still wins; [investigate.md](investigate.md) shows how to find it.

## Seed files and the skill have different owners

`#seed` writes `AGENTS.md`, `policy.yaml` and `.agents/README.md` once, when absent, and never owns them: from then on
they are the team's, and Cook never overwrites them. The same recipe owns the `agents-layout` skill: Cook writes it
whole each time `#seed` is cooked, so the skill arrives with the layout it explains, and cooking a new release brings
its corrections. Edit a seeded file freely; an edit to this skill is undone by
the next cook, so propose it upstream instead.

## Why a skill and not a plugin

The layout's procedures, `adopt` and `review`, ship as the `agents-layout` skill rather than as a plugin. Codex reads
`.agents/skills/` natively and Claude through the `.claude/skills` link, so one committed copy reaches both, and both
invoke it by name and pass the words after the name as text (tested). It needs no install per person: every clone
carries it, and `cook.lock` records the release that wrote it. A harness's plugin is installed by each person, and
neither harness reads the other's, so the same procedure would need two packages and an install step any teammate could
skip.

## One policy file, rendered per harness

Writing permissions once for both harnesses means writing them in a form both can enforce. A prefix of literal words
is that form: Claude renders `Bash(<words> *)`, Codex a `prefix_rule`. Wildcards, quotes and shell syntax are refused,
because Codex cannot match them, and a rule that silently differs between harnesses is worse than one that is
refused.

Some rules need what only one harness can say, such as a flag after the branch, or a tool other than the shell.
`{claude: "<rule>"}` holds a whole Claude rule, and Codex's rules file lists it in a comment as not enforced, so the
gap is visible where Codex's rules are read; `.agents/runs/README.md` names it too. Codex rules match shell commands
only, so there is no Codex entry kind: a prefix already says everything a Codex rule can.

## One subagent file, rendered per harness

A subagent is mostly its prompt, and the prompt is the same for every harness, so it is written once, in
`.agents/agents/<name>.md`. Only the settings around it differ: Claude Code reads Markdown with front matter and
Codex reads TOML, and they share no field beyond a name, a description and the instructions. So the file keeps those
three for both, and one map per harness whose keys `#connect` passes through as given
([subagents.md](subagents.md)).

The renderer translates nothing. A model or a tool has a different name in each harness, and a mapping between them
would go stale the day either harness adds one, silently. Keeping each value in its harness's block costs a line per
harness, and a new key a harness learns works without a new release of the layout.

Claude Code could read the file in place, as it ignores keys it does not know, but it would then also ignore the
`claude` block, whose keys only take effect at the top of its front matter. Rendering both harnesses the same way
keeps one rule: what a harness reads under `.agents/adapters/` is generated, and the team edits `.agents/agents/`.

## Cook owns only the keys it renders

The policy covers permissions and the runs' choices, and nothing else, so Cook owns only what it renders from it, and
only while it writes it: the base run's `permissions.allow`, `ask`, `deny`, `disableAutoMode` and `defaultMode` and
`sandbox.enabled` for Claude, each a key of its own; `approval_policy`, `approvals_reviewer`, `sandbox_mode`,
`sandbox_workspace_write.network_access` and `cook.rules` for Codex, each only when the base run sets it; and the whole
files under `.agents/runs/` and `.agents/bin/launch`. `permissions.disableBypassPermissionsMode`, `sandbox.network` and
every key no choice sets stay the team's. The one other key it owns is the session-start hook, `hooks.SessionStart` in
both harnesses, which runs the dispatcher `.agents/hooks/session-start` (see [the next
section](#tools-that-add-session-context)). The other hook events, `env`, MCP servers and every other key stay in the
harness's own file, in its own format, and cooking keeps them. A shared format for those would need a translation per
harness for no gain, and an input file per harness would only move the same keys one step further from where the harness
reads them.

## Tools that add session context

Tools such as an issue tracker want to tell every agent something as its session starts. Each harness takes that
context from a session-start hook, and each keeps those hooks in one key: Claude in `hooks.SessionStart` of its
settings, Codex in `hooks.SessionStart` of `hooks.json`. Cook owns a key whole, so if every tool's recipe wrote that
key, the last one cooked would remove the others, and each tool would need to know both harnesses' formats.

So `#connect` owns the key in each harness and points it at one dispatcher, `.agents/hooks/session-start`. The
dispatcher runs every `.agents/hooks/session-start.d/*.sh` in name order, with the harness name as `$1`, and prints
their joined output once, as `{"hookSpecificOutput":{"hookEventName":"SessionStart","additionalContext":"<text>"}}`,
which Claude Code 2.1.306 and Codex 0.160.1 both add to the session (tested). A tool's recipe writes one script there
when the person names its path by a parameter of that recipe, never because it finds the directory, and the team
writes its own beside them; none of them learns a harness format, and none collides with another. The
dispatcher encodes the JSON with `sh` and `awk` alone, so the layout adds no dependency such as `jq` or Python; the
encoding round-trips quotes, backslashes, control characters and UTF-8 under dash and bash, with gawk and mawk
(tested).

Each harness reaches the dispatcher its own way, and Codex runs it only while its hook entry is trusted, or under
`--dangerously-bypass-hook-trust`:
[claude.md](claude.md#hooks), [codex.md](codex.md#hooks) and [codex.md](codex.md#trust).

## Choices are optional, consistency is enforced

A policy holds two kinds of rule. Choices, `base`, `approvals`, `contain` and `network`, decide how a run behaves, and
the right value depends on where it runs: the same attended run happens on workstations with different needs, and
workers run in containers that supply their own isolation. So each choice is optional, and one the policy leaves out
renders nothing anywhere: no key, no overlay value, no launcher flag. Each person's or machine's settings decide it.
Writing a value nobody chose would make Cook decide how people work, which
[ADR 0028](https://github.com/lmarqs/the-cook/blob/main/docs/adrs/0028-place-of-the-tool.md) rules out; version 2 did
it with Codex's network, fixed off for everyone, and a trusted project's value outranks each person's.

Requiring every run to state all three choices would show each value in review and make no run depend on what a
machine holds, with no summary needed. It loses because places that load the same files need different values:
requiring one per run commits a per-machine value for everyone, which is the fault optional choices remove.

Consistency rules make the rendered files do what the policy says, and Cook enforces them: a set no run names, a set
name no set defines, a set under two decisions in one run, a run looser than the base, `approvals: auto` over a base
with `approvals: human`, and `network` without a harness sandbox. A rule a harness silently ignores would make the
policy say one thing and the run do another. The cost: a contradiction renders nothing until the team fixes it.

Leaving a choice out is still a decision, and an unattended run that will stall on its first prompt should be seen
before it runs. `.agents/runs/README.md` lists, after every cook, what each run leaves to each person or the machine.

## Version 3 only

Cook reads only version 3 of the policy and converts no earlier version. Version 2 wrote a sandbox, approval and
network value into every kitchen; reading or converting it would keep rendering those values without the team choosing
them again, and would keep two schemas, their refusals and their tests in step for every later change. The rewrite is
when each team reviews them. The cost: a kitchen on version 2 fails to cook until its policy is rewritten by hand, as
[policy.md](policy.md#rewriting-a-version-2-policy-by-hand) shows.

## Sets carry no decision

A set says which commands or tools; a run says what may happen to them. Each fact then has one place: renaming a
command touches one set, and changing what a worker may do touches one run. With a base the runs are a closed world: a
set the base allows or asks about and a run leaves out is denied in that run, so leaving a set out never silently keeps
the base's grant.

## A base, and an overlay per run

Both harnesses load the project's files in every session, so a launched run always runs on the shared configuration plus
whatever it adds. Skipping the shared files is not an option: the only flag that does it, Claude's `--setting-sources
user`, also drops `AGENTS.md`, skills and hooks ([claude.md](claude.md#launched-runs)). So the shared configuration is
generated from one run, the base, and every other run gets an overlay: a Claude settings file passed with `--settings`,
and Codex rules in a home built for the launch ([codex.md](codex.md#runs-and-the-launchers-codex-home)).

Both harnesses take the strictest decision across layers, deny over ask over allow, so for a set the base lists an
overlay can only tighten the base's decision. A set the base leaves out gets the run's own decision, `allow` included,
so each run's allow list needs its own review. A run looser than the base for a set it lists is refused, because the
looser rule would never take effect; the set leaves the base run instead, and each person's mode decides it in plain
sessions. `base` is optional, because a team may want no shared permissions at all: then plain sessions follow each
person's settings and the policy applies only to launched runs. A change to one run touches one folder,
`.agents/runs/<run>/`.

## Why one launcher

A run's overlay needs flags to take effect: Claude's `--settings` and `--permission-mode`, Codex's `-c` keys and a
home that holds the run's rules. `.agents/bin/launch <run> <harness>` is those flags, rendered from the policy, in a
POSIX `sh` script that needs only `git` and standard utilities. It is the same from either harness, so an orchestrator
of either can start any run, and a loop runner names it as its command. Cook writes it; people, runners and
containers start it, and Cook never does.

The launcher never uses bypass mode, and never passes `--setting-sources`. It adds a flag only for a choice the run
sets, checks the harness's version floor, and passes the harness's exit code through. Codex gets a new home per
launch, so parallel workers never race on one, removed when Codex exits; a sweep by age alone would delete a long
run's home mid-run. Everything that moves a launch into a container or jail and its result back, such as ssh, a jail,
egress rules, accepting workspace trust, cloning and pushing, is transport, and belongs to the kitchen.

## Why approvals is a run's choice

Whether someone is watching is a property of one run, not of the repository: the same person runs attended in the
morning and leaves a worker running at night. So `approvals` belongs to a run, and is optional there: a run that sets
it gets `--permission-mode` and Codex's approval keys at launch, and a run that leaves it out keeps each person's own
mode. The base run's `approvals` reaches every plain session, so a team sets it there only when everyone agrees.

Claude's auto mode shows why a choice is not forced: Claude applies `defaultMode: "auto"` only from user or managed
settings, so `approvals: auto` on the base run writes nothing, and each person who wants auto mode sets it in
`~/.claude/settings.json` ([claude.md](claude.md#auto-mode)). `approvals: human` on the base writes
`disableAutoMode: "disable"`, for a team that wants a person to answer for every unlisted command.

## Why the policy holds no model, and nobody has a personal policy

A model is chosen per person, or per entry by a loop runner, and changes more often than the policy. In shared
settings it would override every person's choice. Personal preferences already have a place in each harness, and the
harnesses merge them with the team's settings, with deny winning over ask and ask over allow. A personal policy in the
repository would duplicate that, and Cook would have to write files it does not own.

## Section markers name their region after a slash

A section Cook owns is marked `cook:begin <group>:<artifact>#<recipe>/<region>`, as in
`io.github.lmarqs.cookbook:agents#connect/harnesses`. `#` already separates the recipe from its artifact, so a second
`#` read as two recipes. The region is part of what the recipe writes, and `/` reads as that: a part inside it. A
recipe path can hold `/` too, so the region is what follows the last `/`.

## Worktrees and loop runners

A loop runner runs agents over a series of tasks, often several at once, each in its own git worktree. The layout
names no runner and configures none. It keeps a contract that any runner, script or person can rely on, and `#connect`
keeps these paths stable:

| What | Where |
| --- | --- |
| Instructions | The root `AGENTS.md`, which both harnesses read natively |
| Skills | The `.claude/skills` link for Claude; `.agents/skills/` for Codex |
| The base run, for every session | The `.claude/settings.json` link for Claude; the `.codex/config.toml` and `.codex/rules` links for Codex |
| Any run, on either harness | `.agents/bin/launch <run> <claude\|codex> [arguments...]`, for each run `policy.yaml` declares |
| What each run leaves to the machine | `.agents/runs/README.md` |

The runner decides where its worktrees go, what it copies or sets up in each, how branches merge, how many run at
once and which model each uses. The project decides how a worktree becomes runnable and how one is removed leaving
nothing behind, in the Worktrees line of the Quick reference in `AGENTS.md`.

Every file of the layout is committed and every link is relative, so a worktree carries the whole setup: the links
resolve inside it and git reports it clean, with nothing to cook or copy (tested). Trust and personal settings follow
the clone's main checkout, not the directory, so trusting the main checkout once, Codex's hooks included, covers every
worktree of it, wherever the runner puts it; a fresh clone needs its own trust. Where a worktree goes still changes
what reaches it: [claude.md](claude.md#worktrees) and [codex.md](codex.md#worktrees) say what, and the project and
its runner choose the location.

Some state is shared by every worktree of a clone: git keeps one set of branches and one stash per clone, and an issue
tracker kept in the clone, Docker volumes and ports are shared too. A worker that stashes or deletes a branch reaches
every other worker, so such commands belong in a set the worker's run denies or leaves out. So does `git worktree`
itself: a runner or a person creates and removes worktrees, not the worker inside one.

How common runners place worktrees and launch agents, read from each one's docs or source on 2026-10-20 and not
tested here. "Not verified" marks what the sources did not show:

| Runner | Worktrees | Copies or setup | Launches by default | Launch configurable through | Source |
| --- | --- | --- | --- | --- | --- |
| Claude Code `--worktree` | `.claude/worktrees/<name>/`; a `WorktreeCreate` hook replaces it, and `#connect` with a `--worktree-*` param writes one that uses `<root>/<branch>`, `.worktrees/<name>` by default | `.worktreeinclude`; with that hook, the `--worktree-setup` executable | Itself | Not applicable | [docs](https://code.claude.com/docs/en/worktrees) |
| Codex `--worktree` | `$CODEX_HOME/worktrees` | `.worktreeinclude` in the app; setup scripts, key not verified | Itself | Not applicable | [docs](https://learn.chatgpt.com/docs/environments/git-worktrees) |
| ralph-tui 0.12 | `../.ralph-worktrees/<project>/` in its code, `.ralph-tui/worktrees` in its docs; `[parallel].worktreeDir` | Its own configuration only | Claude with `--dangerously-skip-permissions`; `codex exec --full-auto`, an option `codex exec` rejects (tested) | `command`, `defaultFlags`, `skipPermissions`, `fullAuto` | [docs](https://ralph-tui.com/docs/parallel/configuration) |
| Conductor | `~/conductor/workspaces/<repo>/<workspace>` | `.worktreeinclude` or `file_include_globs`; `[scripts] setup` | Not verified | Not verified | [docs](https://conductor.build/docs/concepts/git-worktrees) |
| claude-squad | `~/.claude-squad/worktrees/` | None | `claude` in tmux; `--autoyes` answers prompts | `-p <program>` | [source](https://github.com/smtg-ai/claude-squad) |
| Gastown | `~/gt/<rig>/polecats/<name>/rig/` | `.runtime/setup-hooks/*` | Claude with `--dangerously-skip-permissions`; Codex with `--dangerously-bypass-approvals-and-sandbox` | `gt config agent set` | [source](https://github.com/gastownhall/gastown) |
| Scion | `.scion/agents/<name>/workspace`, in a container | `provision.py` | Claude with `--dangerously-skip-permissions`; Codex with `danger-full-access` and the bypass flag | Harness bundles | [source](https://github.com/GoogleCloudPlatform/scion) |
| Orca | `~/orca/workspaces/<repo>/<name>`, or `workspaceDir` | `.worktreeinclude`, literal paths; `worktree.sharedDirectories` | Bypass flags; "Manual" clears them | An arguments field | [source](https://github.com/stablyai/orca) |
| paperclip | `.paperclip/worktrees`, or `worktreeParentDir` | `provisionCommand` | Skip permissions and bypass, on by default | Strategy options | [source](https://github.com/paperclipai/paperclip) |
| vibe-kanban | `vibe-kanban/worktrees` in the system's temporary directory | `copy_files`, `setup_script` | `dangerously_skip_permissions: true`; Codex with `danger-full-access` | Profiles | [source](https://github.com/BloopAI/vibe-kanban) |
| Crystal | `<repo>/worktrees` | None found | Claude with `--dangerously-skip-permissions` | A mode per project | [source](https://github.com/stravu/crystal) |
| Symphony | None: one clone per issue under `<tmp>/symphony_workspaces` | `hooks.after_create` and others | `codex app-server`, rejecting approvals by default | Its configuration | [source](https://github.com/openai/symphony) |
| ForgeCode | `../<name>` | None | Itself | Not applicable | [source](https://github.com/tailcallhq/forgecode) |
| Cursor | Not verified | `.cursor/worktrees.json`, `setup-worktree` | Not verified | Not verified | [docs](https://cursor.com/docs/configuration/worktrees) |

Most of them launch with flags that skip a harness's asks, and nearly all let the command be changed. Point the
command at the launcher with the worker's run; [Why the policy has no bypass field](#why-the-policy-has-no-bypass-field)
says what each harness does when a runner keeps its bypass flags.

## Why the policy has no bypass field

A harness's bypass mode runs every command that is not denied, without asking, and most loop runners start agents in
it by default. Claude refuses its bypass flags while `permissions.disableBypassPermissionsMode` is `"disable"` in any
settings layer; no `--settings` file lifts it, and no flag except `--setting-sources user`, which skips all project
settings ([claude.md](claude.md#bypass-mode)).

A field belongs in the policy only when Cook translates it per harness, computes something from it, or applies it per
run. The lock is one Claude key, with no Codex form; nothing derives from it; and it cannot differ per run, since no
overlay lifts it. So the team writes it into `.agents/adapters/claude/settings.json` as its own key, and Cook leaves
it there. The launcher never uses bypass mode, so a team that starts every run through it needs the lock only against
runners and people that start Claude another way.

Codex has no such setting: its rules hold under its bypass flag ([codex.md](codex.md#unattended-runs)).

## A guardrail, not enforcement

The policy records what the team agreed agents may do, and both harnesses apply it to the commands they run. These
step outside it:

| Route | Effect | How it is known |
| --- | --- | --- |
| A harness's own flags and settings | Each harness has runs that skip or loosen the policy: [claude.md](claude.md#what-steps-outside-the-policy), [codex.md](codex.md#what-steps-outside-the-policy) | Tested, except where those tables say not |
| `git -C sub push`, `env X=1 git push`, `bash -c '...'`, a script that runs the command | Starts with other words, so no prefix matches | How prefixes match ([policy.md](policy.md#prefix)) |
| A loop runner's default command | Most pass the bypass flags of each harness | The runner table above, from docs and source |

Containment comes from the harness's sandbox, or from the container or jail the kitchen runs a launch in: Cook writes
a sandbox or network value only for a run that sets `contain` or `network`, and leaves the rest to each person. An
organization that must fix containment for everyone uses the harnesses' managed settings, which outrank every file a
repository holds. Rules every contribution must obey belong where nobody can skip them: the organization's managed
settings, branch protection and CI. Cook's own decision on this is [ADR 0028, Cook supports shared setup without
controlling how people work](https://github.com/lmarqs/the-cook/blob/main/docs/adrs/0028-place-of-the-tool.md).
