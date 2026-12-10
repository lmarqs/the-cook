package thecook

import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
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

  private static Proposal connect(File kitchen) {
    cook(kitchen, CONNECT, [harness: ['claude']])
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
  @File(path = 'LAUNCH.txt')
  String lines() {
    if (!policy) return null
    policy.runs.values().collect { run -> "${run.name}:\\n" + claude.launch(run, policy).join('\\n') }.join('\\n') +
        '\\n'
  }
}
''',
      'launch-check.groovy': '''@help('Prints the Claude launch lines of each run.')
import io.github.lmarqs.cookbook.agents.Agents
import io.github.lmarqs.cookbook.agents.Claude
import io.github.lmarqs.cookbook.agents.LaunchCheck
@ingredient(Agents) def agents
@ingredient(Claude) def claude
@ingredient(LaunchCheck) def check
check.policy = agents.policy()
check.claude = claude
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
