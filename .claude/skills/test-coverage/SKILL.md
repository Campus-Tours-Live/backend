---
name: test-coverage
description: Check the current JaCoCo test coverage of this backend (project gate ≥90% and patch coverage ≥80% on changed lines) and report which classes/lines are under-covered. Use when asked about coverage, whether a change will pass the coverage gates, or what tests to add.
argument-hint: "[--skip-run]  (reuse existing target/site/jacoco report instead of re-running ./mvnw verify)"
allowed-tools: Bash(./mvnw:*), Bash(git fetch:*), Bash(git diff:*), Bash(git merge-base:*), Bash(git status:*), Bash(python -m diff_cover:*), Bash(diff-cover:*), Bash(python -m pip install:*), Read, Grep, Glob
---

# Test coverage check

Report current coverage and compare it to the two CI gates. Do **not** edit source or tests
unless the user asks; this skill only measures and reports.

## Gates (from `CLAUDE.md` / `ci.yml`)

- **Project gate:** JaCoCo bundle ≥ **90%** (line, branch, method) on in-scope code (`pom.xml` `<excludes>` applies).
- **Patch gate:** ≥ **80%** coverage on lines changed vs. `origin/main`, via `diff-cover`.

## Steps

1. **Produce the report.** Unless `$ARGUMENTS` contains `--skip-run`, run
   `./mvnw -B verify -Dspotless.check.skip=true` (Testcontainers needs Docker running; if it
   fails because Docker is down, say so and stop). If tests fail, report the failing tests —
   coverage is not trustworthy until they pass. With `--skip-run`, use the existing
   `target/site/jacoco/jacoco.xml` and tell the user its last-modified time.
2. **Project coverage.** Read `target/site/jacoco/jacoco.xml` (or `jacoco.csv` if present) and take
   the report-level `<counter>` totals for `LINE`, `BRANCH`, `METHOD`: coverage = covered / (covered + missed).
   If `verify` failed on the JaCoCo check, quote the violated rule from the Maven output.
3. **Weakest classes.** From the same report, list the 10 classes with the lowest line coverage
   (skip fully covered ones and classes excluded in `pom.xml`). For each give the missed line count.
4. **Patch coverage.** Run:
   ```
   git fetch --no-tags origin +refs/heads/main:refs/remotes/origin/main
   python -m diff_cover.diff_cover_tool target/site/jacoco/jacoco.xml --compare-branch=origin/main --src-roots src/main/java --fail-under=80
   ```
   If `diff-cover` is missing, `python -m pip install --quiet diff-cover` first. If the branch has
   no changes vs. main, say patch coverage is N/A. Capture the uncovered changed lines per file.
5. **Report**, concisely:

   | Metric | Current | Gate | Status |
   | --- | --- | --- | --- |
   | Line / Branch / Method | x% / y% / z% | ≥90% | ✅/❌ |
   | Patch (changed lines) | n% | ≥80% | ✅/❌ |

   Then: the weakest classes, the uncovered changed lines (`file:line`), and 2–4 concrete test
   suggestions (which class/method, which scenario). Link HTML detail at `target/site/jacoco/index.html`.

## Notes

- Run `./mvnw spotless:apply` before a normal `verify` if the format check is not skipped.
- Coverage numbers come only from the report — never estimate.
