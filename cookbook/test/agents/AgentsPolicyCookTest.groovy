package thecook

import static thecook.Cookbook.COOKBOOK
import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentsPolicyCookTest {
  private static final File TEMPLATES = new File(COOKBOOK, 'agents/skills/agents-layout/templates')
  private static final String CHECK = 'io.github.lmarqs.cookbook:agents:0.1.0#policy-check'

  private static final String WORKED_EXAMPLE = '''\
attended allow=[build, git-read, git-write, github] ask=[] deny=[git-rewrite] approvals=null contain=null network=null
worker allow=[git-publish, packages, edit] ask=[] deny=[github] approvals=none contain=external network=null
base=attended
'''

  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void readsTheWorkedExampleAndComputesEachOverlay() {
    assert summary(fixture('policy.yaml')) == WORKED_EXAMPLE
  }

  @Test void withoutABaseEachRunKeepsItsOwnDecisions() {
    assert summary(fixture('policy.yaml').replace('base: attended\n', '')) == '''\
attended allow=[build, git-read, git-write, github] ask=[] deny=[git-rewrite] approvals=null contain=null network=null
worker allow=[build, git-read, git-write, git-publish, packages, edit] ask=[] deny=[git-rewrite] approvals=none \
contain=external network=null
base=none
'''
  }

  @Test void readsTheStarterAndItsCommentedExample() {
    def kitchen = kitchen()
    cook(kitchen, CHECK, [:]).commit()
    def policy = new File(kitchen, '.agents/permission/policy.yaml')
    assert policy.text == new File(TEMPLATES, 'policy.template.yaml').text
    assert new File(kitchen, 'POLICY.txt').text ==
    'attended allow=[] ask=[] deny=[] approvals=null contain=null network=null\nbase=attended\n'

    def commented = policy.readLines().findAll { it.startsWith('#   ') }
    def example = commented*.substring(4)
    assert example
    policy.text = 'version: 3\nbase: attended\n' + example.join('\n') + '\n'
    cook(kitchen, CHECK, [:]).commit()
    assert new File(kitchen, 'POLICY.txt').text == WORKED_EXAMPLE
  }

  @Test void layersEveryRowOfTheSharedConfigTable() {
    // Each set is named for its decision in the base run, then in worker; other only names the set no other run does.
    assert summary('''\
version: 3
base: attended
sets:
  allow-allow: [[a]]
  allow-ask: [[b]]
  allow-deny: [[c]]
  ask-deny: [[d]]
  allow-unlisted: [[e]]
  ask-unlisted: [[f]]
  unlisted-allow: [[g]]
  unlisted-ask: [[h]]
  unlisted-deny: [[i]]
  unlisted-unlisted: [[j]]
  deny-deny: [[k]]
  ask-ask: [[l]]
runs:
  attended:
    allow: [allow-allow, allow-ask, allow-deny, allow-unlisted]
    ask: [ask-deny, ask-unlisted, ask-ask]
    deny: [deny-deny]
  worker:
    contain: harness
    network: on
    deny: [unlisted-deny, deny-deny, ask-deny, allow-deny]
    ask: [unlisted-ask, allow-ask, ask-ask]
    allow: [unlisted-allow, allow-allow]
  other:
    contain: harness
    network: off
    deny: [unlisted-unlisted]
''') == '''\
attended allow=[allow-allow, allow-ask, allow-deny, allow-unlisted] ask=[ask-deny, ask-unlisted, ask-ask] \
deny=[deny-deny] approvals=null contain=null network=null
worker allow=[unlisted-allow] ask=[allow-ask, unlisted-ask] \
deny=[allow-deny, ask-deny, allow-unlisted, ask-unlisted, unlisted-deny] approvals=null contain=harness network=on
other allow=[] ask=[] deny=[allow-allow, allow-ask, allow-deny, ask-deny, allow-unlisted, ask-unlisted, \
unlisted-unlisted, ask-ask] approvals=null contain=harness network=off
base=attended
'''
  }

  @Test void namesTheFieldOfEachRefusal() {
    def kitchen = kitchen()
    def policy = new File(kitchen, '.agents/permission/policy.yaml')
    policy.parentFile.mkdirs()
    def name = 'use lower-case letters, digits and hyphens, starting with a letter'
    def loosen = { String base, String run ->
      "runs.worker.${run}: g is ${base} in runs.attended, the base, and a run cannot loosen what every session " +
          'loads. Leave g out of runs.attended, so each person\'s mode decides it there, and runs.worker can ' +
          "${run} it"
    }
    [
      'version: 2\n':
      'version must be 3. To rewrite a version 2 policy, see ' +
      'https://github.com/lmarqs/the-cook/blob/main/cookbook/src/agents/skills/agents-layout/references/policy.md',
      'version: 3\nroles: {}\n': 'unknown field [roles]',
      'version: 3\nbase: desk\n': 'base: no run named desk',
      'version: 3\nsets: {Git: [[git]]}\n': "sets: Git is not a set name; ${name}",
      'version: 3\nruns: {Worker: {}}\n': "runs: Worker is not a run name; ${name}",
      'version: 3\nruns: {worker: []}\n': 'runs.worker must map allow, ask, deny, approvals, contain and network to ' +
      'their values',
      'version: 3\nruns: {worker: false}\n': 'runs.worker must map allow, ask, deny, approvals, contain and network ' +
      'to their values',
      'version: 3\nruns: {worker: {mode: x}}\n':
      'runs.worker has unknown field [mode]; use allow, ask, deny, approvals, contain and network',
      'version: 3\nruns: {worker: {allow: [git-reed]}}\n': 'runs.worker.allow: no set named git-reed',
      'version: 3\nsets: {g: [[git]]}\nruns: {worker: {ask: [g], deny: [g]}}\n':
      'runs.worker: g is under both ask and deny',
      'version: 3\nsets: {g: [[git]]}\nruns: {worker: {}}\n': 'sets.g: no run names it; name it in a run or remove it',
      'version: 3\nruns: {worker: {approvals: ask}}\n': 'runs.worker.approvals must be human, auto or none',
      'version: 3\nruns: {worker: {contain: container}}\n': 'runs.worker.contain must be harness or external',
      'version: 3\nruns: {worker: {contain: harness, network: open}}\n': 'runs.worker.network must be on or off',
      'version: 3\nruns: {worker: {network: on}}\n':
      'runs.worker.network: applies only to contain: harness; outside it the container decides',
      'version: 3\nbase: attended\nsets: {g: [[git]]}\nruns: {attended: {ask: [g]}, worker: {allow: [g]}}\n':
      loosen('ask', 'allow'),
      'version: 3\nbase: attended\nsets: {g: [[git]]}\nruns: {attended: {deny: [g]}, worker: {ask: [g]}}\n':
      loosen('deny', 'ask'),
      'version: 3\nbase: attended\nsets: {g: [[git]]}\nruns: {attended: {deny: [g]}, worker: {allow: [g]}}\n':
      loosen('deny', 'allow'),
      'version: 3\nbase: attended\nruns: {attended: {approvals: human}, worker: {approvals: auto}}\n':
      'runs.worker.approvals: auto is off in every session, because runs.attended, the base, sets approvals: human',
      'version: 3\nsets: {g: [[git, "a b"]]}\nruns: {worker: {allow: [g]}}\n':
      'sets.g: [git, a b] is not an entry; write the literal words a command starts with, a nested list for ' +
      'alternatives of one word, or {claude: "<rule>"}',
    ].each { text, message ->
      policy.text = text
      def error = shouldFail(IllegalArgumentException) {
        cook(kitchen, CHECK, [:])
      }
      assert error.message == "${CHECK}: .agents/permission/policy.yaml: ${message}"
    }
  }

  private String summary(String text) {
    def kitchen = kitchen()
    def policy = new File(kitchen, '.agents/permission/policy.yaml')
    policy.parentFile.mkdirs()
    policy.text = text
    cook(kitchen, CHECK, [:]).commit()
    new File(kitchen, 'POLICY.txt').text
  }

  private File kitchen() {
    def kitchen = folder.newFolder()
    publishDirectory(kitchen, 'agents', [
      'PolicyCheck.groovy': '''package io.github.lmarqs.cookbook.agents

@Ingredient
class PolicyCheck {
  Policy policy
  @File(path = 'POLICY.txt')
  String summary() {
    if (!policy) return null
    def lines = policy.runs.values().collect { run ->
      def overlay = policy.layered(run)
      "${run.name} allow=${overlay.allow} ask=${overlay.ask} deny=${overlay.deny} approvals=${run.approvals} " +
          "contain=${run.contain} network=${run.network}"
    }
    (lines + "base=${policy.base ?: 'none'}").join('\\n') + '\\n'
  }
}
''',
      'policy-check.groovy': '''@help('Reads the policy.')
import io.github.lmarqs.cookbook.agents.Agents
import io.github.lmarqs.cookbook.agents.PolicyCheck
@ingredient(Agents) def agents
@ingredient(PolicyCheck) def check
check.policy = agents.policy()
''',
    ])
    kitchen
  }

  private static String fixture(String name) {
    AgentsPolicyCookTest.getResource("/agents/agents-layout/${name}").text
  }

  private static Throwable shouldFail(Class<? extends Throwable> type, Closure action) {
    try {
      action()
    } catch (Throwable error) {
      assert type.isInstance(error)
      return error
    }

    throw new AssertionError("Expected ${type.simpleName}")
  }
}
