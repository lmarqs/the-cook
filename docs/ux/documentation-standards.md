---
description: Sets how a documentation page is described, shaped, named and written.
audience: Whoever writes or reviews a documentation page
---
# Documentation pages

People and coding agents act on documentation literally, and contradictory descriptions of commands and approval make it
harder to judge what Cook will change. Documentation gives the intended design and current execution instructions in the
places where readers expect them.

The [map of the docs](../README.md) names the kinds of page under `docs/`, where a fact goes and which page has
authority. The rules below hold for every page, and so do the [voice](message-standards.md#voice) rules for messages.

## Front matter describes the page

Every page under `docs/` opens with front matter that describes it, because a reader, or an agent choosing which files
to load, decides from the top of a file or from one listing over `docs/` whether the page holds what they look for.
The body holds what the page says, and opens with content right after the title.

```markdown
---
description: Explains how discard removes exactly what a recipe owns and keeps everything else in its files.
audience: Whoever stops using a recipe
---
# Discard recipes
```

- `description`, required: one sentence, at most 160 characters, opening with a verb that names the kind, as
  "Records why" for a decision, and unique across pages.
- `audience`, required: who opens the page and when, at most 100 characters.
- `keywords`, optional: a list of search terms the body lacks, such as an error text, a flag or a rejected synonym.

Values are plain text, because GitHub shows front matter as a table: no Markdown, no quotes, and no `: ` or ` #`,
which YAML reads as syntax. The title stays the `# ` heading, so no key repeats it. Status, dates and other fields
that change while the page does not stay out, because a hand-kept field goes stale while it still looks exact. Write
the front matter last, from the body, so a review can judge the body against it; a page whose description cannot be
written is not ready. `./gradlew -p docs check` fails a page whose front matter breaks these rules or whose title does
not follow it. A page's reason sits where its body explains it; ADRs open with their problem, as the
[ADR writing guide](../adrs/README.md#the-problem-comes-first) says. Cookbook units open with the lead of their doc
comment.

ADR facts follow under `## Context`; reference material and examples follow under their own headings, because readers
use the outline to find each kind of information.

## Feature pages

Use these sections where relevant, in this order, so readers find the same kind of information in the same place.
Omit empty sections.

| Section | Content |
| --- | --- |
| Overview | What it is and what it does |
| When to use | Situations it addresses and relevant alternatives |
| Reference | Decided commands, options, inputs, defaults and affected files |
| Examples | Complete invocations with prerequisites, or clearly identified design illustrations |
| Guidelines | Recommended practice and its reason |
| Troubleshooting | Likely symptom, cause and next action |

Do not fill reference tables with undecided exit codes, hook phases, patch formats, metadata schemas or model APIs.
An explanation of the guarantee is sufficient when its concrete representation needs separate design.

## Cookbook units

A recipe documents itself in the `@help`, `@confirm` and `@yield` annotations that open its file; a model in its class
and member doc comments.
A directory README is the artifact's front page. The shape is defined in [cookbook/README.md](../../cookbook/README.md).

A recipe's `@help` describes it by what it provides, consumes and connects to, because a reader composes recipes from
`cook help` without their source. It holds these sections in order, and omits a section that does not apply:

1. **Lead:** what the kitchen gets, in one or two sentences.
2. **API:** the invocations, one per situation; the stable paths, scripts, commands and naming rules the recipe
   publishes.
3. **Consumes:** the tools that run at run time, with the versions written for; what it reads in the draft and what each
   read triggers; other artifacts' paths it names; what the person does by hand first.
4. **Produces:** `Target`, `Part`, `When` and `Kind` (`owned`, `seed` or `link`), closing with `Never touches:`.
5. **Connections:** each contact point and who makes it: Cook, between the recipe's own files; the person, by a
   parameter, for another recipe's or the team's files; the team; or the session. Then the order and the arguments
   that must agree.
6. **Run-time effects:** what the scripts it installs do when run.
7. **Re-cooking:** the arguments to repeat, what cooking a newer version changes, and how conditional parts behave under
   `cook check`.
8. **Traps:** known faults of the versions written for.

What to do after cooking belongs in `@yield`, which `help` prints as "After cooking".
[Recipe texts](../../cookbook/README.md#recipe-texts) gives the content of each section.

## Writing rules for all documentation

- Use present tense for the intended design. In implementation guides, describe what actually runs and identify relevant
  limitations. Keep implementation progress in issues; Git retains earlier text.
- Make each page understandable when reached from search: define a term or link to the
  [glossary](../features/glossary.md) at first use.
- Support claims with accessible evidence. Avoid references to unnamed repositories or private conversations.
  An intended requirement comes from the architecture; implementation claims need implementation evidence.
- Follow an abstract rule with a concrete example when its meaning would otherwise be unclear. Label illustrative
  commands, diffs and output as examples of the intended interaction. Do not present invented output as a real run.
- Use relative links for repository pages, tables when they aid lookup, and language-tagged fenced blocks for commands
  and output. Link where useful in either direction.
- Use Cook or `the-cook` for the program and `cook` for the command, as installed on `PATH`
  ([entry points](cli-standards.md#entry-points)). Use one term per concept.
- Use generic organizations such as `acme` in made-up examples. Recipe operands must still be exact supported paths or
  coordinates, such as `acme:setup:1.0.0#project`; do not invent a cookbook-name lookup scheme.
- Explain program-specific files and settings when they clarify native configuration. Attribute those choices to
  cookbook ingredients and recipes rather than promising Cook contracts for every program. Name the program rather
  than inventing a generic role in its place.
- Keep commands aligned with the [CLI reference](../features/cli.md). Show batch options before operands and recipe
  arguments after their recipe. Document any real prerequisites in current-usage examples.
- Review affected links and index descriptions when changing a page. Retain useful paths; correct contradictory text in
  place.

## Names for Cook's concepts

The [glossary](../features/glossary.md) is the single list of Cook's terms; use its term for each concept, because
two names for one concept read as two concepts. A recipe is evaluated; a batch is reviewed, approved and written.

Words to avoid:

- block, managed block or block ID for a section, its markers or its region
- undo, revert or rollback for discard; rollback names only the recovery from a failed write
- apply or applying for cooking
