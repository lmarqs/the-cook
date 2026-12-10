package thecook

import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.toml.TomlSlurper
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.CookLock
import thecook.cookbook.Proposal
import thecook.cookbook.KeyTarget

class AgentsRunsCookTest {
  private static final String CONNECT = 'io.github.lmarqs.cookbook:agents:0.1.0#connect'
  private static final String LAUNCH = 'io.github.lmarqs.cookbook:agents:0.1.0#launch-check'
  private static final String SETTINGS = '.agents/adapters/claude/settings.json'
  private static final String WORKER = '.agents/runs/worker/claude/settings.json'
  private static final String CONFIG = '.agents/adapters/codex/config.toml'
  private static final String COOK_RULES = '.agents/adapters/codex/rules/cook.rules'
  private static final String WORKER_RULES = '.agents/runs/worker/codex/rules/run.rules'
  private static final List<String> CODEX_CHOICES =
  ['approval_policy', 'approvals_reviewer', 'sandbox_mode', 'sandbox_workspace_write']
  private static final String BASE_RUN = "  attended:                # no choices: each person's settings decide\n"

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

    assert new JsonSlurper().parse(new File(kitchen, SETTINGS)).keySet() == ['hooks'] as Set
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

    // Withdrawing the whole old key drops the object, so the subkeys land in a new one after the hooks.
    def permissions = (fixture('claude-settings.json') =~ /(?s)  "permissions": \{.*?\n  \}/)[0]
    def hooks = (fixture('claude-settings.json') =~ /(?s)  "hooks": \{.*\n  \}/)[0]
    assert settings.text == "{\n${hooks},\n${permissions}\n}\n"
    def owned = owned(kitchen)
    ['allow', 'deny'].each { assert new KeyTarget(SETTINGS, ['permissions', it]) in owned }
    assert !lock.text.contains('path: ["permissions"]\n')
  }

  @Test void claudeLaunchLinesFollowTheRunsChoices() {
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

    cook(kitchen, LAUNCH, [:]).commit()

    assert new File(kitchen, 'LAUNCH.txt').text == '''\
attended:
go claude "$@"
unattended:
floor claude 2.1.302
go claude --permission-mode dontAsk --settings "$overlay/settings.json" "$@"
auto:
floor claude 2.1.302
go claude --permission-mode auto --settings "$overlay/settings.json" "$@"
human:
floor claude 2.1.302
go claude --permission-mode default --settings "$overlay/settings.json" "$@"
plain:
go claude --settings "$overlay/settings.json" "$@"
same:
go claude "$@"
'''
  }

  @Test void rendersTheBaseRulesAndAnOverlayForCodex() {
    def kitchen = kitchen(fixture('policy.yaml'))

    connect(kitchen, ['codex']).commit()

    def rules = new File(kitchen, COOK_RULES).readLines()
    assert rules.first() == '# cook:begin io.github.lmarqs.cookbook:agents#connect/commands'
    assert rules[1] == '# io.github.lmarqs.cookbook:agents#connect --harness=codex'
    assert rules.last() == '# cook:end io.github.lmarqs.cookbook:agents#connect/commands'
    assert rules[2..-2].join('\n') + '\n' == fixture('codex-commands.rules')
    assert new File(kitchen, WORKER_RULES).text == fixture('codex-run-worker.rules')
    assert !new File(kitchen, '.agents/runs/attended').exists()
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
    assert !new File(kitchen, CONFIG).exists()
    assert !owned(kitchen).any { it.toString().contains('cook.rules') }
    // Nothing loads beneath a run without a base, so each overlay holds the run's own decisions.
    assert new File(kitchen, '.agents/runs/attended/codex/rules/run.rules').text ==
    '# io.github.lmarqs.cookbook:agents#connect --harness=codex, run attended\n' + fixture('codex-commands.rules')
    def worker = new File(kitchen, WORKER_RULES).text
    assert worker.contains('prefix_rule(pattern = ["git", "push"], decision = "allow")\n')
    assert !worker.contains('unlisted')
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
    lock.text = lock.text.replace('      keys:\n', '      keys:\n' + keys.collect {
      "        - file: \"${CONFIG}\"\n          path: ${it}\n"
    }.join(''))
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
    def link = new File(kitchen, '.codex/config.toml').toPath()
    java.nio.file.Files.createSymbolicLink(link, java.nio.file.Paths.get('../.agents/adapters/codex/config.toml'))
    def keys = ['["approval_policy"]', '["sandbox_mode"]', '["sandbox_workspace_write","network_access"]']
    def lock = new File(kitchen, 'cook.lock')
    lock.text = lock.text.replace('      keys:\n', '      keys:\n' + keys.collect {
      "        - file: \"${CONFIG}\"\n          path: ${it}\n"
    }.join('')).replace('      links:\n', '      links:\n        - ".codex/config.toml"\n')
    assert lock.text.contains('- ".codex/config.toml"')

    connect(kitchen, ['codex']).commit()

    assert !config.exists()
    assert !java.nio.file.Files.exists(link, java.nio.file.LinkOption.NOFOLLOW_LINKS)
    assert connect(kitchen, ['codex']).changes == []
  }

  @Test void linksCodexRulesOnlyWhileTheTeamHasARuleFileOfItsOwn() {
    def kitchen = kitchen(fixture('policy.yaml').replace('base: attended\n', ''))
    def rules = new File(kitchen, '.codex/rules').toPath()

    connect(kitchen, ['codex']).commit()
    assert !java.nio.file.Files.exists(rules, java.nio.file.LinkOption.NOFOLLOW_LINKS)

    def team = new File(kitchen, '.agents/adapters/codex/rules/team.rules')
    team.parentFile.mkdirs()
    team.text = 'prefix_rule(pattern = ["make"], decision = "allow")\n'
    connect(kitchen, ['codex']).commit()
    assert java.nio.file.Files.readSymbolicLink(rules).toString() == '../.agents/adapters/codex/rules'

    team.delete()
    connect(kitchen, ['codex']).commit()
    assert !java.nio.file.Files.exists(rules, java.nio.file.LinkOption.NOFOLLOW_LINKS)
    assert connect(kitchen, ['codex']).changes == []
  }

  @Test void codexLaunchLinesFollowTheRunsChoices() {
    def kitchen = kitchen(fixture('policy.yaml') + '''\
  auto:
    approvals: auto
  contained:
    contain: harness
    network: on
  plain: {}
''')

    cook(kitchen, LAUNCH, [:]).commit()

    def run = 'run_codex --dangerously-bypass-hook-trust'
    assert new File(kitchen, 'CODEX-LAUNCH.txt').text == """\
attended:
go codex "\$@"
worker:
floor codex 0.171.0
codex_home
${run} -c approval_policy=never -c sandbox_mode=danger-full-access "\$@"
auto:
floor codex 0.171.0
codex_home
${run} -c approval_policy=on-request -c approvals_reviewer=auto_review "\$@"
contained:
floor codex 0.171.0
codex_home
${run} -c sandbox_mode=workspace-write -c sandbox_workspace_write.network_access=true "\$@"
plain:
floor codex 0.171.0
codex_home
${run} "\$@"
"""
  }

  @Test void removesOnlyTheOverlaysOfARunOrHarnessLeftOut() {
    def kitchen = kitchen(fixture('policy.yaml'))
    def claude = new File(kitchen, WORKER)
    def codex = new File(kitchen, '.agents/runs/worker/codex')

    connect(kitchen, ['claude', 'codex']).commit()
    assert claude.text == fixture('claude-run-worker.json')
    assert new File(codex, 'rules/run.rules').text ==
    fixture('codex-run-worker.rules').replace('--harness=codex', '--harness=claude --harness=codex')

    connect(kitchen, ['claude']).commit()
    assert !codex.exists()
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
    assert !new File(kitchen, '.agents/runs').exists()
    assert !new File(kitchen, 'cook.lock').text.contains('.agents/runs')
  }

  private static Proposal connect(File kitchen, List<String> harnesses = ['claude']) {
    cook(kitchen, CONNECT, [harness: harnesses])
  }

  private static Set owned(File kitchen) {
    CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:agents#connect') as Set
  }

  private File kitchen(String policy) {
    def kitchen = folder.newFolder()
    publishDirectory(kitchen, 'agents', [
      'LaunchCheck.groovy': '''package io.github.lmarqs.cookbook.agents

@Ingredient
class LaunchCheck {
  Policy policy
  Claude claude
  Codex codex
  @File(path = 'LAUNCH.txt')
  String lines() {
    render(claude)
  }
  @File(path = 'CODEX-LAUNCH.txt')
  String codexLines() {
    render(codex)
  }
  private String render(Harness harness) {
    if (!policy) return null
    policy.runs.values().collect { run -> "${run.name}:\\n" + harness.launch(run, policy).join('\\n') }.join('\\n') +
        '\\n'
  }
}
''',
      'launch-check.groovy': '''@help('Prints the Claude and Codex launch lines of each run.')
import io.github.lmarqs.cookbook.agents.Agents
import io.github.lmarqs.cookbook.agents.Claude
import io.github.lmarqs.cookbook.agents.Codex
import io.github.lmarqs.cookbook.agents.LaunchCheck
@ingredient(Agents) def agents
@ingredient(Claude) def claude
@ingredient(Codex) def codex
@ingredient(LaunchCheck) def check
check.policy = agents.policy()
check.claude = claude
check.codex = codex
''',
    ])
    def file = new File(kitchen, '.agents/permission/policy.yaml')
    file.parentFile.mkdirs()
    file.text = policy
    kitchen
  }

  private static String fixture(String name) {
    AgentsRunsCookTest.getResource("/agents/agents-layout/${name}").text
  }
}
