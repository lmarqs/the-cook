# Agents policy v3: sets, runs, an optional base and one launcher — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace version 2 of `.agents/permission/policy.yaml` with version 3 (named sets, named runs, an optional
base run), render each run for Claude Code and Codex, and start every run through one rendered POSIX launcher,
`.agents/bin/launch`, which ralph-tui's entries call. This closes issue #140.

**Architecture:** `Policy` parses and validates version 3, and computes each run's overlay against the base run.
`Claude` and `Codex` render the base run into the shared adapter files, and every other run into
`.agents/runs/<run>/<harness>/`. Each harness also returns the shell lines of its own launcher case. `Agents`
assembles those cases into `.agents/bin/launch`, and writes `.agents/runs/README.md`, which lists what each run
leaves to the person or the machine. `RalphTui` replaces `--worker-role` and `--worker-settings` with `--worker-run`.

**Tech Stack:** Groovy 4 on Java 17, Gradle 9.8, JUnit 4 cook tests in `cookbook/test/`, POSIX `sh` for the launcher.

**Spec:** `plans/2026-12-09-agents-policy-v3/design.html` (revision 10, also at
https://claude.ai/artifact/15EyUtB6ya4i5JkSMLjn3a). Read its sections Schema, Validation, Rendering, Shared config
(the layering algorithm), Ownership, Launcher and Worked example before starting any task.

## Global Constraints

- Only `version: 3` is read. Every other version is refused, and there is no converter.
- Choices (`base`, `approvals`, `contain`, `network`) are optional. A choice no run sets renders nothing anywhere: no
  key, no overlay value, no launcher flag.
- Cook refuses only what it could not render faithfully. Each refusal starts with
  `.agents/permission/policy.yaml: ` and names the field, as `Policy.fail` does today.
- Run and set names match `[a-z][a-z0-9-]*`. The launcher interpolates them into a `case` pattern and paths.
- The launcher is POSIX `sh`. It uses no `sort -V`, no bashisms, and needs only `sh`, `git`, `awk`, `sed`, `grep`,
  `find`, `mktemp`, `cp`, `ln` and `rm`.
- Version floors in the launcher: Claude Code `2.1.302` when the run sets `approvals`; codex-cli `0.171.0`.
- Launcher exit codes: the harness's own; `2` for usage, an unknown run or an unknown harness; `3` when the harness is
  missing or below its floor.
- The launcher never passes `--setting-sources`, `--dangerously-skip-permissions`,
  `--permission-mode bypassPermissions` or `--dangerously-bypass-approvals-and-sandbox`.
- Cook owns `permissions.disableBypassPermissionsMode` no more; it is a team-owned key.
- Commit subjects are `<type>(<area>): <sentence>`. The first commit that breaks a version 2 kitchen is
  `feat(agents)!:`, and the ralph change is `feat(ralph)!:`.
- Quick check after each task: `./gradlew -p cookbook check`. Done check before delivery:
  `./gradlew check cliBuild jpackageTest`, then `git diff --check`.
- A behavior change ships with a test. Never weaken a test to make it pass; stop and ask when a check fails again
  after a fix.

## Deviation from the spec

The spec says Cook *prints* a summary after every cook. Ingredients have no runtime output: `@yield` is static text
(`core/src/main/groovy/thecook/cookbook/api/recipe/RecipeAnnotations.groovy:24-28`). This plan renders the summary into
`.agents/runs/README.md`, an owned whole file, so a reviewer sees it in the diff of every cook (Task 5). Adding runtime
messages to core is out of scope.

## Review Focus

1. **Upgrading a version 2 kitchen.** `cook.lock` owns `["permissions"]` whole. The first version 3 cook withdraws
   it and writes `permissions.allow`, `permissions.ask` and `permissions.deny` as subkeys. As a result, the
   `disableBypassPermissionsMode` written by version 2 disappears. A person expects the cook to finish, and the
   migration notes to say the key must be written again by hand. Test: Task 2, `upgradesAVersion2KitchenAndDropsTheBypassLockItOwned`.
2. **A launch from a linked worktree, or from a path with a space.** The overlay is found from
   `git rev-parse --show-toplevel` (the worktree), and trust is set for the main checkout's path. Both are quoted.
   Test: Task 4, `printsTheSameCommandFromALinkedWorktreeAndAPathWithASpace`.
3. **Stopping a launched Codex run.** TERM, INT or HUP to the launcher stops Codex, removes its home, and exits 143.
   Codex's stdin still reaches it. Test: Task 4, `forwardsTerminationToCodexAndRemovesItsHome`.
4. **A Codex login kept in the OS keyring.** There is no `auth.json`, so the launcher links nothing and starts.
   Test: Task 4, `startsCodexWithoutAnAuthFile`.
5. **Dropping a harness or a run.** When a run is removed from the policy, or a harness from `--harness`, only that
   run's or harness's files under `.agents/runs/` and its launcher cases disappear. The other harness's overlays stay.
   Test: Task 3, `removesOnlyTheOverlaysOfARunOrHarnessLeftOut`.

---

## File structure

| File | Change | Responsibility |
| --- | --- | --- |
| `cookbook/src/agents/Agents.groovy` | Modify | `Policy`, `Run`, `Command` for version 3; `Harness.launch`; launcher and runs summary files |
| `cookbook/src/agents/Claude.groovy` | Modify | Base keys as subkeys, overlays, launch case; drop roles |
| `cookbook/src/agents/Codex.groovy` | Modify | Base keys only when set, `cook.rules` only with a base, overlays, launch case |
| `cookbook/src/agents/bin/launch` | Create | Launcher template: helpers and a `#cases` line Agents replaces |
| `cookbook/src/agents/connect.groovy` | Modify | `@help` Produces, Consumes, Connections, Traps for version 3 |
| `cookbook/src/agents/skills/agents-layout/templates/policy.template.yaml` | Rewrite | Version 3 starter with `base:` |
| `cookbook/src/agents/skills/agents-layout/templates/README.template.md` | Modify | Launching table names the launcher |
| `cookbook/src/agents/skills/agents-layout/references/{policy,design,claude,codex,investigate}.md` | Modify | Version 3 reference |
| `cookbook/src/ralph/RalphTui.groovy`, `ralph-tui.groovy` | Modify | `--worker-run` replaces `--worker-role` and `--worker-settings` |
| `cookbook/test/agents/AgentsPolicyCookTest.groovy` | Create | Parsing, validation, layering |
| `cookbook/test/agents/AgentsRunsCookTest.groovy` | Create | Rendering, ownership, overlays, launcher, summary |
| `cookbook/test/agents/AgentsLayoutCookTest.groovy` | Modify | Drop version 2 policy tests; update lock and Codex key tests |
| `cookbook/test/agents/agents-layout/` | Modify | Version 3 fixtures (the spec's worked example) |
| `cookbook/test/ralph/RalphTuiCookTest.groovy` | Modify | Worker-run tests replace role and settings tests |
| `docs/adrs/0034-runs-and-sets.md` | Create | The decision |

---

### Task 1: Policy version 3 model, validation and layering

**Files:**
- Modify: `cookbook/src/agents/Agents.groovy` (the `Policy` and `Command` classes, from `class Policy {` to the end)
- Create: `cookbook/test/agents/AgentsPolicyCookTest.groovy`
- Modify: `cookbook/test/agents/AgentsLayoutCookTest.groovy` (delete `readsEveryFormOfThePolicyAndNamesTheFieldOfEachRefusal`)
- Rewrite: `cookbook/test/agents/agents-layout/policy.yaml`

**Interfaces:**
- Produces:
  - `class Run { String name; Map<String, List<String>> decisions; String approvals; String contain; String network }`.
    `decisions` maps `allow`, `ask` and `deny`, all three always present, to set names as written. The three choices
    are `null` when absent.
  - `class Policy`:
    - `static final String PATH` (unchanged)
    - `String base`, which is null without a base
    - `Map<String, List<Command>> sets` and `Map<String, Run> runs`, both in declaration order
    - `static Policy parse(String text)`
    - `Run getBaseRun()`, which is null without a base
    - `boolean isBase(Run run)`
    - `Map<String, List<String>> overlay(Run run)`: set names per decision after layering. For the base run, or when
      there is no base, this is the run's own decisions. The sets in each list follow the order of `sets`.
    - `List<Command> entries(Collection<String> setNames)`: the entries of those sets, in the order of `sets`.
  - `Command.of(Object)` is unchanged in shape. `{claude: "<rule>"}` is now a *whole* Claude rule.

- [ ] **Step 1: Rewrite the fixture `policy.yaml` as the spec's worked example.**

  Copy it verbatim from the spec's "Worked example": `version: 3`, `base: attended`, the seven sets and the two runs.
  Keep the `#` comments. Then delete the fixtures `claude-worker.json` and `claude-reviewer.json`.

- [ ] **Step 2: Write the failing tests in `AgentsPolicyCookTest`.**

  Reuse the `PolicyCheck` ingredient pattern from the deleted test: a test-only ingredient that writes `POLICY.txt`.
  For each run in order, it writes one line `<run> allow=<sets> ask=<sets> deny=<sets> approvals=<v> contain=<v>
  network=<v>` from `overlay(run)`, then `base=<name|none>`. The tests:

  ```groovy
  @Test void readsTheWorkedExampleAndComputesEachOverlay() {
    // fixture policy.yaml
    assert summary == '''\
  attended allow=[build, git-read, git-write, github] ask=[] deny=[git-rewrite] approvals=null contain=null network=null
  worker allow=[git-publish, packages] ask=[] deny=[git-rewrite, github] approvals=none contain=external network=null
  base=attended
  '''
  }
  @Test void withoutABaseEachRunKeepsItsOwnDecisions()          // drop `base:`; worker allow lists all five sets, deny=[git-rewrite]
  @Test void layersEveryRowOfTheSharedConfigTable()             // one set per row of the spec's layering table; see below
  @Test void namesTheFieldOfEachRefusal()                       // table of text -> message, below
  ```

  `layersEveryRowOfTheSharedConfigTable` covers each base/run pair: allow/allow → nothing; allow/ask → ask;
  allow/deny and ask/deny → deny; allow/unlisted and ask/unlisted → deny; unlisted/x → x; unlisted/unlisted → nothing.
  Every refused row appears in the next test.

  `namesTheFieldOfEachRefusal` asserts each message is exactly `.agents/permission/policy.yaml: <message>`, with
  the recipe address prefix the deleted test used:

  | Policy text (after `version: 3` unless shown) | Message |
  | --- | --- |
  | `version: 2` | `version must be 3; rewrite a version 2 policy as the agents-layout skill's references/policy.md says` |
  | `roles: {}` | `unknown field [roles]` |
  | `base: desk` | `base: no run named desk` |
  | `sets: {Git: [[git]]}` | `sets: Git is not a set name; use lower-case letters, digits and hyphens, starting with a letter` |
  | `runs: {Worker: {}}` | `runs: Worker is not a run name; use lower-case letters, digits and hyphens, starting with a letter` |
  | run `worker: {mode: x}` | `runs.worker has unknown field [mode]; use allow, ask, deny, approvals, contain and network` |
  | run `allow: [git-reed]` | `runs.worker.allow: no set named git-reed` |
  | run `ask: [g]`, `deny: [g]` | `runs.worker: g is under both ask and deny` |
  | a set `g` no run names | `sets.g: no run names it; name it in a run or remove it` |
  | run `approvals: ask` | `runs.worker.approvals must be human, auto or none` |
  | run `contain: container` | `runs.worker.contain must be harness or external` |
  | run `network: yes` | `runs.worker.network must be on or off` |
  | run `network: on` without `contain: harness` | `runs.worker.network: applies only to contain: harness; outside it the container decides` |
  | base `ask: [g]`, worker `allow: [g]` | `runs.worker.allow: g is ask in runs.attended, the base, and a run cannot loosen what every session loads. Leave g out of runs.attended, so each person's mode decides it there, and runs.worker can allow it` |
  | base `deny: [g]`, worker `ask: [g]` | the same sentence with `deny` and `ask` |
  | base `approvals: human`, worker `approvals: auto` | `runs.worker.approvals: auto is off in every session, because runs.attended, the base, sets approvals: human` |
  | set entry `[git, "a b"]` | `sets.g: [git, a b] is not an entry; write the literal words a command starts with, a nested list for alternatives of one word, or {claude: "<rule>"}` |

- [ ] **Step 3: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsPolicyCookTest`
  Expected: FAIL, with `version must be 2` from the version 2 parser.

- [ ] **Step 4: Implement `Policy`, `Run` and the `Command` doc change in `Agents.groovy`.**

  - Delete the `commands`, `tools`, `roles`, `bypass` and `auto` fields and their parsing.
  - `overlay` follows the spec's algorithm in "How the shared config affects launched runs", in that order. The
    refusal of a looser run happens in `parse`, so `overlay` never fails.
  - Update the class doc of `Agents` and `Policy` to say version 3.

- [ ] **Step 5: Run the tests and confirm they pass.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsPolicyCookTest`
  Expected: PASS. `AgentsLayoutCookTest` still fails until Tasks 2 and 3 are done; that is expected here.

- [ ] **Step 6: Commit.**

  ```bash
  git add cookbook/src/agents/Agents.groovy cookbook/test/agents
  git commit -m "feat(agents)!: Read version 3 of the policy: sets, runs and an optional base"
  ```

---

### Task 2: Claude renders the base run as subkeys, an overlay per run, and its launch case

**Files:**
- Modify: `cookbook/src/agents/Claude.groovy`
- Modify: `cookbook/src/agents/Agents.groovy`: add `List<String> launch(Run run, Policy policy)` to `Harness`
- Create: `cookbook/test/agents/AgentsRunsCookTest.groovy`
- Rewrite: `cookbook/test/agents/agents-layout/claude-settings.json`
- Create: `cookbook/test/agents/agents-layout/claude-run-worker.json`

**Interfaces:**
- Consumes: `Policy`, `Run`, `Policy.overlay`, `Policy.entries`, `Policy.isBase`, all from Task 1.
- Produces:
  - `Harness.launch(Run run, Policy policy) -> List<String>`: the body lines of the `<run>:<harness>)` case, without
    `;;`. Every line uses the launcher helpers `floor`, `go`, `codex_home` and `run_codex`, plus `$overlay`, and ends
    by passing `"$@"`.
  - Claude owns these keys in `.agents/adapters/claude/settings.json`, each only when it applies:
    - `["permissions","allow"]`, `["permissions","ask"]` and `["permissions","deny"]`, with a base
    - `["permissions","disableAutoMode"]`, when the base run sets `approvals: human`
    - `["permissions","defaultMode"]` = `dontAsk`, when the base run sets `approvals: none`
    - `["sandbox","enabled"]`, when the base run sets `contain`
  - `@Files(path = '.agents/runs')` returns `<run>/claude/settings.json` for each run that is not the base. It holds
    the run's overlay decisions as `permissions.allow`, `ask` and `deny` (empty lists left out),
    `permissions.disableAutoMode: "disable"` when the run sets `approvals: human`, and `sandbox.enabled` when it sets
    `contain`.
  - The `roleFiles` and `roleDenies` members, and their docs, are removed.

- [ ] **Step 1: Write the fixtures.**

  `claude-settings.json` is the spec's worked-example base file, with these differences:
  - Its `hooks.SessionStart` block is copied from the current fixture.
  - It has no `disableBypassPermissionsMode`, because that key is the team's.
  - Its rules are one per line, in the current fixture's layout.

  `claude-run-worker.json` is the spec's worker overlay: `permissions.allow` and `permissions.deny` (an empty `ask` is
  left out), then `"sandbox": {"enabled": false}`, followed by a final newline.

- [ ] **Step 2: Write the failing tests in `AgentsRunsCookTest`.**

  ```groovy
  @Test void rendersTheBaseRunAndAnOverlayForClaude()
    // cook #connect --harness=claude on the fixture policy
    // settings.json == fixture('claude-settings.json'); .agents/runs/worker/claude/settings.json == fixture('claude-run-worker.json')
    // lock owns keys ["permissions","allow"], ["permissions","ask"], ["permissions","deny"], not ["permissions"]
  @Test void keepsTheTeamsBypassLockBesideCooksPermissions()
    // team writes permissions.disableBypassPermissionsMode = "disable"; cook again -> changes == [] and the key stays
  @Test void writesEachClaudeChoiceOnlyWhenTheBaseRunSetsIt()
    // base approvals human -> disableAutoMode "disable"; none -> defaultMode "dontAsk";
    // contain harness -> sandbox.enabled true; external -> false; none set -> no such keys and no "sandbox" key at all
  @Test void writesNoPermissionKeysWithoutABase()
    // drop base: -> settings.json has only hooks; overlay has the worker's own five allows and git-rewrite's denies
  @Test void upgradesAVersion2KitchenAndDropsTheBypassLockItOwned()
    // cook with a lock owning ["permissions"] and a settings.json holding v2 permissions + disableBypassPermissionsMode;
    // after the v3 cook: no disableBypassPermissionsMode, the three subkeys owned, lock has no ["permissions"]
  @Test void claudeLaunchLinesFollowTheRunsChoices()
    // via a test ingredient that writes claude.launch(run, policy).join('\n'):
    // base run        -> ['go claude "$@"']
    // approvals none  -> ['floor claude 2.1.302', 'go claude --permission-mode dontAsk --settings "$overlay/settings.json" "$@"']
    // approvals auto  -> ... '--permission-mode auto' ...;  human -> '--permission-mode default'
    // no approvals    -> ['go claude --settings "$overlay/settings.json" "$@"']  (no floor)
  ```

- [ ] **Step 3: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsRunsCookTest`
  Expected: FAIL to compile on `launch`, or with a settings mismatch.

- [ ] **Step 4: Implement `Claude.permit` and `Claude.launch`, and add `Harness.launch` to the interface.**

  - `rules(Command)` returns `command.claude` as written for a Claude entry; it no longer wraps it in `Bash(...)`.
  - An overlay with no keys is not written.
  - `launch` adds `--settings "$overlay/settings.json"` only when the overlay is written.

- [ ] **Step 5: Run the tests and confirm they pass.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsRunsCookTest`
  Expected: PASS.

- [ ] **Step 6: Commit.**

  ```bash
  git commit -am "feat(agents): Render the base run and one overlay per run for Claude Code"
  ```

---

### Task 3: Codex renders only the choices the base run sets, overlay rules, and its launch case

**Files:**
- Modify: `cookbook/src/agents/Codex.groovy`
- Rewrite: `cookbook/test/agents/agents-layout/codex-commands.rules`
- Create: `cookbook/test/agents/agents-layout/codex-run-worker.rules`
- Modify: `cookbook/test/agents/AgentsRunsCookTest.groovy`
- Modify: `cookbook/test/agents/AgentsLayoutCookTest.groovy`:
  - `codexOwnsOnlyNetworkAccessInTheSandboxTable`
  - `codexAddsTheSandboxTableToANewKitchenAndRemovesItWhenDiscarded`
  - `codexUpgradesAKitchenThatOwnedTheWholeSandboxKey`
  - `rendersThePolicyIntoClaudeSettingsAndOneDenyFilePerRole` and `rendersThePolicyIntoCodexRulesAndNamesWhatCodexCannotEnforce` (delete both)
  - the lock in `cooksTheAgentsLayoutAndRecordsOwnershipInTheLock`

**Interfaces:**
- Consumes: `Harness.launch` (Task 2), `Policy` (Task 1).
- Produces:
  - The Codex keys, each only when the base run sets the matching choice:
    - `approval_policy`, plus `approvals_reviewer` for `approvals`
    - `sandbox_mode` for `contain`
    - `sandbox_workspace_write.network_access` for `network`
  - `cook.rules`, section `commands`: written only with a base.
  - `@Files(path = '.agents/runs')` writes `<run>/codex/rules/run.rules` for every run that is not the base. The file
    starts with `# <cookedWith>, run <run>` (or `# io.github.lmarqs.cookbook:agents#connect, run <run>` when
    `cookedWith` is null) and is written even when it has no rules.
  - `UNREFUSED_RUNS` is removed.

- [ ] **Step 1: Write the fixtures.**

  - `codex-commands.rules` is the spec's base `cook.rules` body, without the section markers or the argument line.
  - An unenforced Claude rule renders as `# Not enforced by Codex: <rule> (<set>, <decision>)`; a closed-world deny
    uses `unlisted` as its decision.
  - `codex-run-worker.rules` is the spec's worker `run.rules`, with `cookedWith` from the test.

- [ ] **Step 2: Write the failing tests.**

  ```groovy
  @Test void rendersTheBaseRulesAndAnOverlayForCodex()
    // fixture policy; cook.rules body == fixture; runs/worker/codex/rules/run.rules == fixture('codex-run-worker.rules')
    // config.toml holds none of approval_policy, approvals_reviewer, sandbox_mode, sandbox_workspace_write
  @Test void writesEachCodexChoiceOnlyWhenTheBaseRunSetsIt()
    // human -> approval_policy "on-request", approvals_reviewer "user"; auto -> "on-request", "auto_review";
    // none -> approval_policy "never" and no reviewer; harness -> sandbox_mode "workspace-write";
    // external -> "danger-full-access"; network on/off -> [sandbox_workspace_write] network_access true/false
  @Test void writesNoRulesSectionWithoutABase()
  @Test void removesTheCodexKeysAVersion2CookOwned()
    // lock owns approval_policy, sandbox_mode, sandbox_workspace_write.network_access; v3 cook with no choices
    // removes all three and keeps the team's [sandbox_workspace_write] writable_roots
  @Test void codexLaunchLinesFollowTheRunsChoices()
    // base -> ['go codex "$@"']
    // worker (none, external) -> ['floor codex 0.171.0', 'codex_home',
    //   'run_codex --dangerously-bypass-hook-trust -c approval_policy=never -c sandbox_mode=danger-full-access "$@"']
    // auto -> '-c approval_policy=on-request -c approvals_reviewer=auto_review'; harness+on -> '-c sandbox_mode=workspace-write
    //   -c sandbox_workspace_write.network_access=true'
  @Test void removesOnlyTheOverlaysOfARunOrHarnessLeftOut()
    // connect both harnesses; drop codex -> runs/worker/codex gone, runs/worker/claude stays;
    // remove run worker from the policy -> runs/worker gone
  ```

  Update the three `codex*SandboxTable*` tests so their policy's base run sets `contain: harness` and `network: off`;
  their assertions keep the current output. Update the lock in `cooksTheAgentsLayoutAndRecordsOwnershipInTheLock`: the
  seed's starter policy has a base, so the connect entry owns the three `permissions` subkeys in place of
  `["permissions"]`.

- [ ] **Step 3: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsRunsCookTest --tests thecook.AgentsLayoutCookTest`
  Expected: FAIL.

- [ ] **Step 4: Implement `Codex.permit` and `Codex.launch`.**

  - `config(Map)` keeps its rule that a supplied `sandbox_workspace_write` replaces `network_access`.
  - `links()` adds `rules` only when `cook.rules` or a team rule file is written.

- [ ] **Step 5: Run the tests and confirm they pass.**

  Run: `./gradlew -p cookbook test --tests 'thecook.Agents*'`
  Expected: PASS.

- [ ] **Step 6: Commit.**

  ```bash
  git commit -am "feat(agents): Render only the choices the base run sets for Codex, and one rules overlay per run"
  ```

---

### Task 4: The launcher

**Files:**
- Create: `cookbook/src/agents/bin/launch`: the template from the spec's "The launcher" section, with these changes:
  - It is revision 10's script with its signal handling.
  - Its `case` holds the fixed lines `*:claude|*:codex)` and `*)`, and above them one line `#cases`, which Agents
    replaces.
  - `overlay=$top/.agents/runs/$run/$harness`.
