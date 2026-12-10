package io.github.lmarqs.cookbook.ralph

/**
 * Models ralph-tui's project files: its configuration, the prompts it renders for each task, and the launcher that runs
 * it in a worktree of its own.
 *
 * ## Writes for
 *
 * ralph-tui 0.12.0, which reads `.ralph-tui/config.toml` (config version 2.1) and `.ralph-tui/templates/<tracker>.hbs`
 * from the directory it runs in, with Claude Code 2.1.306 and codex-cli 0.160.1 as its workers. The configuration has
 * one `[[agents]]` entry per harness: `defaultFlags` sits at the top of the entry and the plugin's settings under
 * `[agents.options]`, because ralph-tui 0.12 replaces a `defaultFlags` it finds under the options and silently drops
 * keys it does not know at the top of an entry. The launcher scripts are POSIX `sh`.
 *
 * Model, effort and further entries are the team's, in the seeded configuration. A model goes per run
 * (`ralph-tui run --model`) or per entry (`model` under `[agents.options]`), not both: ralph-tui 0.12 passes the run's
 * before the plugin's arguments, which carry the entry's, and Claude Code and Codex both run the entry's. ralph-tui
 * 0.12's Claude plugin accepts only `sonnet`, `opus` and `haiku`. Claude's effort goes per run through
 * `CLAUDE_CODE_EFFORT_LEVEL`, which the launcher and ralph-tui pass to every worker; Codex's goes per entry, as
 * `"-c", "model_reasoning_effort=high"` in `defaultFlags`. Entries a team may add, launched with
 * `.ralph-tui/bin/run <run> --agent <name>`:
 *
 * ```toml
 * # A Claude worker launched through a run of the policy, beside the seeded entries.
 * [[agents]]
 * name = "claude-worker"
 * plugin = "claude"
 * command = ".agents/bin/launch"
 * defaultFlags = ["worker", "claude"]
 *
 * [agents.options]
 * skipPermissions = false
 *
 * # A Claude worker that bypasses every permission check, for a sandboxed machine.
 * [[agents]]
 * name = "claude-bypass"
 * plugin = "claude"
 *
 * [agents.options]
 * skipPermissions = true
 * ```
 *
 * A Markdown section in each instruction file the recipe names, such as `AGENTS.md`, gives the launcher's commands.
 *
 * ## Instances
 *
 * One instance covers one repository's ralph-tui setup, at its root: the launcher puts run worktrees under the
 * repository's `<worktree root>/ralph/`, `.worktrees/ralph/` by default.
 *
 * ## Use
 *
 * ```groovy
 * import io.github.lmarqs.cookbook.ralph.RalphTui
 *
 * @ingredient(RalphTui) def ralph
 *
 * ralph.harnesses(['claude', 'codex'])
 * ralph.workerRun('worker')
 * ralph.worktreeRoot('.worktrees')
 * ralph.worktreeSetup('.worktrees/setup')
 * ralph.share('team')
 * ralph.install('io.github.lmarqs.cookbook:ralph#ralph-tui --harness=claude --harness=codex ' +
 *     '--worker-run=worker --worktree-root=.worktrees ' +
 *     '--worktree-setup=.worktrees/setup --share=team')
 * ```
 *
 * ## With other models
 *
 * None: ralph-tui names the other tools only by path. Run worktrees follow `io.github.lmarqs.cookbook:git#worktrees`'s
 * rule `.worktrees/<branch>` by default, and `worktreeRoot` moves them as `io.github.lmarqs.cookbook:agents#connect
 * --worktree-root` moves Claude Code's; the launcher runs a setup file only when `setup` names one, such as that
 * recipe's `.worktrees/setup`; `--worker-run` calls the launcher `io.github.lmarqs.cookbook:agents#connect`
 * writes.
 */
@Ingredient
class RalphTui {
  /** The harnesses ralph-tui drives, by their ralph-tui agent plugin names. */
  static final List<String> HARNESSES = ['claude', 'codex']

  /**
   * The trackers a run takes tasks from: `beads` or `beads-bv`, which has `bv` pick the next bead, with `--epic`, and
   * `json` with `--prd`.
   */
  static final List<String> TRACKERS = ['beads', 'beads-bv', 'json']

  /** The trackers when `trackers` is not called. */
  static final List<String> DEFAULT_TRACKERS = ['json']

