package thecook

import static thecook.Cookbook.COOKBOOK
import static thecook.Cookbook.publishDirectory
import static thecook.Kitchens.cook
import static thecook.Kitchens.repositories
import static thecook.Kitchens.request

import groovy.json.JsonSlurper
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import thecook.cookbook.CookLock
import thecook.cookbook.CookbookCook
import thecook.cookbook.CookbookDiscard
import thecook.cookbook.KeyTarget
import thecook.cookbook.RecipeSource

class OrcaWorktreesCookTest {
  private static final String WORKTREES = 'io.github.lmarqs.cookbook:orca:0.1.0#worktrees'
  private static final Map BOTH = ['worktree-setup': ['.worktrees/setup'],
    'worktree-teardown': ['.worktrees/teardown']]
  private static final String RENDERED = """\
"scripts":${' '}
  "setup": "./.worktrees/setup"
  "archive": "./.worktrees/teardown"
"setupAgentStartupPolicy": "wait-for-setup"
"""

  @Rule public TemporaryFolder folder = new TemporaryFolder()

  @Test void writesAndOwnsOnlyTheKeysOrcaRunsTheScriptsBy() {
    def kitchen = kitchen()

    cook(kitchen, WORKTREES, BOTH).commit()

    assert yaml(kitchen).text == RENDERED
    def owned = CookLock.parse(new File(kitchen, 'cook.lock').text).owned('io.github.lmarqs.cookbook:orca#worktrees')
    assert owned as Set == [['scripts', 'setup'], ['scripts', 'archive'], ['setupAgentStartupPolicy']].collect {
      new KeyTarget('orca.yaml', it)
    } as Set
    assert cook(kitchen, WORKTREES, BOTH).changes == []
  }

  @Test void takesOverAnExistingFileAndKeepsTheTeamsKeysAndComments() {
    def kitchen = kitchen()
    def team = '''\
# Tabs every worktree opens with
defaultTabs:
  - title: Logs
    command: mise run logs
'''
    yaml(kitchen).text = 'scripts:\n  setup: ./.worktrees/setup\n  archive: ./.worktrees/teardown\n' + team

    cook(kitchen, WORKTREES, BOTH).commit()

    assert yaml(kitchen).text == '"setupAgentStartupPolicy": "wait-for-setup"\n' +
    'scripts:\n  setup: "./.worktrees/setup"\n  archive: "./.worktrees/teardown"\n' + team

    new CookbookDiscard(kitchen).propose(['io.github.lmarqs.cookbook:orca#worktrees']).commit()
    assert yaml(kitchen).text == team
  }

  @Test void eachScriptIsOptionalAndCookingWithoutOneRemovesItsKeys() {
    def kitchen = kitchen()
    cook(kitchen, WORKTREES, BOTH).commit()

    cook(kitchen, WORKTREES, BOTH.subMap(['worktree-teardown'])).commit()
    assert yaml(kitchen).text == '"scripts": \n  "archive": "./.worktrees/teardown"\n'

    cook(kitchen, WORKTREES, BOTH.subMap(['worktree-setup'])).commit()
    assert yaml(kitchen).text ==
    '"scripts": \n  "setup": "./.worktrees/setup"\n"setupAgentStartupPolicy": "wait-for-setup"\n'
  }

  @Test void quotesAPathTheShellWouldSplit() {
    def kitchen = kitchen()
    new File(kitchen, "it's a setup").text = '#!/bin/sh\necho ran\n'
    new File(kitchen, "it's a setup").executable = true

    cook(kitchen, WORKTREES, ['worktree-setup': ["it's a setup"]]).commit()

    // The value is a JSON string, which YAML reads the same.
    def command = new JsonSlurper().parseText((yaml(kitchen).text =~ /"setup": (".*")/)[0][1])
    def run = new ProcessBuilder('sh', '-c', command).directory(kitchen).start()
    assert run.inputStream.text == 'ran\n'
  }

  @Test void cooksAfterTheRecipeThatSeedsTheScriptsInOneInvocation() {
    def kitchen = folder.newFolder('kitchen')
    ['git', 'orca'].each { publishDirectory(kitchen, it) }

    def requests = [request('io.github.lmarqs.cookbook:git:0.1.0#worktrees', [:]), request(WORKTREES, BOTH)]
    new CookbookCook(kitchen, repositories(kitchen)).propose(requests).commit()

    assert yaml(kitchen).text == RENDERED
    assert new File(kitchen, '.worktrees/setup').canExecute()
  }

  @Test void refusesNoScriptOrOneThatIsMissing() {
    def kitchen = kitchen()
    [
      [[:], 'orca.yaml needs a script to run'],
      [['worktree-setup': ['bin/setup']], '--worktree-setup=bin/setup needs bin/setup'],
      [['worktree-teardown': ['bin/teardown']], '--worktree-teardown=bin/teardown needs bin/teardown'],
    ].each { arguments, message ->
      def refused = null

      try {
        cook(kitchen, WORKTREES, arguments)
      } catch (IllegalArgumentException error) {
        refused = error
      }

      assert refused?.message?.contains(message)
    }
    assert !yaml(kitchen).exists()
  }

  @Test void theHelpFollowsTheRecipeDocumentationStandard() {
    def texts = RecipeSource.texts(new File(COOKBOOK, 'orca/worktrees.groovy').text, 'worktrees.groovy')

    assert texts.params*.names == [['worktree-setup'], ['worktree-teardown']]
    assert texts.ingredients == ['io.github.lmarqs.cookbook.orca.Orca']
    assert texts.help.readLines().findAll { it.startsWith('## ') } ==
    ['## API', '## Consumes', '## Produces', '## Connections', '## Re-cooking', '## Traps']
    assert texts.help.contains('Never touches')
    assert texts.yieldText
  }

  private File kitchen() {
    def kitchen = folder.newFolder('kitchen')
    publishDirectory(kitchen, 'orca')
    ['setup', 'teardown'].each {
      def script = new File(kitchen, ".worktrees/${it}")
      script.parentFile.mkdirs()
      script.text = '#!/bin/sh\n'
    }
    kitchen
  }

  private static File yaml(File kitchen) {
    new File(kitchen, 'orca.yaml')
  }
}
