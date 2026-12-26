# Glossary

Each term of the layout has one meaning, which every file of this skill uses. Where a harness uses another word for
the same thing, the term lists it under Avoid.

| Term | Meaning | Avoid |
| --- | --- | --- |
| Harness | A program that runs an agent, such as Claude Code, Codex or Antigravity | AI Agent, tool |
| Run | A kind of agent session, declared under `runs` in `policy.yaml`: the sets it allows, asks about or denies, and the choices it makes; in prose, also one session of that kind | Role, profile |
| Set | A named list of entries under `sets` in `policy.yaml`: which commands or tools, never what may happen to them | Group |
| Base run | The run `base` names, from which the shared configuration is generated: Claude loads it in every session, Codex in a trusted project, Antigravity by its command | Default run |
| Overlay | What a run other than the base adds to it for one session: its settings file in `.agents/runs/<run>/<harness>/` and the flags in its command. Codex loads no such file, so there it is the flags alone | Role file |
| Choice | A run's `approvals`, `contain` or `network`; optional, and decided by each person or machine when left out | |
| Transport | Whatever gets a launch into a container or jail and its result back, such as ssh, a jail or egress rules; the kitchen's, never the layout's | |
| Agent | Whatever acts within a run; a word for prose, never a setting | |
| Mode | Whether someone answers a session's questions: attended or unattended; a run's `approvals` names who does | |
| Worker | A session a loop runner starts, usually unattended, through a run such as `worker` | |
| Subagent | A helper with its own prompt that an agent delegates a task to, written once in `.agents/agents/<name>.md` | Custom agent, agent role, agent definition |
| Policy | `.agents/permission/policy.yaml`: what agents may run without asking, what asks, and what never runs | Permissions file |
| Shared directory | A directory under `.agents/` that any harness can use: `skills/`, `hooks/`, `memory/` or `agents/` | |
| Adapter | `.agents/adapters/<harness>/`: one harness's own files, committed | |
| Harness directory | `.claude/` or `.codex/`, which a harness reads at a fixed path | |
| Render | A file or key Cook writes into an adapter from a source in `.agents/`, which the next cook rewrites | Generated file |
| Link | A committed symbolic link in a harness directory that points into a shared directory or an adapter | |
| Personal file | Any file in a harness directory that is not a link; git ignores it | Local file |
| Trap | Something in the repository that looks right and is not, so a run that does the plain thing gets a wrong result. One any task can hit is a gotcha, in `AGENTS.md`; one of working in a single area is in `.agents/memory/`; one of the product is in the documentation | |

Cook's own terms, such as owner, recipe and cooking, are in its glossary,
`docs/features/glossary.md` in the-cook's repository.
