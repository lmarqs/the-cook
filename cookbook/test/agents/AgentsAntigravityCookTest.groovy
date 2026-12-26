package thecook

import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.CookLock
import thecook.cookbook.KeyTarget
import thecook.cookbook.Proposal

class AgentsAntigravityCookTest {
  private static final String CONNECT = 'io.github.lmarqs.cookbook:agents:0.1.0#connect'
  private static final String SETTINGS = '.agents/adapters/antigravity/settings.json'
  private static final String WORKER = '.agents/runs/worker/antigravity/settings.json'
  private static final String BASE_RUN = "  attended:                # no choices: each person's settings decide\n"
  private static final String SUMMARY = '.agents/runs/README.md'

  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void rendersAntigravitySettingsAndTheCommandForBaseAndWorkerRuns() {
    def kitchen = kitchen(fixture('policy.yaml'))

    connect(kitchen).commit()

    def baseJson = new JsonSlurper().parse(new File(kitchen, SETTINGS))
    assert baseJson == [
      permissions: [
        allow: [
          'command(./gradlew)',
          'command(mise run check)',
          'command(mise run test)',
          'command(mise run lint)',
          'command(git status)',
          'command(git diff)',
          'command(git log)',
          'command(git show)',
          'command(git fetch)',
          'command(git add)',
          'command(git commit)',
          'command(git switch)',
          'command(git branch)',
          'command(gh)',
        ],
        deny: ['command(git rebase)', 'command(git reset)'],
      ],
    ]
    def workerJson = new JsonSlurper().parse(new File(kitchen, WORKER))
    assert workerJson == [
      permissions: [
        allow: [
          'command(./gradlew)',
          'command(mise run check)',
          'command(mise run test)',
          'command(mise run lint)',
          'command(git status)',
          'command(git diff)',
          'command(git log)',
          'command(git show)',
          'command(git fetch)',
          'command(git add)',
          'command(git commit)',
          'command(git switch)',
          'command(git branch)',
          'command(git push)',
          'command(npm install)',
        ],
        deny: ['command(git rebase)', 'command(git reset)', 'command(gh)'],
      ],
      agentMode: 'accept-edits',
      toolPermission: 'request-review',
      enableTerminalSandbox: false,
    ]

    def unenforced = '  - Antigravity does not enforce these Claude rules: '
    assert new File(kitchen, SUMMARY).readLines().drop(5) == [
      'Plain `agy` does not load `.agents/adapters/antigravity/settings.json`: start Antigravity with a command ' +
      'below, the base run included, so the policy applies. `--settings` needs Antigravity CLI 1.5.22 or later.',
      '',
      '- attended (base): approvals and contain are left to each person.',
      "  - Sets left to each person's mode: git-publish, packages, edit.",
      "  - Antigravity: `agy --settings ${SETTINGS}`".toString(),
      "${unenforced}deny `Bash(git push * --force*)`; allow `mcp__github__*`.".toString(),
      '- worker: every choice is set.',
      "  - Antigravity: `agy --settings ${WORKER}`".toString(),
      "${unenforced}deny `Bash(git push * --force*)`, `mcp__github__*`; allow `Edit`, `Write`.".toString(),
    ]
  }

  @Test void writesEachAntigravityChoiceOnlyWhenTheBaseRunSetsIt() {
    [
      'approvals: human': [agentMode: '', toolPermission: 'request-review'],
      'approvals: auto': [agentMode: 'auto'],
      'approvals: none': [agentMode: 'accept-edits', toolPermission: 'request-review'],
      'contain: harness': [enableTerminalSandbox: true],
      'contain: external': [enableTerminalSandbox: false],
    ].each { choice, expected ->
      def kitchen = kitchen(fixture('policy.yaml').replace(BASE_RUN, "${BASE_RUN}    ${choice}\n"))
      connect(kitchen).commit()
      def json = new JsonSlurper().parse(new File(kitchen, SETTINGS))
      expected.each { key, value ->
        assert json[key] == value
        assert new KeyTarget(SETTINGS, [key]) in owned(kitchen)
      }
    }

    def kitchen = kitchen(fixture('policy.yaml')
        .replace(BASE_RUN, "${BASE_RUN}    contain: harness\n    network: on\n"))
    connect(kitchen).commit()
    assert new File(kitchen, SUMMARY).text.contains("Note: Antigravity's sandbox has no blanket network switch; " +
    'allow domains with read_url(<domain>) rules.')
  }

  @Test void keepsTeamsAntigravityKeysAndWritesNoBaseSettingsWithoutABase() {
    def withBase = kitchen(fixture('policy.yaml'))
    connect(withBase).commit()

    def settings = new File(withBase, SETTINGS)
    def json = new JsonSlurper().parse(settings)
    json.model = 'pro'
    settings.text = JsonOutput.prettyPrint(JsonOutput.toJson(json)) + '\n'
    def team = settings.text

    assert connect(withBase).changes == []
    assert settings.text == team
    assert new JsonSlurper().parse(settings).model == 'pro'

    def noBase = kitchen(fixture('policy.yaml').replace('base: attended\n', ''))
    connect(noBase).commit()
    assert !new File(noBase, SETTINGS).exists()
    assert new File(noBase, WORKER).exists()
  }

  @Test void startsPlainAntigravityForARunThatRendersNoSettings() {
    def kitchen = kitchen('version: 3\nbase: attended\nruns:\n  attended: {}\n  open: {}\n')

    connect(kitchen).commit()

    assert new File(kitchen, SUMMARY).readLines().count('  - Antigravity: `agy`') == 2
  }

  @Test void warnsOfNoSandboxOnlyForTheCommandThatLoadsTheBaseRun() {
    def kitchen = kitchen('version: 3\nbase: attended\nruns:\n  attended:\n    contain: external\n')

    connect(kitchen).commit()

    assert new File(kitchen, SUMMARY).readLines().findAll { it.contains('sandbox') } == [
      "  - Warning: this command runs without Antigravity's sandbox; plain `agy` keeps each person's own setting.",
    ]
  }

  @Test void removesAntigravitysFilesWhenItIsDropped() {
    def kitchen = kitchen(fixture('policy.yaml'))
    connect(kitchen).commit()

    connect(kitchen, ['claude']).commit()

    assert !new File(kitchen, WORKER).exists()
    assert !new File(kitchen, SETTINGS).exists()
    assert !new File(kitchen, '.agents/hooks.json').exists()
  }

  private File kitchen(String policy) {
    def kitchen = folder.newFolder()
    publishDirectory(kitchen, 'agents')
    def file = new File(kitchen, '.agents/permission/policy.yaml')
    file.parentFile.mkdirs()
    file.text = policy
    kitchen
  }

  private static Set owned(File kitchen) {
    CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:agents#connect') as Set
  }

  private static Proposal connect(File kitchen, List<String> harnesses = ['antigravity']) {
    cook(kitchen, CONNECT, [harness: harnesses])
  }

  private static String fixture(String name) {
    AgentsAntigravityCookTest.getResource("/agents/agents-layout/${name}").text
  }
}