- Modify: `cookbook/src/agents/Agents.groovy`: add `@File(path = '.agents/bin/launch', mode = '0755') String launcher()`
- Create: `cookbook/test/agents/agents-layout/launch`: the launcher rendered for the worked example with both harnesses
- Modify: `cookbook/test/agents/AgentsRunsCookTest.groovy`

**Interfaces:**
- Consumes: `Harness.launch` from Tasks 2 and 3.
- Produces:
  - `.agents/bin/launch`, written once `permit` is given at least one harness and the policy has at least one run.
  - Each case is `  <run>:<harness>)`, then each line of `harness.launch(run, policy)` indented four spaces, with
    ` ;;` after the last line. Cases go in run order, then harness order.

- [ ] **Step 1: Write the failing tests.**

  They run the rendered script in a Git kitchen. `PATH` starts with a directory of stub `claude` and `codex` scripts:
  - `--version` prints a version taken from `STUB_VERSION`.
  - Any other call writes `$CODEX_HOME`, then its arguments one per line, to `$STUB_LOG`.
  - With `STUB_SLEEP`, the stub traps TERM, writes `term` to the log, and then exits.

  Use the `runner` helper's environment rule, with no global Git configuration.

  ```groovy
  @Test void rendersTheLauncherForTheWorkedExample()          // text == fixture('launch'); file mode 0755
  @Test void printsEachRunsCommand()
    // launch --print worker claude -p x  -> lines: claude, --permission-mode, dontAsk, --settings, <abs overlay>, -p, x
    // launch --print attended codex      -> lines: codex
  @Test void refusesUsageAnUnknownRunAndAnOldHarness()
    // no args -> exit 2, stderr starts 'usage: .agents/bin/launch'; 'launch nope claude' -> exit 2,
    // 'launch: no run named nope in .agents/permission/policy.yaml'; STUB_VERSION=2.1.9 -> exit 3,
    // 'launch: claude 2.1.9 is older than 2.1.302'; versions 2.1.302 and 2.10.0 pass the floor
  @Test void buildsAndRemovesACodexHomePerLaunch()
    // HOME and XDG_STATE_HOME in the temp dir; person's ~/.codex has auth.json, config.toml
    // run 'launch worker codex exec hi': the logged CODEX_HOME was under $XDG_STATE_HOME/cook/codex/worker.*, held
    // auth.json -> person's, sessions -> person's (created), config.toml with [projects."<main>"] trust_level = "trusted"
    // exactly once, rules/run.rules; after exit the directory is gone; exit code is the stub's (make it exit 7 -> 7)
  @Test void startsCodexWithoutAnAuthFile()                  // no auth.json in the person's home -> exit 0, no link
  @Test void nestsALaunchOnThePersonsHome()                  // COOK_CODEX_BASE set -> links point into it, not into CODEX_HOME
  @Test void forwardsTerminationToCodexAndRemovesItsHome()
    // STUB_SLEEP=30; start launcher; wait for the log; kill -TERM <launcher pid>; launcher exits 143 within 5 s;
    // log ends with 'term'; home is gone. Repeat with INT and HUP.
  @Test void printsTheSameCommandFromALinkedWorktreeAndAPathWithASpace()
    // kitchen under 'a b/'; git worktree add 'wt one'; --print from the worktree names the worktree's overlay;
    // a Codex launch there trusts the main checkout's path, quoted
  @Test void sweepsCodexHomesOlderThanSevenDays()            // an 8-day-old worker.X dir is removed, a 6-day-old one stays
  ```

