# How we work

Each task of a milestone (`CHARTER.md`, section 5) is one pull request, built in its own git worktree so that `main`
stays clean.

```text
idea ──▶ branch + worktree ──▶ write + test ──▶ make roundtrip ──▶ pull request ──▶ review ──▶ merge
```

## Day to day

**Start something new.** From the main checkout, create a sibling worktree on a new branch:

```sh
git worktree add ../uira-<slug> -b <type>/<slug> main
```

Branch names are `<type>/<slug>`: `feat/stubs`, `fix/err-retype`, `docs/project-docs`. Work only inside the worktree.

**Commit.** [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `docs:`, `test:`,
`refactor:`, `chore:`. The title says what changed for the language or the design.

**Check before the pull request.** `make roundtrip` and `make syntax` (they need a Java 21 JDK and a JDK 25; `make help` lists the other tasks).

**Open the pull request** against `main` (or against the branch it depends on, when stacked) using the template.

**After the merge,** update `main` and remove the worktree and the branch:

```sh
git pull --ff-only
git worktree remove ../uira-<slug>
git branch -d <type>/<slug>
```

Never delete a worktree with uncommitted or unpushed work.

## Decisions

A decision that shapes the language or the ABI is a short record in `docs/decisions/` (context, decision, alternatives,
consequences), numbered in order, with a status: `proposed`, `provisional`, `accepted` or `superseded`. Provisional means
a fixture or milestone must still confirm it. The design discussion between Claude and Codex is kept as it happened in
`rounds/` and is never edited afterwards.

## Rules

- `main` only changes through merged pull requests; the owner merges.
- A change to the language or the ABI comes with tests (or fixtures), an update to the docs and a changelog entry.
- Error messages are part of the product: a code, a precise location and a `help` that says what to do.
- Documents say what is decided, proposed or not done. No performance claims without benchmarks.
- Everything in the repository is in English.

## Versions

[Semantic Versioning](https://semver.org/). While the language is being designed the version is `0.0.x`; each step has a
file in `changelog/` (copy `changelog/template.md`).
