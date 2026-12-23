package io.github.lmarqs.cookbook.agents

/**
 * Models the project instructions, policy and skills shared by coding agents in a repository.
 *
 * ## Writes for
 *
 * Markdown instructions in `AGENTS.md`, seeded from a section template that an agent fills in when asked, whose
 * line under each heading says what the section holds; version 3 of the YAML policy at
 * `.agents/permission/policy.yaml`; skill file trees under `.agents/skills/`, each with `SKILL.md` and its supporting
 * resources; the shared directories `.agents/skills/`, `.agents/hooks/`, `.agents/memory/` and `.agents/agents/`,
 * described in `.agents/README.md`; one Markdown file per shared subagent under `.agents/agents/`, front matter with
 * `name`, `description` and a `claude` and a `codex` map, then the prompt; the POSIX `sh` launcher
 * `.agents/bin/launch`, which starts each run of the policy on Claude Code 2.1.302, codex-cli 0.171.0 or Antigravity
 * CLI 1.5.22 or later with the flags the run sets and its overlay, which each harness writes under
 * `.agents/runs/<run>/<harness>/`; and the Markdown summary `.agents/runs/README.md`, which says what each run leaves
 * to each person or the machine.
 *
 * ## Instances
 *
 * One instance covers the shared setup in one directory. Use `at` for a separate setup in another directory;
 * each connected harness must be able to read the shared paths from its own directory.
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
 * agents.instruct('Run the project checks before delivery.')
 * agents.skills('agents-layout')
 * agents.permit([claude])
 * agents.connect([claude])
 * ```
 *
 * ## With other models
 *
 * `Harness` models, such as `Claude`, `Codex` and `Antigravity` in this artifact or a harness from another cookbook,
 * translate the shared policy and paths into their own native files.
 * Agents owns the shared layout and computes the relative paths it passes to each harness. It writes no hook: the
 * hooks in each harness's settings are the team's.
 */
@Ingredient
class Agents {
  /** The shared directories under `.agents/` that `seed` creates and `connect` links each harness to. */
  static final List<String> DIRECTORIES = ['skills', 'hooks', 'memory', 'agents']

  /** The harnesses this artifact supports, by name. */
  static final List<String> HARNESSES = ['claude', 'codex', 'antigravity']

  /** The seeded files' templates, inside the `agents-layout` skill so a review can compare the seeds with them. */
  static final String TEMPLATES = 'skills/agents-layout/templates'

  private List<String> instructions = []
  private List<String> skills = []
  private boolean instructionsUsed = false
  private boolean policyUsed = false
  private boolean layoutUsed = false
  private List<Harness> ignoredHarnesses = []
  private List<Harness> permitted = []
  private Policy permittedPolicy
  private String ignoredBy

  /**
   * Requests the seeds of `AGENTS.md`, `.agents/permission/policy.yaml` and the shared layout, written only when absent
   * and never owned.
   */
  void seed() {
    seedInstructions()
    seedLayout()
    policyUsed = true
  }

  /**
   * Requests the seeds of the shared directories, each kept in Git by an empty `.gitkeep`, and of `.agents/README.md`,
   * which says what each holds; `connect` then links every harness to all of them.
   */
  void seedLayout() {
    layoutUsed = true
  }

  /** Requests the seed of `AGENTS.md`, written from the template only when absent and never owned. */
  void seedInstructions() {
    instructionsUsed = true
  }

  /** Adds individual Markdown lines to the shared instructions and requests the instruction file's seed. */
  void instruct(String... lines) {
    instruct(lines as List)
  }

  /** Adds a collection of Markdown lines to the shared instructions and requests the instruction file's seed. */
  void instruct(Collection<String> lines) {
    instructions += lines
    instructionsUsed = true
  }

  /**
   * Adds skills packaged with this artifact to the shared skill directory, by name: `agents-layout`, which explains
   * the shared layout, how to adopt and change it, and how to investigate misuse. Rejects any other name. Add skills
   * before calling `connect`.
   */
  void skills(String... names) {
    names.each {
      if (!resources("skills/${it}")) {
        throw new IllegalArgumentException("No packaged skill named ${it}")
      }
    }
    skills += names.toList()
  }

