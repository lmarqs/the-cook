package thecook

import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.toml.TomlSlurper
import java.nio.file.Files
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.CookLock
import thecook.cookbook.FileTarget
import thecook.cookbook.Proposal
import thecook.cookbook.KeyTarget

class AgentsRunsCookTest {
  private static final String CONNECT = 'io.github.lmarqs.cookbook:agents:0.1.0#connect'
  private static final String SETTINGS = '.agents/adapters/claude/settings.json'
  private static final String WORKER = '.agents/runs/worker/claude/settings.json'
  private static final String CONFIG = '.agents/adapters/codex/config.toml'
  private static final String COOK_RULES = '.agents/adapters/codex/rules/cook.rules'
  private static final List<String> CODEX_CHOICES =
  ['approval_policy', 'approvals_reviewer', 'sandbox_mode', 'sandbox_workspace_write']
  private static final String BASE_RUN = "  attended:                # no choices: each person's settings decide\n"
  private static final String SUMMARY = '.agents/runs/README.md'
  private static final String BASE_RULES = "Of this policy, Codex applies only the base run's rules, in a trusted " +
  'project, and they decide every command they name, narrower ones included, whatever this run says.'

  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void rendersTheBaseRunAndAnOverlayForClaude() {
    def kitchen = kitchen(fixture('policy.yaml'))

    connect(kitchen).commit()

    assert new File(kitchen, SETTINGS).text == fixture('claude-settings.json')
    assert new File(kitchen, WORKER).text == fixture('claude-run-worker.json')
    assert !new File(kitchen, '.agents/runs/attended').exists()
    def owned = owned(kitchen)
    ['allow', 'deny'].each { assert new KeyTarget(SETTINGS, ['permissions', it]) in owned }
    assert !(new KeyTarget(SETTINGS, ['permissions', 'ask']) in owned)
    assert !(new KeyTarget(SETTINGS, ['permissions']) in owned)
  }

