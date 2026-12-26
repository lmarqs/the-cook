# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with its command below, from the repository root: the paths in it are relative to that root. Further arguments, such as `--model <model>`, go at its end.

A command with `--permission-mode` needs Claude Code 2.1.302 or later.

Codex reads `.codex/`, the base run's rules and settings included, only in a project the person trusts. `--sandbox` or `-s` at the end of a command replaces the sandbox the run sets. The commands were tested with codex-cli 0.171.0.

- attended (base): approvals and contain are left to each person.
  - Sets left to each person's mode: git-publish, packages, edit.
  - Claude: `claude`
  - Codex: `codex`
  - Codex does not enforce these Claude rules: deny `Bash(git push * --force*)`; allow `mcp__github__*`.
- worker: every choice is set.
  - Claude: `claude --permission-mode dontAsk --settings .agents/runs/worker/claude/settings.json`
  - Codex: `codex -c approval_policy=never -c sandbox_mode=danger-full-access`
  - Warning: Codex does not enforce this run's own decisions: deny `gh`; allow `git push`, `npm install`. Of this policy, Codex applies only the base run's rules, in a trusted project, and they decide every command they name, narrower ones included, whatever this run says.
  - Codex does not enforce these Claude rules: deny `Bash(git push * --force*)`, `mcp__github__*`; allow `Edit`, `Write`.
  - Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.
