# Repository workflows

This guide describes the active workflows. The linked YAML files define the
exact event filters, permissions and job conditions.

| Workflow | Responsibility |
|---|---|
| [Repository checks](workflows/repository-checks.yml) | Local documentation targets and offline tooling regression tests on relevant pushes and pull requests |
| [CI Build](workflows/ci.yml) | Integration builds and prereleases for `dev`, with a manual dispatch option |

Repository checks use read-only permissions and no signing credentials. Their
success validates repository maintenance, not an Android build or a device run.