  @Test void keepsTheTeamsBypassLockBesideCooksPermissions() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen).commit()
    def settings = new File(kitchen, SETTINGS)
    def json = new JsonSlurper().parse(settings)
    json.permissions.disableBypassPermissionsMode = 'disable'
    settings.text = JsonOutput.prettyPrint(JsonOutput.toJson(json)) + '\n'
    def team = settings.text

    assert connect(kitchen).changes == []
    assert settings.text == team
    assert new JsonSlurper().parse(settings).permissions.disableBypassPermissionsMode == 'disable'
  }

  @Test void writesEachClaudeChoiceOnlyWhenTheBaseRunSetsIt() {
    [
      'approvals: human': [permissions: [disableAutoMode: 'disable']],
      'approvals: none': [permissions: [defaultMode: 'dontAsk']],
      'contain: harness': [sandbox: [enabled: true]],
      'contain: external': [sandbox: [enabled: false]],
    ].each { choice, expected ->
      def kitchen = kitchen(fixture('policy.yaml').replace(BASE_RUN, "${BASE_RUN}    ${choice}\n"))
      connect(kitchen).commit()
      def json = new JsonSlurper().parse(new File(kitchen, SETTINGS))
      expected.each { key, values ->
        values.each { name, value -> assert json[key][name] == value }
      }
      def path = expected.collect { key, values -> [key, values.keySet().first()] }.first()
      assert new KeyTarget(SETTINGS, path) in owned(kitchen)
    }

    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen).commit()
    def json = new JsonSlurper().parse(new File(kitchen, SETTINGS))
    assert json.permissions.keySet() == ['allow', 'deny'] as Set
    assert !json.containsKey('sandbox')
  }

  @Test void writesNoPermissionKeysWithoutABase() {
    def kitchen = kitchen(fixture('policy.yaml').replace('base: attended\n', ''))

    connect(kitchen).commit()

    assert new File(kitchen, SETTINGS).text == '{}\n'
    def worker = new JsonSlurper().parse(new File(kitchen, WORKER))
    assert worker.permissions == [
      allow: [
        'Bash(./gradlew *)',
        'Bash(mise run check *)',
        'Bash(mise run test *)',
        'Bash(mise run lint *)',
        'Bash(git status *)',
        'Bash(git diff *)',
        'Bash(git log *)',
        'Bash(git show *)',
        'Bash(git fetch *)',
        'Bash(git add *)',
        'Bash(git commit *)',
        'Bash(git switch *)',
        'Bash(git branch *)',
        'Bash(git push *)',
        'Bash(npm install *)',
        'Edit',
        'Write',
      ],
      deny: ['Bash(git rebase *)', 'Bash(git reset *)', 'Bash(git push * --force*)'],
    ]
    assert new File(kitchen, '.agents/runs/attended/claude/settings.json').exists()
    assert !owned(kitchen).any { it instanceof KeyTarget && it.path[0] == 'permissions' }
  }

  @Test void upgradesAVersion2KitchenAndDropsTheBypassLockItOwned() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen).commit()
    def lock = new File(kitchen, 'cook.lock')
    def subkeys = ~/(?m)^ {8}- file: "\.agents\/adapters\/claude\/settings\.json"\n {10}path: \["permissions","\w+"\]\n/
    lock.text = lock.text.replaceFirst(subkeys,
        '        - file: ".agents/adapters/claude/settings.json"\n          path: ["permissions"]\n')
        .replaceAll(subkeys, '')
    assert lock.text.contains('path: ["permissions"]\n')
    assert !lock.text.contains('["permissions","')
    def settings = new File(kitchen, SETTINGS)
    settings.text = fixture('claude-settings.json').replaceFirst(/(?s)"permissions": \{.*?\n  \}/, '''\
"permissions": {
    "allow": [
      "Bash(git status *)"
    ],
    "ask": [
      "Bash(gh pr merge *)"
    ],
    "deny": [
      "Bash(git push --force *)"
    ],
    "disableBypassPermissionsMode": "disable"
  }''')
    assert settings.text.contains('"disableBypassPermissionsMode": "disable"')

    connect(kitchen).commit()

    assert settings.text == fixture('claude-settings.json')
    def owned = owned(kitchen)
    ['allow', 'deny'].each { assert new KeyTarget(SETTINGS, ['permissions', it]) in owned }
    assert !lock.text.contains('path: ["permissions"]\n')
  }

  @Test void claudeCommandsFollowTheRunsChoices() {
    def kitchen = kitchen('''\
version: 3
base: attended
sets:
  build: [[./gradlew]]
runs:
  attended:
    allow: [build]
  unattended:
    approvals: none
  auto:
    approvals: auto
  human:
    approvals: human
  plain: {}
  same:
    allow: [build]
''')

    connect(kitchen).commit()

    def settings = { "--settings .agents/runs/${it}/claude/settings.json" }
    assert commands(kitchen, 'Claude') == [
      attended: 'claude',
      unattended: "claude --permission-mode dontAsk ${settings('unattended')}",
      auto: "claude --permission-mode auto ${settings('auto')}",
      human: "claude --permission-mode default ${settings('human')}",
      plain: "claude ${settings('plain')}",
      same: 'claude',
    ].collectEntries { run, command -> [run, command.toString()] }
    ['unattended', 'auto', 'human', 'plain'].each {
      assert new File(kitchen, ".agents/runs/${it}/claude/settings.json").file
    }
    assert new File(kitchen, SUMMARY).text
    .contains('\nA command with `--permission-mode` needs Claude Code 2.1.302 or later.\n')
  }

  @Test void rendersTheBaseRulesAndNoOverlayForCodex() {
    def kitchen = kitchen(fixture('policy.yaml'))

    connect(kitchen, ['codex']).commit()

    def rules = new File(kitchen, COOK_RULES).readLines()
    assert rules.first() == '# cook:begin io.github.lmarqs.cookbook:agents#connect/commands'
    assert rules[1] == '# io.github.lmarqs.cookbook:agents#connect --harness=codex'
    assert rules.last() == '# cook:end io.github.lmarqs.cookbook:agents#connect/commands'
    assert rules[2..-2].join('\n') + '\n' == fixture('codex-commands.rules')
    assert new File(kitchen, '.agents/runs').list() as List == ['README.md']
    def config = new File(kitchen, CONFIG)
    assert !config.exists() || CODEX_CHOICES.every { !config.text.contains(it) }
    assert !owned(kitchen).any { it instanceof KeyTarget && it.file == CONFIG }
  }

  @Test void writesEachCodexChoiceOnlyWhenTheBaseRunSetsIt() {
    [
      'approvals: human': [approval_policy: 'on-request', approvals_reviewer: 'user'],
      'approvals: auto': [approval_policy: 'on-request', approvals_reviewer: 'auto_review'],
      'approvals: none': [approval_policy: 'never'],
      'contain: harness': [sandbox_mode: 'workspace-write'],
      'contain: external': [sandbox_mode: 'danger-full-access'],
      'contain: harness\n    network: on': [sandbox_mode: 'workspace-write',
        sandbox_workspace_write: [network_access: true]],
      'contain: harness\n    network: off': [sandbox_mode: 'workspace-write',
        sandbox_workspace_write: [network_access: false]],
    ].each { choice, expected ->
      def policy = fixture('policy.yaml').replace(BASE_RUN, "${BASE_RUN}    ${choice}\n")
      def kitchen = kitchen(policy.replace('    approvals: none\n    contain: external\n', ''))
      connect(kitchen, ['codex']).commit()
      assert new TomlSlurper().parse(new File(kitchen, CONFIG)) == expected
      def owned = owned(kitchen).findAll { it instanceof KeyTarget && it.file == CONFIG }*.path as Set
      assert owned == expected.collect { key, value -> value instanceof Map ? [key, 'network_access'] : [key] } as Set
    }
  }

  @Test void writesNoRulesSectionWithoutABase() {
    def kitchen = kitchen(fixture('policy.yaml').replace('base: attended\n', ''))

    connect(kitchen, ['codex']).commit()

    assert !new File(kitchen, COOK_RULES).exists()
    assert new File(kitchen, CONFIG).text == '\n'
    assert !owned(kitchen).any { it.toString().contains('cook.rules') }
    assert new File(kitchen, '.agents/runs').list() as List == ['README.md']
  }

  @Test void removesTheCodexKeysAVersion2CookOwned() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen, ['codex']).commit()
    def config = new File(kitchen, CONFIG)
    config.parentFile.mkdirs()
    config.text = 'approval_policy = "on-request"\nsandbox_mode = "workspace-write"\n\n' +
        '[sandbox_workspace_write]\nnetwork_access = false\nwritable_roots = ["/tmp"]\n'
    def lock = new File(kitchen, 'cook.lock')
    def keys = ['["approval_policy"]', '["sandbox_mode"]', '["sandbox_workspace_write","network_access"]']
    lock.text = lock.text.replace('      files:\n', '      keys:\n' + keys.collect {
      "        - file: \"${CONFIG}\"\n          path: ${it}\n"
    }.join('') + '      files:\n')
    assert owned(kitchen).count { it instanceof KeyTarget && it.file == CONFIG } == 3

    connect(kitchen, ['codex']).commit()

    assert config.text == '\n[sandbox_workspace_write]\nwritable_roots = ["/tmp"]\n'
    assert !owned(kitchen).any { it instanceof KeyTarget && it.file == CONFIG }
    // Cook writes no key, so Codex reads the team's file through the link alone.
    assert java.nio.file.Files.readSymbolicLink(new File(kitchen, '.codex/config.toml').toPath()).toString() ==
    '../.agents/adapters/codex/config.toml'
  }

  @Test void upgradesAVersion2KitchenWhoseCodexConfigHeldOnlyCooksKeys() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen, ['codex']).commit()
    def config = new File(kitchen, CONFIG)
    config.parentFile.mkdirs()
    config.text = 'approval_policy = "on-request"\nsandbox_mode = "workspace-write"\n\n' +
        '[sandbox_workspace_write]\nnetwork_access = false\n'
    def keys = ['["approval_policy"]', '["sandbox_mode"]', '["sandbox_workspace_write","network_access"]']
    def lock = new File(kitchen, 'cook.lock')
    lock.text = lock.text.replace('      files:\n', '      keys:\n' + keys.collect {
      "        - file: \"${CONFIG}\"\n          path: ${it}\n"
    }.join('') + '      files:\n')

    connect(kitchen, ['codex']).commit()

    assert new File(kitchen, '.codex/config.toml').text.trim() == ''
    assert connect(kitchen, ['codex']).changes == []
  }

  @Test void placesAndLinksEveryCodexAdapterFileEvenWhenCookWritesNothingIntoIt() {
    def kitchen = kitchen(fixture('policy.yaml').replace('base: attended\n', ''))

    connect(kitchen, ['codex']).commit()

    ['config.toml', 'hooks.json', 'rules'].each {
      assert link(new File(kitchen, '.codex'), it) == "../.agents/adapters/codex/${it}".toString()
      assert new File(kitchen, ".codex/${it}").exists()
    }
    assert new File(kitchen, '.agents/adapters/codex/rules/.gitkeep').exists()

    def team = new File(kitchen, '.agents/adapters/codex/rules/team.rules')
    team.text = 'prefix_rule(pattern = ["make"], decision = "allow")\n'
    def sandbox = new File(kitchen, CONFIG)
    sandbox.text = 'sandbox_mode = "read-only"\n'
    assert connect(kitchen, ['codex']).changes == []
  }

  @Test void codexCommandsFollowTheRunsChoices() {
    def kitchen = kitchen(fixture('policy.yaml') + '''\
  auto:
    approvals: auto
  contained:
    contain: harness
    network: on
  plain: {}
''')

    connect(kitchen, ['codex']).commit()

    assert commands(kitchen, 'Codex') == [
      attended: 'codex',
      worker: 'codex -c approval_policy=never -c sandbox_mode=danger-full-access',
      auto: 'codex -c approval_policy=on-request -c approvals_reviewer=auto_review',
      contained: 'codex -c sandbox_mode=workspace-write -c sandbox_workspace_write.network_access=true',
      plain: 'codex',
    ]
    assert !new File(kitchen, SUMMARY).text.contains('--dangerously')
  }

  @Test void namesTheDecisionsOfARunThatCodexDoesNotEnforce() {
    def kitchen = kitchen('''\
version: 3
base: attended
sets:
  build:  [[./gradlew]]
  github: [[gh]]
  push:   [[git, push]]
  merge:  [[git, merge]]
  reset:  [[git, reset]]
runs:
  attended:
    allow: [build, github]
    ask:   [merge]
    deny:  [reset]
  reviewer:
    allow: [push]
    ask:   [build]
    deny:  [reset]
  pusher:
    allow: [build, github, push]
    ask:   [merge]
  same:
    allow: [build, github]
    ask:   [merge]
''')
    def warnings = {
      def lines = new File(kitchen, SUMMARY).readLines()
      lines.findAll { it.contains('own decisions') }*.trim()
    }

    connect(kitchen, ['codex']).commit()

    assert warnings() == [
      "- Warning: Codex does not enforce this run's own decisions: deny `gh`, `git merge`; ask `./gradlew`; " +
      "allow `git push`. ${BASE_RULES}",
      "- Warning: Codex does not enforce this run's own decisions: allow `git push`. ${BASE_RULES}",
    ]

    def policy = new File(kitchen, '.agents/permission/policy.yaml')
    policy.text = policy.text.replace('base: attended\n', '')
    connect(kitchen, ['codex']).commit()

    assert warnings().size() == 4
    assert warnings()[0] == "- Warning: Codex does not enforce this run's own decisions: deny `git reset`; " +
    'ask `git merge`; allow `./gradlew`, `gh`. No rule of this policy applies.'

    connect(kitchen, ['claude']).commit()
    assert warnings() == []
  }

  @Test void removesOnlyTheOverlaysOfARunOrHarnessLeftOut() {
    def kitchen = kitchen(fixture('policy.yaml'))
    def claude = new File(kitchen, WORKER)
    def antigravity = new File(kitchen, '.agents/runs/worker/antigravity')

    connect(kitchen, ['claude', 'antigravity']).commit()
    assert claude.text == fixture('claude-run-worker.json')
    assert antigravity.exists()

    connect(kitchen, ['claude']).commit()
    assert !antigravity.exists()
    assert claude.text == fixture('claude-run-worker.json')

    new File(kitchen, '.agents/permission/policy.yaml').text = '''\
version: 3
base: attended
sets:
  build: [[./gradlew]]
runs:
  attended:
    allow: [build]
'''
    connect(kitchen, ['claude', 'codex']).commit()
    assert new File(kitchen, '.agents/runs').list() as List == ['README.md']
    assert new File(kitchen, 'cook.lock').readLines().findAll { it.contains('.agents/runs') } ==
    ["        - \"${SUMMARY}\"".toString()]
  }

  @Test void removesTheLauncherAndTheCodexRunRulesAnEarlierReleaseOwned() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen, ['claude', 'codex']).commit()
    def lock = new File(kitchen, 'cook.lock')
    def cooked = lock.text
    def paths = ['.agents/bin/launch', '.agents/runs/worker/codex/rules/run.rules']
    paths.each {
      def file = new File(kitchen, it)
      file.parentFile.mkdirs()
      file.text = '# written by an earlier release\n'
    }
    lock.text = cooked.replace('      files:\n', '      files:\n' + paths.collect { "        - \"${it}\"\n" }.join(''))
    assert owned(kitchen).containsAll(paths.collect { new FileTarget(it) })

    def upgrade = connect(kitchen, ['claude', 'codex'])
    assert upgrade.changes == paths + ['cook.lock']
    upgrade.commit()

    assert !new File(kitchen, '.agents/bin').exists()
    assert !new File(kitchen, '.agents/runs/worker/codex').exists()
    assert lock.text == cooked
  }

  @Test void summarisesWhatEachRunLeavesToThePersonOrTheMachine() {
    def kitchen = kitchen(fixture('policy.yaml'))
    def summary = new File(kitchen, SUMMARY)

    connect(kitchen, ['claude', 'codex']).commit()

    assert summary.text == fixture('runs-README.md')
    assert new FileTarget(SUMMARY) in owned(kitchen)

    connect(kitchen, ['claude']).commit()
    def withoutCodex = fixture('runs-README.md')
        .replaceFirst(/(?m)^Codex .*\n\n/, '')
        .replaceAll(/(?m)^  - .*Codex.*\n/, '')
    assert summary.text == withoutCodex

    new File(kitchen, '.agents/permission/policy.yaml').text = 'version: 3\n'
    connect(kitchen, ['claude']).commit()
    assert !summary.exists()
  }

  @Test void summarisesAPolicyWithoutABaseAndItsWarnings() {
    def kitchen = kitchen('''\
version: 3
sets:
  build: [[./gradlew]]
  github: [[gh], {claude: "mcp__github__*"}]
runs:
  attended:
    allow: [build]
    ask: [github]
  online:
    approvals: auto
    contain: harness
    network: on
    allow: [build]
  sandboxed:
    contain: harness
  open: {}
''')

    connect(kitchen, ['claude', 'codex']).commit()

    assert new File(kitchen, SUMMARY).text == fixture('runs-README-without-base.md')

    new File(kitchen, '.agents/permission/policy.yaml').text =
        'version: 3\nbase: attended\nruns:\n  attended:\n    contain: external\n'
    connect(kitchen, ['claude', 'codex']).commit()
    assert new File(kitchen, SUMMARY).readLines().drop(9) == [
      '- attended (base): approvals is left to each person.',
      '  - Claude: `claude`',
      "  - Warning: every plain Claude session runs without Claude's sandbox.",
      '  - Codex: `codex`',
      "  - Warning: every plain Codex session in a trusted project runs without Codex's sandbox.",
    ]
  }

  @Test void warnsOfNoCodexGapWhereTheBaseRunsRulesGiveTheSameDecision() {
    assert codexNotes('''\
version: 3
base: attended
sets:
  read:   [[git, [status, diff]]]
  status: [[git, status]]
  reset:  [[git, reset]]
  hard:   [[git, reset, --hard], [git, reset, --merge]]
  soft:   [[git, reset, --soft]]
runs:
  attended:
    allow: [read]
    deny:  [reset]
  worker:
    allow: [read, status, soft]
    deny:  [hard]
''') == []
  }

  @Test void namesOnlyTheCommandsWhoseDecisionDiffersInCodex() {
    assert codexNotes('''\
version: 3
base: attended
sets:
  github: [[gh]]
  merge:  [[gh, pr, merge]]
  docker: [[docker, ps]]
  images: [[docker]]
  drop:   [[git, reset], [git, clean]]
  reset:  [[git, reset]]
runs:
  attended:
    allow: [github, docker]
    deny:  [reset]
  worker:
    allow: [github, docker]
    deny:  [merge, images, drop]
''') == [
      "Warning: Codex does not enforce this run's own decisions: deny `gh pr merge`, `docker`, `git clean`. " +
      BASE_RULES,
    ]
  }

  @Test void reportsASetOfClaudeRulesApartFromTheDecisionsOfCommands() {
    assert codexNotes('''\
version: 3
base: attended
sets:
  build: [[./gradlew]]
  mcp:   [{claude: "mcp__github__*"}]
  edit:  [{claude: "Edit"}, {claude: "Write"}]
  fetch: [{claude: "WebFetch"}]
  write: [{claude: "Write"}]
runs:
  attended:
    allow: [build, mcp]
  worker:
    allow: [build, edit]
    ask:   [write]
    deny:  [fetch]
''') == [
      'Codex does not enforce these Claude rules: deny `mcp__github__*`, `WebFetch`; ask `Write`; allow `Edit`.',
      'Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.',
    ]
  }

  @Test void leavesNoSetToEachPersonsModeThatTheBaseRunDecidesThroughAnother() {
    def kitchen = kitchen('''\
version: 3
base: attended
sets:
  reset: [[git, reset]]
  hard:  [[git, reset, --hard]]
  push:  [[git, push]]
runs:
  attended:
    deny:  [reset]
  worker:
    deny:  [hard]
    allow: [push]
''')

    connect(kitchen).commit()

    assert new File(kitchen, SUMMARY).readLines().contains("  - Sets left to each person's mode: push.")
  }

  @Test void summarisesTheChoicesInEffectAndNotOnlyTheRunsOwn() {
    def kitchen = kitchen('''\
version: 3
base: attended
runs:
  attended:
    approvals: none
    contain: harness
    network: on
  plain: {}
  offline:
    contain: harness
    network: off
  contained:
    contain: harness
  external:
    approvals: auto
    contain: external
''')
    def docker = "  - Warning: Codex's sandbox with network on reaches a local Docker socket."
    def domains = "  - Note: Antigravity's sandbox has no blanket network switch; " +
        'allow domains with read_url(<domain>) rules.'
    def off = '  - Note: `network: off` writes no Antigravity setting: its sandbox blocks the network by default.'

    connect(kitchen, ['antigravity', 'claude', 'codex']).commit()

    assert entry(kitchen, 'plain').take(2) == [
      '- plain: every choice is set.',
      '  - From the base run: approvals none, contain harness, network on.',
    ]
    assert entry(kitchen, 'plain').containsAll([docker, domains])
    assert entry(kitchen, 'offline').take(2) ==
    ['- offline: every choice is set.', '  - From the base run: approvals none.']
    assert entry(kitchen, 'contained').containsAll([docker, domains])
    assert off in entry(kitchen, 'offline')
    assert !(off in entry(kitchen, 'external')) && !(off in entry(kitchen, 'plain'))
    assert entry(kitchen, 'external')[1].startsWith('  - Claude: ')
    ['offline', 'external'].each {
      assert !entry(kitchen, it).any {
        it in [docker, domains]
      }
    }
  }

  @Test void saysWhichChoicesDoNotReachClaude() {
    def kitchen = kitchen('''\
version: 3
base: attended
runs:
  attended:
    approvals: auto
    contain: harness
    network: off
  plain: {}
  auto:
    approvals: auto
    contain: external
''')
    def approvals = '  - Warning: `approvals: auto` does not reach Claude here, since a project cannot set auto ' +
        "mode: the person's own mode decides."
    def network = "  - Warning: `network` does not reach Claude: the team's `sandbox.network` keys decide what its " +
        'sandbox reaches.'

    connect(kitchen).commit()

    ['attended', 'plain'].each { assert entry(kitchen, it).containsAll([approvals, network]) }
    assert !entry(kitchen, 'auto').any { it.contains('Warning') }
  }

  /** The Codex notes under the run `worker` of `policy`. */
  private List<String> codexNotes(String policy) {
    def kitchen = kitchen(policy)
    connect(kitchen, ['codex']).commit()
    def notes = entry(kitchen, 'worker').drop(2)
    notes*.replaceFirst('  - ', '')
  }

  /** The lines of `run` in `.agents/runs/README.md`. */
  private static List<String> entry(File kitchen, String run) {
    def lines = new File(kitchen, SUMMARY).readLines()
    def start = lines.findIndexOf { it ==~ /- ${run}( \(base\))?: .*/ }
    [lines[start]] + lines.drop(start + 1).takeWhile { it.startsWith('  - ') }
  }

  private static String link(File directory, String name) {
    Files.readSymbolicLink(new File(directory, name).toPath()).toString()
  }

  /** The command `.agents/runs/README.md` gives for each run on `harness`, by run name. */
  private static Map<String, String> commands(File kitchen, String harness) {
    def run = null
    new File(kitchen, SUMMARY).readLines().inject([:]) { found, line ->
      def entry = line =~ /^- ([a-z0-9-]+)/
      def command = line =~ /^  - ${harness}: `(.+)`$/
      run = entry ? entry.group(1) : run
      command ? found + [(run): command.group(1)] : found
    }
  }

  private static Proposal connect(File kitchen, List<String> harnesses = ['claude']) {
    cook(kitchen, CONNECT, [harness: harnesses])
  }

  private static Set owned(File kitchen) {
    CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:agents#connect') as Set
  }

  private File kitchen(String policy, File kitchen = folder.newFolder()) {
    kitchen.mkdirs()
    publishDirectory(kitchen, 'agents')
    def file = new File(kitchen, '.agents/permission/policy.yaml')
    file.parentFile.mkdirs()
    file.text = policy
    kitchen
  }

  private static String fixture(String name) {
    AgentsRunsCookTest.getResource("/agents/agents-layout/${name}").text
  }
}
