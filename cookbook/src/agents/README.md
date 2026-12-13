Shared setup for the coding agents in one repository, so project guidance, permissions and skills stay the same
across every agent program the team uses. The artifact also models the programs it drives, Claude Code, Codex and
Antigravity, and ships the `agents-layout` skill, which explains the layout to the people and agents working in it.
One policy names sets of commands and the runs that use them, such as an attended session and an unattended worker;
`#connect` renders it into each program's own settings, an overlay per run, and `.agents/bin/launch`, which starts a
run. The skill's `references/design.md` gives the reason behind each decision of the layout, such as committed links,
optional run choices and one launcher. To set the layout up in a repository, cook `#seed`, whose help says how to go
on.
