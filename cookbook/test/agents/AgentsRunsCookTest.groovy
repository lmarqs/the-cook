package thecook

import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import groovy.toml.TomlSlurper
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.CookLock
import thecook.cookbook.FileTarget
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
  private static final String LAUNCHER = '.agents/bin/launch'
  private static final String SUMMARY = '.agents/runs/README.md'
  private static final List<String> WORKER_CODEX =
  '--dangerously-bypass-hook-trust -c approval_policy=never -c sandbox_mode=danger-full-access'.split(' ')
  // Stands in for claude and codex: prints STUB_VERSION, or logs CODEX_HOME and its arguments, copies the home to
  // STUB_KEEP before the launcher removes it, waits STUB_SLEEP seconds and exits STUB_EXIT. On TERM it logs `term`,
  // waits for the file STUB_FINISH and exits STUB_TERM.
  private static final String STUB = '''\
#!/bin/sh
if [ "${1:-}" = --version ]; then echo "stub ${STUB_VERSION}"; exit 0; fi
sleeper=
trap 'if [ -n "$sleeper" ]; then kill "$sleeper"; fi; echo term >>"$STUB_LOG"
  while [ -n "${STUB_FINISH:-}" ] && [ ! -e "$STUB_FINISH" ] && [ -e "$STUB_LOG" ]; do sleep 0.02; done
  exit "${STUB_TERM:-143}"' TERM
echo "$$" >"$STUB_LOG.pid"
if [ -n "${STUB_KEEP:-}" ]; then cp -RP "$CODEX_HOME" "$STUB_KEEP"; fi
{ printf '%s\\n' "${CODEX_HOME:-}"; printf '%s\\n' "$@"; } >"$STUB_LOG.tmp"
mv "$STUB_LOG.tmp" "$STUB_LOG"
if [ -n "${STUB_SLEEP:-}" ]; then
  sleep "$STUB_SLEEP" </dev/null >/dev/null 2>&1 &
  sleeper=$!
  wait "$sleeper"
fi
exit "${STUB_EXIT:-0}"
'''

  // Runs the launcher, `$0`, with a `wait` that runs `hold` before it returns. In bash 3.2, `set -e`
  // ends the script when `command` fails, even before `||`.
  private static final String HOLD_AFTER_WAIT = '''\
wait() {
  set +e
  command wait "$@"
  code=$?
  set -e
  hold
  return "$code"
}
. "$0"
'''

  // Runs the launcher, `$0`, with a `kill` that does nothing, as when Codex's shell discards the signal. The signal
  // handler's `echo` resets PS4: in bash 3.2, a PS4 that runs commands makes an assignment after a false test fail.
  private static final String IGNORE_KILL = '''\
kill() { :; }
echo() {
  if [ "$1" = stop ]; then PS4='+ '; fi
  command echo "$@"
}
. "$0"
'''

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
    assert new File(kitchen, CONFIG).text == '\n'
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

    def run = 'run_codex open --dangerously-bypass-hook-trust'
    def owned = 'run_codex contained --dangerously-bypass-hook-trust'
    assert new File(kitchen, 'CODEX-LAUNCH.txt').text == """\
attended:
go codex "\$@"
worker:
floor codex 0.171.0
codex_home
${owned} -c approval_policy=never -c sandbox_mode=danger-full-access "\$@"
auto:
floor codex 0.171.0
codex_home
${run} -c approval_policy=on-request -c approvals_reviewer=auto_review "\$@"
contained:
floor codex 0.171.0
codex_home
${owned} -c sandbox_mode=workspace-write -c sandbox_workspace_write.network_access=true "\$@"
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
    assert new File(kitchen, '.agents/runs').list() as List == ['README.md']
    assert new File(kitchen, 'cook.lock').readLines().findAll { it.contains('.agents/runs') } ==
    ["        - \"${SUMMARY}\"".toString()]
  }

  @Test void rendersTheLauncherForTheWorkedExample() {
    def kitchen = kitchen(fixture('policy.yaml'))

    connect(kitchen, ['claude', 'codex']).commit()

    def launcher = new File(kitchen, LAUNCHER)
    assert launcher.text == fixture('launch')
    assert Files.getPosixFilePermissions(launcher.toPath()) == PosixFilePermissions.fromString('rwxr-xr-x')
    assert new FileTarget(LAUNCHER) in owned(kitchen)

    new File(kitchen, '.agents/permission/policy.yaml').text = 'version: 3\n'
    connect(kitchen, ['claude', 'codex']).commit()
    assert !launcher.exists()
  }

  @Test void summarisesWhatEachRunLeavesToThePersonOrTheMachine() {
    def kitchen = kitchen(fixture('policy.yaml'))
    def summary = new File(kitchen, SUMMARY)

    connect(kitchen, ['claude', 'codex']).commit()

    assert summary.text == fixture('runs-README.md')
    assert new FileTarget(SUMMARY) in owned(kitchen)

    connect(kitchen, ['claude']).commit()
    def withoutCodex = fixture('runs-README.md')
        .readLines()
        .findAll { !it.contains('Codex') }
    assert summary.text == withoutCodex.collect { "${it}\n" }.join('')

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

    assert new File(kitchen, SUMMARY).text == '''\
# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with `.agents/bin/launch <run> <claude|codex|antigravity> [arguments...]`; `--print` shows the command.

No base: plain sessions follow each person's settings; the policy applies only to launched runs.

- attended: approvals and contain are left to the machine.
  Codex does not enforce: mcp__github__*.
  Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.
- online: every choice is set.
  Warning: Codex's sandbox with network on reaches a local Docker socket.
- sandboxed: approvals and network are left to the machine.
- open: approvals and contain are left to the machine.
'''

    new File(kitchen, '.agents/permission/policy.yaml').text =
        'version: 3\nbase: attended\nruns:\n  attended:\n    contain: external\n'
    connect(kitchen, ['claude', 'codex']).commit()
    assert new File(kitchen, SUMMARY).readLines().drop(5) == [
      '- attended (base): approvals is left to each person.',
      '  Warning: every plain session runs without the harness sandbox.',
    ]
  }

  @Test void printsEachRunsCommand() {
    def kitchen = launchable(fixture('policy.yaml'))
    def top = kitchen.canonicalPath

    assert launch(kitchen, ['--print', 'worker', 'claude', '-p', 'x']) == [
      0,
      lines('claude', '--permission-mode',
      'dontAsk', '--settings', "${top}/.agents/runs/worker/claude/settings.json", '-p', 'x'),
      ''
    ]
    assert launch(kitchen, ['--print', 'attended', 'codex']) == [0, 'codex\n', '']
  }

  @Test void aContainedCodexRunDropsASandboxFlagThePolicyOwns() {
    def kitchen = launchable(fixture('policy.yaml') + '  plain: {}\n')
    def passed = ['exec', '--json', '--sandbox', 'workspace-write', '-']
    def tail = [
      '--dangerously-bypass-hook-trust',
      '-c',
      'approval_policy=never',
      '-c',
      'sandbox_mode=danger-full-access'
    ]

    assert launch(kitchen, ['--print', 'worker', 'codex'] + passed) ==
    [0, lines(*(['codex'] + tail + ['exec', '--json', '-'])), '']
    assert launch(kitchen, ['--print', 'worker', 'codex', '--sandbox=read-only', '-s', 'x', 'a b', '-s'])[1] ==
    lines(*(['codex'] + tail + ['a b']))
    assert launch(kitchen, ['--print', 'plain', 'codex'] + passed) ==
    [0, lines(*(['codex', '--dangerously-bypass-hook-trust'] + passed)), '']
  }

  @Test void refusesUsageAnUnknownRunAndAnOldHarness() {
    def kitchen = launchable(fixture('policy.yaml'))

    def (status, output, error) = launch(kitchen, [])
    assert [status, output] == [2, '']
    assert error.startsWith('usage: .agents/bin/launch')
    assert launch(kitchen, ['worker', 'cursor'])[0..1] == [2, '']
    assert launch(kitchen, ['nope', 'claude']) ==
    [2, '', 'launch: no run named nope in .agents/permission/policy.yaml\n']
    assert launch(kitchen, ['worker', 'claude'], [STUB_VERSION: '2.1.9']) ==
    [3, '', 'launch: claude 2.1.9 is older than 2.1.302\n']
    assert launch(kitchen, ['worker', 'codex'], [STUB_VERSION: '0.99.0']) ==
    [3, '', 'launch: codex 0.99.0 is older than 0.171.0\n']
    ['2.1.302', '2.10.0'].each {
      assert launch(kitchen, ['--print', 'worker', 'claude'], [STUB_VERSION: it])[0] == 0
    }
    assert launch(kitchen, ['worker', 'claude'], [PATH: '/usr/bin:/bin']) ==
    [3, '', 'launch: claude is not on PATH\n']
  }

  @Test void refusesAHarnessWithoutFloorThatIsNotOnPath() {
    def kitchen = launchable(fixture('policy.yaml') + '  plain: {}\n')

    ['attended', 'plain'].each { run ->
      ['claude', 'codex'].each { harness ->
        assert [run, launch(kitchen, [run, harness], [PATH: '/usr/bin:/bin'])] ==
        [run, [3, '', "launch: ${harness} is not on PATH\n".toString()]]
        assert [run, launch(kitchen, ['--print', run, harness], [PATH: '/usr/bin:/bin'])[0]] == [run, 3]
      }
    }
  }

  @Test void tellsARunWithoutTheHarnessFromAnUnknownRun() {
    def kitchen = kitchen(fixture('policy.yaml'))
    assert run(kitchen, ['git', 'init', '-q'])[0] == 0
    connect(kitchen, ['claude']).commit()

    assert launch(kitchen, ['worker', 'codex']) ==
    [2, '', 'launch: run worker is not connected to codex; it starts with claude\n']
    assert launch(kitchen, ['attended', 'codex']) ==
    [2, '', 'launch: run attended is not connected to codex; it starts with claude\n']
    assert launch(kitchen, ['nope', 'codex']) ==
    [2, '', 'launch: no run named nope in .agents/permission/policy.yaml\n']
    assert launch(kitchen, ['--print', 'worker', 'claude'])[0] == 0
  }

  @Test void buildsAndRemovesACodexHomePerLaunch() {
    def kitchen = launchable(fixture('policy.yaml'))
    def person = new File(home(), '.codex')
    person.mkdirs()
    new File(person, 'auth.json').text = '{}\n'
    new File(person, 'config.toml').text = 'model = "o3"\n'

    assert launch(kitchen, ['worker', 'codex', 'exec', 'hi'], [STUB_EXIT: '7', STUB_KEEP: kept().path])[0, 2] ==
    [7, '']

    def logged = log().readLines()
    assert logged.drop(1) == WORKER_CODEX + ['exec', 'hi']
    def used = new File(logged[0])
    assert used.parentFile == new File(state(), 'cook/codex') && used.name.startsWith('worker.')
    assert !used.exists()
    assert link(kept(), 'auth.json') == new File(person, 'auth.json').path
    assert link(kept(), 'sessions') == new File(person, 'sessions').path
    assert new File(person, 'sessions').directory
    def trust = "[projects.\"${kitchen.canonicalPath}\"]\ntrust_level = \"trusted\"\n"
    assert new File(kept(), 'config.toml').text == "model = \"o3\"\n\n${trust}"
    assert new File(kept(), 'rules/cook-run.rules').text == new File(kitchen, WORKER_RULES).text

    new File(person, 'config.toml').text = "model = \"o3\"\n\n${trust}"
    kept().deleteDir()
    assert launch(kitchen, ['worker', 'codex'], [STUB_KEEP: kept().path])[0] == 0
    assert new File(kept(), 'config.toml').text == "model = \"o3\"\n\n${trust}"
    assert new File(state(), 'cook/codex').list() == [] as String[]
  }

  @Test void startsCodexWithoutAnAuthFileAndWarnsAKeyringLoginIsUntested() {
    def kitchen = launchable(fixture('policy.yaml'))

    assert launch(kitchen, ['worker', 'codex'], [STUB_KEEP: kept().path]) == [0, '', warning()]

    assert !Files.exists(new File(kept(), 'auth.json').toPath(), LinkOption.NOFOLLOW_LINKS)
    assert link(kept(), 'sessions') == new File(home(), '.codex/sessions').path
  }

  @Test void trustsTheProjectInTheCodexHomeWhenThePersonDeclinedIt() {
    def kitchen = launchable(fixture('policy.yaml'), new File(folder.newFolder('a.b+(1)'), 'kitchen'))
    def person = new File(home(), '.codex')
    person.mkdirs()
    def table = "[projects.\"${kitchen.canonicalPath}\"]"
    def other = '[projects."/elsewhere"]\ntrust_level = "untrusted"\n'
    new File(person, 'config.toml').text = "model = \"o3\"\n\n${table}\ntrust_level = \"untrusted\"\n\n${other}"

    assert launch(kitchen, ['worker', 'codex'], [STUB_KEEP: kept().path])[0] == 0

    def config = new File(kept(), 'config.toml').text
    assert config == "model = \"o3\"\n\n${other}\n${table}\ntrust_level = \"trusted\"\n"
    assert new TomlSlurper().parseText(config).projects ==
    [(kitchen.canonicalPath): [trust_level: 'trusted'], '/elsewhere': [trust_level: 'untrusted']]
  }

  @Test void nestsALaunchOnThePersonsHome() {
    def kitchen = launchable(fixture('policy.yaml'))
    def person = new File(folder.root, 'person-codex')
    def outer = new File(folder.root, 'outer-codex')
    [person, outer].each { it.mkdirs(); new File(it, 'auth.json').text = '{}\n' }

    def more = [COOK_CODEX_BASE: person.path, CODEX_HOME: outer.path, STUB_KEEP: kept().path]
    assert launch(kitchen, ['worker', 'codex'], more)[0] == 0

    assert link(kept(), 'auth.json') == new File(person, 'auth.json').path
    assert link(kept(), 'sessions') == new File(person, 'sessions').path
  }

  @Test void forwardsTerminationToCodexAndRemovesItsHome() {
    def kitchen = launchable(fixture('policy.yaml'))

    ['TERM', 'INT', 'HUP'].each { signal ->
      log().delete()
      def process = start(kitchen, ['worker', 'codex', 'exec', 'hi'], [STUB_SLEEP: '30'])

      try {
        await(process) { log().exists() }
        kill(signal, process.pid())

        assertCodexEnded(process, signal)
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void forwardsASignalThatArrivesAsSoonAsCodexStarts() {
    def kitchen = launchable(fixture('policy.yaml'))

    ['TERM', 'INT', 'HUP'].each { signal ->
      log().delete()
      // The shell expands PS4 before each command it traces, so the launcher stops at the first one after it has
      // Codex's process ID.
      def process = start(kitchen, ['worker', 'codex', 'exec', 'hi'],
      [PATH: held('hold', 'true'), PS4: '$([ -z "${pid:-}" ] || hold)+ ', STUB_SLEEP: '30'], ['sh', '-x'])

      try {
        await(process) { reached().exists() && log().exists() }
        kill(signal, process.pid())
        release().text = ''

        assertCodexEnded(process, signal)
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void exitsWithCodexsCodeWhenCodexEndsAfterASignalInterruptsTheWait() {
    def kitchen = launchable(fixture('policy.yaml'))
    def finish = new File(folder.root, 'finish')

    [['TERM', 'INT', 'HUP'], [143, 127]].combinations().each { signal, code ->
      [log(), finish].each { it.delete() }
      def process = start(kitchen, ['worker', 'codex', 'exec', 'hi'], [PATH: held('hold', 'true'),
        STUB_SLEEP: '30', STUB_FINISH: finish.path, STUB_TERM: "${code}".toString()], ['sh', '-c', HOLD_AFTER_WAIT])

      try {
        await(process) { log().exists() }
        // Codex has not ended, so the wait returned because a signal interrupted it. A signal that arrives before the
        // wait does not.
        await(process) {
          kill(signal, process.pid())
          reached().exists()
        }
        finish.text = ''
        def codex = new File("${log().path}.pid").text.trim() as long
        await(process) { !ProcessHandle.of(codex).present }
        release().text = ''

        assertCodexEnded(process, signal, code)
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void startsNoCodexAndRemovesItsHomeWhenASignalArrivesWhileTheHomeIsBuilt() {
    def kitchen = launchable(fixture('policy.yaml'))
    // A launcher that starts Codex after all goes on only once Codex has logged that it ran. POSIX replaces `!` in PS4
    // with a history number, so the condition has none.
    def trace = '$([ -z "${pid:-}" ] || while [ -d "$HOME" ]; do [ -e "$STUB_LOG" ] && break; sleep 0.02; done)+ '

    [['mktemp', 'cp'], [false, true]].combinations().each { utility, group ->
      def process = start(kitchen, ['worker', 'codex'], [PATH: held(utility), PS4: trace], ['sh', '-x'])

      try {
        await(process) { reached().exists() }
        kill('TERM', process.pid(), *(group ? [heldPid()] : []))
        release().text = ''

        assert process.waitFor(5, TimeUnit.SECONDS)
        assert [utility, group, process.exitValue()] == [utility, group, 143]
        assert !log().exists()
        assert homes() == []
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void removesTheCodexHomeWhenItCannotBeBuilt() {
    def kitchen = launchable(fixture('policy.yaml'))

    assert launch(kitchen, ['worker', 'codex'], [PATH: shim('cp', 'exit 9')])[0] == 9

    assert !log().exists()
    assert homes() == []
  }

  @Test void startsNoCodexWhenItsShellMissesTheForwardedSignal() {
    def kitchen = launchable(fixture('policy.yaml'))
    // Held at the second step after the marker file exists: the forwarding trap is set and Codex's shell not started.
    def hold = '$(if [ -e "${home:-}.stop" ]; then if [ -e "$HOME/trap" ]; then hold; fi; : >"$HOME/trap"; fi)+ '
    def process = start(kitchen, ['worker', 'codex'], [PATH: held('hold', 'true'), PS4: hold],
    ['sh', '-x', '-c', IGNORE_KILL])

    try {
      await(process) { reached().exists() }
      kill('TERM', process.pid())
      release().text = ''

      assert process.waitFor(5, TimeUnit.SECONDS)
      assert process.errorStream.text.contains('echo stop')
      assert process.exitValue() == 143
      assert !log().exists()
      assert homes() == []
    } finally {
      process.destroyForcibly()
    }
  }

  @Test void followsNoLinkCodexPutsInPlaceOfTheStopMarker() {
    def kitchen = launchable(fixture('policy.yaml'))
    def person = new File(home(), '.codex')
    def auth = new File(person, 'auth.json')
    person.mkdirs()
    auth.text = '{}\n'

    [['TERM', 'INT', 'HUP'], [auth, person]].combinations().each { signal, target ->
      log().delete()
      def process = start(kitchen, ['worker', 'codex'], [STUB_SLEEP: '30'])

      try {
        await(process) { log().exists() }
        def marker = new File("${log().readLines()[0]}.stop").toPath()
        Files.deleteIfExists(marker)
        Files.createSymbolicLink(marker, target.toPath())
        kill(signal, process.pid())

        assertCodexEnded(process, signal)
        assert auth.text == '{}\n'
        assert person.list().sort() == ['auth.json', 'sessions']
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void keepsCodexsExitCodeAndRemovesItsHomeWhenASignalArrivesAfterCodexExits() {
    def kitchen = launchable(fixture('policy.yaml'))

    [false, true].each { group ->
      def process = start(kitchen, ['worker', 'codex'], [PATH: held('rm'), STUB_EXIT: '5'], ['sh', '-x'])

      try {
        await(process) { reached().exists() }
        kill('TERM', process.pid(), *(group ? [heldPid()] : []))
        release().text = ''

        assert process.waitFor(5, TimeUnit.SECONDS)
        assert [group, process.exitValue()] == [group, 5]
        assert homes() == []
        assert !process.errorStream.text.contains('kill -TERM')
      } finally {
        process.destroyForcibly()
      }
    }
  }

  @Test void keepsCodexsExitCodeWhenItsHomeCannotBeRemoved() {
    def kitchen = launchable(fixture('policy.yaml'))
    // Stands in for a Codex whose child still writes into the home as it exits: leaves a file rm -rf cannot remove.
    def bin = new File(folder.root, 'stuck')
    bin.mkdirs()
    def codex = new File(bin, 'codex')
    codex.text = '''#!/bin/sh
if [ "${1:-}" = --version ]; then echo "stub ${STUB_VERSION}"; exit 0; fi
mkdir "$CODEX_HOME/stuck" && : >"$CODEX_HOME/stuck/file" && chmod 500 "$CODEX_HOME/stuck"
exit 7
'''
    assert codex.setExecutable(true)
    def path = "${bin.canonicalPath}:${stubs()}:${System.getenv('PATH')}".toString()

    try {
      def launched = launch(kitchen, ['worker', 'codex'], [PATH: path])

      assert launched[0] == 7
      assert !launched[2].contains('rm')
    } finally {
      new File(state(), 'cook/codex').eachDirRecurse { it.setWritable(true) }
    }
  }

  @Test void printsTheSameCommandFromALinkedWorktreeAndAPathWithASpace() {
    def kitchen = launchable(fixture('policy.yaml'), new File(folder.newFolder('a b'), 'kitchen'))
    def git = { List<String> command -> assert run(kitchen, ['git'] + command)[0] == 0 }
    git(['add', '-A'])
    git(['commit', '-q', '-m', 'layout'])
    git(['worktree', 'add', '-q', '-b', 'wt', 'wt one'])
    def worktree = new File(kitchen, 'wt one')
    def settings = { File top -> "${top.canonicalPath}/.agents/runs/worker/claude/settings.json".toString() }

    def printed = { File top -> launch(top, ['--print', 'worker', 'claude']) }
    def claude = ['claude', '--permission-mode', 'dontAsk', '--settings']
    assert printed(kitchen) == [0, lines(*claude, settings(kitchen)), '']
    assert printed(worktree) == [0, lines(*claude, settings(worktree)), '']

    assert launch(worktree, ['worker', 'codex'], [STUB_KEEP: kept().path])[0] == 0
    assert new File(kept(), 'config.toml').text ==
    "\n[projects.\"${kitchen.canonicalPath}\"]\ntrust_level = \"trusted\"\n"
    assert new File(kept(), 'rules/cook-run.rules').text == new File(worktree, WORKER_RULES).text
  }

  @Test void sweepsCodexHomesOlderThanSevenDays() {
    def kitchen = launchable(fixture('policy.yaml'))
    def homes = new File(state(), 'cook/codex')
    def day = TimeUnit.DAYS.toMillis(1)
    def old = new File(homes, 'worker.old8')
    def recent = new File(homes, 'worker.new6')
    [(old): 8, (recent): 6].each { directory, days ->
      directory.mkdirs()
      assert directory.setLastModified(System.currentTimeMillis() - days * day)
    }

    assert launch(kitchen, ['worker', 'codex'])[0] == 0

    assert !old.exists()
    assert recent.exists()
  }

  @Test void sweepsNoOldCodexHomeWhoseLauncherStillRuns() {
    def kitchen = launchable(fixture('policy.yaml'))
    def busy = new File(state(), 'cook/codex/worker.busy')
    busy.mkdirs()
    def live = start(kitchen, ['worker', 'codex'], [STUB_SLEEP: '30'])

    try {
      new File(busy, 'launcher.pid').text = "${live.pid()}\n"
      assert busy.setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(8))

      assert launch(kitchen, ['worker', 'codex'])[0] == 0

      assert busy.exists()
    } finally {
      live.destroy()
      live.waitFor()
    }
  }

  @Test void printsTheCommandWithoutBuildingACodexHome() {
    def kitchen = launchable(fixture('policy.yaml'))
    def old = new File(state(), 'cook/codex/worker.old8')
    old.mkdirs()
    assert old.setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(8))

    assert launch(kitchen, ['--print', 'worker', 'codex'])[0, 2] == [0, '']

    assert new File(state(), 'cook/codex').list() as List == ['worker.old8']
  }

  @Test void refusesACodexRunWhoseOverlayRulesAreMissing() {
    def kitchen = launchable(fixture('policy.yaml'))
    def rules = new File(kitchen, WORKER_RULES)
    assert rules.delete()

    assert launch(kitchen, ['worker', 'codex']) ==
    [2, '', "launch: ${rules.canonicalPath} is missing; cook io.github.lmarqs.cookbook:agents#connect again\n"]
    assert !log().exists()
  }

  @Test void keepsThePersonsCodexRulesAndInstructionsInTheRunsHome() {
    def kitchen = launchable(fixture('policy.yaml'))
    def person = new File(home(), '.codex')
    new File(person, 'rules').mkdirs()
    new File(person, 'skills').mkdirs()
    new File(person, 'rules/default.rules').text = 'prefix_rule(pattern = ["rm", "-rf"], decision = "forbidden")\n'
    new File(person, 'AGENTS.md').text = '# Mine\n'

    assert launch(kitchen, ['worker', 'codex'], [STUB_KEEP: kept().path])[0] == 0

    assert link(kept(), 'rules/default.rules') == new File(person, 'rules/default.rules').path
    assert link(kept(), 'AGENTS.md') == new File(person, 'AGENTS.md').path
    assert link(kept(), 'skills') == new File(person, 'skills').path
    assert !new File(kept(), 'prompts').exists()
    assert new File(kept(), 'rules').list() as Set == ['cook-run.rules', 'default.rules'] as Set
  }

  @Test void answersAVersionCheckWithEachConnectedHarnesssVersion() {
    def kitchen = launchable(fixture('policy.yaml'))

    assert launch(kitchen, ['--version']) == [0, 'stub 9.9.9\nstub 9.9.9\n', '']
    assert launch(kitchen, ['--version'], [PATH: '/usr/bin:/bin'])[0] != 0
  }

  private File launchable(String policy, File directory = folder.newFolder()) {
    def kitchen = kitchen(policy, directory)
    assert run(kitchen, ['git', 'init', '-q'])[0] == 0
    connect(kitchen, ['claude', 'codex']).commit()
    kitchen
  }

  /** What the launcher writes when the person's Codex home holds no `auth.json`. */
  private String warning() {
    def base = new File(home(), '.codex').path
    "launch: ${base} has no auth.json; a keyring login is untested for launched Codex runs, so set " +
        "cli_auth_credentials_store = \"file\" in ${base}/config.toml and log in again\n"
  }

  private File home() {
    new File(folder.root, 'home').canonicalFile
  }

  private File state() {
    new File(folder.root, 'state').canonicalFile
  }

  private File log() {
    new File(folder.root, 'stub.log').canonicalFile
  }

  private File kept() {
    new File(folder.root, 'kept').canonicalFile
  }

  private static String link(File directory, String name) {
    Files.readSymbolicLink(new File(directory, name).toPath()).toString()
  }

  private static String lines(Object... values) {
    values.collect { "${it}\n" }.join('')
  }

  /** Runs `.agents/bin/launch` in `directory`; returns its exit code, standard output and standard error. */
  private List launch(File directory, List<String> arguments, Map<String, String> more = [:]) {
    def process = start(directory, arguments, more)
    def output = new StringBuilder()
    def error = new StringBuilder()
    process.waitForProcessOutput(output, error)
    [process.exitValue(), output.toString(), error.toString()]
  }

  /** Asserts that the launcher ends with `code` once Codex got the signal, and that the Codex home is removed. */
  private void assertCodexEnded(Process process, String signal, int code = 143) {
    assert process.waitFor(5, TimeUnit.SECONDS) : "${signal}: the launcher is still running"
    assert [signal, process.exitValue()] == [signal, code]
    def logged = log().readLines()
    assert [signal, logged[-1]] == [signal, 'term']
    assert !new File(logged[0]).exists()
    assert homes() == []
  }

  private static void await(Process process, Closure<Boolean> condition) {
    def deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)

    while (!condition() && System.nanoTime() < deadline && process.alive) {
      Thread.sleep(20)
    }

    assert condition()
  }

  private static void kill(String signal, long... pids) {
    assert (['kill', "-${signal}"] + pids.collect { "${it}" }).execute().waitFor() == 0
  }

  /**
   * A `PATH` on which `utility` first writes its process ID to `reached()` and waits for `release()`, then runs
   * `command`. The wait also ends once the test's folder is deleted, so a failed test leaves no process.
   */
  private String held(String utility, String command = utility) {
    [reached(), release()].each { it.delete() }
    shim(utility, """\