  /** The shared agent policy at `.agents/permission/policy.yaml`, or the packaged starter when the file is absent. */
  Policy policy() {
    policyUsed = true
    Policy.parse(current(Policy.PATH) ?: resource("${TEMPLATES}/policy.template.yaml"))
  }

  /**
   * Renders the shared policy into each harness's own permission model. `cookedWith`, when given, names the recipe and
   * the arguments that cook the rendered sections again, such as
   * `io.github.lmarqs.cookbook:agents#connect --harness=codex`; each section opens with that comment so readers can see
   * the arguments beside the output. `cook.lock` also records the arguments for replicate.
   */
  void permit(Collection<Harness> harnesses, String cookedWith = null) {
    def shared = policy()
    harnesses.each { it.permit(shared, cookedWith) }
    permitted = (permitted + harnesses).unique()
    permittedPolicy = shared
  }

  /**
   * Points each harness at the shared directories, by paths relative to where it sits: every directory once the layout
   * is seeded, otherwise `.agents/skills` once skills are added. Each harness reads `AGENTS.md` natively. Once the
   * layout is seeded, also gives each harness the shared subagents. Call it after adding skills.
   */
  void connect(Collection<Harness> harnesses) {
    def shared = layoutUsed ? DIRECTORIES : skills ? ['skills'] : []

    if (!shared) {
      return
    }

    harnesses.each { harness ->
      harness.readDirectories(shared.collectEntries { [it, reach(harness, ".agents/${it}")] })
    }

    if (!layoutUsed || !harnesses) {
      return
    }

    def agents = subagents()
    harnesses.each { it.shareAgents(agents) }
  }

  /**
   * Keeps each harness's local directory, such as `.claude/`, out of Git except for the links Cook makes there, so a
   * fresh clone reads the shared setup with no cooking while the files the harness writes locally stay out of commits.
   * Also keeps out the files that would make a harness skip the shared setup. `cookedWith`, when given, names the
   * recipe and the arguments that cook the section again, such as
   * `io.github.lmarqs.cookbook:agents#connect --harness=claude`; it opens the section as a comment so a reader sees
   * the arguments beside the output. `cook.lock` also records the arguments for replicate.
   */
  void ignoreLocalDirectories(Collection<Harness> harnesses, String cookedWith = null) {
    ignoredHarnesses = (ignoredHarnesses + harnesses).unique()
    ignoredBy = cookedWith
  }

  /**
   * Seeds `AGENTS.md` with the `agents-layout` skill's `templates/AGENTS.template.md`: a note telling agents how to
   * fill the file in when the developer asks, then short sections whose every blank is a `[[fill: …]]` and whose fixed
   * text states the rules and word budgets that hold in any repository.
   * The `agents-layout` skill's `references/agents-md.md` states why the template is shaped so and names the sources.
   * Written once instructions are added or the seed is requested; when `AGENTS.md` already exists, cooking the recipe
   * the first time fails unless Cook runs with `--force`, which replaces it, or `--skip`, which keeps it; never owned.
   */
  @Seed(path = 'AGENTS.md', existing = 'fail')
  String starter() {
    instructionsUsed ? resource("${TEMPLATES}/AGENTS.template.md") : null
  }

  /**
   * Seeds `.agents/permission/policy.yaml` with the `agents-layout` skill's `templates/policy.template.yaml` when
   * absent, once the policy is read: a version 3 policy whose base run, `attended`, grants nothing, with comments
   * explaining each field and the worked example; never owned.
   */
  @Seed(path = '.agents/permission/policy.yaml')
  String starterPolicy() {
    policyUsed ? resource("${TEMPLATES}/policy.template.yaml") : null
  }

  /** Seeds `.agents/README.md`, which says what each shared directory holds, once the layout is seeded. */
  @Seed(path = '.agents/README.md')
  String layoutReadme() {
    layoutUsed ? resource("${TEMPLATES}/README.template.md") : null
  }

  /** Seeds `.agents/skills/.gitkeep` so Git keeps the directory, once the layout is seeded. */
  @Seed(path = '.agents/skills/.gitkeep')
  String keepSkills() {
    keep()
  }

