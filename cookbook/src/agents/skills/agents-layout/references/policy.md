# policy.yaml

`.agents/permission/policy.yaml` names sets of commands and the runs that use them: each run allows, asks about or
denies sets, and may say who answers its prompts, what contains it and whether it reaches the network. Cooking
`io.github.lmarqs.cookbook:agents#connect` renders it into each harness's own files under `.agents/adapters/`, an
overlay per run under `.agents/runs/`, and the launcher `.agents/bin/launch`. It is the only file to edit for
permissions. Harness facts were tested with Claude Code 2.1.340 to 2.1.341 and codex-cli 0.171.0, and documented for
Antigravity CLI 1.5.22; [claude.md](claude.md), [codex.md](codex.md) and [antigravity.md](antigravity.md) give each one
with its version.
[design.md](design.md#choices-are-optional-consistency-is-enforced) says why the schema is shaped this way.

## Top level

| Field | Type | Required | Holds |
| --- | --- | --- | --- |
| `version` | `3` | Yes | The schema version this page describes; every other version is refused |
| `base` | A run name | No | The [base run](#the-base-run), used to generate shared configuration. Absent: the shared configuration gets no permission keys, plain sessions follow each person's settings, and the policy applies only to launched runs |
| `sets` | Map from a set name to a list of [entries](#entries) | No | Which commands or tools; never what may happen to them |
| `runs` | Map from a run name to a [run](#runs) | No | Each kind of agent session, and what it decides for each set |

Set and run names hold lower-case letters, digits and hyphens and start with a letter, such as `git-read` or
`worker`; the launcher puts a run's name in paths and a shell `case` pattern. No run name is reserved. Cook refuses
any other top-level field, naming it.

## Entries

A set is a list of entries. An entry has one of two forms, and a set may mix them.

### Prefix

A list of the words a command starts with. It matches that command followed by any arguments.

| Entry | Matches | Does not match |
| --- | --- | --- |
| `[git, push]` | `git push`, `git push origin main` | `git pull`, `git -C sub push` |
| `[git, push, --force]` | `git push --force origin main` | `git push origin main --force` |
| `[gh, pr, [view, list]]` | `gh pr view 12`, `gh pr list --state open` | `gh pr merge 12` |
| `[mise, run, "db:restore"]` | `mise run db:restore` | `mise run db:migrate` |

- A word holds letters, digits and `_ . / : = @ + -`, with no spaces, quotes, wildcards or shell syntax. Quote a word
  YAML would read as something else, such as `"on"` or `"1"`.
- A list in place of a word gives alternatives for that position: `[gh, pr, [view, list]]` is `[gh, pr, view]` and
  `[gh, pr, list]`.
- Claude gets one `Bash(<words> *)` rule per combination; Codex gets one `prefix_rule` that keeps the alternatives;
  Antigravity gets one `command(<words>)` rule per combination.

### Claude rule

A map with the one key `claude`, holding a whole Claude permission rule as Claude writes it. Use it for what a prefix
cannot say, and for tools other than the shell.

| Entry | Renders in Claude's settings as |
| --- | --- |
| `{claude: "Bash(git push * --force*)"}` | `Bash(git push * --force*)` |
| `{claude: "WebFetch(domain:docs.gradle.org)"}` | `WebFetch(domain:docs.gradle.org)` |
| `{claude: "mcp__github__get_*"}` | `mcp__github__get_*` |

Codex and Antigravity do not enforce a Claude rule: Codex's rules match shell commands only
([codex.md](codex.md#permissions)), and Antigravity uses its own `action(target)` syntax
([antigravity.md](antigravity.md#permissions-and-runs)). Codex's rules file lists the rule in a comment,
`# Not enforced by Codex: <rule> (<set>, <decision>)`, and `.agents/runs/README.md` names it for each harness that
skips it. Prefer a prefix wherever one can express the rule, because a prefix reaches every harness. Codex limits MCP
tools with `mcp_servers.<id>.disabled_tools`, a key the team writes in `.agents/adapters/codex/config.toml`.

## Runs

| Field | Values | When absent |
| --- | --- | --- |
| `allow` | List of set names | With a base, the run gets none of the sets the base allows or asks about; without one, nothing is listed |
| `ask` | List of set names | As for `allow` |
| `deny` | List of set names | As for `allow` |
| `approvals` | `human`, `auto` or `none` | Each person's own mode decides |
| `contain` | `harness` or `external` | Each person's own sandbox settings decide |
| `network` | `on` or `off`; only with `contain: harness` | Each person's own network setting decides |

`approvals`, `contain` and `network` are the run's choices. Each is optional: a choice the policy leaves out renders
nothing anywhere, no key, no overlay value and no launcher flag, so each person's or machine's own settings decide.

| `approvals` | Who answers what would prompt |
| --- | --- |
| `human` | A person |
| `auto` | The harness's model: Claude's auto mode, Codex's `auto_review` reviewer, Antigravity's `auto` mode |
| `none` | Nobody: what would prompt is refused |

| `contain` | What contains the run |
| --- | --- |
| `harness` | The harness's own sandbox |
| `external` | A container, jail or VM around the run, which the kitchen supplies; the harness's sandbox is off |

What prompts differs by harness. Claude prompts for any command no rule allows, so `approvals: none` limits a Claude
run to what it allows. Codex prompts only for `prompt` rules and sandbox escalations, so `none` leaves a Codex run free
inside its sandbox. A team that wants Claude's classifier to decide unlisted commands sets `approvals: auto`.

## What each field renders

For the base run, Cook writes keys into the shared files under `.agents/adapters/`. For any other run, it writes an overlay
under `.agents/runs/<run>/` and the run's case in `.agents/bin/launch`.

| Field | Claude, base | Claude, other run | Codex, base | Codex, other run | Antigravity, base / other run |
| --- | --- | --- | --- | --- | --- |
| `allow`, `ask`, `deny` | `permissions.allow`, `ask`, `deny`, each only when it has rules | The same keys in `.agents/runs/<run>/claude/settings.json`, passed with `--settings` | `prefix_rule`s with `allow`, `prompt`, `forbidden` in `rules/cook.rules` | `.agents/runs/<run>/codex/rules/run.rules`, copied into the run's Codex home | `permissions.allow`, `ask`, `deny` (`command(<words>)`) in `adapters/antigravity/settings.json` (base) or `runs/<run>/antigravity/settings.json` (full effective settings), passed with `--settings` |
| `approvals: human` | `permissions.disableAutoMode: "disable"` | `--permission-mode default`, and `disableAutoMode: "disable"` in the run's settings | `approval_policy = "on-request"`, `approvals_reviewer = "user"` | `-c approval_policy=on-request -c approvals_reviewer=user` | `agentMode: ""`, `toolPermission: "request-review"` |
| `approvals: auto` | Nothing: a project cannot set auto mode | `--permission-mode auto` | `approval_policy = "on-request"`, `approvals_reviewer = "auto_review"` | `-c approval_policy=on-request -c approvals_reviewer=auto_review` | `agentMode: "auto"` |
| `approvals: none` | `permissions.defaultMode: "dontAsk"` | `--permission-mode dontAsk` | `approval_policy = "never"` | `-c approval_policy=never` | `agentMode: "accept-edits"`, `toolPermission: "request-review"` |
| `contain: harness` | `sandbox.enabled: true` | `sandbox.enabled: true` in the run's settings | `sandbox_mode = "workspace-write"` | `-c sandbox_mode=workspace-write` | `enableTerminalSandbox: true` |
| `contain: external` | `sandbox.enabled: false` | `sandbox.enabled: false` in the run's settings | `sandbox_mode = "danger-full-access"` | `-c sandbox_mode=danger-full-access` | `enableTerminalSandbox: false` |
| `network: on`, `off` | Nothing: Claude's sandbox network is the team's `sandbox.network` keys | Nothing | `sandbox_workspace_write.network_access = true`, `false` | `-c sandbox_workspace_write.network_access=true`, `false` | Nothing: Antigravity blocks outbound network in its sandbox by default; allow domains with `read_url(<domain>)` |

The Claude base keys are in `.agents/adapters/claude/settings.json`; the Codex ones in
`.agents/adapters/codex/config.toml` and `.agents/adapters/codex/rules/cook.rules`, which exists only with a base run
that lists a set. A Claude overlay file exists only when it has a key; a Codex `run.rules` exists for every run but the
base. [The launcher](#the-launcher) adds the flags.

## The base run

Claude and trusted Codex sessions load the base run from project settings. Launched runs add their overlays, and
Claude and Codex take the strictest decision across layers, deny over ask over allow. The table shows what Cook
renders into those overlays.

| The base run says | The run says | The overlay gets | In the run |
| --- | --- | --- | --- |
| `allow` | `allow` | Nothing | Allowed |
| `allow` | `ask` | `ask` | Asks; with `approvals: none`, refused |
| `allow` or `ask` | `deny` | `deny` | Denied |
| `allow` or `ask` | Nothing | `deny` | Denied |
| Nothing | `allow`, `ask` or `deny` | The same | As the run says |
| `ask` | `allow` | Refused by Cook | |
| `deny` | `allow` or `ask` | Refused by Cook | |
| Nothing | Nothing | Nothing | The harness's mode and sandbox decide |

So a run gets exactly the sets it lists. For a set the base run lists, a run can only tighten the base's decision. A
set the base run leaves out gets the run's own decision, `allow` included: the example's worker allows `git-publish`
and `packages`, which the base leaves out. Review each run's `allow` list on its own, not only the base's. A set a run
must allow while plain sessions ask about it stays out of the base run: each person's mode decides it there.

Antigravity's launcher passes one `--settings` file when there are settings to apply. For the base run it passes the
adapter file. For other runs Cook writes the full effective settings, including decisions the run shares with the
base and denies for sets it leaves out that the base lists.

A choice the run sets overrides the base. An omitted choice keeps the base value or follows personal settings if
the base leaves it out. Without a base, each run renders its own decisions as written.

## The launcher

`.agents/bin/launch [--print] <run> <claude|codex|antigravity> [arguments...]` starts a run from anywhere in the repository or
its worktrees. Arguments after the harness pass through, such as `--model <model>`; `--print` writes the command, one
argument per line, and exits 0.

| Run | Claude | Codex | Antigravity |
| --- | --- | --- | --- |
| The base run | `claude` with the arguments only: every session already loads its settings | `codex` with the arguments only | `agy --settings .agents/adapters/antigravity/settings.json` when the base run renders settings (floor 1.5.22), else `agy` with the arguments only |
| Any other run | `claude --permission-mode <mode> --settings .agents/runs/<run>/claude/settings.json`, each only when the run sets `approvals` or has an overlay; checks Claude Code is at least 2.1.302 when the run sets `approvals` | `codex --dangerously-bypass-hook-trust` with one `-c` per choice the run sets, in a [Codex home](codex.md#the-launchers-codex-home) built for this launch; checks codex-cli is at least 0.171.0 | `agy --settings .agents/runs/<run>/antigravity/settings.json` when the run renders settings (floor 1.5.22), else `agy` with the arguments only |

For a Codex run that sets `contain`, the launcher drops a caller's `--sandbox <mode>`, `--sandbox=<mode>` and `-s
<mode>`, so the policy owns the sandbox; a loop runner such as ralph-tui 0.12 always passes `--sandbox`. The launcher
never passes `--setting-sources`, `--dangerously-skip-permissions`, `--permission-mode bypassPermissions` or
`--dangerously-bypass-approvals-and-sandbox`.

| Exit code | When |
| --- | --- |
| The harness's own | The harness ran |
| `2` | Usage, an unknown harness, a run the policy does not name: `launch: no run named <run> in .agents/permission/policy.yaml`, or a harness `#connect` was not given: `launch: run <run> is not connected to <harness>` |
| `3` | The harness is not on `PATH`, for every run, or older than its floor |

TERM, INT and HUP sent to the launcher reach Codex as TERM; Claude runs in the launcher's place and gets signals
directly.

## What Cook leaves to each person

Every cook writes `.agents/runs/README.md`: for each run, the choices it leaves to each person (the base run) or to
the machine (any other run), the sets the base run leaves to each person's mode, the Claude rules Codex does not
enforce, and warnings for `network: on` and for a base run with `contain: external`. A launched unattended run that
leaves `approvals` to the machine stalls on its first prompt wherever the person's mode asks; this file is where the
review sees it.

## Example

Workers run alone in a container the kitchen supplies; people at the keyboard keep their own modes and sandboxes.

```yaml
version: 3
base: attended

sets:
  build:       [[./gradlew], [mise, run, [check, test, lint]]]
  git-read:    [[git, [status, diff, log, show, fetch]]]
  git-write:   [[git, [add, commit, switch, branch]]]
  git-publish: [[git, push]]
  git-rewrite: [[git, [rebase, reset]], {claude: "Bash(git push * --force*)"}]
  github:      [[gh], {claude: "mcp__github__*"}]
  packages:    [[npm, install]]
  edit:        [{claude: "Edit"}, {claude: "Write"}]

runs:
  attended:                # no choices: each person's settings decide
    allow: [build, git-read, git-write, github]
    deny:  [git-rewrite]
    # git-publish, packages, edit: unlisted, so each person's mode decides

  worker:
    approvals: none
    contain: external
    allow: [build, git-read, git-write, git-publish, packages, edit]
    deny:  [git-rewrite]
    # github is not listed: denied in this run
```

The worker's Claude overlay allows `Bash(git push *)`, `Bash(npm install *)`, `Edit` and `Write`, denies `Bash(gh *)`
and `mcp__github__*`, and turns Claude's sandbox off; its Codex `run.rules` allows `git push` and `npm install` and
forbids `gh`. `.agents/bin/launch worker claude -p "<task>"` starts it with `--permission-mode dontAsk`, so only what
it allows runs: without the `edit` set it could not change a file. Codex's sandbox, not a rule, decides its edits. Without `base`, the shared files would carry no permission keys and no `cook.rules`, and the worker's overlay
would hold all of its own decisions with no closed-world denies.

Claude's bypass mode is not a policy field. To refuse it in every session, the team writes
`"permissions": {"disableBypassPermissionsMode": "disable"}` into `.agents/adapters/claude/settings.json`; Cook
leaves that key as written ([claude.md](claude.md#bypass-mode)).

## Mistakes Cook refuses

Cook stops before writing anything and names the field. Each message below starts with
`.agents/permission/policy.yaml: `, after the recipe that read it.

| Written | Cook prints | Instead |
| --- | --- | --- |
| `version: 2` | `version must be 3. To rewrite a version 2 policy, see https://github.com/lmarqs/the-cook/blob/main/cookbook/src/agents/skills/agents-layout/references/policy.md` | [Rewrite it by hand](#rewriting-a-version-2-policy-by-hand) |
| `roles: {}` | `unknown field [roles]` | A run |
| `base: desk`, with no run `desk` | `base: no run named desk` | A run name, or no `base` |
| `sets: {Git: [[git]]}` | `sets: Git is not a set name; use lower-case letters, digits and hyphens, starting with a letter` | `git` |
| `runs: {Worker: {}}` | `runs: Worker is not a run name; use lower-case letters, digits and hyphens, starting with a letter` | `worker` |
| `runs: {worker: [build]}` | `runs.worker must map allow, ask, deny, approvals, contain and network to their values` | `worker: {allow: [build]}` |
| `runs: {worker: {mode: x}}` | `runs.worker has unknown field [mode]; use allow, ask, deny, approvals, contain and network` | One of those fields |
| `allow: [git-reed]` in `worker` | `runs.worker.allow: no set named git-reed` | A set `sets` defines |
| `g` under both `ask` and `deny` in `worker` | `runs.worker: g is under both ask and deny` | One decision |
| A set no run lists | `sets.g: no run names it; name it in a run or remove it` | Name it in a run, or remove it |
| `approvals: ask` | `runs.worker.approvals must be human, auto or none` | `human`, `auto` or `none` |
| `contain: container` | `runs.worker.contain must be harness or external` | `harness` or `external` |
| `network: open` | `runs.worker.network must be on or off` | `on` or `off` |
| `network: on` without `contain: harness` | `runs.worker.network: applies only to contain: harness; outside it the container decides` | Remove `network`, or set `contain: harness` |
| `worker` allows `g`, which the base asks about | `runs.worker.allow: g is ask in runs.attended, the base, and a run cannot loosen what every session loads. Leave g out of runs.attended, so each person's mode decides it there, and runs.worker can allow it` | As the message says |
| `worker` sets `approvals: auto` over a base with `approvals: human` | `runs.worker.approvals: auto is off in every session, because runs.attended, the base, sets approvals: human` | Leave `approvals` out of the base run, or set the worker's to `human` or `none` |
| `- [git, "push --force"]` | `sets.g: [git, push --force] is not an entry; write the literal words a command starts with, a nested list for alternatives of one word, or {claude: "<rule>"}` | `- [git, push, --force]` |
| `- git push` | `sets.g: git push is not an entry; ...` | `- [git, push]` |
| `- [rm, -rf, "*"]` | `sets.g: [rm, -rf, *] is not an entry; ...` | `- [rm, -rf]`, or a Claude rule |

## Rewriting a version 2 policy by hand

Cook reads only version 3, and converts nothing: the rewrite is when the team reviews what each run should do. Rewrite
the policy, set `version: 3`, then cook `#connect` again with every harness the team uses.

| Version 2 | Version 3 |
| --- | --- |
| `commands.allow`, `ask`, `deny` | The entries grouped into sets; one run, such as `attended`, lists those sets under the same decisions, and `base` names it |
| A Claude entry under `commands`, `{claude: "git push * --force*"}` | The whole rule: `{claude: "Bash(git push * --force*)"}` |
| `tools.allow`, `ask`, `deny` | The same entries in a set, unchanged, decided by a run |
| `roles.<name>.deny` | `runs.<name>`: it lists every set it allows, asks about or denies, with whichever choices the team wants to set; a set the base grants and the run leaves out is denied |
| `auto: refuse` | `approvals: human` on the base run |
| `bypass: refuse`, the default | `"disableBypassPermissionsMode": "disable"` under `permissions`, written by the team into `.agents/adapters/claude/settings.json`; Cook leaves it there |
| `bypass: allow` | Nothing |
| Codex `sandbox_mode = "workspace-write"`, `approval_policy = "on-request"` and `sandbox_workspace_write.network_access = false`, written by Cook | Nothing, unless the base run sets `approvals: human`, and `contain: harness` with `network: off` |
| ralph-tui's `--worker-role`, `--worker-settings` | `--worker-run=<run>`: each entry calls `.agents/bin/launch <run> <harness>` |

The first version 3 cook changes what Cook owns:

- **The bypass lock disappears.** Version 2 owned the whole `permissions` object of the Claude settings, the lock
  included. Version 3 owns `permissions.allow`, `ask` and `deny` alone, so its first cook withdraws the old object,
  `disableBypassPermissionsMode` with it, and writes its own keys into a new one. A team that wants the lock writes it
  again after that cook, and every later cook keeps it.
- **Codex's keys disappear** unless the base run sets them again; in a trusted project with none of them, Codex runs
  `workspace-write` with network off, asking on request interactively and never under `codex exec`
  ([codex.md](codex.md#permissions)).
- **`.agents/adapters/claude/roles/` is removed**, with its records in `cook.lock`.
- **`.agents/runs/` and `.agents/bin/launch` appear**, once the policy has a run.
