package io.github.lmarqs.cookbook.orca

/**
 * Models the settings Orca reads from a repository, in `orca.yaml`.
 *
 * ## Writes for
 *
 * The YAML keys of `orca.yaml` that Orca 1.4.320 reads for worktrees: `scripts.setup`, a shell command it runs in each
 * worktree it creates; `scripts.archive`, one it runs in a worktree before removing it; and `setupAgentStartupPolicy`,
 * whether the worktree's agent waits for the setup. Each is a key of its own, so the file's other keys, such as
 * `defaultTabs` or `issueCommand`, stay the team's.
 *
 * ## Instances
 *
 * One instance covers one repository, at its root, where Orca reads `orca.yaml`.
 *
 * ## Use
 *
 * ```groovy
 * import io.github.lmarqs.cookbook.orca.Orca
 *
 * @ingredient(Orca) def orca
 *
 * orca.worktrees('.worktrees/setup', '.worktrees/teardown')
 * ```
 *
 * ## With other models
 *
 * Orca names the setup and teardown executables only by the paths the recipe gives it, such as those
 * `io.github.lmarqs.cookbook.git.Git` seeds at `.worktrees/setup` and `.worktrees/teardown`.
 */
@Ingredient
class Orca {
  private String setup
  private String teardown

  /**
   * Has Orca run `setup` in each worktree it creates, with the agent waiting for it, and `teardown` before it removes
   * one, each an executable by its path from the repository root; either may be null, but not both. Refuses a file the
   * draft lacks, since Orca would run a command that fails in every worktree.
   */
  void worktrees(String setup, String teardown) {
    if (!setup && !teardown) {
      throw new IllegalArgumentException('orca.yaml needs a script to run\n' +
      '  name the setup, the teardown or both, such as --worktree-setup=.worktrees/setup')
    }

    exists('worktree-setup', setup)
    exists('worktree-teardown', teardown)
    this.setup = setup
    this.teardown = teardown
  }

  /**
   * The keys of `orca.yaml`, each owned alone: `scripts.setup` and `setupAgentStartupPolicy: wait-for-setup` with a
   * setup, and `scripts.archive` with a teardown.
   */
  @Keys(path = 'orca.yaml')
  Map keys() {
    // Cook adds each new key above the ones already there, so the last key here comes first in a new file.
    def keys = (setup ? [setupAgentStartupPolicy: 'wait-for-setup'] : [:]) +
    (teardown ? [(['scripts', 'archive']): command(teardown)] : [:]) +
    (setup ? [(['scripts', 'setup']): command(setup)] : [:])
    keys ?: null
  }

  private void exists(String param, String path) {
    if (path && current(path) == null) {
      throw new IllegalArgumentException("--${param}=${path} needs ${path}\n" +
      '  write the executable, or cook io.github.lmarqs.cookbook:git#worktrees first, or before this recipe in the ' +
      'same invocation, which seeds .worktrees/setup and .worktrees/teardown')
    }
  }

  /** The command that runs `path` from the worktree's root, quoted when the shell would split or expand it. */
  private static String command(String path) {
    path ==~ /[A-Za-z0-9_.\/@+-]+/ ? "./${path}".toString() : "'./${path.replace("'", "'\\''")}'".toString()
  }
}
