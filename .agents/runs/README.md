# Runs

Written by io.github.lmarqs.cookbook:agents#connect from .agents/permission/policy.yaml; cook it again to update it.
Start a run with `.agents/bin/launch <run> <claude|codex|antigravity> [arguments...]`; `--print` shows the command.

Plain `agy` does not auto-load `.agents/adapters/antigravity/settings.json`; start Antigravity through `.agents/bin/launch <run> antigravity` so the policy applies.

- attended (base): approvals and contain are left to each person.
