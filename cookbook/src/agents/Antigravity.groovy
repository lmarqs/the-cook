package io.github.lmarqs.cookbook.agents

/**
 * Models the settings and hooks Antigravity CLI (`agy`) reads in a repository.
 *
 * ## Writes for
 *
 * The Antigravity CLI settings schema (`https://antigravity.google/schemas/v1/settings.json`) in
 * `.agents/adapters/antigravity/settings.json` for the policy's base run, and in
 * `.agents/runs/<run>/antigravity/settings.json` for every other run: `permissions.allow`, `ask` and `deny` when they
 * have rules, lists of `command(<prefix>)` rules, plus `agentMode`, `toolPermission` and `enableTerminalSandbox` when
 * the run sets `approvals` or `contain`. Antigravity CLI does not auto-load a committed project `settings.json`, so
 * `.agents/bin/launch <run> antigravity` passes `--settings` with the adapter file for the base run and the run's full
 * effective settings file for every other run.
 *
 * Antigravity discovers `AGENTS.md`, `.agents/skills/`, `.agents/agents/` and `.agents/hooks.json` natively, so it
 * needs no hidden local directory and no symlinks. Cook owns only the `cook-session-start` key in `.agents/hooks.json`,
 * running `./hooks/session-start antigravity` from `.agents/`; every other named hook there stays the team's.
 *
 * ## Instances
 *
 * One instance covers the Antigravity setup in one directory. Use `at` for a separate setup in another directory;
 * Antigravity reads `AGENTS.md`, skills, hooks and subagents only from that instance's own directory.
 *
 * ## Use
 *
 * ```groovy
 * import io.github.lmarqs.cookbook.agents.Agents
 * import io.github.lmarqs.cookbook.agents.Antigravity
 *
 * @ingredient(Agents) def agents
 * @ingredient(Antigravity) def antigravity
 *
 * agents.permit([antigravity])
 * agents.connect([antigravity])
 * ```
 *
 * ## With other models
 *
 * `io.github.lmarqs.cookbook.agents.Agents` drives this harness through `permit`, `readDirectories`, `startSession`
 * and `shareAgents`. It supplies the shared policy and paths; Antigravity translates them into its native files. The
 * launcher takes each run's Antigravity case from `launch`.
 */
@Ingredient
class Antigravity implements Harness {
  /** The harness name `antigravity`, used to select Antigravity. */
  final String name = 'antigravity'

  /** The CLI executable `agy`, which the launcher runs and checks with `--version`. */
  final String binary = 'agy'

  /** None: Antigravity reads `.agents/` natively and has no hidden local directory of its own. */
  final String localDirectory = null

  /** None: Antigravity needs no symlinks. */
  final List<String> linkNames = []

  /** None: `GEMINI.md` is cumulative with `AGENTS.md` and does not shadow it. */
  final List<String> ignoredFiles = []

  private Map settings = [:]
  private Map hooks = [:]
  private Map<String, String> overlays = [:]

  /** The policy decisions, each rendered under `permissions`. */
  private static final List<String> DECISIONS = ['allow', 'ask', 'deny']

  /** The top-level settings keys each `approvals` value sets. */
  private static final Map<String, Map<String, Object>> APPROVALS = [
    human: [agentMode: '', toolPermission: 'request-review'],
    auto: [agentMode: 'auto'],
    none: [agentMode: 'accept-edits', toolPermission: 'request-review'],
  ]

  /**
   * With a base, sets `permissions.allow`, `ask` and `deny` from the base run's decisions, each only when it has
   * rules: one `command(<words>)` rule per combination of a prefix entry's alternatives, skipping Claude-only rules.
   * Also sets `agentMode` and `toolPermission` when the base run sets `approvals`, and `enableTerminalSandbox` when it
   * sets `contain`: true for `harness`, false for `external`. Replaces a whole `permissions` supplied by an earlier
   * `settings` call. For every other run, renders its full effective settings (merging the base run's decisions and
   * choices, because `agy` does not auto-load the adapter file) into `.agents/runs/<run>/antigravity/settings.json`.
   * `cookedWith` is unused: Antigravity's settings are JSON keys, which have no comment syntax.
   */
  @Override
  void permit(Policy policy, String cookedWith = null) {
    overlays = policy.runs.values()
        .findAll { !policy.isBase(it) }
        .collectEntries { run ->
          def keys = keys(run, policy)
          keys ? ["${run.name}/antigravity/settings.json".toString(), json(nested(keys), '') + '\n'] : [:]
        }

    def base = policy.baseRun

    if (base) {
      settings = settings.findAll { key, value -> key != 'permissions' } + keys(base, policy)
    }
  }

  /**
   * The body lines of the launcher's `<run>:antigravity)` case, without `;;`. Because `agy` does not auto-load a
   * project `settings.json`, both the base run (when it renders settings) and any other run (when it renders settings)
   * check `agy` is at least 1.5.22 and pass `--settings` with the adapter or overlay file.
   */
  @Override
  List<String> launch(Run run, Policy policy) {
    if (!keys(run, policy)) {
      return ['go agy "$@"']
    }

    String file = policy.isBase(run) ?
        '"$top/.agents/adapters/antigravity/settings.json"' :
        '"$overlay/settings.json"'
    ['floor agy 1.5.22', "go agy --settings ${file} \"\$@\"".toString()]
  }

