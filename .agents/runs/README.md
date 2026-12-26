# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with its command below, from the repository root: the paths in it are relative to that root. Further arguments, such as `--model <model>`, go at its end.

A command with `--permission-mode` needs Claude Code 2.1.302 or later.

Codex reads `.codex/`, the base run's rules and settings included, only in a project the person trusts. `--sandbox` or `-s` at the end of a command replaces the sandbox the run sets. The commands were tested with codex-cli 0.171.0.

Plain `agy` does not load `.agents/adapters/antigravity/settings.json`: start Antigravity with a command below, the base run included, so the policy applies. `--settings` needs Antigravity CLI 1.5.22 or later.

- attended (base): approvals and contain are left to each person.
  - Claude: `claude`
  - Codex: `codex`
  - Antigravity: `agy --settings .agents/adapters/antigravity/settings.json`
