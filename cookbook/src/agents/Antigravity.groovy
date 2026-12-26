package io.github.lmarqs.cookbook.agents

/**
 * Models the settings Antigravity CLI (`agy`) reads in a repository.
 *
 * ## Writes for
 *
 * The Antigravity CLI settings schema (`https://antigravity.google/schemas/v1/settings.json`) in
 * `.agents/adapters/antigravity/settings.json` for the policy's base run, and in
 * `.agents/runs/<run>/antigravity/settings.json` for every other run: `permissions.allow`, `ask` and `deny` when they
 * have rules, lists of `command(<prefix>)` rules, plus `agentMode`, `toolPermission` and `enableTerminalSandbox` when
 * the run sets `approvals` or `contain`. Antigravity CLI does not auto-load a committed project `settings.json`, so
 * each run's command passes `--settings` with the adapter file for the base run and the run's full effective settings
 * file for every other run.
 *
 * Antigravity discovers `AGENTS.md`, `.agents/skills/`, `.agents/agents/` and `.agents/hooks.json` natively, so it
 * needs no hidden local directory and no symlinks. The hooks in `.agents/hooks.json` are the team's.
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
 * `io.github.lmarqs.cookbook.agents.Agents` drives this harness through `permit`, `readDirectories` and
 * `shareAgents`. It supplies the shared policy and paths; Antigravity translates them into its native files.
 * `.agents/runs/README.md` takes each run's Antigravity command from `command`.
 */
@Ingredient
class Antigravity implements Harness {
  /** The harness name `antigravity`, used to select Antigravity. */
  final String name = 'antigravity'

  /** None: Antigravity reads `.agents/` natively and has no hidden local directory of its own. */
  final String localDirectory = null

  /** None: Antigravity needs no symlinks. */
  final List<String> linkNames = []

  /** Reminds readers that plain `agy` does not load the policy, and names the version `--settings` needs. */
  final List<String> runsNotes = [
    'Plain `agy` does not load `.agents/adapters/antigravity/settings.json`: start Antigravity with a command below, ' +
    'the base run included, so the policy applies. `--settings` needs Antigravity CLI 1.5.22 or later.',
  ]

  /**
   * Antigravity-specific notes for `run` in `.agents/runs/README.md`: any Claude-only rules Antigravity does not
   * enforce, by decision; what `network` leaves to its sandbox, when one is in effect; and a warning for a base run
   * with `contain: external`, which only its command loads.
   */
  @Override
  List<String> runNotes(Run run, Policy policy) {
    List<String> notes = []
    def unenforced = policy.claudeRules(run)

    if (unenforced) {
      notes << "Antigravity does not enforce these Claude rules: ${Policy.listed(unenforced)}.".toString()
    }

    def network = policy.choices(run).network

    if (network == 'on') {
      notes << "Note: Antigravity's sandbox has no blanket network switch; " +
          'allow domains with read_url(<domain>) rules.'
    } else if (network == 'off') {
      notes << 'Note: `network: off` writes no Antigravity setting: its sandbox blocks the network by default.'
    }

    if (policy.isBase(run) && run.contain == 'external') {
      notes << "Warning: this command runs without Antigravity's sandbox; plain `agy` keeps each person's own setting."
    }

    notes
  }

  /** None: `GEMINI.md` is cumulative with `AGENTS.md` and does not shadow it. */
  final List<String> ignoredFiles = []

  private Map settings = [:]
  private Map<String, String> overlays = [:]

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
          keys ? ["${run.name}/antigravity/settings.json".toString(), SettingsJson.render(keys)] : [:]
        }

    def base = policy.baseRun

    if (base) {
      settings = settings.findAll { key, value -> key != 'permissions' } + keys(base, policy)
    }
  }

  /**
   * `agy --settings` with the adapter file for the base run and the run's own file for any other, because `agy` does
   * not load a project `settings.json`; `agy` alone for a run that renders no settings.
   */
  @Override
  String command(Run run, Policy policy) {
    if (!keys(run, policy)) {
      return 'agy'
    }

    def directory = policy.isBase(run) ? '.agents/adapters/antigravity' : ".agents/runs/${run.name}/antigravity"
    "agy --settings ${directory}/settings.json"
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

  /** No-op: Antigravity discovers `.agents/agents/<name>.md` natively using `name`, `description` and the prompt. */
  @Override
  void shareAgents(List<Subagent> agents) {
  }

  /**
   * Each supplied top-level key of `.agents/adapters/antigravity/settings.json`, owned whole, when settings are set;
   * each `permissions` key, `agentMode`, `toolPermission` and `enableTerminalSandbox` the base run renders, alone.
   */
  @Keys(path = '.agents/adapters/antigravity/settings.json')
  Map settingsKeys() {
    settings ?: null
  }

  /**
   * `<run>/antigravity/settings.json` under `.agents/runs/` for each run that is not the base and has effective
   * settings: `permissions.allow`, `ask` and `deny`, `agentMode`, `toolPermission` and `enableTerminalSandbox`. The
   * run's command passes it with `--settings`.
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
    Map<String, List<String>> decisions = policy.effective(run)
    Map<Object, Object> keys = Policy.DECISIONS.collectEntries { decision ->
      [(['permissions', decision]): policy.entries(decisions[decision]).collectMany { rules(it) }]
    }.findAll { key, rules -> rules }

    def choices = policy.choices(run)

    if (choices.approvals) {
      keys += APPROVALS[choices.approvals]
    }

    if (choices.contain) {
      keys.enableTerminalSandbox = choices.contain == 'harness'
    }

    keys
  }

  private static List<String> rules(Command command) {
    command.prefixes().collect { "command(${it.join(' ')})".toString() }
  }
}
