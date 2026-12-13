package io.github.lmarqs.cookbook.agents

/**
 * Models the project settings and shared directory links Claude Code reads in a repository.
 *
 * ## Writes for
 *
 * The Claude Code settings schema in `.agents/adapters/claude/settings.json`, which `.claude/settings.json` links to:
 * top-level JSON keys; from the policy's base run, `permissions.allow`, `ask` and `deny` when they have rules, lists of
 * `Bash(<prefix> *)` rules and whole Claude rules, and `permissions.disableAutoMode`, `permissions.defaultMode` and
 * `sandbox.enabled` when the base run sets them, each key alone so the rest of `permissions` and `sandbox` stays the
 * team's; `hooks.SessionStart` alone, a command hook whose printed
 * `hookSpecificOutput.additionalContext` Claude Code adds to the session; and `hooks.WorktreeCreate` and
 * `hooks.WorktreeRemove` alone, command hooks that replace how Claude Code 2.1.308 makes and removes its worktrees:
 * the first prints the worktree's path as its last line, and the second removes it. A symbolic link from
 * `.claude/skills` to the shared skills completes the project setup: Claude Code finds skills only there. Hooks and
 * memory are reached by their paths from the repository root, so they need no link, and Claude Code reads `AGENTS.md`
 * natively.
 * `.claude/` holds only links and Claude's local files, so it can be deleted and cooked again.
 * For each other run whose overlay has keys, the same schema in `.agents/runs/<run>/claude/settings.json`, which
 * Claude Code layers over the project settings when started with `--settings`; and for each run, the body of its case
 * in the launcher, which starts `claude` with the run's `--permission-mode` and that file.
 *
 * ## Instances
 *
 * One instance covers the Claude Code setup in one directory. Use `at` for a separate setup in another
 * directory; shared directory paths are relative to that instance's directory.
 *
 * ## Use
 *
 * ```groovy
 * import io.github.lmarqs.cookbook.agents.Agents
 * import io.github.lmarqs.cookbook.agents.Claude
 *
 * @ingredient(Agents) def agents
 * @ingredient(Claude) def claude
 *
 * agents.permit([claude])
 * agents.connect([claude])
 * ```
 *
 * ## With other models
 *
 * `io.github.lmarqs.cookbook.agents.Agents` drives this harness through `permit` and `readDirectories`.
 * It supplies the shared policy and paths; Claude translates them into its native files. The launcher takes each run's
 * Claude case from `launch`. The same command
 * prefixes do not mean identical enforcement across harnesses; review the generated permissions against
 * Claude's permission model. `localFiles` supplies ignore patterns for `io.github.lmarqs.cookbook.git.Git`.
 */
@Ingredient
class Claude implements Harness {
  /** The harness name `claude`, used to select Claude Code. */
  final String name = 'claude'
  /** The CLI executable `claude`. */
  final String binary = 'claude'
  /** `.claude`, which holds only links Cook makes and files Claude Code writes locally. */
  final String localDirectory = '.claude'
  private Map settings = [:]
  private Map<String, String> directoryLinks = [:]
  private Map<String, String> agentFiles = [:]
  private List sessionStart = []
  private Map<List<String>, List> worktreeHooks = [:]
  private Map<String, String> overlays = [:]

  /** The policy decisions, each rendered under `permissions`. */
  private static final List<String> DECISIONS = ['allow', 'ask', 'deny']

  /** The key path `approvals: none` sets in the base settings. */
  private static final List<String> DEFAULT_MODE = ['permissions', 'defaultMode']

  /** The settings key each `approvals` value sets, by key path. */
  private static final Map<String, Map<List<String>, String>> APPROVALS = [
    human: [(['permissions', 'disableAutoMode']): 'disable'],
    none: [(DEFAULT_MODE): 'dontAsk'],
  ]

  /** The key path `contain` sets. */
  private static final List<String> SANDBOX = ['sandbox', 'enabled']

  /** The `--permission-mode` each `approvals` value launches a run with. */
  private static final Map<String, String> PERMISSION_MODES = [human: 'default', auto: 'auto', none: 'dontAsk']

  /** Kitchen-root ignore patterns for the local settings file Claude Code writes. */
  final List<String> localFiles = ['/.claude/settings.local.json']