echo "\$\$" >'${reached().path}.tmp'
mv '${reached().path}.tmp' '${reached().path}'
while [ ! -e '${release().path}' ] && [ -e '${reached().path}' ]; do sleep 0.02; done
PATH=\${PATH#*:}
exec ${command} "\$@"
""")
  }

  private String shim(String utility, String script) {
    def bin = new File(folder.root, "shim-${utility}")
    bin.mkdirs()
    def file = new File(bin, utility)
    file.text = "#!/bin/sh\n${script}\n"
    assert file.setExecutable(true)
    "${bin.canonicalPath}:${stubs()}:${System.getenv('PATH')}".toString()
  }

  private File reached() {
    new File(folder.root.canonicalFile, 'held.reached')
  }

  private File release() {
    new File(folder.root.canonicalFile, 'held.release')
  }

  private long heldPid() {
    reached().text.trim() as long
  }

  private List<String> homes() {
    new File(state(), 'cook/codex').list() as List
  }

  /**
   * Starts the launcher with the stubs first on `PATH`, `HOME` and `XDG_STATE_HOME` in the temporary folder, and no
   * global or system Git configuration. `shell` runs it, or its own `#!` line without one.
   */
  private Process start(File directory, List<String> arguments, Map<String, String> more,
      List<String> shell = []) {
    def builder = new ProcessBuilder(shell + ['.agents/bin/launch'] + arguments).directory(directory)
    builder.environment().with {
      remove('CODEX_HOME')
      remove('COOK_CODEX_BASE')
      putAll([PATH: "${stubs()}:${System.getenv('PATH')}".toString(), HOME: home().path, XDG_STATE_HOME: state().path,
        GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_NOSYSTEM: '1', STUB_LOG: log().path, STUB_VERSION: '9.9.9'])
      putAll(more)
    }
    home().mkdirs()
    builder.start()
  }

  private String stubs() {
    def bin = new File(folder.root, 'stubs')
    ['claude', 'codex'].each {
      def stub = new File(bin, it)

      if (!stub.exists()) {
        bin.mkdirs()
        stub.text = STUB
        assert stub.setExecutable(true)
      }
    }
    bin.canonicalPath
  }

  /** Runs a command in `directory` with no global or system Git configuration; returns its exit code and output. */
  private static List run(File directory, List<String> command) {
    def environment = (System.getenv() + [GIT_CONFIG_GLOBAL: '/dev/null', GIT_CONFIG_NOSYSTEM: '1',
      GIT_AUTHOR_NAME: 'Cook', GIT_AUTHOR_EMAIL: 'cook@example.com', GIT_COMMITTER_NAME: 'Cook',
      GIT_COMMITTER_EMAIL: 'cook@example.com']).collect { name, value -> "${name}=${value}" }
    def process = command.execute(environment, directory)
    def output = process.text
    [process.waitFor(), output]
  }

  private static Proposal connect(File kitchen, List<String> harnesses = ['claude']) {
    cook(kitchen, CONNECT, [harness: harnesses])
  }

  private static Set owned(File kitchen) {
    CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:agents#connect') as Set
  }

  private File kitchen(String policy, File kitchen = folder.newFolder()) {
    kitchen.mkdirs()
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