- [ ] **Step 2: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsRunsCookTest`
  Expected: FAIL, because there is no `.agents/bin/launch`.

- [ ] **Step 3: Write the template and implement `Agents.launcher()`.**

  - Load the template with `resource('bin/launch')` and replace its `#cases` line.
  - The template's `older()` (`awk`), `codex_home()` and `run_codex()` are the spec's revision 10 bodies.
  - Add one fix the spec leaves open: `codex_home` creates `$home/rules` even when the overlay has no `.rules` file,
    and copies only when one exists.

- [ ] **Step 4: Run the tests and confirm they pass.**

  Run: `./gradlew -p cookbook test --tests thecook.AgentsRunsCookTest`
  Expected: PASS.

- [ ] **Step 5: Commit.**

  ```bash
  git commit -am "feat(agents): Start every run through .agents/bin/launch"
  ```

---

### Task 5: The runs summary, the starter policy and the connect help

**Files:**
- Modify: `cookbook/src/agents/Agents.groovy`: add `@File(path = '.agents/runs/README.md') String runsSummary()`
- Create: `cookbook/test/agents/agents-layout/runs-README.md`
- Rewrite: `cookbook/src/agents/skills/agents-layout/templates/policy.template.yaml`
- Modify: `cookbook/src/agents/skills/agents-layout/templates/README.template.md`: the Launching table
- Modify: `cookbook/src/agents/connect.groovy` and `seed.groovy`: the `@help` text
- Modify: `cookbook/test/agents/AgentsLayoutCookTest.groovy`, `AgentsRunsCookTest.groovy`

