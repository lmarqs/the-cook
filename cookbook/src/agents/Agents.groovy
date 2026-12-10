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
 * `name`, `description` and a `claude` and a `codex` map, then the prompt; the POSIX `sh` dispatcher
 * `.agents/hooks/session-start`, which turns the output of the scripts in `.agents/hooks/session-start.d/` into the
 * JSON session context Claude Code 2.1.306 and Codex 0.160.1 both take; the POSIX `sh` launcher `.agents/bin/launch`,
 * which starts each run of the policy on Claude Code 2.1.302 or codex-cli 0.171.0 or later with the flags the run sets
 * and its overlay, which each harness writes under `.agents/runs/<run>/<harness>/`; and the Markdown summary
 * `.agents/runs/README.md`, which says what each run leaves to each person or the machine.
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
 * `Harness` models, such as `Claude` and `Codex` in this artifact or a harness from another cookbook, translate
 * the shared policy and paths into their own native files.
 * Agents owns the shared layout and computes the relative paths it passes to each harness, the session-start
 * dispatcher's included. A tool's recipe adds session context by a script in `.agents/hooks/session-start.d/`, at the
 * path the person names by a parameter of that recipe, never a harness's session-start key.
 */
@Ingredient
class Agents {
  /** The shared directories under `.agents/` that `seed` creates and `connect` links each harness to. */
  static final List<String> DIRECTORIES = ['skills', 'hooks', 'memory', 'agents']

  /**
   * The session-start dispatcher each connected harness runs at session start; it runs every script in
   * `.agents/hooks/session-start.d/`.
   */
  static final String SESSION_START = '.agents/hooks/session-start'

  /** The hook Claude Code runs to create and remove its worktrees, once a worktree root is named. */
  static final String WORKTREE_HOOK = '.agents/hooks/worktree'
  /** The worktree hook's settings when their `--worktree-*` params are not given. */
  static final Map<String, String> WORKTREE_DEFAULTS = [root: '.worktrees', base: 'fresh', fetch: 'stale',
    remote: 'origin']

  /** The seeded files' templates, inside the `agents-layout` skill so a review can compare the seeds with them. */
  static final String TEMPLATES = 'skills/agents-layout/templates'

  private List<String> instructions = []
  private List<String> skills = []
  private boolean instructionsUsed = false
  private boolean policyUsed = false
  private boolean layoutUsed = false
  private boolean sessionStarted = false
  private Map<String, String> worktreeSettings = [:]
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
   * layout is seeded, also makes each harness run the session-start dispatcher at session start. Call it after adding
   * skills.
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

