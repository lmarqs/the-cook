# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with its command below, from the repository root: the paths in it are relative to that root. Further arguments, such as `--model <model>`, go at its end.

A command with `--permission-mode` needs Claude Code 2.1.302 or later.

Codex reads `.codex/`, the base run's rules and settings included, only in a project the person trusts. `--sandbox` or `-s` at the end of a command replaces the sandbox the run sets. The commands were tested with codex-cli 0.171.0.

No base: plain sessions follow each person's settings; the policy applies only to the commands below.

- attended: approvals and contain are left to the machine.
  - Claude: `claude --settings .agents/runs/attended/claude/settings.json`
  - Codex: `codex`
  - Warning: Codex does not enforce this run's own decisions: ask `gh`; allow `./gradlew`. No rule of this policy applies.
  - Codex does not enforce these Claude rules: ask `mcp__github__*`.
  - Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.
- online: every choice is set.
  - Claude: `claude --permission-mode auto --settings .agents/runs/online/claude/settings.json`
  - Warning: `network` does not reach Claude: the team's `sandbox.network` keys decide what its sandbox reaches.
  - Codex: `codex -c approval_policy=on-request -c approvals_reviewer=auto_review -c sandbox_mode=workspace-write -c sandbox_workspace_write.network_access=true`
  - Warning: Codex does not enforce this run's own decisions: allow `./gradlew`. No rule of this policy applies.
  - Warning: Codex's sandbox with network on reaches a local Docker socket.
- sandboxed: approvals and network are left to the machine.
  - Claude: `claude --settings .agents/runs/sandboxed/claude/settings.json`
  - Codex: `codex -c sandbox_mode=workspace-write`
- open: approvals and contain are left to the machine.
  - Claude: `claude`
  - Codex: `codex`
