package io.github.lmarqs.cookbook.agents

/**
 * Models the project configuration, hooks and rules Codex reads in a repository.
 *
 * ## Writes for
 *
 * Top-level TOML keys in `config.toml`, and from the policy's base run `approval_policy`, `approvals_reviewer`,
 * `sandbox_mode` and `sandbox_workspace_write.network_access` only when it sets the matching choice; top-level JSON
 * keys in `hooks.json`; and rule files under `rules/`, `cook.rules` only with a base; all in
 * `.agents/adapters/codex/`. Connecting seeds an empty `config.toml` and `hooks.json` and `rules/.gitkeep`, and always
 * links `config.toml`, `hooks.json` and `rules` from `.codex/`, whatever Cook writes into them.
 * Codex reads `AGENTS.md` and `.agents/skills/` natively, and hook settings reach the shared hook scripts by their
 * paths, so no other link is needed. Command rules use the
 * Codex `prefix_rule` syntax: `prefix_rule(pattern = ["git", ["status", "diff"]], decision = "allow")`, where a nested
 * list holds alternatives for one word, with `allow`, `prompt` or `forbidden` decisions. `.codex/` holds only links,
 * so it can be deleted and cooked again.
 * For each run, the command that starts it: `codex` for the base run, whose choices every session already loads, and
 * for any other run `codex` with one `-c` per choice the run sets. Codex loads no rule file for one session, so another
 * run's own decisions reach no Codex session, and `runNotes` names them.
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
 * and checks that the shared paths are the ones it reads natively. `.agents/runs/README.md` takes each
 * run's Codex command from `command`. The same command prefixes do not mean identical enforcement across harnesses;
 * review the generated rules against Codex's permission model.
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
  private boolean connected

  /** The key path `network` owns in `config.toml`. */
  private static final List<String> NETWORK_ACCESS = ['sandbox_workspace_write', 'network_access']

  /** The Codex decision for each policy decision. */
  private static final Map<String, String> DECISIONS = [allow: 'allow', ask: 'prompt', deny: 'forbidden']

  /** The `approval_policy` and `approvals_reviewer` each `approvals` value sets. */
  private static final Map<String, Map<String, String>> APPROVALS = [
    human: [approval_policy: 'on-request', approvals_reviewer: 'user'],
    auto: [approval_policy: 'on-request', approvals_reviewer: 'auto_review'],
    none: [approval_policy: 'never'],
  ]

  /** The `sandbox_mode` each `contain` value sets. */
  private static final Map<String, String> SANDBOX_MODES = [harness: 'workspace-write', external: 'danger-full-access']

  /** What each person's Codex needs before a command enforces anything, and the flag that undoes a run's sandbox. */
  final List<String> runsNotes = [
    'Codex reads `.codex/`, the base run\'s rules and settings included, only in a project the person trusts. ' +
    '`--sandbox` or `-s` at the end of a command replaces the sandbox the run sets. The commands were tested with ' +
    'codex-cli 0.171.0.',
  ]

  /**
   * Codex-specific notes for `run` in `.agents/runs/README.md`: for a run other than the base, the commands
   * its own decisions change, since no Codex session loads them; any Claude-only rules Codex does not enforce; the MCP
   * key that limits denied or asked MCP tools; the Docker-socket warning when `network: on` is in effect; and a warning
   * for a base run with `contain: external`, which every plain session loads.
   */
  @Override
  List<String> runNotes(Run run, Policy policy) {
    List<String> notes = policy.isBase(run) ? [] : unloaded(run, policy)
    def unenforced = policy.claudeRules(run)

    if (unenforced) {
      def rules = unenforced.collect { it[1] }.unique()
      notes << "Codex does not enforce these Claude rules: ${rules.join(', ')}.".toString()
    }

    if (unenforced.any { decision, rule -> decision != 'allow' && rule.startsWith('mcp__') }) {
      notes << 'Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.'
    }

    if (policy.choices(run).network == 'on') {
      notes << "Warning: Codex's sandbox with network on reaches a local Docker socket."
    }

    if (policy.isBase(run) && run.contain == 'external') {
      notes << "Warning: every plain Codex session in a trusted project runs without Codex's sandbox."
    }

    notes
  }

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
   * as a comment naming the recipe and the arguments that cook them again. Any other run renders no file.
   */
  @Override
  void permit(Policy policy, String cookedWith = null) {
    def base = policy.baseRun

    if (!base) {
      return
    }

    if (base.network) {
      config = config.findAll { key, value -> key != 'sandbox_workspace_write' }
    }

    config += choices(base)
    commands = rules(policy, base)

    if (commands && cookedWith) {
      commands.add(0, "# ${cookedWith}".toString())
    }
  }

  /**
   * `codex` for the base run, since every trusted session loads its settings, and for any other run `codex` with one
   * `-c` per choice it sets.
   */
  @Override
  String command(Run run, Policy policy) {
    def flags = policy.isBase(run) ? [] : choices(run).collect { key, value ->
      "-c ${key instanceof List ? key.join('.') : key}=${value}"
    }
    (['codex'] + flags).join(' ')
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
   * links no shared directory. Places the adapter's `config.toml`, `hooks.json` and `rules/` and links each from
   * `.codex/`, whether or not Cook writes anything into them.
   */
  void readDirectories(Map<String, String> paths) {
    if (paths.skills) {
      readsNatively(paths.skills, '.agents/skills')
    }

    connected = true
  }

  /**
   * Seeds `.agents/adapters/codex/config.toml` when absent, once connected and writing no key into it, as an empty
   * document; never owned.
   */
  @Seed(path = '.agents/adapters/codex/config.toml')
  String configSeed() {
    connected && !config ? '\n' : null
  }

  /**
   * Seeds `.agents/adapters/codex/hooks.json` when absent, once connected and writing no key into it, as an empty
   * object, which gives Codex no hook to review; never owned.
   */
  @Seed(path = '.agents/adapters/codex/hooks.json')
  String hooksSeed() {
    connected && !hooks ? '{}\n' : null
  }

  /** Seeds `.agents/adapters/codex/rules/.gitkeep` so Git keeps the rules directory, once connected; never owned. */
  @Seed(path = '.agents/adapters/codex/rules/.gitkeep')
  String keepRules() {
    connected ? '' : null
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

  /** Each supplied top-level key of `.agents/adapters/codex/hooks.json`, owned whole, when hooks keys are added. */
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
   * One link in `.codex/` per adapter file or directory, once connected: `config.toml`, `hooks.json` and `rules`, then
   * `agents` for shared subagents.
   */
  @Links(path = '.codex')
  Map<String, String> links() {
    connected ? linkNames.collectEntries { [it, "../.agents/adapters/codex/${it}".toString()] } : null
  }

  private static void readsNatively(String path, String expected) {
    if (path != expected) {
      throw new IllegalArgumentException("Codex reads ${expected} in its own directory, not ${path}")
    }
  }

  /**
   * The rules for the sets under each decision of `run`, in the order of the policy's sets, then a comment per Claude
   * rule naming its set and decision.
   */
  private static List<String> rules(Policy policy, Run run) {
    List<String> prefixes = []
    List<String> unenforced = []

    DECISIONS.each { decision, codexDecision ->
      policy.sets.findAll { name, entries -> name in run.decisions[decision] }.each { set, entries ->
        entries.each { Command command ->
          if (command.claude) {
            unenforced << "# Not enforced by Codex: ${command.claude} (${set}, ${decision})".toString()
          } else {
            prefixes << "prefix_rule(pattern = ${pattern(command.prefix)}, decision = \"${codexDecision}\")".toString()
          }
        }
      }
    }

    prefixes + unenforced
  }

  /**
   * A warning naming the commands `run` decides otherwise than the base's rules, which are all Codex loads, by the
   * decision the run makes, strictest first, and those of them the base's rules allow or ask about; empty when the
   * base's rules give every command the run's decision.
   */
  private static List<String> unloaded(Run run, Policy policy) {
    def own = policy.layered(run)
    def loaded = policy.baseRun?.decisions ?: [allow: [], ask: [], deny: []]
    def together = own.collectEntries { decision, sets -> [decision, sets + loaded[decision]] }
    def differing = { decisions ->
      def commands = policy.entries(decisions.values().flatten()).collectMany { it.prefixes() }
      commands.unique().findAll { policy.decisionOn(it, together) != policy.decisionOn(it, loaded) }
    }
    def unenforced = differing(own)

    if (!unenforced) {
      return []
    }

    def intended = unenforced.groupBy { policy.decisionOn(it, together) }
    def named = ['deny', 'ask', 'allow'].findAll { intended[it] }.collect { "${it} ${quoted(intended[it])}" }
    def looser = differing(together).groupBy { policy.decisionOn(it, loaded) }
    def verbs = [allow: 'allow', ask: 'ask about'].findAll { decision, verb -> looser[decision] }
    def instead = verbs.collect { decision, verb -> "${verb} ${quoted(looser[decision])}" }.join(' and ')
    def clause = instead ? ", and they ${instead}" : ''
    def applied = policy.base ? "Of this policy, only the base run's rules apply${clause}." :
        'No rule of this policy applies.'
    ["Warning: Codex does not enforce this run's own decisions: ${named.join('; ')}. ${applied}".toString()]
  }

  private static String quoted(List<List<String>> commands) {
    commands.collect { "`${it.join(' ')}`" }.join(', ')
  }

  /** The Codex keys for the choices `run` sets, in the order its command passes them. */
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