  /** Seeds `.agents/hooks/.gitkeep` so Git keeps the directory, once the layout is seeded. */
  @Seed(path = '.agents/hooks/.gitkeep')
  String keepHooks() {
    keep()
  }

  /** Seeds `.agents/memory/.gitkeep` so Git keeps the directory, once the layout is seeded. */
  @Seed(path = '.agents/memory/.gitkeep')
  String keepMemory() {
    keep()
  }

  /** Seeds `.agents/agents/.gitkeep` so Git keeps the directory, once the layout is seeded. */
  @Seed(path = '.agents/agents/.gitkeep')
  String keepAgents() {
    keep()
  }

  /** The `instructions` section of `AGENTS.md`, when instruction lines are added. */
  @Section(path = 'AGENTS.md', id = 'instructions')
  List<String> instructionsSection() {
    instructions ?: null
  }

  /**
   * The `harnesses` section of `.gitignore`: the comment naming the recipe and arguments that cook it, when given;
   * then, for each harness `ignoreLocalDirectories` was given, its local directory re-included, such as
   * `!/.claude/`, since Git cannot re-include a file whose parent directory an earlier rule excludes; then the
   * directory's contents, such as `/.claude/*`, and a negation per link Cook makes there, such as `!/.claude/skills`;
   * then the files each harness would read in place of the shared setup.
   */
  @Section(path = '.gitignore', id = 'harnesses')
  List<String> ignoredDirectories() {
    def lines = ignoredHarnesses.findAll { it.localDirectory }.collectMany { harness ->
      def local = ignored(harness)
      ["!${local}", "${local}*"] + harness.linkNames.collect { "!${local}${it}" }
    } + ignoredHarnesses.collectMany { it.ignoredFiles }

    if (!lines) {
      return null
    }

    ((ignoredBy ? ["# ${ignoredBy}"] : []) + lines)*.toString()
  }

  /**
   * `.agents/bin/launch`, executable, once `permit` is given a harness and the policy has a run: run as
   * `launch [--print] <run> <claude|codex|antigravity> [args...]` from anywhere in the repository or its worktrees, it
   * starts the harness with the flags and overlay the run sets, after checking its version floor; Codex gets a fresh
   * home per launch, removed when it exits. `--print` writes the command, one argument per line, instead. It needs
   * `sh`, `git`, `mktemp` and POSIX utilities. `--version` alone prints each connected harness's version, for a loop
   * runner that checks its agent command so. Each case's lines come from `Harness.launch`, in run order, then harness
   * order; a harness left unconnected gets one case for every run, which exits 2 naming the harnesses connected.
   */
  @File(path = '.agents/bin/launch', mode = '0755')
  String launcher() {
    if (!permitted || !permittedPolicy?.runs) {
      return null
    }

    def connected = permitted*.name
    def runs = permittedPolicy.runs.keySet()
    def cases = permittedPolicy.runs.values().collectMany { run ->
      permitted.collectMany { harness ->
        ["  ${run.name}:${harness.name})"] + harness.launch(run, permittedPolicy).collect { "    ${it}" } + '    ;;'
      }
    } + (HARNESSES - connected).collectMany { harness ->
      def labels = runs.collect { "${it}:${harness}" }.join('|')
      def message = "launch: run \$run is not connected to ${harness}; it starts with ${connected.join(' and ')}"
      ["  ${labels})", "    echo \"${message}\" >&2; exit 2", '    ;;']
    }
    resource('bin/launch')
        .replace("\nharnesses=''\n", "\nharnesses='${permitted*.binary.join(' ')}'\n")
        .replace('  #cases\n', cases.collect { "${it}\n" }.join(''))
  }

