---
description: Records why the agents policy leaves each run's approval, containment and network choices optional and enforces consistency.
audience: Whoever changes the agents policy schema, or adds a field to it
---
# 0034. Cook renders only the run choices a policy states, checked for consistency

A team runs coding agents in more than one place: a person at a workstation, unattended workers in disposable
containers, an orchestrator that starts those workers. Who answers a prompt, what contains the agent and whether it
reaches the network depend on where it runs, yet a value committed once applies to every place, and is wrong for some
of them. A rule that a harness silently ignores makes the committed policy say one thing while the agent does another.

Every approval, containment and network value in committed agent configuration is one the team wrote for a named kind
of run, and each value left out is decided by each person's or machine's own settings. Every rule the team commits
takes effect in each run it names, as written.

## Context

- Claude Code 2.1.341 applies `permissions.defaultMode` values `auto` and `bypassPermissions` only from user or managed
  settings, never from a project's ([permission modes](https://code.claude.com/docs/en/permission-modes)).
- codex-cli 0.171.0 reads configuration in this order: `-c` on the command line, then a trusted project's
  `.codex/config.toml`, then the person's `~/.codex/config.toml`. A project that sets
  `sandbox_workspace_write.network_access = false` overrides a person's `true`; a project that sets nothing leaves the
  person's value in force. Tested on 0.171.0, as the agents-layout skill's `references/codex.md` records.
