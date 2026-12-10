package io.github.lmarqs.cookbook.agents

/**
 * Models the project configuration, hooks and rules Codex reads in a repository.
 *
 * ## Writes for
 *
 * Top-level TOML keys in `config.toml`, and from the policy's base run `approval_policy`, `approvals_reviewer`,
 * `sandbox_mode` and `sandbox_workspace_write.network_access` only when it sets the matching choice; top-level JSON
 * keys and `hooks.SessionStart` alone in `hooks.json`, whose command hooks' printed
 * `hookSpecificOutput.additionalContext` Codex adds to the session; and rule files under `rules/`, `cook.rules` only
 * with a base; all in `.agents/adapters/codex/` and linked from `.codex/`, a team's own `config.toml`, `hooks.json` or
 * rule files included.
 * Codex reads `AGENTS.md` and `.agents/skills/` natively, and hook settings reach the shared hook scripts by their
 * paths, so no other link is needed. Command rules use the
 * Codex `prefix_rule` syntax: `prefix_rule(pattern = ["git", ["status", "diff"]], decision = "allow")`, where a nested
 * list holds alternatives for one word, with `allow`, `prompt` or `forbidden` decisions. `.codex/` holds only links,
 * so it can be deleted and cooked again.
 * For each other run, its overlay rules in `.agents/runs/<run>/codex/rules/run.rules`, which the launcher copies into
 * the run's own Codex home; and for each run, the body of its case in the launcher: `go codex "$@"` for the base run,
 * whose choices every session already loads, and for any other run `codex` with one `-c` per choice the run sets.
 *
 * ## Instances
 *
 * One instance covers the Codex setup in one directory. Use `at` for a separate setup in another directory;
 * Codex reads `AGENTS.md` and skills only from that instance's own directory.
 *
 * ## Use
 *
 * ```groovy
 * import io.github.lmarqs.cookbook.agents.Agents
 * import io.github.lmarqs.cookbook.agents.Codex
 *
 * @ingredient(Agents) def agents
 * @ingredient(Codex) def codex
 *
 * agents.permit([codex])
 * agents.connect([codex])
 * ```
 *
 * ## With other models
 *
 * `io.github.lmarqs.cookbook.agents.Agents` drives this harness through `permit` and `readDirectories`.
 * It supplies the shared policy and paths; Codex translates the policy into its native settings and rules,
 * and checks that the shared paths are the ones it reads natively. The launcher takes each run's Codex case from
 * `launch`. The same command prefixes do not mean
 * identical enforcement across harnesses; review the generated rules against Codex's permission model.
 */
@Ingredient
class Codex implements Harness {
  /** The harness name `codex`, used to select Codex. */
  final String name = 'codex'
  /** `.codex`, which holds only links Cook makes. */
  final String localDirectory = '.codex'
  private Map config = [:]
  private Map hooks = [:]
  private Map<String, String> rules = [:]
  private List<String> commands = []
  private Map<String, String> agentFiles = [:]
  private Map<String, String> overlays = [:]
  private boolean hooksWritten
  private boolean configWritten
  private Set<String> teamRuleFiles = [] as Set

  /** The hooks file a team may write by hand, which Codex reads through `.codex/hooks.json`. */
  private static final String HOOKS_FILE = '.agents/adapters/codex/hooks.json'

  /** The key path the session-start entry owns in `hooks.json`. */
  private static final List<String> SESSION_START = ['hooks', 'SessionStart']

  /** The configuration file a team may write by hand, which Codex reads through `.codex/config.toml`. */
  private static final String CONFIG_FILE = '.agents/adapters/codex/config.toml'

  /** The rules directory, where a team may write rule files of its own beside `cook.rules`. */
  private static final String RULES_DIRECTORY = '.agents/adapters/codex/rules'

  /** The key path `network` owns in `config.toml`. */
  private static final List<String> NETWORK_ACCESS = ['sandbox_workspace_write', 'network_access']

  /** What an overlay's first line names when the recipe gives no arguments. */
  private static final String DEFAULT_COOKED_WITH = 'io.github.lmarqs.cookbook:agents#connect'