  /**
   * `.agents/runs/README.md`, once `permit` is given a harness and the policy has a run: how to start a run, then one
   * entry per run in policy order. An entry names the choices the run leaves out, to each person for the base run and
   * to the machine for any other, `network` only under `contain: harness`; for the base run, the sets it leaves to
   * each person's mode; once Codex or Antigravity is given, the Claude rules it cannot enforce, and for Codex the key
   * that limits a denied or asked MCP tool; and a warning for `network: on` (with a note for Antigravity) and for a
   * base run with `contain: external`. Without a base, a line saying so opens the list.
   */
  @File(path = '.agents/runs/README.md')
  String runsSummary() {
    if (!permitted || !permittedPolicy?.runs) {
      return null
    }

    def policy = permittedPolicy
    def head = [
      '# Runs',
      '',
      'Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to ' +
      'update it.',
      'Start a run with `.agents/bin/launch <run> <claude|codex|antigravity> [arguments...]`; `--print` shows the ' +
      'command.',
      '',
    ] + permitted.collectMany { harness ->
      harness.runsNotes.collectMany { [it, ''] }
    } + (policy.base ? [] : [
      "No base: plain sessions follow each person's settings; the policy applies only to launched runs.",
      '',
    ])
    def entries = policy.runs.values().collectMany { run -> summary(run, policy, permitted) }
    (head + entries).collect { "${it}\n" }.join('')
  }

  /** Whole files under `.agents/skills/<name>/`, when skills are added. */
  @Files(path = '.agents/skills')
  Map<String, String> skillFiles() {
    skills.collectEntries { name ->
      resources("skills/${name}").collectEntries { path, body -> ["${name}/${path}", body] }
    } ?: null
  }

  /** The summary lines of `run`: its entry, then each further line indented under it. */
  private static List<String> summary(Run run, Policy policy, List<Harness> harnesses) {
    def base = policy.isBase(run)
    def applying = ['approvals', 'contain'] + (run.contain == 'harness' ? ['network'] : [])
    def left = applying.findAll { run[it] == null }
    def who = base ? 'each person' : 'the machine'
    def first = left ? "${joined(left)} ${left.size() == 1 ? 'is' : 'are'} left to ${who}." : 'every choice is set.'
    List<String> more = []

    if (base) {
      def unlisted = policy.sets.keySet().findAll { !run.decision(it) }

      if (unlisted) {
        more << "Sets left to each person's mode: ${unlisted.join(', ')}.".toString()
      }
    }

    more.addAll(harnesses.collectMany { it.runNotes(run, policy) })

    if (base && run.contain == 'external') {
      more << 'Warning: every plain session runs without the harness sandbox.'
    }

    ["- ${run.name}${base ? ' (base)' : ''}: ${first}".toString()] + more.collect { "  ${it}".toString() }
  }

  private static String joined(List<String> words) {
    words.size() == 1 ? words[0] : "${words[0..-2].join(', ')} and ${words[-1]}"
  }

  private String keep() {
    layoutUsed ? '' : null
  }

  private String ignored(Harness harness) {
    def relative = Path.of(directory)
        .normalize()
        .relativize(Path.of(harness.directory, harness.localDirectory).normalize())
    "/${relative}/"
  }

  /**
   * The shared subagents, one per Markdown file directly under `.agents/agents/`, in name order; a file of another
   * kind, such as `.gitkeep`, is not a subagent, and a directory there is refused.
   */
  List<Subagent> subagents() {
    currentEntries(Subagent.DIRECTORY).findResults { name, kind ->
      if (kind == 'directory') {
        throw new IllegalArgumentException("${Subagent.DIRECTORY}/${name} is a directory; " +
        "keep each subagent in a file directly under ${Subagent.DIRECTORY}/")
      }

      name.endsWith('.md') ? Subagent.parse(name, current("${Subagent.DIRECTORY}/${name}")) : null
    }
  }

  private String reach(Harness harness, String path) {
    Path.of(harness.directory)
        .normalize()
        .relativize(Path.of(directory, path).normalize())
        .toString()
  }
}

/** An agent program that reads the shared setup through its own native files. Agents drives it. */
interface Harness {
  /** The harness name used to select the agent program, such as `claude`, `codex` or `antigravity`. */
  String getName()

  /** The CLI executable name for this harness, such as `claude`, `codex` or `agy`. */
  String getBinary()

  /** The harness instance's directory relative to the kitchen, with `.` at its root. */
  String getDirectory()

  /**
   * The directory, relative to the harness instance's, that holds only links Cook makes and files the harness writes
   * locally, such as `.claude`, or null when the harness reads `.agents/` natively and has no local directory of its
   * own; Agents ignores it in Git when non-null.
   */
  String getLocalDirectory()