  /** The trackers a run with `--epic` takes its beads from; one of them at most. */
  static final List<String> EPIC_TRACKERS = ['beads', 'beads-bv']

  /** Where run worktrees go when `worktreeRoot` is not called, following `.worktrees/<branch>`. */
  static final String WORKTREE_ROOT = '.worktrees'

  /**
   * Who shares `.ralph-tui/`: `team` commits the configuration, prompts and launcher; `clone` keeps all of it out of
   * commits, so each clone cooks its own.
   */
  static final List<String> SHARES = ['team', 'clone']

  /** The launcher `io.github.lmarqs.cookbook:agents#connect` writes, which `workerRun` has each entry call. */
  static final String LAUNCHER = '.agents/bin/launch'

  /** The policy `io.github.lmarqs.cookbook:agents#connect` renders, whose base run no worker run may name. */
  private static final String POLICY = '.agents/permission/policy.yaml'

  private static final String CONFIG_PATH = '.ralph-tui/config.toml'

  /** The worker wrapper `workerCheck` writes, which each seeded entry then names as its `command`. */
  static final String WORKER = '.ralph-tui/bin/worker'

  /** Each harness's own flags and options; `sandbox` is the option a worker run leaves to the policy. */
  private static final Map<String, Map<String, List<String>>> AGENTS = [
    claude: [
      flags: ['--permission-prompts', 'none', '--permission-mode', 'acceptEdits'],
      options: ['skipPermissions = false'],
    ],
    codex: [
      flags: [
        '--dangerously-bypass-hook-trust',
        '-c',
        'approval_policy=never',
        '-c',
        'sandbox_workspace_write.network_access=false'
      ],
      options: ['fullAuto = false'],
      sandbox: ['sandbox = "workspace-write"'],
    ],
  ]

  private List<String> harnesses = []
  private List<String> trackers = DEFAULT_TRACKERS
  private String workerRun
  private String worktreeRoot = WORKTREE_ROOT
  private String share = 'team'
  private String worktreeSetup
  private String worktreeTeardown
  private String workerCheck
  private String cookedWith
  private List<String> instructions = []

  /**
   * Sets the `[[agents]]` entries the seeded configuration gets, one per harness in the order given; a repeated
   * harness counts once. `null` means none.
   */
  void harnesses(List<String> names) {
    harnesses = names ?: []
  }

  /**
   * Sets what is seeded and offered to the trackers in `names`, each `beads`, `beads-bv` or `json`, with at most one of
   * `beads` and `beads-bv`: their prompts, the configuration's `tracker` line, and the run flags `bin/run`'s usage line
   * and the instructions section name. `json` without it, and for `null`. A run still picks its tracker with `--epic`
   * or `--prd`.
   */
  void trackers(List<String> names) {
    trackers = names ?: DEFAULT_TRACKERS
  }

  /**
   * Has each seeded `[[agents]]` entry run `.agents/bin/launch <run> <harness>`, the launcher
   * `io.github.lmarqs.cookbook:agents#connect` writes: the launcher sets the mode, sandbox and approvals from the
   * policy's run, so the entry carries none of its own and the Codex entry has no `sandbox` option; a run that sets
   * `contain` owns the sandbox, which the launcher enforces by dropping the `--sandbox` ralph-tui passes. Model and
   * effort stay per entry. `null` or blank means the entries keep their own flags.
   */
  void workerRun(String run) {
    workerRun = run?.trim() ? run : null
  }

  /**
   * Has `bin/run` put each run's worktree at `<path>/ralph/<name>`, `path` being a directory by its path from the
   * repository root, and `bin/clean` remove it from there; ralph-tui puts the run's parallel workers beside it, in
   * `.ralph-worktrees/<last part of the name>/`. `.worktrees` without it, and for `null`.
   */
  void worktreeRoot(String path) {
    worktreeRoot = path ?: WORKTREE_ROOT
  }

  /**
   * Sets who shares `.ralph-tui/`, `team` or `clone`, which decides what the `ralph-tui` section of `.gitignore`
   * ignores under it. `team` without it, and for `null`. Rejects any other share.
   */
  void share(String share) {
    if (share && !(share in SHARES)) {
      throw new IllegalArgumentException("ralph-tui is shared by ${SHARES.join(' or ')}, not ${share}")
    }

    this.share = share ?: 'team'
  }