  /** The Codex decision for each policy decision. */
  private static final Map<String, String> DECISIONS = [allow: 'allow', ask: 'prompt', deny: 'forbidden']

  /** The `approval_policy` and `approvals_reviewer` each `approvals` value sets. */
  private static final Map<String, Map<String, String>> APPROVALS = [
    human: [approval_policy: 'on-request', approvals_reviewer: 'user'],
    auto: [approval_policy: 'on-request', approvals_reviewer: 'auto_review'],
    none: [approval_policy: 'never'],
  ]

  /** The top-level keys `approvals` and `contain` write in `config.toml`. */
  private static final List<String> CHOICE_KEYS = ['approval_policy', 'approvals_reviewer', 'sandbox_mode']

  /** The `sandbox_mode` each `contain` value sets. */
  private static final Map<String, String> SANDBOX_MODES = [harness: 'workspace-write', external: 'danger-full-access']

  /** None: Codex reads no instruction file in place of `AGENTS.md`. */
  final List<String> ignoredFiles = []

  /**
   * With a base, sets from the base run's choices only the keys it makes: `approval_policy` and `approvals_reviewer`
   * for `approvals`, `sandbox_mode` for `contain`, and `sandbox_workspace_write.network_access` for `network`, owning
   * only that key of the `[sandbox_workspace_write]` table, which Cook adds when absent. Also replaces the command
   * rules with one `prefix_rule` per entry of the base run's own decisions, alternatives kept as nested lists: `allow`
   * stays `allow`, `ask` becomes `prompt` and `deny` becomes `forbidden`, followed by one comment per Claude rule,
   * which Codex cannot enforce, naming its set and decision. These keys, and a whole `sandbox_workspace_write` when
   * `network` is set, replace values supplied by an earlier `config` call. `cookedWith`, when given, opens the rules
   * as a comment naming the recipe and the arguments that cook them again. Renders each other run's overlay rules for
   * `runFiles`, with or without a base.
   */
  @Override
  void permit(Policy policy, String cookedWith = null) {
    def overlaid = policy.runs.values().findAll { !policy.isBase(it) }
    overlays = overlaid.collectEntries { run ->
      def lines = ["# ${cookedWith ?: DEFAULT_COOKED_WITH}, run ${run.name}".toString()] +
      rules(policy, policy.layered(run), run)
      ["${run.name}/codex/rules/run.rules".toString(), lines.join('\n') + '\n']
    }

    def base = policy.baseRun

    if (!base) {
      return
    }

    if (base.network) {
      config = config.findAll { key, value -> key != 'sandbox_workspace_write' }
    }

    config += choices(base)
    commands = rules(policy, policy.layered(base), base)

    if (commands && cookedWith) {
      commands.add(0, "# ${cookedWith}".toString())
    }
  }

  /**
   * The body lines of the launcher's `<run>:codex)` case, without `;;`. The base run starts `codex` with only the
   * person's arguments, since every session loads its settings. Any other run checks codex-cli is at least 0.171.0,
   * builds a Codex home holding its overlay rules, then starts Codex with `--dangerously-bypass-hook-trust` and one
   * `-c` per choice it sets. A run that sets `contain` starts it with `run_codex contained`, which drops a `--sandbox`,
   * `--sandbox=<mode>` or `-s <mode>` the caller passes, since that flag would override the `sandbox_mode` the policy
   * sets.
   */
  @Override
  List<String> launch(Run run, Policy policy) {
    if (policy.isBase(run)) {
      return ['go codex "$@"']
    }

    def flags = choices(run).collect { key, value ->
      "-c ${key instanceof List ? key.join('.') : key}=${value}"
    }
    def start = "run_codex ${run.contain ? 'contained' : 'open'} --dangerously-bypass-hook-trust"
    ['floor codex 0.171.0', 'codex_home', ([start] + flags + '"$@"').join(' ')]
  }

  /**
   * Adds top-level configuration keys; a supplied key replaces its earlier value whole, and a supplied
   * `sandbox_workspace_write` replaces the `network_access` that the base run's `network` set.
   */
  void config(Map more) {
    config = config.findAll { key, value -> !(key == NETWORK_ACCESS && 'sandbox_workspace_write' in more) } + more
  }