**Interfaces:**
- Consumes: `Policy` (Task 1), the harness names given to `permit`.
- Produces: `.agents/runs/README.md`, written once the policy has a run. Its content is fixed by the fixture below.

- [ ] **Step 1: Write the fixture `runs-README.md` for the worked example with both harnesses.**

  ```markdown
  # Runs

  Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
  Start a run with `.agents/bin/launch <run> <claude|codex> [arguments...]`; `--print` shows the command.

  - attended (base): approvals and contain are left to each person.
    Sets left to each person's mode: git-publish, packages.
    Codex does not enforce: mcp__github__*, Bash(git push * --force*).
  - worker: network is left to the machine.
    Codex does not enforce: mcp__github__*.
    Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.
  ```

  The rules for these lines:
  - "left to each person" is used for the base run; "left to the machine" for other runs.
  - The "Sets left to each person's mode" line appears only for the base run.
  - A `network` line appears only when the run sets `contain: harness`.
  - The "Codex does not enforce" lines appear only with `--harness=codex`.
  - The run sets `network: on` adds `Warning: Codex's sandbox with network on reaches a local Docker socket.`
  - The base run sets `contain: external` adds `Warning: every plain session runs without the harness sandbox.`
  - Without a base, the file opens its list with
    `No base: plain sessions follow each person's settings; the policy applies only to launched runs.`

