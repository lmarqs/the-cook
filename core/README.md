# Core implementation

This guide describes the core on `main`. The [architecture](../docs/architecture.md) states the intended design,
and [issue #15](https://github.com/lmarqs/the-cook/issues/15) tracks the parts that do not run yet.

The core is one package, `thecook.cookbook`, that cooks recipes named by coordinates or by a `.groovy` path in the
kitchen. The core and the author's annotations, in `thecook.cookbook.api.ingredient` and `thecook.cookbook.api.recipe`, are
Groovy.

The core reaches no network and runs no external command. It declares `CookbookRepository`, and the caller hands
`CookbookCook` the repositories coordinates resolve from: the CLI builds them from the kitchen's `cook.toml` with
[infra](../infra/README.md).

## One invocation

`CookbookCook.propose` takes the recipes in the order given and returns a `Proposal`; nothing reaches the disk until
`Proposal.commit`.

1. `RecipeLoader` resolves each operand. Coordinates read the artifact from the first of the given repositories that
   holds it (`CookbookRepositories`). A path must resolve inside the kitchen, symbolic links included, and its models
   are the upper-case `.groovy` files in its directory. Each artifact and directory is read, and its models compiled,
   once per invocation.
2. `CookbookCompiler` compiles an artifact's or a directory's models in a class loader of their own, then the recipe in
   its own class loader over them. Every unit imports the author's annotations, `groovy.json`, `groovy.yaml`, `groovy.toml` and
   `java.nio.file` by default. A recipe's `@param` and `@ingredient` lines become fields.
3. `LoadedRecipe.evaluate` runs the recipe against one in-memory `Draft` of the kitchen and returns an `Evaluation`:
   what it declares and its arguments. `RecipeRun` binds each `@param` from the recipe's arguments, injects each
   `@ingredient` as a new model instance at its directory, and runs the recipe's body. A model reads its own
   artifact's packaged files, or for a model beside a recipe path the files of its directory, and the draft's current
   content. `Declarations` then reads what the models declare through their annotated members: the sections, keys,
   whole files and links they own, the files they seed and the files they delete.
4. `Ownership` cooks those declarations into the draft: the recipe withdraws what `cook.lock` says it owned and no
   longer declares, writes what it declares, and takes ownership from the recipes that held it. Each later recipe
   sees what the earlier ones wrote. Discard withdraws through the same module.
5. `CookLock` records each recipe's short name, source, the source's sha256, its arguments and what it owns, and the
   draft writes `cook.lock` with the rest.

## Recipe names and sources

| Operand | Short name | Source in `cook.lock` | sha256 of |
| --- | --- | --- | --- |
| `group:artifact:version#recipe` | `group:artifact#recipe` | the coordinates with the recipe | the artifact's sources, as [the lock](../docs/architecture.md#ownership-and-the-lock) defines |
| A `.groovy` path in the kitchen | the path in the kitchen without `.groovy` | the path in the kitchen | the file, the models beside it and the files its `@resource` lines name, as [the lock](../docs/architecture.md#ownership-and-the-lock) defines |

Section markers name the short name and the region: `cook:begin <short name>/<region>`.

## Targets

Each owned part is a `Target` that writes itself, withdraws itself and gives its `cook.lock` entry:

| Target | Document |
| --- | --- |
| `SectionTarget` | `BlockDocument`, with markers in the file's comment syntax: `<!-- -->` in Markdown, `#` elsewhere |
| `KeyTarget` | `JsonDocument`, `TomlDocument` or `YamlDocument`, which edit one key path and keep the rest of the text |
| `FileTarget` | The whole file, written with the permissions its declaration names; [the author's API](../cookbook/README.md#in-an-ingredient) says when permissions alone cause a write |
| `LinkTarget` | A symbolic link |

Withdrawing a key drops the JSON object, TOML table or YAML mapping it leaves empty, unless that parent was empty
before. A section or key is never written through a symbolic link, and `TargetPath` refuses paths that leave the
kitchen or enter `.git`.

## Writing

`Draft.commit` checks that the content, the kind (file or link) and the owner's executable bit of every path it is about
to write are still what the draft read, then writes each path atomically. When a write fails, it restores the paths it
already wrote and fails.

## Differences from the intended architecture

- `Draft.commit` keeps no journal, so a process killed mid-commit can leave files and `cook.lock` half-written.
- Models use only their own artifact's types.

## Verification

To cook this checkout's recipes by hand, with a Java 17 JDK and access to obtain Gradle and build dependencies, build
the CLI from the checkout root:

```sh
./gradlew cliBuild
```

Make a scratch kitchen whose `cook.toml` resolves from this checkout's cookbook sources:

```sh
kitchen=$(mktemp -d)
printf 'repositories = ["%s/cookbook"]\n' "$PWD" > "$kitchen/cook.toml"
```

Read the `agents` artifact's front page and one of its recipes, without running anything:

```sh
./cook -C "$kitchen" help io.github.lmarqs.cookbook:agents:0.0.0
./cook -C "$kitchen" help io.github.lmarqs.cookbook:agents:0.0.0#connect
```

Cook two recipes in it:

```sh
./cook -C "$kitchen" io.github.lmarqs.cookbook:agents:0.0.0#seed io.github.lmarqs.cookbook:agents:0.0.0#connect --harness=claude
```

Cook shows the diff of every file it would write, `cook.lock` included, and asks `Write these changes? [y/N]`. Answer
`y`: it prints `Created` for `AGENTS.md`, `.agents/README.md`, `.agents/permission/policy.yaml`, the shared
directories, the `agents-layout` skill, `.agents/adapters/claude/settings.json`, the `.claude/` links into `.agents/`,
`.gitignore` and `cook.lock`, then what to do next.
 Run the same command again: nothing changed, so it prints `Already cooked.` and asks nothing.

The repository's [`cook` script](../cook) launches the local distribution, and the directory it runs from is the kitchen
Cook cooks in. `-C <dir>` or `--kitchen=<dir>` before the first recipe cooks in `<dir>` as if Cook had started there.
`./cook --help` prints the usage.

`./gradlew check` runs the core tests, which never read the repository's cookbook: `CookbookCookTest` and
`CookbookReplicateTest` cook small artifacts built in the test, by coordinates and by path; `OwnershipTest` feeds
declarations to `Ownership` without compiling a recipe; `LoadedRecipeTest` evaluates a recipe without cooking it;
`DocumentsTest` edits JSON,
TOML and YAML through the documents' own API; `CoordinatesTest` and `RecipeSourceTest` cover coordinates and recipe
texts; `FilePatchTest` covers the review diff. The root build's `coreBoundaryCheck` fails when code or a build file
under `core/` names the cookbook's directory.

`Kitchens`, a test fixture other builds reuse, publishes any directory as an artifact into a test kitchen and cooks
from there; the cookbook's tests, under `cookbook/test/`, cook its recipes through it.