  /** Adds top-level settings keys; a supplied key replaces its earlier value whole. */
  void settings(Map more) {
    settings += more
  }

  /**
   * Checks that `skills` is at `.agents/skills`, where Antigravity discovers skills natively in its own directory;
   * Antigravity links no shared directory.
   */
  @Override
  void readDirectories(Map<String, String> paths) {
    if (paths.skills) {
      readsNatively(paths.skills, '.agents/skills')
    }
  }

  /**
   * Sets `cook-session-start` in `.agents/hooks.json` to run `dispatcher` with `antigravity`. Antigravity sets a hook's
   * working directory to the directory containing `hooks.json` (`.agents/`), so the command path is relative to
   * `.agents/`. Every other named hook in `.agents/hooks.json` stays the team's.
   */
  @Override
  void startSession(String dispatcher) {
    def relative = Path.of('.agents')
        .relativize(Path.of(dispatcher))
        .normalize()
        .toString()
    def path = relative.startsWith('..') || relative.startsWith('/') ? relative : "./${relative}"
    hooks['cook-session-start'] = [
      SessionStart: [[type: 'command', command: "${path} antigravity".toString()]]
    ]
  }

  /** No-op: Antigravity discovers `.agents/agents/<name>.md` natively using `name`, `description` and the prompt. */
  @Override
  void shareAgents(List<Subagent> agents) {
  }

  /** Returns false and sets nothing: Antigravity 1.5.22 has no hook event for creating or removing a worktree. */
  @Override
  boolean createWorktrees(String hook) {
    false
  }

  /**
   * Each supplied top-level key of `.agents/adapters/antigravity/settings.json`, owned whole, when settings are set;
   * each `permissions` key, `agentMode`, `toolPermission` and `enableTerminalSandbox` the base run renders, alone.
   */
  @Keys(path = '.agents/adapters/antigravity/settings.json')
  Map settingsKeys() {
    settings ?: null
  }

  /** The `cook-session-start` key of `.agents/hooks.json`, owned alone, once a session-start dispatcher is set. */
  @Keys(path = '.agents/hooks.json')
  Map hookKeys() {
    hooks ?: null
  }

  /**
   * `<run>/antigravity/settings.json` under `.agents/runs/` for each run that is not the base and has effective
   * settings: `permissions.allow`, `ask` and `deny`, `agentMode`, `toolPermission` and `enableTerminalSandbox`. The
   * launcher passes it with `--settings`.
   */
  @Files(path = '.agents/runs')
  Map<String, String> runFiles() {
    overlays ?: null
  }

  private static void readsNatively(String path, String expected) {
    if (path != expected) {
      throw new IllegalArgumentException("Antigravity reads ${expected} in its own directory, not ${path}")
    }
  }

  /**
   * The effective settings keys for `run`, merging the base run's decisions and choices because `agy` does not
   * auto-load `.agents/adapters/antigravity/settings.json`.
   */
  private static Map<Object, Object> keys(Run run, Policy policy) {
    Run shared = policy.isBase(run) ? null : policy.baseRun
    Map<String, List<String>> decisions = effectiveDecisions(run, shared, policy)
    Map<Object, Object> keys = DECISIONS.collectEntries { decision ->
      [(['permissions', decision]): policy.entries(decisions[decision]).collectMany { rules(it) }]
    }.findAll { key, rules -> rules }

    String approvals = run.approvals ?: shared?.approvals

    if (approvals) {
      keys += APPROVALS[approvals]
    }

    String contain = run.contain ?: shared?.contain

    if (contain) {
      keys.enableTerminalSandbox = contain == 'harness'
    }

    keys
  }

  private static Map<String, List<String>> effectiveDecisions(Run run, Run shared, Policy policy) {
    DECISIONS.collectEntries { decision ->
      [
        decision,
        policy.sets.keySet().findAll { set ->
          String own = run.decision(set)
          String effective = own ?: (shared?.decision(set) ? 'deny' : null)
          effective == decision
        }
      ]
    }
  }

  private static Map nested(Map<Object, Object> keys) {
    keys.inject([:]) { Map tree, key, value ->
      if (key instanceof List) {
        Map table = tree[key[0]] ?: (tree[key[0]] = [:])
        table[key[1]] = value
      } else {
        tree[key] = value
      }

      tree
    }
  }

  private static String json(Object value, String indent) {
    def inner = indent + '  '

    if (value instanceof Map && value) {
      return '{\n' + value.collect { key, item ->
        inner + JsonOutput.toJson(key.toString()) + ': ' + json(item, inner)
      }.join(',\n') + '\n' + indent + '}'
    }

    if (value instanceof List && value) {
      return '[\n' + value.collect { inner + json(it, inner) }.join(',\n') + '\n' + indent + ']'
    }

    JsonOutput.toJson(value)
  }

  private static List<String> rules(Command command) {
    if (command.claude) {
      return []
    }

    combinations(command.prefix).collect { "command(${it.join(' ')})".toString() }
  }

  private static List<List<String>> combinations(List prefix) {
    prefix.inject([[]]) { List<List<String>> heads, item ->
      heads.collectMany { head ->
        (item instanceof List ? item : [item]).collect {
          head + it
        }
      }
    }
  }
}