- [ ] **Step 2: Write the failing tests.**

  ```groovy
  @Test void summarisesWhatEachRunLeavesToThePersonOrTheMachine()   // == fixture('runs-README.md')
  @Test void summarisesAPolicyWithoutABaseAndItsWarnings()           // no-base line; network: on warning; external-base warning
  @Test void theStarterPolicyIsVersion3WithABaseAndItsExampleIsValid()
    // seed: policy.yaml == template; the starter parses; its commented example, uncommented, parses
  ```

- [ ] **Step 3: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests 'thecook.Agents*'`
  Expected: FAIL.

- [ ] **Step 4: Implement `runsSummary`, and rewrite the template and help texts.**

  - The starter policy:
    - It has `version: 3`, `base: attended`, `sets: {}` and `runs: {attended: {}}`. The empty run grants nothing.
    - Its comments explain each field in the spec's words: sets carry no decision; runs decide per set; and each
      choice is optional, with its absence meaning each person's settings decide.
    - Its commented example is the spec's worked example.
    - It mentions `permissions.disableBypassPermissionsMode` as a key the team writes in
      `.agents/adapters/claude/settings.json`.
  - In `connect.groovy`'s `@help`, replace these Produces rows:
    - the Claude `permissions` row and the role-file row
    - the Codex `config.toml` row and the `cook.rules` row

    Add rows for `.agents/runs/<run>/claude/settings.json`, `.agents/runs/<run>/codex/rules/run.rules`,
    `.agents/bin/launch` and `.agents/runs/README.md`.
  - Rewrite the "A role to a Claude run" connection as "A run to a harness": made by the session, launching
    `.agents/bin/launch <run> <harness>`.
  - In Traps, delete the roles bullet. Add the spec's Security-model rows that a reader would otherwise trip on:
    - an untrusted Claude workspace ignores allow rules
    - Codex rules miss MCP calls and `apply_patch`
    - `network: on` reaches the Docker socket
  - In `README.template.md`, the Launching table gives one row per launch form: `.agents/bin/launch <run> claude` and
    `.agents/bin/launch <run> codex`.

- [ ] **Step 5: Run the Quick check.**

  Run: `./gradlew -p cookbook check`
  Expected: PASS.

- [ ] **Step 6: Commit.**

  ```bash
  git commit -am "feat(agents): Summarise each run in .agents/runs/README.md and seed a version 3 policy"
  ```

---

### Task 6: ralph-tui starts workers through the launcher

**Files:**
- Modify: `cookbook/src/ralph/RalphTui.groovy`, `cookbook/src/ralph/ralph-tui.groovy`, `cookbook/src/ralph/README.md`
- Modify: `cookbook/test/ralph/RalphTuiCookTest.groovy`

**Interfaces:**
- Consumes: `.agents/bin/launch` from Task 4, which must be in the draft.
- Produces:
  - The `--worker-run=<run>` param: single valued, a run name, with no default.
  - `RalphTui.workerRun(String run)`, which replaces `workerRoles` and `workerSettings`. Both of those methods, their
    params and their `workerBindings` are deleted.

- [ ] **Step 1: Write the failing tests.** These replace the eight role and settings tests between
  `aRoleAddsItsRenderedSettingsToTheClaudeEntryOnly` and `refusesABlankWorkerSettingsPath`.

  ```groovy
  @Test void aWorkerRunMakesEachEntryCallTheLauncher()
    // draft has .agents/bin/launch; --harness=claude --harness=codex --worker-run=worker
    // claude entry: command = ".agents/bin/launch", defaultFlags = ["worker", "claude"]
    // codex entry: command = ".agents/bin/launch", defaultFlags = ["worker", "codex"],
    //   [agents.options] fullAuto = false and no sandbox key
  @Test void aWorkerRunGoesThroughTheWorkerCheck()
    // with --worker-check=x: command = ".ralph-tui/bin/worker", defaultFlags = [".agents/bin/launch", "worker", "claude"]
  @Test void refusesAWorkerRunWithoutTheLauncher()
    // message: '--worker-run=worker needs .agents/bin/launch\n  cook io.github.lmarqs.cookbook:agents#connect first, ' +
    //          'or before this recipe in the same invocation, with the run in the policy'
  @Test void takesTheLauncherAgentsConnectRendersEarlierInTheInvocation()
  @Test void withoutAWorkerRunTheEntriesKeepTheirOwnFlags()          // today's CONFIG unchanged
  ```

- [ ] **Step 2: Run the tests and confirm they fail.**

  Run: `./gradlew -p cookbook test --tests thecook.RalphTuiCookTest`
  Expected: FAIL.

- [ ] **Step 3: Implement `workerRun`, and update `entry` and `checkExistingConfiguration`.**

  - With a worker run, an entry's flags are `[run, harness]`. They do not include `AGENTS[harness].flags`, because
    the launcher sets the mode, sandbox and approvals. The Codex options drop `sandbox`.
  - `checkExistingConfiguration` looks for `[run, harness]` in place of the old binding flags. With
    `--worker-check`, it expects `.agents/bin/launch` first in `defaultFlags`, where it now expects the harness.
  - In the `@help` and README:
    - remove the role and settings text
    - remove the Traps about Codex network and `MISE_CACHE_DIR`
    - state that model and effort stay per entry, and that the worker run's choices come from the policy

- [ ] **Step 4: Run the tests and confirm they pass.**

  Run: `./gradlew -p cookbook test --tests thecook.RalphTuiCookTest`
  Expected: PASS.

- [ ] **Step 5: Commit.**

  ```bash
  git commit -am "feat(ralph)!: Start workers through .agents/bin/launch with --worker-run"
  ```

---

### Task 7: The decision and the agents-layout reference

**Files:**
- Create: `docs/adrs/0034-runs-and-sets.md`
- Modify: `docs/adrs/README.md` (the index, if it lists ADRs)
- Modify: `cookbook/src/agents/skills/agents-layout/references/policy.md`, `design.md`, `claude.md`, `codex.md`,
  `investigate.md`, and `SKILL.md` where it names roles, `bypass` or `auto`

**Interfaces:** none.

- [ ] **Step 1: Write the ADR, following `docs/adrs/README.md`'s template and front-matter rule.**

  - The decision is the spec's Principle: choices are optional, and consistency is enforced.
  - The reasons are the spec's Rationale rows.
  - Two alternatives, each at its best:
    - required containment fields
    - reading version 2 alongside version 3
  - It cites ADR 0009 (point 4) and ADR 0028.

- [ ] **Step 2: Rewrite the references.**

  - `policy.md` gives the version 3 schema, the validation messages, and the spec's "Rewriting a version 2 policy by
    hand" table. That table includes the bypass-lock row and the upgrade drop from Review Focus 1.
  - `claude.md` and `codex.md` carry each fact from the spec's Facts table with its tested version.
  - `investigate.md` adds rows for:
    - an untrusted workspace
    - a launched run with no `approvals`
    - a worker that ran what should ask
    - each release-test fallback in Task 8

- [ ] **Step 3: Run the docs check and the layout check.**

  Run: `./gradlew -p docs check && ./gradlew -p cookbook check`
  Expected: PASS. The docs check validates front matter, links and anchors.

- [ ] **Step 4: Commit.**

  ```bash
  git commit -am "docs(agents): Record runs and sets, and rewrite the agents-layout reference for version 3"
  ```

---

### Task 8: Done check and release probes

**Files:** none changed unless a probe fails. In that case, follow the probe's fallback, and add a test to the task
that owns the code.

- [ ] **Step 1: Run the Done check.**

  Run: `./gradlew check cliBuild jpackageTest && git diff --check`
  Expected: PASS, with no output from `git diff --check`.

- [ ] **Step 2: Cook this repository with the new recipes.**

  Run: `./cook io.github.lmarqs.cookbook:agents#connect --harness=claude --harness=codex` after rewriting
  `.agents/permission/policy.yaml` as version 3.

  Expected: the cook succeeds. Review `cook.lock` and the generated files, as `AGENTS.md` requires.

