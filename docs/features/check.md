---
description: Explains what check compares, what it reports and what its exit status tells a CI step.
audience: Whoever runs check in CI or before a commit
---
# Check

`cook check` answers whether the kitchen matches `cook.lock`, and writes nothing. Someone can change a recipe's input,
such as a policy file, and commit without cooking, so the committed files no longer follow from the lock. A CI step or a
pre-commit hook that runs check fails on that commit, with the command that fixes it.
[0031](../adrs/0031-drift-check.md) gives the reasons.

## What check compares

Check cooks each named recipe, or every recipe the lock lists, again from the source and arguments the lock records, as
[replicate](replicate.md) does. The step names no version and no argument, so it stays as it is when a recipe is
upgraded or cooked with other arguments. Each recipe is written as its [lock name](cli.md#lock-names).

```sh
cook check
cook check io.github.lmarqs.cookbook:agents#connect
```

Check shows no `Confirm` texts and asks nothing, because it never writes; it takes `-C` and no batch option.

## What check reports

When nothing would change, check prints `Already cooked.` and exits 0. Otherwise it prints each `Changed source`
notice, the diff and a `Would create`, `Would update`, `Would delete` or `Would replace` line per path, and exits 1 with
this diagnostic on stderr, naming the `-C` directory and the recipes it was given:

```text
cook: check: 2 files differ from what cook.lock records; nothing was written
  check cooks each recipe again from the source and arguments cook.lock records
  run cook replicate, review the diff and commit it
```

A check that could not run exits 2, so a CI step tells it from a kitchen that differs; see
[exit status](cli.md#exit-status).

## In a fresh clone

Output a clone does not commit, such as `.beads/config.yaml` with `--share=clone`, is absent from a fresh clone, so
check reports it there; a CI step names the recipes whose output is committed.
