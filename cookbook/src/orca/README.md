Orca runs coding agents in Git worktrees it creates, and reads `orca.yaml` at the repository's root for the commands
that make a new worktree ready and clean one up before it goes. Because Orca runs them, one setup serves every agent it
launches, whether or not that agent has worktree hooks of its own. To have Orca run the team's setup and teardown
scripts, cook `#worktrees`, whose help says what it writes and which worktrees it covers.
