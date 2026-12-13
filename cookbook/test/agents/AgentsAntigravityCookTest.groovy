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
  private static final String LAUNCHER = '.agents/bin/launch'
  private static final String SUMMARY = '.agents/runs/README.md'
  private static final String STUB = '''\
#!/bin/sh
if [ "${1:-}" = --version ]; then echo "stub ${STUB_VERSION}"; exit 0; fi
printf '%s\\n' "$@" >"$STUB_LOG"
exit 0
'''

  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void rendersAndLaunchesAntigravitySettingsForBaseAndWorkerRuns() {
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

    def summary = new File(kitchen, SUMMARY).text
    assert summary.contains('Plain `agy` does not auto-load `.agents/adapters/antigravity/settings.json`')
    assert summary.contains('Antigravity does not enforce: mcp__github__*, Bash(git push * --force*).')

    def launcher = new File(kitchen, LAUNCHER).text
    assert launcher.contains("harnesses='agy'\n")
    assert launcher.contains('  attended:antigravity)\n    floor agy 1.5.22\n' +
    '    go agy --settings "$top/.agents/adapters/antigravity/settings.json" "$@"\n    ;;\n')
    assert launcher.contains('  worker:antigravity)\n    floor agy 1.5.22\n' +
    '    go agy --settings "$overlay/settings.json" "$@"\n    ;;\n')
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

  @Test void launchesAntigravityChecksVersionFloorAndRemovesFilesWhenDropped() {
    def kitchen = kitchen(fixture('policy.yaml'))
    assert run(kitchen, ['git', 'init', '-q'])[0] == 0
    connect(kitchen).commit()

    def printed = launch(kitchen, ['--print', 'attended', 'antigravity', '--model', 'pro'])
    assert printed == [0, lines('agy', '--settings', "${kitchen.canonicalPath}/${SETTINGS}", '--model', 'pro'), '',]

    def ran = launch(kitchen, ['worker', 'antigravity', '-p', 'hi'])
    assert ran == [0, '', '']
    assert log().readLines() == ['--settings', "${kitchen.canonicalPath}/${WORKER}", '-p', 'hi']

    def version = launch(kitchen, ['--version'], [STUB_VERSION: '1.5.30'])
    assert version == [0, 'stub 1.5.30\n', '']

    def tooOld = launch(kitchen, ['attended', 'antigravity'], [STUB_VERSION: '1.5.21'])
    assert tooOld == [3, '', 'launch: agy 1.5.21 is older than 1.5.22\n']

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

  private List launch(File directory, List<String> arguments, Map<String, String> more = [:]) {
    def builder = new ProcessBuilder(['.agents/bin/launch'] + arguments).directory(directory)
    builder.environment().with {
      putAll([PATH: "${stubs()}:${System.getenv('PATH')}".toString(), GIT_CONFIG_GLOBAL: '/dev/null',
        GIT_CONFIG_NOSYSTEM: '1', STUB_LOG: log().path, STUB_VERSION: '9.9.9'])
      putAll(more)
    }
    def process = builder.start()
    def output = new StringBuilder()
    def error = new StringBuilder()
    process.waitForProcessOutput(output, error)
    [process.exitValue(), output.toString(), error.toString()]
  }

  private String stubs() {
    def bin = new File(folder.root, 'stubs')
    def stub = new File(bin, 'agy')

    if (!stub.exists()) {
      bin.mkdirs()
      stub.text = STUB
      assert stub.setExecutable(true)
    }

    bin.canonicalPath
  }

  private File log() {
    new File(folder.root, 'stub.log').canonicalFile
  }

  private static Set owned(File kitchen) {
    CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:agents#connect') as Set
  }

  private static Proposal connect(File kitchen, List<String> harnesses = ['antigravity']) {
    cook(kitchen, CONNECT, [harness: harnesses])
  }

  private static List run(File directory, List<String> command) {
    def environment = (System.getenv() + [GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_NOSYSTEM: '1'])
    .collect { name, value -> "${name}=${value}" }
    def process = command.execute(environment, directory)
    def output = process.text
    [process.waitFor(), output]
  }

  private static String lines(Object... values) {
    values.collect { "${it}\n" }.join('')
  }

  private static String fixture(String name) {
    AgentsAntigravityCookTest.getResource("/agents/agents-layout/${name}").text
  }
}
