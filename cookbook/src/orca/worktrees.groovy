@help('''
Has Orca run the team's setup script in each worktree it creates and the teardown script before it removes one, by the
keys it reads in `orca.yaml`.

## API

```sh
cook io.github.lmarqs.cookbook:orca:<version>#worktrees --worktree-setup=.worktrees/setup \
--worktree-teardown=.worktrees/teardown
# A new repository: the worktree root, its scripts and Orca's settings in one invocation
cook io.github.lmarqs.cookbook:git:<version>#worktrees io.github.lmarqs.cookbook:orca:<version>#worktrees \
--worktree-setup=.worktrees/setup --worktree-teardown=.worktrees/teardown
```

`--worktree-setup` and `--worktree-teardown` each name a committed executable by its path from the repository root.
At least one is needed, and the file must exist, written by the team or by a recipe cooked earlier in the same
invocation.

## Consumes

- Orca reads `orca.yaml`; written for Orca 1.4.320.
- The files `--worktree-setup` and `--worktree-teardown` name, which must exist; Orca runs them from the worktree's
  root.
- By hand first: when Orca should put the worktrees under the checkout's `.worktrees/`, set it on each machine with
  `orca project setup-update --setup <id> --worktree-base-path <checkout>/.worktrees`, with the ID that
  `orca project setups --json` lists. `orca.yaml` has no key for it.

## Produces

| Target | Part | When | Kind |
| --- | --- | --- | --- |
| `orca.yaml` | `scripts.setup`, running the setup | `--worktree-setup` | owned |
| `orca.yaml` | `setupAgentStartupPolicy: wait-for-setup`, so an agent starts in a worktree that is ready | \
`--worktree-setup` | owned |
| `orca.yaml` | `scripts.archive`, running the teardown | `--worktree-teardown` | owned |

Never touches: the other keys of `orca.yaml`, such as `defaultTabs` or `issueCommand`; the scripts; Orca's own settings
on each machine.

## Connections

| Contact | Made by |
| --- | --- |
| What makes a new worktree ready to run | The person, by `--worktree-setup`, naming the team's executable |
| What stops and deletes a worktree's local state | The person, by `--worktree-teardown`, naming the team's executable |
| Where Orca puts worktrees | Each person, in Orca |

`io.github.lmarqs.cookbook:git:<version>#worktrees` seeds `.worktrees/setup` and `.worktrees/teardown`: cook it first,
or before this recipe in the same invocation.

## Re-cooking

Repeat both arguments, which `cook.lock` records. Cooking without one removes its keys. An `orca.yaml` the team wrote
before keeps its other keys and comments, and `cook check` reports a change once one of the owned keys is edited.

## Traps

- A script that is not executable cooks, and then fails in every worktree with `Permission denied`: `chmod +x` it and
  commit the mode.
- Orca runs these scripts for the worktrees it creates itself. For one made with `git worktree add`, by a coding agent's
  own worktree feature or by a loop runner, run the setup by hand, or name it where that tool takes one.
- Orca reads `scripts.setup` from the new worktree's `orca.yaml` and `scripts.archive` from the main checkout's, so a
  changed teardown applies once the main checkout has it.
- Orca runs the commands of a repository's `orca.yaml` only once the person has approved them.
- A teardown that fails keeps the worktree, unless the person accepts the failure. `orca worktree rm` runs it only with
  `--run-hooks`.
''')
@yield('''
Fill in the scripts you named, then commit `orca.yaml` with them. Create a worktree from Orca to try the setup, and
approve its commands when Orca asks.
''')
import io.github.lmarqs.cookbook.orca.Orca

@param(value = ['worktree-setup'], default = [], path = true,
    doc = 'An executable, from the repository root, that Orca runs in each worktree it creates')
    String worktreeSetup
@param(value = ['worktree-teardown'], default = [], path = true,
    doc = 'An executable, from the repository root, that Orca runs before it removes a worktree')
    String worktreeTeardown

@ingredient(Orca) def orca

orca.worktrees(worktreeSetup, worktreeTeardown)