    sessionStarted = true
    harnesses.each { it.startSession(reach(it, SESSION_START)) }
  }

  /**
   * Has each harness that can run worktree hooks create and remove its worktrees through `.agents/hooks/worktree`, once
   * `settings` gives any value, each keyed by its `--worktree-*` param's name: `root`, the directory holding each
   * worktree at `<root>/<branch-prefix><name>` on the branch of that path; `setup`, run from a new worktree's root, and
   * `teardown`, run before removing one, each a path from the repository root; `base`, `fresh` or `head`, where a new
   * branch starts; `fetch`, `stale`, `always` or `never`, when the hook fetches `remote`; and `branch-prefix`. A null
   * value takes its default from `WORKTREE_DEFAULTS`, or none. Refuses any value when no harness runs worktree hooks.
   */
  void worktrees(Collection<Harness> harnesses, Map<String, String> settings) {
    def given = settings.findAll { name, value -> value != null }

    if (!given) {
      return
    }

    def hooked = harnesses.findAll { it.createWorktrees(reach(it, WORKTREE_HOOK)) }

    if (!hooked) {
      def first = given.entrySet().first()
      throw new IllegalArgumentException("--worktree-${first.key}=${first.value} needs a harness that runs worktree " +
      'hooks\n' +
      '  Claude Code runs them, and Codex 0.160.1 has no worktree hook event\n' +
      '  add --harness=claude')
    }

    worktreeSettings = WORKTREE_DEFAULTS + given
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
    def lines = ignoredHarnesses.collectMany { harness ->
      def local = ignored(harness)
      ["!${local}", "${local}*"] + harness.linkNames.collect { "!${local}${it}" }
    } + ignoredHarnesses.collectMany { it.ignoredFiles }

    if (!lines) {
      return null
    }

    ((ignoredBy ? ["# ${ignoredBy}"] : []) + lines)*.toString()
  }

  /**
   * `.agents/hooks/session-start`, executable, once harnesses are connected to a seeded layout: run as
   * `session-start <harness>`, it runs every `.agents/hooks/session-start.d/*.sh` in name order with the harness name
   * as `$1` and prints their joined output as `hookSpecificOutput.additionalContext` in one JSON object, the session
   * context both Claude Code and Codex take; it needs only `sh` and `awk`, and prints nothing for no output.
   */
  @File(path = '.agents/hooks/session-start', mode = '0755')
  String sessionStartDispatcher() {
    sessionStarted ? resource('hooks/session-start') : null
  }

  /**
   * `.agents/hooks/worktree`, executable, once `worktrees` is given a setting: run as `worktree create` with Claude
   * Code's `WorktreeCreate` input, it reuses or adds the worktree `<root>/<branch-prefix><name>` under the main
   * checkout on the branch of that path, a new one starting where `base` says, runs the setup there and prints the
   * worktree's path, or removes the worktree when the setup fails; run as `worktree remove` with `WorktreeRemove`'s
   * input, it runs the teardown, keeping the worktree when that fails, removes the worktree, and deletes its branch
   * once every patch on it is on `HEAD` or the remote's default branch; run as `worktree prune`, it removes the same
   * way each worktree it created that is unlocked, clean, landed and unchanged for `--older-than` hours, 24 by
   * default, and keeps the others. A setup or teardown committed on the main checkout's `HEAD` but missing from the
   * worktree is skipped. The settings are shell-quoted into its variables; it needs only `sh`, `sed`, `find` and `git`.
   */
  @File(path = '.agents/hooks/worktree', mode = '0755')
  String worktreeHook() {
    if (!worktreeSettings) {
      return null
    }

    worktreeSettings.findAll { name, value -> value }.inject(resource('hooks/worktree')) { String script, name, value ->
      script.replace("\n${name.replace('-', '_')}=''\n", "\n${name.replace('-', '_')}=${shellQuoted(value)}\n")
    }
  }

  /**
   * `.agents/bin/launch`, executable, once `permit` is given a harness and the policy has a run: run as
   * `launch [--print] <run> <claude|codex> [args...]` from anywhere in the repository or its worktrees, it starts the
   * harness with the flags and overlay the run sets, after checking its version floor; Codex gets a fresh home per
   * launch, removed when it exits. `--print` writes the command, one argument per line, instead. It needs `sh`, `git`,
   * `mktemp` and POSIX utilities. Each case's lines come from `Harness.launch`, in run order, then harness order; a
   * harness left unconnected gets one case for every run, which exits 2 naming the harnesses connected.
   */
  @File(path = '.agents/bin/launch', mode = '0755')
  String launcher() {
    if (!permitted || !permittedPolicy?.runs) {
      return null
    }

    def cases = permittedPolicy.runs.values().collectMany { run ->
      permitted.collectMany { harness ->
        def lines = harness.launch(run, permittedPolicy)
        ["  ${run.name}:${harness.name})"] + lines.withIndex().collect { line, index ->
          "    ${line}${index == lines.size() - 1 ? ' ;;' : ''}"
        }
      }
    }
    def connected = permitted*.name
    def runs = permittedPolicy.runs.keySet()
    (['claude', 'codex'] - connected).each { harness ->
      def labels = runs.collect { "${it}:${harness}" }.join('|')
      def message = "launch: run \$run is not connected to ${harness}; it starts with ${connected.join(' and ')}"
      cases += ["  ${labels})", "    echo \"${message}\" >&2; exit 2 ;;"]*.toString()
    }
    resource('bin/launch').replace('  #cases\n', cases.collect { "${it}\n" }.join(''))
  }

  /**
   * `.agents/runs/README.md`, once `permit` is given a harness and the policy has a run: how to start a run, then one
   * entry per run in policy order. An entry names the choices the run leaves out, to each person for the base run and
   * to the machine for any other, `network` only under `contain: harness`; for the base run, the sets it leaves to
   * each person's mode; once Codex is given, the Claude rules its Codex rules cannot enforce, and the Codex key that
   * limits a denied or asked MCP tool; and a warning for `network: on` and for a base run with `contain: external`.
   * Without a base, a line saying so opens the list.
   */
  @File(path = '.agents/runs/README.md')
  String runsSummary() {
    if (!permitted || !permittedPolicy?.runs) {
      return null
    }

    def policy = permittedPolicy
    def codex = permitted.any { it.name == 'codex' }
    def head = [
      '# Runs',
      '',
      'Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to ' +
      'update it.',
      'Start a run with `.agents/bin/launch <run> <claude|codex> [arguments...]`; `--print` shows the command.',
      '',
    ] + (policy.base ? [] : [
      "No base: plain sessions follow each person's settings; the policy applies only to launched runs.",
      '',
    ])
    def entries = policy.runs.values().collectMany { run -> summary(run, policy, codex) }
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
  private static List<String> summary(Run run, Policy policy, boolean codex) {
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

    if (codex) {
      def decisions = base ? run.decisions : policy.overlay(run)
      def unenforced = ['allow', 'ask', 'deny'].collectMany { decision ->
        policy.entries(decisions[decision])
            .findAll { it.claude }
            .collect { [decision, it.claude] }
      }

      if (unenforced) {
        more << "Codex does not enforce: ${unenforced.collect { it[1] }.join(', ')}.".toString()
      }

      if (unenforced.any { decision, rule -> decision != 'allow' && rule.startsWith('mcp__') }) {
        more << 'Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.'
      }
    }

    if (run.network == 'on') {
      more << "Warning: Codex's sandbox with network on reaches a local Docker socket."
    }

    if (base && run.contain == 'external') {
      more << 'Warning: every plain session runs without the harness sandbox.'
    }

    ["- ${run.name}${base ? ' (base)' : ''}: ${first}".toString()] + more.collect { "  ${it}".toString() }
  }

  private static String joined(List<String> words) {
    words.size() == 1 ? words[0] : "${words[0..-2].join(', ')} and ${words[-1]}"
  }

  private static String shellQuoted(String value) {
    "'${value.replace("'", "'\\''")}'"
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
  /** The harness name used to select the agent program, such as `claude` or `codex`. */
  String getName()

  /** The harness instance's directory relative to the kitchen, with `.` at its root. */
  String getDirectory()

  /**
   * The directory, relative to the harness instance's, that holds only links Cook makes and files the harness writes
   * locally, such as `.claude`; Agents ignores it in Git.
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
   * Makes the harness run `dispatcher`, a path relative to its directory, with its own name as the only argument at the
   * start of every session, and take what it prints as session context.
   */
  void startSession(String dispatcher)

  /**
   * Renders each shared subagent in the harness's own format, beside its other adapter files, and links the harness's
   * agent directory to them; renders nothing when `agents` is empty.
   */
  void shareAgents(List<Subagent> agents)

  /**
   * Makes the harness create and remove its worktrees by running `hook`, a path relative to its directory, with
   * `create` or `remove`, and returns true; returns false and sets nothing when the harness has no worktree hook event.
   */
  boolean createWorktrees(String hook)
}

/**
 * One shared subagent, from `.agents/agents/<name>.md`: front matter with `name`, `description`, and a `claude` and a
 * `codex` map whose keys each harness takes as given, then the prompt.
 */
class Subagent {
  /** Where the shared subagents live, relative to the shared setup's directory. */
  static final String DIRECTORY = '.agents/agents'

  private static final List<String> HARNESSES = ['claude', 'codex']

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

/**
 * Version 3 of the shared policy: named sets of entries, named runs that allow, ask or deny sets and make the
 * approvals, containment and network choices, and an optional base, the run the shared config every session loads is
 * generated from.
 */
class Policy {
  /** Where the policy lives, relative to the shared setup's directory. */
  static final String PATH = '.agents/permission/policy.yaml'

  private static final List<String> DECISIONS = ['allow', 'ask', 'deny']

  private static final List<String> RUN_FIELDS = DECISIONS + ['approvals', 'contain', 'network']

  private static final String NAME = 'use lower-case letters, digits and hyphens, starting with a letter'

  /** The name of the base run, or null without a base. */
  String base

  /** The entries of each set, by set name, in declaration order. */
  Map<String, List<Command>> sets = [:]

  /** Each run by name, in declaration order. */
  Map<String, Run> runs = [:]

  /**
   * Parses YAML policy text; rejects a version other than 3, unknown fields, invalid set and run names, invalid
   * entries, a run naming an unknown set or one set under two decisions, choices outside their values, `network`
   * without `contain: harness`, a base naming no run, a set no run names, and a run looser than the base: a set it
   * allows or asks that the base asks or denies, or `approvals: auto` over a base with `approvals: human`.
   */
  static Policy parse(String text) {
    def data = new YamlSlurper().parseText(text)

    if (!(data instanceof Map)) {
      fail('the policy must be a YAML map')
    }

    if (data.version != 3) {
      fail("version must be 3; rewrite a version 2 policy as the agents-layout skill's references/policy.md says")
    }

    def unknown = data.keySet() - ['version', 'base', 'sets', 'runs']

    if (unknown) {
      fail("unknown field ${unknown}")
    }

    def policy = new Policy(sets: readSets(data.sets))
    policy.runs = readRuns(data.runs, policy.sets.keySet())

    if (data.base != null && !(data.base in policy.runs.keySet())) {
      fail("base: no run named ${data.base}")
    }

    policy.base = data.base
    check(policy)
    policy
  }

  /** The base run, or null without a base. */
  Run getBaseRun() {
    base ? runs[base] : null
  }

  /** Whether `run` is the base run. */
  boolean isBase(Run run) {
    base != null && run.name == base
  }

  /**
   * The set names under `allow`, `ask` and `deny` for `run` once it is layered over the base run, each list in the
   * order of `sets`. For the base run, or without a base, these are the run's own decisions. Otherwise a set the base
   * allows or asks and the run does not list is denied, a set the base does not list keeps the run's decision, a set
   * the run holds stricter than the base gets the run's decision, and any other set gets none.
   */
  Map<String, List<String>> overlay(Run run) {
    Map<String, List<String>> overlay = DECISIONS.collectEntries { [it, []] }

    sets.keySet().each { set ->
      def own = run.decision(set)

      if (!baseRun || isBase(run)) {
        if (own) {
          overlay[own] << set
        }

        return
      }

      def shared = baseRun.decision(set)

      if (!own) {
        if (shared in ['allow', 'ask']) {
          overlay.deny << set
        }
      } else if (!shared || rank(own) > rank(shared)) {
        overlay[own] << set
      }
    }

    overlay
  }

  /** The entries of the sets named in `setNames`, in the order of `sets`. */
  List<Command> entries(Collection<String> setNames) {
    sets.collectMany { name, entries -> name in setNames ? entries : [] }
  }

  private static void check(Policy policy) {
    def base = policy.base
    def sets = policy.sets.keySet()

    sets.each { set ->
      if (!policy.runs.values().any { it.decision(set) }) {
        fail("sets.${set}: no run names it; name it in a run or remove it")
      }
    }

    def shared = policy.baseRun

    if (!shared) {
      return
    }

    policy.runs.values().each { run ->
      if (policy.isBase(run)) {
        return
      }

      sets.each { set ->
        def own = run.decision(set)
        def theirs = shared.decision(set)

        if (own && theirs && rank(own) < rank(theirs)) {
          fail("runs.${run.name}.${own}: ${set} is ${theirs} in runs.${base}, the base, and a run cannot loosen " +
              "what every session loads. Leave ${set} out of runs.${base}, so each person's mode decides it there, " +
              "and runs.${run.name} can ${own} it")
        }
      }

      if (run.approvals == 'auto' && shared.approvals == 'human') {
        fail("runs.${run.name}.approvals: auto is off in every session, because runs.${base}, the base, sets " +
            'approvals: human')
      }
    }
  }

  private static int rank(String decision) {
    DECISIONS.indexOf(decision)
  }

  private static Map<String, List<Command>> readSets(Object value) {
    if (value == null) {
      return [:]
    }

    if (!(value instanceof Map)) {
      fail('sets must map each set name to its entries')
    }

    value.collectEntries { name, entries ->
      if (!(name ==~ /[a-z][a-z0-9-]*/)) {
        fail("sets: ${name} is not a set name; ${NAME}")
      }

      [name, readEntries(entries, "sets.${name}")]
    }
  }

  private static List<Command> readEntries(Object value, String field) {
    if (!(value instanceof List)) {
      fail("${field} must be a list of entries")
    }

    value.collect { entry ->
      def command = Command.of(entry)

      if (!command) {
        fail("${field}: ${entry} is not an entry; write the literal words a command starts with, a nested list for " +
            'alternatives of one word, or {claude: "<rule>"}')
      }

      command
    }
  }

  private static Map<String, Run> readRuns(Object value, Set<String> setNames) {
    if (value == null) {
      return [:]
    }

    if (!(value instanceof Map)) {
      fail('runs must map each run name to its decisions and choices')
    }

    value.collectEntries { name, body ->
      if (!(name ==~ /[a-z][a-z0-9-]*/)) {
        fail("runs: ${name} is not a run name; ${NAME}")
      }

      [name, readRun(name, body == null ? [:] : body, setNames)]
    }
  }

  private static Run readRun(String name, Object value, Set<String> setNames) {
    def field = "runs.${name}"

    if (!(value instanceof Map)) {
      fail("${field} must map allow, ask, deny, approvals, contain and network to their values")
    }

    def unknown = value.keySet() - RUN_FIELDS

    if (unknown) {
      fail("${field} has unknown field ${unknown}; use allow, ask, deny, approvals, contain and network")
    }

    Map<String, List<String>> decisions = DECISIONS.collectEntries { decision ->
      [decision, readSetNames(value[decision], "${field}.${decision}", setNames)]
    }

    [['allow', 'ask'], ['allow', 'deny'], ['ask', 'deny']].each { a, b ->
      def both = decisions[a].find { it in decisions[b] }

      if (both) {
        fail("${field}: ${both} is under both ${a} and ${b}")
      }
    }

    def run = new Run(name: name, decisions: decisions, approvals: value.approvals, contain: value.contain,
    network: readNetwork(value.network))

    if (!(run.approvals in [null, 'human', 'auto', 'none'])) {
      fail("${field}.approvals must be human, auto or none")
    }

    if (!(run.contain in [null, 'harness', 'external'])) {
      fail("${field}.contain must be harness or external")
    }

    if (!(run.network in [null, 'on', 'off'])) {
      fail("${field}.network must be on or off")
    }

    if (run.network && run.contain != 'harness') {
      fail("${field}.network: applies only to contain: harness; outside it the container decides")
    }

    run
  }

  private static List<String> readSetNames(Object value, String field, Set<String> setNames) {
    if (value == null) {
      return []
    }

    if (!(value instanceof List)) {
      fail("${field} must be a list of set names")
    }

    value.each { set ->
      if (!(set in setNames)) {
        fail("${field}: no set named ${set}")
      }
    }

    value as List<String>
  }

  // YAML reads an unquoted on or off as a boolean.
  private static Object readNetwork(Object value) {
    value instanceof Boolean ? (value ? 'on' : 'off') : value
  }

  private static void fail(String message) {
    throw new IllegalArgumentException("${PATH}: ${message}")
  }
}

/**
 * One run of the policy: the sets it allows, asks and denies, and the approvals, containment and network choices it
 * makes, each null when the run leaves it to each person.
 */
class Run {
  /** The run's name, its key under `runs`. */
  String name

  /** The set names under `allow`, `ask` and `deny`, all three always present, as written. */
  Map<String, List<String>> decisions = [allow: [], ask: [], deny: []]

  /** `human`, `auto` or `none`: who answers what would prompt. */
  String approvals

  /** `harness` or `external`: what contains the run. */
  String contain

  /** `on` or `off`: whether the harness's sandbox reaches the network. */
  String network

  /** The decision this run makes for `set`, or null when it does not list it. */
  String decision(String set) {
    decisions.find { decision, names -> set in names }?.key
  }
}

/**
 * One policy entry, translated by each harness into its native permission rules: either the literal words a command
 * starts with, where an item that is itself a list holds alternatives for that word, or a whole Claude rule, which only
 * Claude can express.
 */
class Command {
  /** The literal words, with a list of alternatives in place of a word; null for a harness entry. */
  List prefix

  /** A whole Claude permission rule, such as `Bash(git push * --force*)` or `mcp__github__*`; null for a prefix. */
  String claude

  /** The entry `value` describes, or null when it is neither a prefix of literal words nor `{claude: "<rule>"}`. */
  static Command of(Object value) {
    if (value instanceof Map) {
      boolean harness = value.keySet() == ['claude'] as Set && value.claude instanceof String && value.claude
      return harness ? new Command(claude: value.claude) : null
    }

    boolean prefix = value instanceof List && value && value.every { item ->
      item instanceof List ? item && item.every { word(it) } : word(item)
    }
    prefix ? new Command(prefix: value) : null
  }

  // Letters, digits, underscore, dot, slash, colon, equals, at sign, plus and hyphen: no shell syntax or wildcards.
  private static boolean word(Object value) {
    value instanceof String && value ==~ /[a-zA-Z0-9_.\/:=@+-]+/
  }
}