  /** Adds top-level hooks keys; a supplied key replaces its earlier value whole. */
  void hooks(Map more) {
    hooks += more
  }

  /**
   * Sets `hooks.SessionStart` in `hooks.json` to one entry for `startup|resume|clear` that runs `dispatcher`, a path
   * relative to this instance's directory, with the argument `codex`, and takes the `additionalContext` it prints.
   * The command finds the path from the repository root through `git rev-parse --show-toplevel`, because Codex runs a
   * relative hook path from the session's directory. The rest of `hooks` stays the team's.
   */
  void startSession(String dispatcher) {
    def path = Path.of(directory, dispatcher).normalize()
    hooks[SESSION_START] = [
      [matcher: 'startup|resume|clear', hooks: [
          [type: 'command',
            command: "sh -c 'exec \"\$(git rev-parse --show-toplevel)/${path}\" codex'".toString(),
            statusMessage: 'Loading session context']
        ]]
    ]
  }

  /** Returns false and sets nothing: Codex 0.160.1 has no hook event for creating or removing a worktree. */
  @Override
  boolean createWorktrees(String hook) {
    false
  }

  /**
   * Adds a whole rule file with `body` under `.agents/adapters/codex/rules/`, replacing an earlier rule with the same
   * name. The name accepts letters, digits, underscores, dots and hyphens; empty names, `.` and `..` are rejected.
   */
  void rule(String name, String body) {
    if (!(name ==~ /[A-Za-z0-9_.-]+/) || name in ['.', '..']) {
      throw new IllegalArgumentException("Rule file needs a simple name: ${name}")
    }

    rules[name] = body
  }

  /**
   * Checks that `skills` is at `.agents/skills`, where Codex discovers skills natively in its own directory; Codex
   * links no shared directory. Links `.codex/hooks.json` when the team wrote `.agents/adapters/codex/hooks.json`,
   * `.codex/config.toml` when the team's `config.toml` holds a key besides those a base run's choices write, and
   * `.codex/rules` when the team wrote a rule file other than `cook.rules` and those added with `rule`.
   */
  void readDirectories(Map<String, String> paths) {
    if (paths.skills) {
      readsNatively(paths.skills, '.agents/skills')
    }

    hooksWritten = current(HOOKS_FILE) != null
    configWritten = teamKeys(current(CONFIG_FILE))
    teamRuleFiles = currentEntries(RULES_DIRECTORY).keySet() - 'cook.rules'
  }

  /** `config.toml`, `hooks.json` and `rules`, the links this instance may make, then `agents` for shared subagents. */
  List<String> getLinkNames() {
    ['config.toml', 'hooks.json', 'rules'] + (agentFiles ? ['agents'] : [])
  }

  /**
   * Renders each subagent as `.agents/adapters/codex/agents/<name>.toml`: `name`, `description`, the prompt as
   * `developer_instructions`, and the keys of its `codex` map as given.
   */
  void shareAgents(List<Subagent> agents) {
    agentFiles = agents.collectEntries { agent ->
      def toml = new TomlBuilder()
      toml([name: agent.name, description: agent.description, developer_instructions: agent.prompt] +
      (agent.blocks.codex ?: [:]))
      ["${agent.name}.toml".toString(), toml.toString()]
    }
  }

  /** One file per shared subagent under `.agents/adapters/codex/agents/`, in Codex's custom agent format. */
  @Files(path = '.agents/adapters/codex/agents')
  Map<String, String> agentDefinitions() {
    agentFiles ?: null
  }

  /**
   * Each supplied top-level key of `.agents/adapters/codex/config.toml`, owned whole, when configuration is set, and
   * each key a choice of the base run sets; `network` owns `sandbox_workspace_write.network_access` alone, so the
   * table's other keys stay the team's.
   */
  @Keys(path = '.agents/adapters/codex/config.toml')
  Map configKeys() {
    config ?: null
  }

  /**
   * Each supplied top-level key of `.agents/adapters/codex/hooks.json`, owned whole, when hooks keys are added, and
   * `hooks.SessionStart` alone once a session-start dispatcher is set.
   */
  @Keys(path = '.agents/adapters/codex/hooks.json')
  Map hookKeys() {
    hooks ?: null
  }

