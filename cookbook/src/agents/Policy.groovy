package io.github.lmarqs.cookbook.agents

/**
 * Version 3 of the shared policy: named sets of entries, named runs that allow, ask or deny sets and make the
 * approvals, containment and network choices, and an optional base, the run the shared config every session loads is
 * generated from.
 */
class Policy {
  /** Where the policy lives, relative to the shared setup's directory. */
  static final String PATH = '.agents/permission/policy.yaml'

  /** The policy decisions, in order. */
  static final List<String> DECISIONS = ['allow', 'ask', 'deny']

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
      fail('version must be 3. To rewrite a version 2 policy, see ' +
          'https://github.com/lmarqs/the-cook/blob/main/cookbook/src/agents/skills/agents-layout/references/policy.md')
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
   * The set names under `allow`, `ask` and `deny` that `run` enforces once layered over the base run, each list in the
   * order of `sets`. For the base run, or without a base, these are the run's own decisions. Otherwise a set the base
   * allows or asks and the run does not list is denied, a set the base does not list keeps the run's decision, a set
   * the run holds stricter than the base gets the run's decision, and any other set gets none.
   */
  Map<String, List<String>> layered(Run run) {
    def shared = isBase(run) ? null : baseRun
    DECISIONS.collectEntries { decision ->
      [decision, sets.keySet().findAll { layeredDecision(run, shared, it) == decision }]
    }
  }

  /**
   * The full effective set names under `allow`, `ask` and `deny` that `run` enforces when the harness does not
   * auto-load the base run, each list in the order of `sets`: each set keeps `run`'s own decision, or becomes `deny`
   * when `run` omits a set the base run lists.
   */
  Map<String, List<String>> effective(Run run) {
    def shared = isBase(run) ? null : baseRun
    DECISIONS.collectEntries { decision ->
      [decision, sets.keySet().findAll { (run.decision(it) ?: (shared?.decision(it) ? 'deny' : null)) == decision }]
    }
  }

  /**
   * The `approvals`, `contain` and `network` in effect for `run`, by name: its own choice, or else the base run's; null
   * when neither makes it, and for `network` whenever the harness's sandbox does not contain the run.
   */
  Map<String, String> choices(Run run) {
    def contain = run.contain ?: baseRun?.contain
    [
      approvals: run.approvals ?: baseRun?.approvals,
      contain: contain,
      network: contain == 'harness' ? run.network ?: baseRun?.network : null,
    ]
  }

  /**
   * The decision `decisions`, set names under `allow`, `ask` and `deny`, gives a command that starts with `words`: the
   * strictest among the prefixes that match it, or null when none does.
   */
  String decisionOn(List<String> words, Map<String, List<String>> decisions) {
    DECISIONS.reverse().find { decision ->
      entries(decisions[decision]).any { entry ->
        entry.prefixes().any {
          it == words.take(it.size())
        }
      }
    }
  }

  /**
   * The sets the base run leaves undecided, in the order of `sets`: those it does not list, unless its decisions on
   * other sets cover every entry of theirs.
   */
  List<String> undecided() {
    def decisions = baseRun.decisions
    def claude = entries(decisions.values().flatten())*.claude
    sets.findAll { name, entries ->
      !baseRun.decision(name) && entries.any { entry ->
        entry.claude ? !(entry.claude in claude) : entry.prefixes().any { !decisionOn(it, decisions) }
      }
    }.keySet() as List
  }

  /**
   * The Claude-only rules `run` is under, the base's included, by the decision on each, strictest first; a rule under
   * several decisions is listed once, under the strictest.
   */
  Map<String, List<String>> claudeRules(Run run) {
    def decisions = effective(run)
    def rules = DECISIONS.reverse().collectMany { decision ->
      def claude = entries(decisions[decision])*.claude
      claude.findAll().collect { [decision, it] }
    }
    def strictest = rules.unique { it[1] }.groupBy { it[0] }
    strictest.collectEntries { decision, pairs -> [decision, pairs*.getAt(1)] }
  }

  /** `items` by decision as text, such as ``deny `gh`; allow `git push`, `npm install` ``, strictest first. */
  static String listed(Map<String, List<String>> items) {
    def named = DECISIONS.reverse().findAll { items[it] }
    named.collect { decision -> "${decision} " + items[decision].collect { "`${it}`" }.join(', ') }.join('; ')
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

  private static String layeredDecision(Run run, Run shared, String set) {
    def own = run.decision(set)
    def theirs = shared?.decision(set)

    if (!theirs) {
      return own
    }

    if (!own) {
      return theirs == 'deny' ? null : 'deny'
    }

    rank(own) > rank(theirs) ? own : null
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

  /** Each flat word sequence this prefix expands to, combining every alternative; empty for a Claude rule. */
  List<List<String>> prefixes() {
    if (!prefix) {
      return []
    }

    prefix.inject([[]]) { List<List<String>> heads, item ->
      heads.collectMany { head ->
        (item instanceof List ? item : [item]).collect { head + it }
      }
    }
  }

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