  /**
   * The instruction files that make Claude Code skip `AGENTS.md` while any of them exists in the directory or above,
   * after a comment saying so.
   */
  final List<String> ignoredFiles = [
    '# Claude Code skips AGENTS.md while any of these exists, so they stay out of commits.',
    'CLAUDE.md',
    'CLAUDE.local.md',
    '**/.claude/CLAUDE.md',
  ]

  /**
   * With a base, sets `permissions.allow`, `ask` and `deny` from the base run's own decisions, each only when it has
   * rules: one `Bash(<words> *)` rule per combination of a prefix entry's alternatives, and each Claude rule as
   * written. Also sets `permissions.disableAutoMode` to `disable` when the base run sets `approvals: human`,
   * `permissions.defaultMode` to `dontAsk` when it sets `approvals: none`, and `sandbox.enabled` when it sets
   * `contain`: true for `harness`, false for `external`. Replaces a whole `permissions` supplied by an earlier
   * `settings` call. Renders each other run's overlay for `runFiles`. `cookedWith` is unused: Claude's settings are
   * JSON keys, which have no comment syntax.
   */
  @Override
  void permit(Policy policy, String cookedWith = null) {
    overlays = policy.runs.values()
        .findAll { !policy.isBase(it) }
        .collectEntries { run ->
          def keys = overlay(run, policy)
          keys ? ["${run.name}/claude/settings.json".toString(), json(nested(keys), '') + '\n'] : [:]
        }

    def base = policy.baseRun

    if (base) {
      settings = settings.findAll { key, value -> key != 'permissions' } + keys(base, policy)
    }
  }

  /**
   * The body lines of the launcher's `<run>:claude)` case, without `;;`. The base run starts `claude` with only the
   * person's arguments, since every session loads its settings. Any other run checks Claude Code is at least 2.1.302
   * when it sets `approvals`, then starts `claude` with `--permission-mode` `default`, `auto` or `dontAsk` for
   * `approvals` `human`, `auto` or `none`, and `--settings "$overlay/settings.json"` when its overlay is written.
   */
  @Override
  List<String> launch(Run run, Policy policy) {
    if (policy.isBase(run)) {
      return ['go claude "$@"']
    }

    def words = ['go claude']

    if (run.approvals) {
      words << "--permission-mode ${PERMISSION_MODES[run.approvals]}".toString()
    }

    if (overlay(run, policy)) {
      words << '--settings "$overlay/settings.json"'
    }

    (run.approvals ? ['floor claude 2.1.302'] : []) + (words + '"$@"').join(' ')
  }

  /** Adds top-level settings keys, hooks included; a supplied key replaces its earlier value whole. */
  void settings(Map more) {
    settings += more
  }

  /**
   * Links `.claude/skills` to the shared skills, which Claude Code finds only by that fixed path; the path is relative
   * to this instance's directory.
   */
  void readDirectories(Map<String, String> paths) {
    paths.findAll { name, path -> name == 'skills' }
    .each { name, path -> directoryLinks[name] = "../${path}".toString() }
  }

  /**
   * Sets `hooks.SessionStart` to run `dispatcher`, a path relative to the project directory, as
   * `"$CLAUDE_PROJECT_DIR"/<dispatcher> claude`; Claude Code adds the `additionalContext` it prints to the session.
   * The rest of `hooks` stays the team's.
   */
  void startSession(String dispatcher) {
    sessionStart = [[hooks: [[type: 'command', command: "\"\$CLAUDE_PROJECT_DIR\"/${dispatcher} claude".toString()]]]]
  }

  /**
   * Sets `hooks.WorktreeCreate` and `hooks.WorktreeRemove` to run `hook`, a path relative to the project directory, as
   * `"$CLAUDE_PROJECT_DIR"/<hook> create` and `... remove`; Claude Code then makes and removes its worktrees only
   * through it. The rest of `hooks` stays the team's. Returns true.
   */
  @Override
  boolean createWorktrees(String hook) {
    worktreeHooks = [WorktreeCreate: 'create', WorktreeRemove: 'remove'].collectEntries { event, action ->
      def command = "\"\$CLAUDE_PROJECT_DIR\"/${hook} ${action}".toString()
      [(['hooks', event]): [[hooks: [[type: 'command', command: command]]]]]
    }
    true
  }

