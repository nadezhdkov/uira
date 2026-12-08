# 0007: One worktree and one pull request per task

Status: accepted.

## Context

Uira starts as a design and becomes a compiler. The main checkout must always be a state that is documented and passes its
tests. Harpia solved this with one worktree and one pull request per phase (its decision 0002).

## Decision

Each task of a milestone gets a git worktree `../uira-<slug>` on a branch `<type>/<slug>` and reaches `main` through a pull
request that the owner merges. A task that depends on an open pull request is stacked on its branch. After the merge the
worktree and the branch are removed. The routine is in [workflow](../development/workflow.md).

## Alternatives

Commits straight to `main` while there is no code: simpler, but design decisions need review as much as code does, and the
habit would have to be rebuilt when the compiler starts.

## Consequences

`main` is always readable and passing; several tasks can be in review at once; every decision has a pull request that
records why.