  /**
   * Has `bin/run` run the file at `path`, by its path from the repository root, from the root of each worktree it
   * creates, and fail the run when that file is missing, not executable or fails. Without it, and for `null`,
   * `bin/run` runs no setup.
   */
  void worktreeSetup(String path) {
    worktreeSetup = path
  }

  /**
   * Has `bin/clean` run the file at `path`, by its path from the repository root, from the root of the run worktree
   * before removing anything, and stop, removing nothing, when that file is missing, not executable or fails. Without
   * it, and for `null`, `bin/clean` runs no teardown.
   */
  void worktreeTeardown(String path) {
    worktreeTeardown = path
  }

  /**
   * Has `.ralph-tui/bin/worker` hand the agent's output to ralph-tui only once the file at `path`, by its path from the
   * repository root, passes; and seeds each `[[agents]]` entry with the worker as its `command`, its harness as the
   * worker's first argument, and retries for a failed iteration. Without it, and for `null`, the worker refuses every
   * task.
   */
  void workerCheck(String path) {
    workerCheck = path
  }

  /**
   * Has the launcher's commands stated in each Markdown file in `paths`, by its path from the repository root, in a
   * `ralph-tui` section. A file the draft lacks is refused when the sections are written. `null` names none.
   */
  void instructions(List<String> paths) {
    instructions = paths ?: []
  }

  /**
   * Requests the owned launcher, `bin/run` and `bin/clean`, the worker `bin/worker`, and the `ralph-tui` section of
   * `.gitignore`, and makes the settings above the state the outputs render from. `cookedWith` names the recipe and its
   * arguments, which the section's first line records. Refused, in this order, when:
   *
   * 1. `cookedWith` is blank;
   * 2. a harness is not `claude` or `codex`, or none is given;
   * 3. a tracker is not `beads`, `beads-bv` or `json`, or none is given, or both `beads` and `beads-bv` are;
   * 4. the worker run is not a run name, or names the base of `.agents/permission/policy.yaml`, or `.agents/bin/launch`
   *    is not in the draft;
   * 5. the worktree setup, worktree teardown or worker check is under `.ralph-tui/`, which in a run worktree holds only
   *    what this recipe writes;
   * 6. `.ralph-tui/config.toml` exists and is not TOML, or lacks what an argument needs, checked in this order: an
   *    `[[agents]]` entry with each harness's plugin; one with the run and harness in its `defaultFlags`, for each
   *    harness, with a worker run; one with the worker as its `command` and the
   *    launcher, or without a worker run the harness, first in its `defaultFlags`, for each harness, with a worker
   *    check; and a `tracker` or `defaultTracker` starting with `beads` with the `beads`
   *    tracker, or equal to `beads-bv` with the `beads-bv` tracker. The configuration is seeded once, so a refused cook
   *    writes nothing.
   */
  void install(String cookedWith) {
    if (!cookedWith?.trim()) {
      throw new IllegalArgumentException('install needs the recipe it is cooked with')
    }

    checkHarnesses()
    checkTrackers()
    checkWorkerRun()
    outsideRalphTui('worktree-setup', worktreeSetup, '.worktrees/setup')
    outsideRalphTui('worktree-teardown', worktreeTeardown, '.worktrees/teardown')
    outsideRalphTui('worker-check', workerCheck, 'scripts/check')

    harnesses = harnesses.unique(false)
    trackers = TRACKERS.findAll { it in trackers }
    checkExistingConfiguration()
    this.cookedWith = cookedWith
  }

  /**
   * `.ralph-tui/config.toml`, seeded when absent and never owned: config version 2.1, the epic tracker, if any, ten
   * iterations, `autoCommit`, skipping a failed task, or with `workerCheck` retrying it twice first, direct merges in
   * parallel mode, with an epic tracker a `beadsDir` that reaches the main checkout's `.beads` from
   * `<worktreeRoot>/ralph/<name>`, and one `[[agents]]` entry per harness, when installed.
   */
  @Seed(path = CONFIG_PATH)
  String config() {
    if (!cookedWith) {
      return null
    }

    def lines = ['configVersion = "2.1"',] + (epicTracker() ? ["tracker = \"${epicTracker()}\"".toString()] : []) + [
      '# ralph-tui stops a run after this many iterations, each one agent run on one task; 0 means no limit.',
      'maxIterations = 10',
      'autoCommit = true',
      '',
      '[errorHandling]',
    ] + errorHandling() + ['', '[parallel]', 'directMerge = true',] + trackerOptions()
    harnesses.each { harness -> lines += [''] + entry(harness) }
    lines.join('\n') + '\n'
  }