  /** One whole file under `.agents/adapters/codex/rules/` per named rule, when rules are added. */
  @Files(path = '.agents/adapters/codex/rules')
  Map<String, String> ruleFiles() {
    rules ?: null
  }

  /**
   * The `commands` section of `.agents/adapters/codex/rules/cook.rules`, in `#` comment syntax, when the policy has a
   * base whose decisions hold entries: the comment naming the recipe and arguments that cook it, when given, then the
   * rules.
   */
  @Section(path = '.agents/adapters/codex/rules/cook.rules', id = 'commands', comment = '#')
  List<String> commandRules() {
    commands ?: null
  }

  /**
   * `<run>/codex/rules/run.rules` under `.agents/runs/` for each run that is not the base, even one without rules: a
   * comment naming the recipe, its arguments and the run, then the run's overlay rules in the base rules' form. The
   * launcher copies it into the run's Codex home.
   */
  @Files(path = '.agents/runs')
  Map<String, String> runFiles() {
    overlays ?: null
  }

  /**
   * One link in `.codex/` per adapter file or directory Cook or the team writes: `config.toml`, `hooks.json`, `rules`
   * and `agents`.
   */
  @Links(path = '.codex')
  Map<String, String> links() {
    written().collectEntries { [it, "../.agents/adapters/codex/${it}".toString()] } ?: null
  }

  private List<String> written() {
    [
      'config.toml': config || configWritten,
      'hooks.json': hooks || hooksWritten,
      rules: rules || commands || teamRuleFiles - rules.keySet(),
      agents: agentFiles,
    ]
    .findAll { name, declared -> declared }.keySet() as List
  }

  private static void readsNatively(String path, String expected) {
    if (path != expected) {
      throw new IllegalArgumentException("Codex reads ${expected} in its own directory, not ${path}")
    }
  }

  /**
   * The rules for the set names under each decision of `decisions`, each set's entries in the order of the policy's
   * sets, then a comment per Claude rule naming its set and `run`'s own decision for it, `unlisted` when the run does
   * not list the set.
   */
  private static List<String> rules(Policy policy, Map<String, List<String>> decisions, Run run) {
    List<String> prefixes = []
    List<String> unenforced = []

    DECISIONS.each { decision, codexDecision ->
      policy.sets.findAll { name, entries -> name in decisions[decision] }.each { set, entries ->
        entries.each { Command command ->
          if (command.claude) {
            def own = run.decision(set) ?: 'unlisted'
            unenforced << "# Not enforced by Codex: ${command.claude} (${set}, ${own})".toString()
          } else {
            prefixes << "prefix_rule(pattern = ${pattern(command.prefix)}, decision = \"${codexDecision}\")".toString()
          }
        }
      }
    }

    prefixes + unenforced
  }

  /**
   * Whether `text` holds a key besides those a base run's choices write, which a later cook withdraws once no choice
   * sets them; a file Cook cannot parse counts as the team's.
   */
  private static boolean teamKeys(String text) {
    if (text == null) {
      return false
    }

    Map keys

    try {
      keys = new TomlSlurper().parseText(text) as Map
    } catch (Exception ignored) {
      return true
    }

    def (table, key) = NETWORK_ACCESS
    def onlyNetwork = keys[table] instanceof Map && (keys[table] as Map).keySet() == [key] as Set
    !(keys.keySet() - CHOICE_KEYS - (onlyNetwork ? [table] : [])).isEmpty()
  }

  /** The Codex keys for the choices `run` sets, in the order the launcher passes them. */
  private static Map choices(Run run) {
    Map keys = [:] + (APPROVALS[run.approvals] ?: [:])

    if (run.contain) {
      keys.sandbox_mode = SANDBOX_MODES[run.contain]
    }

    if (run.network) {
      keys[NETWORK_ACCESS] = run.network == 'on'
    }

    keys
  }

  private static String pattern(List words) {
    '[' + words.collect { it instanceof List ? pattern(it) : "\"${it}\"" }.join(', ') + ']'
  }
}
