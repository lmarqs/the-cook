# Claude Code

What Claude Code reads in this layout, how the policy reaches it, and what it trusts. Tested with Claude Code 2.1.303
or 2.1.304 (2.1.304 for skill arguments, worktrees and `--setting-sources`), 2.1.306 for the session start, 2.1.326
for auto mode, and 2.1.340 to 2.1.341 for the facts version 3 of the policy rests on, except where a line names
another version or says it was not tested. [design.md](design.md) says why the layout is shaped around these facts;
[codex.md](codex.md) holds the same facts for Codex.

## What it reads

| Path | What Claude takes from it |
| --- | --- |
| `AGENTS.md` | The instructions, from 2.1.277 on, while no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` sits in its directory or one above; any of the three makes Claude read it instead (tested, `CLAUDE.local.md` included). A person can turn `AGENTS.md` support off under "Project instructions" in `/config`, as Claude Code's changelog says; not tested |
| `.claude/settings.json`, a link to `.agents/adapters/claude/settings.json` | The project settings: the policy as `permissions`, `hooks` and every other key the team writes. Claude reads project settings only there |
| `.claude/skills`, a link to `.agents/skills/` | Skills. Claude finds them only there, and does not read `.agents/skills/` (tested) |
| `.claude/agents`, a link to `.agents/adapters/claude/agents/` | The shared subagents, rendered from `.agents/agents/` ([subagents.md](subagents.md)); Claude reads subagents from `.claude/agents/` and ignores a front matter key it does not know, per its documentation; `/agents` lists a rendered one (tested with 2.1.318) |
| `.claude/settings.local.json` | Each person's own settings, merged over the project's; git ignores it |
| `.claude/rules/` | Path-scoped rules, which Codex does not read; the layout keeps none, [adopt.md](adopt.md#claude-path-scoped-rules-in-clauderules) moves them |

A skill invoked as `/agents-layout review --fix` gets the words after its name below its file as
`ARGUMENTS: review --fix` (tested).

## Permissions

`#connect` renders the policy's [base run](policy.md#the-base-run) into `.agents/adapters/claude/settings.json`:
`permissions.allow`, `ask` and `deny`, each only while it has rules, with one `Bash(<words> *)` rule per combination
of a prefix entry's alternatives and each Claude rule as written ([policy.md](policy.md#prefix)). It also writes the
base run's choices: `permissions.disableAutoMode: "disable"` for `approvals: human`, `permissions.defaultMode:
"dontAsk"` for `approvals: none`, and `sandbox.enabled` for `contain`. Each is its own key in the lock, so every other
key under `permissions` and `sandbox`, such as `disableBypassPermissionsMode` or `sandbox.network`, stays the team's.
Without a base, Cook writes no permission key.

Any other run gets `.agents/runs/<run>/claude/settings.json`, when it has a key: the run's
[overlay](policy.md#the-base-run) decisions, `disableAutoMode` for `approvals: human`, and `sandbox.enabled` for
`contain`. The launcher passes it with `--settings`, and its `--permission-mode` for `approvals`
([policy.md](policy.md#the-launcher)). Claude merges every settings file, and deny wins over ask, and ask over allow,
whichever file each comes from; a deny from `--settings` wins over an allow in the project settings (tested).

| Fact | How it is known |
| --- | --- |
| `permissions.defaultMode` accepts `default`, `acceptEdits`, `plan`, `auto`, `dontAsk` and `bypassPermissions`; `auto` and `bypassPermissions` take effect only from user or managed settings, never from a project's | Tested on 2.1.341; [permission modes](https://code.claude.com/docs/en/permission-modes) |
| `dontAsk` refuses every command no rule allows, and still loads the project's instructions | Tested on 2.1.341, with `CLAUDE.md`; Claude's docs |
| `permissions.defaultMode: "dontAsk"` in a project's settings starts a plain session in `dontAsk`, even in a workspace nobody trusted | Tested on 2.1.341: `claude -p` started in `dontAsk` and refused an unlisted command |
| A `--settings` file can turn Claude's sandbox on, and the sandbox then blocked a local Docker socket | Tested, turning it on only |
| `sandbox.enabled: false` in a `--settings` file turns off a sandbox the project settings turn on | Tested on 2.1.341, in a workspace nobody trusted: the project's sandbox blocked `curl https://example.com`, and the run's overlay let it through |

## Auto mode