  /**
   * `.ralph-tui/templates/beads.hbs`, the prompt for a run with `--epic`, seeded when absent and never owned, when
   * installed.
   */
  @Seed(path = '.ralph-tui/templates/beads.hbs')
  String beadsPrompt() {
    cookedWith && 'beads' in trackers ? resource('templates/beads.hbs') : null
  }

  /**
   * `.ralph-tui/templates/beads-bv.hbs`, the prompt for a run with `--epic` under the `beads-bv` tracker, seeded when
   * absent and never owned, when installed.
   */
  @Seed(path = '.ralph-tui/templates/beads-bv.hbs')
  String beadsBvPrompt() {
    cookedWith && 'beads-bv' in trackers ? resource('templates/beads-bv.hbs') : null
  }

  /**
   * `.ralph-tui/templates/json.hbs`, the prompt for a run with `--prd`, seeded when absent and never owned, when
   * installed.
   */
  @Seed(path = '.ralph-tui/templates/json.hbs')
  String jsonPrompt() {
    cookedWith && 'json' in trackers ? resource('templates/json.hbs') : null
  }

  /**
   * The executable `.ralph-tui/bin/run`, which runs ralph-tui in `<worktreeRoot>/ralph/<name>`, with the `worktreeRoot`
   * and `worktreeSetup` paths, the tracker arguments and the epic tracker shell-quoted into its `worktrees`, `setup`,
   * `flags` and `epic_tracker` variables, when installed.
   */
  @File(path = '.ralph-tui/bin/run', mode = '0755')
  String run() {
    if (!cookedWith) {
      return null
    }

    def script = assign(resource('bin/run.sh'), 'worktrees', worktreeRoot)
    script = assign(script, 'setup', worktreeSetup ?: '')
    script = assign(script, 'flags', runFlags())
    assign(script, 'epic_tracker', epicTracker() ?: 'beads')
  }

  /**
   * The executable `.ralph-tui/bin/clean`, which removes a run's worktrees and branches, with the `worktreeRoot` and
   * `worktreeTeardown` paths shell-quoted into its `worktrees` and `teardown` variables, when installed.
   */
  @File(path = '.ralph-tui/bin/clean', mode = '0755')
  String clean() {
    if (!cookedWith) {
      return null
    }

    def script = assign(resource('bin/clean.sh'), 'worktrees', worktreeRoot)
    assign(script, 'teardown', worktreeTeardown ?: '')
  }

  /**
   * The executable `.ralph-tui/bin/worker`, which gates each agent run on the `workerCheck` file, with that path and
   * the harnesses shell-quoted into its `check` and `agents` variables, when installed; without `workerCheck`, its
   * `check` is empty and it refuses every task.
   */
  @File(path = '.ralph-tui/bin/worker', mode = '0755')
  String worker() {
    if (!cookedWith) {
      return null
    }

    def script = assign(resource('bin/worker.sh'), 'check', workerCheck ?: '')
    assign(script, 'agents', harnesses.join(' '))
  }

  /**
   * The `ralph-tui` section of `.gitignore`: a comment naming the recipe and its arguments, then everything under
   * `.ralph-tui/` but the configuration, prompts and launcher for `team`, or all of `.ralph-tui/` for `clone`, and the
   * run worktrees, when installed.
   */
  @Section(path = '.gitignore', id = 'ralph-tui')
  List<String> ignoreSection() {
    if (!cookedWith) {
      return null
    }

    def rules = share == 'clone' ? ['/.ralph-tui/'] :
    ['/.ralph-tui/*', '!/.ralph-tui/config.toml', '!/.ralph-tui/templates/', '!/.ralph-tui/bin/']
    (["# ${cookedWith}"] + rules + ["/${worktreeRoot}/ralph/"])*.toString()
  }