  /**
   * Renders the shared policy into the harness's own permission model; `cookedWith`, when not null, opens each section
   * it owns as a comment.
   */
  void permit(Policy policy, String cookedWith)

  /**
   * The body lines of the launcher's `<run>:<harness>)` case for `run`, without `;;`. They call the launcher's `floor`,
   * `go`, `codex_home` and `run_codex`, read the run's overlay directory from `$overlay`, and end by passing `"$@"`.
   */
  List<String> launch(Run run, Policy policy)

  /** The names of the links Cook can make in the local directory, such as `settings.json`, which stay in Git. */
  List<String> getLinkNames()

  /**
   * `.gitignore` lines, a comment saying why first, for files the harness would read in place of the shared setup;
   * empty when there are none.
   */
  List<String> getIgnoredFiles()

  /**
   * Makes the harness read the shared directories it supports, keyed by name, such as `skills` or `hooks`, each at a
   * path relative to its directory.
   */
  void readDirectories(Map<String, String> paths)

  /**
   * Renders each shared subagent in the harness's own format, beside its other adapter files, and links the harness's
   * agent directory to them; renders nothing when `agents` is empty.
   */
  void shareAgents(List<Subagent> agents)

  /** Paragraphs for the top of `.agents/runs/README.md` before the run list; empty when the harness needs none. */
  List<String> getRunsNotes()

  /** Harness-specific summary lines for `run` in `.agents/runs/README.md`, such as unenforced rules or warnings. */
  List<String> runNotes(Run run, Policy policy)
}

/**
 * One shared subagent, from `.agents/agents/<name>.md`: front matter with `name`, `description`, and a `claude` and a
 * `codex` map whose keys each harness takes as given, then the prompt.
 */
class Subagent {
  /** Where the shared subagents live, relative to the shared setup's directory. */
  static final String DIRECTORY = '.agents/agents'

  /** The harnesses the layout supports, by name. */
  static final List<String> HARNESSES = ['claude', 'codex']

  /** The name the harnesses call the subagent by; the file is named after it. */
  String name

  /** When to use the subagent, which the harnesses read to decide when to delegate to it. */
  String description

  /** The keys each harness takes as given, by harness name. */
  Map<String, Map> blocks = [:]

  /** The subagent's instructions, the text after the front matter. */
  String prompt

  /**
   * Parses the subagent file `file`, a name directly under `.agents/agents/`; rejects text without front matter, keys
   * other than `name`, `description`, `claude` and `codex`, a missing `name` or `description`, a harness block that is
   * not a map, and a file not named after its `name`.
   */
  static Subagent parse(String file, String text) {
    def where = "${DIRECTORY}/${file}"
    def matcher = text =~ /(?s)\A---\r?\n(.*?)\r?\n---\r?\n?(.*)\z/

    if (!matcher.matches()) {
      fail(where, 'opens with front matter between two --- lines')
    }

    def data = new YamlSlurper().parseText(matcher.group(1))

    if (!(data instanceof Map)) {
      fail(where, 'the front matter must be a YAML map')
    }

    def unknown = data.keySet() - (['name', 'description'] + HARNESSES)

    if (unknown) {
      fail(where, "has unknown keys ${unknown}; use name, description, claude and codex")
    }

    ['name', 'description'].each { key ->
      if (!(data[key] instanceof String) || !data[key].trim()) {
        fail(where, "needs a ${key}")
      }
    }
    HARNESSES.each { harness ->
      if (data.containsKey(harness) && !(data[harness] instanceof Map)) {
        fail(where, "${harness} must be a map of that harness's keys")
      }
    }

    if (file != "${data.name}.md") {
      fail(where, "is named after its name: rename it ${data.name}.md")
    }

    new Subagent(name: data.name, description: data.description,
    blocks: HARNESSES.findAll { data.containsKey(it) }.collectEntries { [it, data[it]] },
    prompt: matcher.group(2))
  }

  private static void fail(String where, String message) {
    throw new IllegalArgumentException("${where}: ${message}")
  }
}