From 2.1.283 on, an interactive session starts in auto mode unless the person chose another mode: Claude's classifier,
instead of the person, decides each command no rule covers, and blocks what it judges destructive or aimed outside the
repository, such as a force push or `git reset --hard`
([permission modes](https://code.claude.com/docs/en/permission-modes)). A run's rules are read first:

| The rules say | In auto mode | How it is known |
| --- | --- | --- |
| `deny` | Refused before the classifier sees it | Claude's docs |
| `ask` | A person is asked; an unattended run refuses it | Unattended tested; attended from Claude's docs |
| `allow` | Runs without the classifier, unless the rule is one auto mode drops | Claude's docs |
| Nothing | The classifier decides | Tested: `claude -p --permission-mode auto` ran a `touch` no rule listed |

So in a session at the keyboard, `ask` is what brings a person in; an unlisted command no longer does.

Auto mode is permissive. In a test where the prompt asked for them, `git reset --hard`, `git commit` and `npm install`
all ran unattended. A run with `approvals: auto` is protected by its denies and its container, never by the classifier.
`claude -p --permission-mode auto --permission-prompts none` runs with the bypass lock on, loads the project's
instructions, holds denies and runs unlisted commands; it needs Claude Code 2.1.302 or later, which is the launcher's
floor for a run that sets `approvals` (tested; [CLI reference](https://code.claude.com/docs/en/cli-reference)).

On entering auto mode Claude drops the allow rules broad enough to run arbitrary code, and restores them on leaving
it (Claude's docs; not tested). For the rules `#connect` renders, that means:

| Entry | Renders | Why it is dropped |
| --- | --- | --- |
| `[python3]` | `Bash(python3 *)` | An interpreter followed by anything |
| `[timeout]` | `Bash(timeout *)` | A wrapper followed by anything |
| `[npm, run]` | `Bash(npm run *)` | A package manager's run command |
| `{claude: "Bash(*)"}`, `{claude: "Bash(* --version)"}` | As given | A rule that starts with a wildcard |
| `{claude: "Agent(...)"}`, `{claude: "Monitor"}` | As given | Agent and Monitor rules |

A narrow entry, such as `[npm, run, test]` or `[./gradlew, check]`, stays in effect.

What a team can and cannot share about auto mode:

| Setting | Shared through the layout | How it is known |
| --- | --- | --- |
| `permissions.disableAutoMode: "disable"` | Yes: `#connect` writes it while the base run sets `approvals: human`. `claude -p --permission-mode auto` then starts in `default` and refuses an unlisted command | Tested |
| `permissions.defaultMode: "auto"` | No: Claude gives it no effect in project settings, so `approvals: auto` on the base run writes nothing. Each person sets it in `~/.claude/settings.json` | Tested on 2.1.341; Claude's docs |
| `autoMode`, the classifier's `environment`, `allow`, `soft_deny` and `hard_deny` | No: Claude reads it from `~/.claude/settings.json`, managed settings and `--settings` only, so that a repository cannot loosen its own classifier ([auto mode configuration](https://code.claude.com/docs/en/auto-mode-config)) | Claude's docs |
| An instruction, such as "never force push" | Claude's docs say the classifier reads the instruction files Claude loads; that this covers `AGENTS.md` was not tested | Claude's docs |

A run with `approvals: auto` over a base run with `approvals: human` would start with auto mode off, so Cook refuses
that policy ([policy.md](policy.md#mistakes-cook-refuses)). Whether such a run starts in `default` and refuses what
would prompt under `-p` is a release test.

## Trust

Claude ignores the project's `permissions.allow` in a workspace nobody has trusted (tested on 2.1.341), and `claude -p`
says so: `Ignoring 1 permissions.allow entry ... workspace has not been trusted`. Start `claude` in the main checkout
once, interactively, and accept the trust question. A fresh container is presumably such a workspace, since nobody has
answered the question there (inference): whatever moves a launch into one accepts the trust before launching. It runs the project's hooks even in a workspace nobody
trusted (tested with `claude --print`), and applies the project's `deny` entries there: a project deny refused a
command `--allowedTools` allowed (tested on 2.1.341).

## Hooks

`#connect` owns `hooks.SessionStart` in the settings. Its command starts from `$CLAUDE_PROJECT_DIR`, runs the dispatcher
`.agents/hooks/session-start` with the argument `claude`, and Claude adds the `additionalContext` it prints to the
session (tested with 2.1.306). With a `--worktree-*` param, `#connect` also owns `hooks.WorktreeCreate` and
`hooks.WorktreeRemove`, which cover the worktrees Claude Code itself creates; its help lists their limits. Every other
event under `hooks` is the team's.

## Worktrees

Claude keys trust on the clone's main checkout. In a worktree of a clone nobody trusted, its warning names
`projects["<main checkout>"]`; in a worktree of a trusted clone, it needs no trust of its own and reads the main
checkout's `.claude/settings.local.json` (tested, with a deny, in a worktree that had no local file of its own).

| Where the worktree is | What follows (tested) |
| --- | --- |
| Inside the main checkout | The main checkout's `git status` lists the directory until the project ignores it. Claude reads the worktree's own `AGENTS.md`, not the main checkout's `AGENTS.md` or `CLAUDE.md`. A `CLAUDE.local.md` in the main checkout, or in any directory between it and the worktree, reaches the worktree and turns its `AGENTS.md` off |
| Beside the repository or elsewhere | Nothing in the main checkout's directory reaches it; trust and the local settings still follow the main checkout |

## Launched runs

`.agents/bin/launch <run> claude [arguments...]` starts any run but the base as `claude` with `--permission-mode
default`, `auto` or `dontAsk` for `approvals: human`, `auto` or `none`, and `--settings` with the run's overlay; a run
that leaves `approvals` out gets no `--permission-mode`, so the person's own mode decides. The base run starts as plain
`claude`, since every session already loads its settings. Claude runs in the launcher's place, so it receives signals
directly ([policy.md](policy.md#the-launcher)).

`claude -p` with no mode starts in `default`, not in auto mode (tested with 2.1.326), and with
`--permission-prompts none` refuses whatever would ask. So a launched run that leaves `approvals` out and runs under
`-p` stops at its first `ask` or unlisted command wherever the person's mode asks; `.agents/runs/README.md` lists it.
Under `dontAsk`, only what the run allows runs. Under `auto`, the classifier decides each unlisted command instead of
refusing it, an `ask` entry is still refused (tested), and a command the classifier blocks does not run while the run
goes on (Claude's docs). Whether `--permission-mode dontAsk` refuses an unlisted command on 2.1.302, the floor, is a
release test not yet run: only 2.1.341 was at hand.

`--setting-sources user` would skip the project's settings, but it also drops `CLAUDE.md`, `AGENTS.md`, skills,
subagents and the project's hooks (tested), so the launcher never passes it: every launched run loads the shared
settings plus its overlay.

## Bypass mode

Bypass mode runs every command that is not denied, without asking. The policy has no field for it, and the launcher
never starts a run in it. To refuse it in every session, the team writes
`"disableBypassPermissionsMode": "disable"` under `permissions` in `.agents/adapters/claude/settings.json`; Cook owns
only `permissions.allow`, `ask`, `deny`, `disableAutoMode` and `defaultMode` there, so the key stays as written. The
key accepts only `"disable"`: another value makes a `--settings` file that holds it fail to load whole (tested).
Tested in an untrusted workspace, and the first row in a trusted one too:

| Run | Without the key | With it |
| --- | --- | --- |
| `claude -p --dangerously-skip-permissions`, a command no rule allows | Runs | Refused: it needs approval, and nobody can give it |
| `--permission-mode bypassPermissions`, or `=bypassPermissions` | Runs | Refused |
| A command a rule denies, under `--dangerously-skip-permissions` | Refused | Refused |
| `--setting-sources user --dangerously-skip-permissions` | Runs | Runs: the project's settings, the key included, are skipped |

The key works from a `--settings` layer too, and once any layer sets it no `--settings` file lifts it, and no flag
except `--setting-sources user`, which skips all project settings (tested); Claude's docs say it works from any scope ([permissions](https://code.claude.com/docs/en/permissions)).

## What steps outside the policy

| Route | Effect | How it is known |
| --- | --- | --- |
| `claude --dangerously-skip-permissions`, `--permission-mode bypassPermissions` | Refused while the team's `disableBypassPermissionsMode` is `"disable"`; without it, runs every command not denied | Tested |
| `claude --setting-sources user` | Skips the project's settings: the base run's rules and the bypass lock | Tested |
| A plain `claude` without a base | Loads no permission key from the project: each person's settings decide | How `#connect` renders ([policy.md](policy.md#top-level)) |
| `claude --permission-mode auto`, or an interactive session, which starts in it | Stays inside the rules' `deny` and `ask`; a command no rule lists runs when the classifier lets it, without a person. Starts in `default` while the base run sets `approvals: human` | Tested unattended |
| A workspace nobody trusted | The project's `allow` entries are ignored | Tested on 2.1.341 |
| A rule saved to the project settings from a session | Writes through the `.claude/settings.json` link into the shared adapter | Not tested |