  /**
   * The `ralph-tui` section of each file `instructions` named, when installed: the recipe and its arguments as an HTML
   * comment, then a list item giving `bin/run` and `bin/clean` and where a run's worktree goes.
   */
  @Sections(path = '.', id = 'ralph-tui', comment = '<!--', missing = 'fail')
  Map<String, List<String>> instructionsSections() {
    if (!cookedWith || !instructions) {
      return null
    }

    def run = epicTracker() && 'json' in trackers ?
        '`.ralph-tui/bin/run <name> --agent <entry> --epic <id>`, or `--prd <file>`,' :
        "`.ralph-tui/bin/run <name> --agent <entry> ${runFlags()}`"
    def lines = [
      "<!-- ${cookedWith} -->",
      "- Loop runs: ${run} runs ralph-tui in",
      "  `${worktreeRoot}/ralph/<name>` on branch `ralph/<name>`; `.ralph-tui/bin/clean <name>` removes both once the",
      '  branch is delivered.',
    ]*.toString()
    instructions.collectEntries { [(it): lines] }
  }

  private static String assign(String script, String variable, String value) {
    def lines = script.split('\n', -1).toList()
    def index = lines.findIndexOf { it.startsWith("${variable}=") }

    if (index < 0) {
      throw new IllegalStateException("${variable}= is not in the script")
    }

    lines[index] = "${variable}=${shellQuoted(value)}".toString()
    lines.join('\n')
  }

  // A failed check exits the worker non-zero, which ralph-tui retries only under the retry strategy.
  private List<String> errorHandling() {
    workerCheck ? ['strategy = "retry"', 'maxRetries = 2', 'continueOnNonZeroExit = false'] : ['strategy = "skip"']
  }

  private List<String> trackerOptions() {
    if (!epicTracker()) {
      return []
    }

    def depth = worktreeRoot.split('/').count { it && it != '.' } + 2
    [
      '',
      "# ralph-tui's beads trackers find no tasks unless this directory exists; a run worktree lacks it",
      "# when nothing under .beads/ is committed, and bd finds the main checkout's database itself.",
      '[trackerOptions]',
      "beadsDir = \"${'../' * depth}.beads\"".toString(),
    ]
  }

  private String runFlags() {
    if (!epicTracker()) {
      return '--prd <file>'
    }

    'json' in trackers ? '(--epic <id> | --prd <file>)' : '--epic <id>'
  }

  private String epicTracker() {
    trackers.find { it in EPIC_TRACKERS }
  }

  // ralph-tui runs the entry's command with its defaultFlags; the worker wrapper runs its first flag as the agent.
  private List<String> entry(String harness) {
    def start = start(harness)
    def command = workerCheck ? WORKER : workerRun ? LAUNCHER : null
    def defaultFlags = (workerCheck ? start : start.tail()).collect { quoted(it) }
    def options = AGENTS[harness].options + (workerRun ? [] : AGENTS[harness].sandbox ?: [])
    ['[[agents]]', "name = \"${harness}\"", "plugin = \"${harness}\""] + (command ? ["command = \"${command}\""] : []) +
    ["defaultFlags = [${defaultFlags.join(', ')}]", '', '[agents.options]'] + options
  }

  /** The program that starts `harness`'s agent, then its arguments: the launcher with the run, or the harness. */
  private List<String> start(String harness) {
    workerRun ? [LAUNCHER, workerRun, harness] : [harness] + AGENTS[harness].flags
  }

  private void checkWorkerRun() {
    if (workerRun == null) {
      return
    }

    if (!(workerRun ==~ /[a-z][a-z0-9-]*/)) {
      throw new IllegalArgumentException("--worker-run=${workerRun} is not a run name\n" +
      '  a run is a key under runs in .agents/permission/policy.yaml: lower-case letters, digits and hyphens, ' +
      'starting with a letter')
    }

    if (current(LAUNCHER) == null) {
      throw new IllegalArgumentException("--worker-run=${workerRun} needs ${LAUNCHER}\n" +
      '  cook io.github.lmarqs.cookbook:agents#connect first, or before this recipe in the same invocation, with ' +
      'the run in the policy')
    }

    if (workerRun == policyBase()) {
      throw new IllegalArgumentException("--worker-run=${workerRun} names the policy's base run\n" +
      '  the launcher starts the base run with only the arguments given, so the workers would carry none of ' +
      'their own flags\n  name another run under runs in .agents/permission/policy.yaml')
    }
  }

  /** The `base` of `.agents/permission/policy.yaml`, or null when the file, or its base, is absent. */
  private Object policyBase() {
    def text = current(POLICY)
    def policy = text == null ? null : new YamlSlurper().parseText(text)
    policy instanceof Map ? policy.base : null
  }

