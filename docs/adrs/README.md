---
description: Sets what earns a decision record and how one is written and named, and indexes every record.
audience: Whoever writes, changes or looks for a decision record
---
# Architecture decision records

An architecture decision record (ADR) states one decision that shapes the structure of this project and, above all,
why it holds. Each ADR records:

- the problem it answers and the outcome it must achieve;
- the facts it answers;
- the reasons that connect those facts to the decision;
- the alternatives that lose, and why;
- what the project maintains because of it.

The [index](#index) lists every ADR with the question it answers.

## Authority

ADRs explain decisions and their reasons within [Cook architecture](../architecture.md), with the authority the
[map of the docs](../README.md#authority) gives.

No two ADRs contradict each other, and each rule has one owning ADR. A point that applies another ADR's rule is a
one-line link to that ADR, which keeps the contract and its reasons in one place.

## An ADR states what is true now

An ADR describes the intended decision in the present tense, without status labels or a chain of replacements.
Correct contradictory definitions in place and review affected references. Documentation can record an agreed
decision before implementation catches up; descriptions of current behavior must remain accurate, and implementation
progress belongs in issues. Git history holds the earlier versions.

A decision that stops applying is deleted, together with every reference to it. Its number is not reused.

Reasons: a corpus that accumulates superseded records forces every reader to reconstruct the current state from a
chain of partial replacements, and a reader who stops early acts on a decision that no longer holds. A coding agent
that reads the corpus before making a change is that reader on every run.

## The problem comes first

Every ADR's body opens with its problem and outcome, the paragraph under the title, before any fact or decision, so a
reader knows why the subject is on the table and what it must achieve before reading how it is settled
([contributing](../contributing.md#start-from-the-objective)). The paragraph states two things:

- **The problem.** Who has it, and what goes wrong for them or what they need and lack, in at most four sentences.
- **The outcome.** What holds once the problem is solved, stated so that anyone can tell whether it holds, in at most
  two sentences.

Neither names a solution: no mechanism the decision introduces, none of the tool's commands, files or settings; the
title states the decision. One ADR answers one problem; a decision that serves two problems is two ADRs. When the
problem no longer exists, the decision no longer applies, and the ADR is deleted.

Reasons: a decision read without its problem is judged against whatever problem the reader assumes. A decision without
its outcome cannot be confirmed, because nothing says what success looks like. A decision whose problem is gone stays
in force only because nobody asked why it was there.

## Reasons come first

A decision without its reasons cannot be applied to a case it did not foresee, and cannot be changed safely, because
nobody can tell which facts it depends on. So every ADR justifies every point it decides:

- Each numbered point of the Decision serves the outcome the opening states and has at least one reason in Reasons.
- A reason ties a fact from Context, or another ADR, to the point, and states what the decision trades away.
- Context holds the facts and examples that make the problem concrete, and a reader with only this repository and
  public sources can check or follow every one of them: a third-party tool's documented behavior, with the version it
  was checked against; a property of the tool or of the problem itself; or a worked example, named as one, set in a
  made-up organization (`acme`). It holds no conclusions. The problem is understood without it; Context is where a
  reader checks it.
- Context never relies on what the reader cannot see: no counts from a private survey, no cases from repositories,
  people or conversations outside this project. Why: the ADRs are read by people who were not there, and a fact they
  cannot check is only an assertion, while an example they can follow makes the same point and stays true.
- Each rejected alternative is stated at its best before the reason it loses.

An ADR whose Reasons section does not cover every point is incomplete, whatever its Decision says.

## When to write one

Write an ADR for a decision that is hard to reverse or that constrains how other parts are built: the implementation
language, the contract between the tool and its kitchen, the boundaries on declared writes, where ownership
is kept, how releases are trusted.

Do not write an ADR for a feature, a command, a flag, a file field, a task or a plan. Those belong in the
[features](../features/) pages and the [user-experience standards](../ux/). If a proposed ADR reads as a description of
something the tool does, it is not an ADR.

One ADR holds one decision. If its points serve two decisions, it is two ADRs.

### Cook or one artifact

An ADR records a decision about Cook itself or about every recipe: core, infra and the command line; the contract
between Cook and a recipe, a cookbook or the kitchen; and a rule that each recipe follows, such as how recipes connect
to each other's files ([0030](0030-recipe-connections.md)). Undoing it changes Cook, or more than one artifact.

A decision whose undoing changes only one cookbook artifact's recipes, models and docs is that artifact's, however
large it is. It ships in the artifact, with the reasons beside the behavior they explain: the agents artifact keeps its
own in the `agents-layout` skill's `references/design.md`. The artifact's page links an ADR for a rule of Cook's it
applies, and states its own reasons itself.

When a decision starts in one artifact and a second artifact comes to depend on it, it becomes Cook's: it moves to an
ADR, and each artifact's page keeps a link.

Reasons: a reader of `docs/` changes Cook, and an artifact's decision there is one they must read past and cannot act
on. A reader of an artifact has the artifact and not this repository: `cook help` and its skill are what reach them,
so reasons kept here never reach the people who apply them. An artifact also releases on its own; reasons kept outside
it describe whichever version the repository holds, not the one the reader runs.

## Naming

- **File:** `NNNN-<topic>.md`. The number is a permanent identifier, never reused or reassigned; a number missing from
  the index belongs to a deleted decision. The topic names the question the ADR answers, in kebab-case nouns
  (`implementation-language`, `release-trust`), so the file name stays valid when the answer changes and links never
  break.
- **Title:** `# NNNN. <decision>`: one present-tense declarative sentence that states the answer, at most 12 words,
  with no semicolon, no rationale and no "and" joining two decisions. When the decision changes, the title changes
  with it; the file name does not.
- **Links:** other ADRs are linked by file name, `[0011](0011-safety-invariants.md)`.

## Writing rules

- Present tense, no hedges.
- An ADR names interfaces, not internals. Interfaces are what a user, a recipe or another module depends on:
  commands, flags, published artifacts and their names, file formats, and the paths of files Cook reads or writes.
  Internals are how the repository builds those interfaces: class names, build scripts, source paths. An internal
  appears only as a link that gives a fact its source, never as part of the decision.
- Prefer generic mechanism names: the batch, the lock, the kitchen, an ingredient,
  a recipe. Use concrete command, flag, setting, environment-variable, exit-code or file references when necessary
  to explain a decision, its boundary or its evidence, such as `--batch-approve` or `cook.lock` at the repository root.
  Keep detailed usage in the [features](../features/) pages and terminology in the
  [glossary](../features/glossary.md); a concrete reference is not a reason to add an undecided contract.
- Link the [glossary](../features/glossary.md) at the first use of a Cook term in each ADR.
- A third-party product whose behavior a decision depends on is named with the version that behavior was checked
  against. Prior art and rejected tools are named without a version, because nothing depends on their behavior.
  Build tooling (the JDK, jpackage, Groovy, Gradle) is named without a version, because the build files pin
  those versions.
- Organizations appear only as the makers of third-party products whose behavior matters; examples use `acme`.

## Template

```markdown
---
description: Records why <the decision, as a reader picking from a listing needs it>.
audience: Whoever <changes or relies on what the decision governs>
---
# NNNN. <The decision, one present-tense sentence>

<Who has the problem, and what goes wrong for them or what they need and lack. The outcome that holds once it is
solved, stated so anyone can tell whether it holds. No solution.>

## Context

The data and examples that make the problem concrete, each with its source. No conclusions.

## Decision

1. <A point of the decision, present tense.>
2. ...

## Reasons

- **1.** <Why point 1 holds: the fact it answers, what it gains, what it trades.>
- **2, 3.** <One reason may justify several points.>

## Rejected alternatives

### <Alternative>

The alternative at its best, then the reason it loses.

## Consequences

Costs:

- <What becomes harder, or a risk the decision accepts.>

Must be maintained:

- <What the project keeps up because of this decision.>

## Confirmation

- <A concrete review question, or an existing test, CI job or measurement, that shows compliance and that the goal
  holds.>
```

## Index

| ADR | Question | Decision |
| --- | --- | --- |
| [0001](0001-role-of-the-tool.md) | What is the tool's role? | Cook reviews and performs recipe-declared file operations |
| [0002](0002-division-of-work.md) | How are recipe choices separated from batch execution? | Cook separates recipe choices from batch execution |
| [0003](0003-implementation-language.md) | In what language, and as what artifact? | Cook retains its JVM stack |
| [0004](0004-runtime-dependencies.md) | How is the runtime supplied? | Cook packages its Java runtime |
| [0006](0006-repository-contract.md) | What does a repository hold? | Repositories hold trusted recipes separately from Cook, shared through its releases |
| [0007](0007-ownership.md) | What defines the scope of a file change? | Declared targets define changes reviewed against current content |
| [0008](0008-native-configuration.md) | How does Cook edit shared native files? | Declared native-file targets preserve unrelated content |
| [0009](0009-agent-support.md) | How are several agents configured? | Ingredients model each agent's native configuration |
| [0010](0010-dependence-on-the-binary.md) | What depends on the binary being installed? | Native configuration remains usable without Cook |
| [0011](0011-safety-invariants.md) | What do Cook's guarantees cover? | Cook's guarantees cover declared batch operations |
| [0012](0012-write-boundary.md) | What may Cook write? | Cook confines declared batch operations to reviewed targets in the kitchen |
| [0013](0013-organization-content.md) | Where do shared organization choices belong? | Cookbooks carry organization choices separately from Cook |
| [0014](0014-directory-layout.md) | Where does each kind of file live? | Native output and recipe ownership are the only files Cook writes |
| [0016](0016-permission-adoption.md) | How are existing permission changes reviewed? | Existing permission changes receive explicit native-file review |
| [0017](0017-cook-version.md) | Which release runs in a repository? | Cook installs on PATH, and a team pins its release with the tool manager it already uses |
| [0018](0018-conventions.md) | How do conventions remain readable without Cook? | Native instruction text states conventions independently of Cook |
| [0019](0019-action-kinds.md) | What does a batch contain? | Batches contain declared file operations |
| [0020](0020-standing-context.md) | How does Cook configure reusable guidance? | Guidance is native program content |
| [0021](0021-release-trust.md) | What does release verification prove? | Published checksums verify package integrity without proving publisher identity |
| [0022](0022-tool-integration.md) | How is program configuration knowledge supplied? | Ingredients model programs' native configuration |
| [0023](0023-core-and-contracts.md) | How are operation rules separated from external mechanisms? | The core separates operation rules from external mechanisms |
| [0024](0024-ingredients-and-stations.md) | What separates program knowledge from reusable setup choices? | Program models remain distinct from reusable setup choices |
| [0025](0025-recipes.md) | How are setup choices reused? | Trusted Groovy recipes describe reusable file changes |
| [0026](0026-cookbook-trust.md) | What does batch approval establish about cookbook trust? | Cookbook execution requires trust beyond batch approval |
| [0028](0028-place-of-the-tool.md) | What place does the tool take among the people who use it? | Cook supports shared setup without controlling how people work |
| [0029](0029-cookbook-distribution.md) | How are cookbooks released and resolved? | Cookbooks release as versioned jars resolved from the kitchen's repositories |
| [0030](0030-recipe-connections.md) | How does a recipe connect to other recipes' files? | Recipes connect to other recipes' files only through parameters the person names |
| [0031](0031-drift-check.md) | How does a team find committed files that no longer follow from cook.lock? | Check compares the kitchen with what cook.lock records |
| [0032](0032-recipe-updates.md) | When may Cook choose a newer recipe release? | Cook moves a recipe to a newer release on request |
| [0033](0033-existing-files.md) | What does Cook do with a template file that already exists? | Cook never replaces an existing template file without the caller's choice |