  /** `settings.json` when settings are set, then each shared directory linked, then `agents` for shared subagents. */
  List<String> getLinkNames() {
    (written() ? ['settings.json'] : []) + directoryLinks.keySet() + (agentFiles ? ['agents'] : [])
  }

  /**
   * Renders each subagent as `.agents/adapters/claude/agents/<name>.md`: front matter with `name`, `description` and
   * the keys of its `claude` map as given, then the prompt.
   */
  void shareAgents(List<Subagent> agents) {
    agentFiles = agents.collectEntries { agent ->
      def frontMatter = new YamlBuilder()
      frontMatter([name: agent.name, description: agent.description] + (agent.blocks.claude ?: [:]))
      ["${agent.name}.md".toString(), "${frontMatter}---\n${agent.prompt}".toString()]
    }
  }

  /** One file per shared subagent under `.agents/adapters/claude/agents/`, in Claude Code's subagent format. */
  @Files(path = '.agents/adapters/claude/agents')
  Map<String, String> agentDefinitions() {
    agentFiles ?: null
  }

  /**
   * Each supplied top-level key of `.agents/adapters/claude/settings.json`, owned whole, when settings are set; each
   * `permissions` and `sandbox` key the base run renders, alone; `hooks.SessionStart` alone once a session-start
   * dispatcher is set; and `hooks.WorktreeCreate` and `hooks.WorktreeRemove` alone once a worktree hook is set.
   */
  @Keys(path = '.agents/adapters/claude/settings.json')
  Map settingsKeys() {
    written() ?: null
  }

  /**
   * `<run>/claude/settings.json` under `.agents/runs/` for each run that is not the base and has an overlay:
   * `permissions.allow`, `ask` and `deny` from the run's overlay decisions, each left out when empty,
   * `permissions.disableAutoMode` set to `disable` when the run sets `approvals: human`, and `sandbox.enabled` when it
   * sets `contain`. The launcher passes it with `--settings`.
   */
  @Files(path = '.agents/runs')
  Map<String, String> runFiles() {
    overlays ?: null
  }

  /** `.claude/settings.json`, a link to the adapter's file, when settings, permissions or the session start are set. */
  @Links(path = '.claude')
  Map<String, String> adapterLinks() {
    written() ? ['settings.json': '../.agents/adapters/claude/settings.json'] : null
  }

  /** One relative link in `.claude/` per shared directory, such as `skills`, when the directories are connected. */
  @Links(path = '.claude')
  Map<String, String> links() {
    (directoryLinks + (agentFiles ? [agents: '../.agents/adapters/claude/agents'] : [:])) ?: null
  }

  private Map written() {
    settings + (sessionStart ? [(['hooks', 'SessionStart']): sessionStart] : [:]) + worktreeHooks
  }

  /**
   * The settings keys `run` sets once layered over the base run, by key path: `permissions.allow`, `ask` and `deny`
   * when they have rules, `disableAutoMode` for `approvals: human`, `defaultMode` for `approvals: none` and
   * `sandbox.enabled` for `contain`.
   */
  private static Map<List<String>, Object> keys(Run run, Policy policy) {
    Map<String, List<String>> decisions = policy.layered(run)
    Map<List<String>, Object> keys = DECISIONS.collectEntries { decision ->
      [(['permissions', decision]): policy.entries(decisions[decision]).collectMany { rules(it) }]
    }.findAll { key, rules -> rules } + (APPROVALS[run.approvals] ?: [:])

    run.contain ? keys + [(SANDBOX): run.contain == 'harness'] : keys
  }

  // The launcher passes the mode as --permission-mode, so an overlay carries no defaultMode.
  private static Map<List<String>, Object> overlay(Run run, Policy policy) {
    keys(run, policy).findAll { path, value -> path != DEFAULT_MODE }
  }

  private static Map nested(Map<List<String>, Object> keys) {
    keys.inject([:]) { Map tree, List<String> path, value ->
      Map table = tree[path[0]] ?: (tree[path[0]] = [:])
      table[path[1]] = value
      tree
    }
  }

  // Each object member and array item on its own line, as Cook lays out the keys it writes in settings.json.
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
      return [command.claude]
    }

    combinations(command.prefix).collect { "Bash(${it.join(' ')} *)".toString() }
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