- Both harnesses combine permission layers by taking the strictest decision, deny over ask over allow: Claude Code
  documents it ([permissions](https://code.claude.com/docs/en/permissions)), and codex-cli 0.171.0 applies
  `forbidden` over `prompt` over `allow` across rule files (tested). An allow in a later layer for a command an earlier
  layer asks about never takes effect.
- Codex rules match shell commands only; a Claude rule such as `mcp__github__*` has no Codex form (tested on 0.171.0).
- Claude Code refuses `--dangerously-skip-permissions` while `permissions.disableBypassPermissionsMode` is
  `"disable"` in any settings layer, and no `--settings` file lifts it (tested on 2.1.340 or 2.1.341). Codex has no
  such key.
- Worked example: `acme/api` has an attended orchestrator on each developer's workstation and unattended workers in
  containers. One developer wants Codex's sandbox with network on, another off; the workers run in a container that
  supplies its own isolation. A committed `network_access = false` cuts network for the first developer; a committed
  `true` opens it for the second. Neither value is right for the workers, whose sandbox is the container.
- An [ingredient](../features/glossary.md) writes native files; it has no output at cook time beyond them, so what a
  cook leaves to each machine is shown in a rendered file or not at all.

## Decision

1. The agents policy names sets of commands and runs. A run allows, asks about or denies sets, and may make three
   choices: who answers what would prompt (`approvals`), what contains it (`contain`) and whether the harness sandbox
   reaches the network (`network`). An optional `base` names the run the shared configuration every session loads is
   generated from.
2. Every choice, and `base`, is optional. A choice the policy leaves out renders nothing: no key in the shared
   configuration, no value in a run's overlay, no flag in `.agents/bin/launch`. Each person's or machine's settings
   decide it.
3. Cook refuses a policy only where what it would render would not do what the policy says: a set no run names, a
   set name no set defines, a set under two decisions in one run, a run looser than the base, `approvals: auto` in a
   run whose base sets `approvals: human`, `network` without `contain: harness`, an entry no harness can match as
   written, and a version other than 3. Each refusal names the field.
4. Every cook writes `.agents/runs/README.md`, which lists for each run the choices it leaves to each person or to the
   machine, and the Claude rules Codex cannot enforce.
5. A setting is a policy field only when Cook translates it per harness, computes something from it, or applies it
   per run. Claude's bypass lock is none of these, so the team writes it as its own key in the shared Claude settings.
6. Cook reads only version 3 of the policy and converts no earlier version.
7. Cook writes the launcher as a file. People, loop runners and containers start it; Cook never does.

## Reasons

- **1, 2.** The places in the worked example need different values, and Claude Code ignores a project's choice of
  `auto` mode, so any value Cook chose would be wrong for some person or be silently dropped. Under
  [0028](0028-place-of-the-tool.md), point 2, Cook configures native files without deciding how people work; a value
  the team did not write is such a decision. Because the project's configuration outranks the person's in Codex, only
  writing nothing leaves the person's value in force. The trade is that a run which leaves `approvals` out can stall on
  its first prompt on a machine whose own mode asks.
- **3.** Both harnesses take the strictest decision across layers, so an overlay looser than the base would be written
  and never take effect, and a run that leaves out a set the base grants would keep that grant without saying so.
  Refusing these keeps the rendered files equal to the policy. A base with `approvals: human` turns Claude's auto mode
  off in every session, so a run's `auto` could not take effect over it. `network` under an external container has no
  harness sandbox to apply to. Each refused case is one the team can rewrite; the trade is that a policy with a contradiction
  renders nothing until it is fixed.
- **4.** Leaving a choice out is a decision too, and an unattended run that will stall should be visible in review.
  An ingredient has no other output, so the list is a file in the diff of every cook.
- **5.** The bypass lock has no Codex form, derives nothing and cannot differ per run, since no `--settings` file lifts
  it. A field for it would add a translation that has nothing to translate. The launcher never starts a harness in
  bypass mode, and the team that wants the lock writes one key Cook leaves alone.
- **6.** Version 2 wrote a sandbox, approval and network value into every kitchen. Reading it, or converting it, would
  keep rendering those values for every person without the team choosing them again; the rewrite is when each team
  reviews them. The trade is that every kitchen on version 2 rewrites its policy by hand before its next cook, as the
  agents-layout skill's `references/policy.md` shows.
- **7.** [0009](0009-agent-support.md), point 4, keeps running and supervising an agent with the agent and its users,
  and [0028](0028-place-of-the-tool.md), point 1, lets people start programs without Cook. A launcher is native output
  like any settings file: a session started without it still loads the shared configuration and each person's
  settings.

## Rejected alternatives

### Required containment fields

At its best, every run states `approvals`, `contain` and `network`, so a reviewer sees each value, no run depends on
what a machine happens to hold, and the summary in point 4 is unnecessary. It loses because the values differ between
places that load the same files, as the worked example shows: requiring one per run commits a per-machine value for
everyone, which is the fault this decision removes, and makes Cook choose for teams that want no choice made
([0028](0028-place-of-the-tool.md)).

### Reading version 2 alongside version 3

At its best, a kitchen on version 2 keeps cooking after the upgrade and moves when it is ready, and Cook can say what
a converted policy would look like. It loses because version 2 rendered a sandbox, approval and network value for
every person, and a reader or converter carries those values into version 3 unexamined. It also keeps two schemas,
their refusals and their tests in step for every later change.

## Consequences

Costs:

- A version 2 kitchen fails to cook until its policy is rewritten by hand. The first version 3 cook withdraws the
  `permissions` object version 2 owned whole, so a bypass lock version 2 wrote disappears and the team writes it again.
- A run that leaves a choice out behaves differently on different machines; only `.agents/runs/README.md` says so.
- With a base, a run cannot allow what the base asks about or denies: the set leaves the base run, and each person's
  mode decides it in plain sessions.

Must be maintained:

- The consistency checks, against each harness's layering as tested; a harness that changes how layers combine
  changes which policies Cook refuses.
- The tested harness facts and their versions in the agents-layout skill's `references/claude.md` and
  `references/codex.md`.
- The hand-rewrite table from version 2 in `references/policy.md`.

## Confirmation

- `AgentsPolicyCookTest.namesTheFieldOfEachRefusal` covers every refusal; `layersEveryRowOfTheSharedConfigTable`
  covers how a run is layered over the base.
- `AgentsRunsCookTest.writesEachClaudeChoiceOnlyWhenTheBaseRunSetsIt`,
  `writesEachCodexChoiceOnlyWhenTheBaseRunSetsIt` and `writesNoPermissionKeysWithoutABase` show that a choice left
  out renders nothing.
- Review a proposed policy field: does Cook translate it per harness, compute from it, or apply it per run? If not, it
  is a key the team writes in the harness's own file.