- [ ] **Step 3: Run the release probes.** These need Claude Code ≥ 2.1.341 and codex-cli ≥ 0.171.0, logged in, on a
  scratch repository; never on this one's branches. Record each result, with the version it ran on, in
  `claude.md` or `codex.md`.

  | Probe | Passes when | If it fails |
  | --- | --- | --- |
  | Overlay turns Claude's sandbox off | `sandbox.enabled: false` in `--settings` overrides `true` in the base | Cook refuses `contain: external` in a run when the base run sets `contain: harness` |
  | `dontAsk` from project settings | `permissions.defaultMode: "dontAsk"` in the base starts plain sessions in `dontAsk` | `approvals: none` on the base run renders nothing for Claude, with a summary line |
  | `dontAsk` floor | `claude --permission-mode dontAsk -p` on 2.1.302 refuses an unlisted command | Raise the floor to the lowest version that passes |
  | Denies in an untrusted Claude workspace | Project denies apply before trust is accepted | The README requires the transport to accept trust before any launch |
  | Codex auto reviewer, interactive | A reviewer answers in an interactive session | `approvals: auto` renders only `on-request` for Codex, with a summary line |
  | Cancelling a Codex run | TERM to the launcher stops real Codex at once and removes the home; stdin reaches Codex | Fix before release; no fallback |
  | Codex login in the OS keyring | A launched run starts logged in | The README tells such a person to use file storage for launched runs |
  | Nested launch from a worktree | A Codex run launched inside another, in a linked worktree, is logged in and applies project and run rules | Copy `auth.json` instead of linking it |
  | ralph-tui's Codex plugin and `sandbox` | With no `sandbox` option, the plugin passes no `--sandbox`, so `-c sandbox_mode=danger-full-access` holds | Render `sandbox = "danger-full-access"` in the entry for an `external` run |

- [ ] **Step 4: Commit any fallback, and push the branch.**

  ```bash
  git push -u origin agents/policy-v3
  ```