  private void checkHarnesses() {
    def unknown = harnesses - HARNESSES

    if (unknown) {
      throw new IllegalArgumentException("--harness=${unknown.first()} is not one of: ${HARNESSES.join(', ')}")
    }

    if (!harnesses) {
      throw new IllegalArgumentException('ralph-tui needs at least one --harness')
    }
  }

  private void checkTrackers() {
    def unknown = trackers - TRACKERS

    if (unknown || !trackers) {
      throw new IllegalArgumentException("--tracker=${unknown ? unknown.first() : ''} is not one of: " +
      TRACKERS.join(', '))
    }

    if (EPIC_TRACKERS.every { it in trackers }) {
      throw new IllegalArgumentException('--tracker=beads and --tracker=beads-bv are both given\n  both run with ' +
      '--epic, and the configuration names one tracker\n  give one of them')
    }
  }

  private void checkExistingConfiguration() {
    def text = current(CONFIG_PATH)

    if (text == null) {
      return
    }

    def config = parsedToml(CONFIG_PATH, text, ['fix it, or delete it and cook again'])
    def agents = config.agents instanceof List ? config.agents.findAll { it instanceof Map } : []

    harnesses.each { harness ->
      if (!agents.any { it.plugin == harness }) {
        notApplied("--harness=${harness}", "no [[agents]] entry there has plugin = \"${harness}\"")
      }
    }

    harnesses.each { harness ->
      def run = start(harness).tail()

      if (workerRun && !agents.any { it.plugin == harness && containsRun(it.defaultFlags, run) }) {
        notApplied("--worker-run=${workerRun}", "no [[agents]] entry there with plugin = \"${harness}\" has " +
            "${run.collect { quoted(it) }.join(', ')} in its defaultFlags")
      }
    }

    harnesses.each { harness ->
      def first = start(harness).first()

      if (workerCheck && !agents.any { it.plugin == harness && it.command == WORKER && firstFlag(it) == first }) {
        notApplied("--worker-check=${workerCheck}", "no [[agents]] entry there with plugin = \"${harness}\" has " +
            "command = \"${WORKER}\" and ${quoted(first)} first in its defaultFlags")
      }
    }

    def tracker = config.tracker ?: config.defaultTracker

    def set = tracker == null ? 'it sets no tracker' : "its tracker is ${quoted(tracker.toString())}"

    if ('beads' in trackers && !(tracker instanceof CharSequence && tracker.toString().startsWith('beads'))) {
      notApplied('--tracker=beads', "${set}, and a run with --epic needs tracker = \"beads\"")
    }

    if ('beads-bv' in trackers && tracker != 'beads-bv') {
      notApplied('--tracker=beads-bv', "${set}, and --tracker=beads-bv needs tracker = \"beads-bv\"")
    }
  }

  private static Map parsedToml(String path, String text, List<String> next) {
    try {
      new TomlSlurper().parseText(text)
    } catch (Exception e) {
      def cause = (e.message ?: e.class.name).readLines()[0]
      throw new IllegalArgumentException((["${path} is not valid TOML", cause] + next).join('\n  '))
    }
  }

  private static boolean containsRun(Object defaultFlags, List<String> run) {
    defaultFlags instanceof List && Collections.indexOfSubList(defaultFlags, run) >= 0
  }

  private static Object firstFlag(Map agent) {
    agent.defaultFlags instanceof List && agent.defaultFlags ? agent.defaultFlags.first() : null
  }

  private static void notApplied(String argument, String cause) {
    throw new IllegalArgumentException("${argument} is not applied in ${CONFIG_PATH}\n  ${cause}\n  the " +
    'configuration is seeded once and never rewritten, so a later cook cannot add it\n  add it there, or ' +
    "delete ${CONFIG_PATH} and cook again")
  }

  // In a run worktree, .ralph-tui/ holds only what this recipe writes, so a team's script there would never be found.
  private static void outsideRalphTui(String param, String path, String example) {
    if (path != null && path.split('/').first() == '.ralph-tui') {
      throw new IllegalArgumentException("--${param}=${path} is under .ralph-tui/\n" +
      '  a run worktree has there only the configuration, prompts and launcher this recipe writes\n' +
      "  name a committed file outside .ralph-tui/, as --${param}=${example}")
    }
  }

  private static String shellQuoted(String value) {
    "'${value.replace("'", "'\\''")}'"
  }

  private static String quoted(String value) {
    groovy.json.JsonOutput.toJson(value)
  }
}
