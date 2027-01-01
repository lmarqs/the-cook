---
description: Sets how the messages and help text of Cook are worded.
audience: Whoever writes a message or help text
---
# Messages

People and coding agents act on messages literally. Vague wording, inconsistent names or a missing next step leads them
to guess. From a message, a reader understands the requested operation, what approval covers and what to do next.

These rules cover CLI messages and recipe-declared text in native files. The [glossary](../features/glossary.md) defines
Cook's vocabulary, and [names for Cook's concepts](documentation-standards.md#names-for-cooks-concepts) lists the words
to avoid.

## Voice

| Rule | Write | Avoid |
| --- | --- | --- |
| Present tense; describe the operation | `cooking proposes additions and updates` | `cooking now replaces the old command` |
| Concise: one fact per sentence | `cook: settings.toml: cannot read file` | `It looks like there may be a problem reading your configuration` |
| Name the thing exactly | `settings.toml:14` | `your settings` |
| Imperative for instructions | `Move --batch-approve before ./recipe.groovy.` | `You may want to consider moving the option.` |
| Neutral, no blame | `cook: settings.toml: invalid value` | `You broke settings.toml.` |
| Plain words and no marketing | `writes native configuration` | `seamlessly configures everything` |
| Consistent terms | the [glossary](../features/glossary.md) term | alternating undo, rollback and discard for one operation |

The same rules apply to guidance read by coding agents, because ambiguity can become an unintended action.

## CLI messages

- Follow the [CLI output rules](cli-standards.md#streams-and-human-output). A diagnostic on stderr starts with
  `cook: `, the name of the command the caller typed, so readers can identify its source. `discard` and `help` add
  their command name, as in `cook: discard: `, and cooking adds none.
- On a suitable TTY, a message for a person may use the documented status icon instead of that prefix. Keep a status
  word, because an icon alone cannot explain the result
  ([terminal presentation](cli-standards.md#color-emoji-and-terminal-control)).
- Put supporting detail on indented lines. Identify the operation and affected file or source, because readers need
  to distinguish a recipe input failure from a target write failure.
- Name kitchen files relative to the kitchen, with `:line:column` when known. Identify source files
  by their original location or coordinates, because that is the source to edit.
- Distinguish warnings from failures in words; the exit status tells a script the outcome
  ([errors](cli-standards.md#errors)).
- Do not emit ANSI escapes to non-TTY streams, because logs and transcripts must remain readable. Formatting and
  progress messages must not hide or replace the final batch diff.

## Error messages

Every actionable error explains three things, in this order:

1. **What failed:** the operation and object, with its path or name.
2. **Why:** the cause, including found and expected values when useful.
3. **Next:** the command, edit or decision that addresses it.

The following examples illustrate wording for the intended CLI:

```text
cook: --batch-approve goes before the first recipe
  after ./recipe.groovy, it would be an argument of that recipe
  run: cook --batch-approve ./recipe.groovy
```

```text
cook: target ../shared/settings.toml is outside the kitchen
  declared writes must stay inside the selected kitchen, including symlink resolution
  edit ./recipe.groovy to target a path inside the kitchen
```

```text
cook: discard: cook.lock lists no recipe io.github.lmarqs.cookbook:agents#connect; nothing was written
  discard removes only what cook.lock records for a recipe
  check the recipe's name in cook.lock
```

Do not suggest discard as a way to restore earlier content: discard removes what a recipe owns, whereas earlier
content comes from the repository's history.

When approval needs a caller's decision, name the choices: run interactively to review and answer the prompt, or
explicitly preapprove with `--batch-approve` before the operands. Neither a noninteractive terminal nor the presence of
existing content authorizes writes. For example:

```text
cook: approval required; nothing was written
  the terminal is noninteractive and --batch-approve was not given
  run interactively to review the diff, or run: cook --batch-approve ./recipe.groovy
```

Keep normal diagnostics focused on information the caller can act on, rather than internal type names or paths inside
the package. When a target write fails, name the file that failed, state that the files the batch already wrote were
rolled back. Do not claim recovery of side effects outside the declared batch. For example:

```text
cook: cannot write .codex/config.toml: permission denied
  rolled back the files the batch already wrote
```

When a target cannot be written or withdrawn, the first line names it as `cook.lock` records it, relative to the
selected kitchen: `<file> key <path>`, `<file> section <id>`, `<file>` or `<file> link`. Every line of the cause
follows indented two spaces beneath it, so a cause laid out as what, why and next keeps its why and next one level
deeper. For example:

```text
cook: io.github.lmarqs.cookbook:agents:0.0.0#connect: .agents/adapters/claude/settings.json key permissions
  JSON: Expected " at 4
    settings files are strict JSON: remove comments and trailing commas
```

## Output for automation and coding agents

Human prose is for readers; scripts must not treat its wording as a stable data format
([CLI output](cli-standards.md#machine-readable-output)).

Use the same operation names and approval scope in interactive and noninteractive guidance. Display the final diff even
with `--batch-approve`; that flag covers the whole batch. A coding agent reading a message must be able to tell whether
target writes occurred, whether rollback was needed and what information remains for recovery. Do not imply that batch
review sandboxes trusted recipe execution.

Cook writes native configuration that other programs consume. Guidance about a program's prompts, hooks or skill
discovery belongs in the cookbook configuration for that program.

## Generated text in human files

A recipe may declare a section in a shared instruction file, bounded by
[markers](generated-content-standards.md#sections-and-markers). Keep instructions concise, avoid duplicating
surrounding guidance, and link to supporting detail where useful. State conventions using the values that apply to the
repository, so people and programs can understand them directly.

A section may contain conventions, explanations or Cook commands. Manual edits inside the declared section appear in
the next batch diff; unrelated text outside it remains intact.
