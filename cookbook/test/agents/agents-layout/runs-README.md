# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with `.agents/bin/launch <run> <claude|codex|antigravity> [arguments...]`; `--print` shows the command.

- attended (base): approvals and contain are left to each person.
  Sets left to each person's mode: git-publish, packages, edit.
  Codex does not enforce: mcp__github__*, Bash(git push * --force*).
- worker: every choice is set.
  Codex does not enforce: Edit, Write, mcp__github__*.
  Codex limits MCP tools with mcp_servers.<id>.disabled_tools in .agents/adapters/codex/config.toml.
