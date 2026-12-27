---
name: ecc
description: Default Everything Claude Code (ECC) engineering workflow from affaan-m/ECC (v2.2.3). Use by default for feature implementation, bug fixes, refactoring, planning, testing, security checks, and code reviews. Enforces research-first reuse, plan-first execution, immutability/KISS/DRY/YAGNI, TDD (RED-GREEN-REFACTOR), verification loops, security-first coding, and structured code review.
---
# ECC — Default Engineering Workflow (`affaan-m/ECC` v2.2.3)

Use this skill **by default** on engineering tasks alongside project-specific rules (project rules like `AGENTS.md` and `halaqati-app-development` take precedence when more specific).

## 0. Research & Reuse First
- Search existing code in the repository first (use Graphify when `graphify-out/` exists, then targeted reads).
- Before building net-new utilities or patterns, check primary docs, package registries, or proven open-source implementations (`gh search repos` / `gh search code`).

## 1. Plan First
- For non-trivial changes, outline the plan, dependencies, invariants, risks, and verification steps before editing code.
- Break large work into small, independent phases/tickets.

## 2. Core Coding Standards
- **Immutability (CRITICAL):** Prefer creating new objects/copies over mutating existing state in place.
- **KISS / DRY / YAGNI:** Keep changes minimal, clear, and scoped to the request. Avoid speculative abstractions before the second caller (keep deliberate architectural boundaries like repository interfaces).
- **Root-Cause Fixes:** Fix the underlying cause, not symptoms or tests (unless a test assertion is demonstrably wrong).

## 3. TDD & Verification Loop
1. Write or update a failing test first when feasible (**RED**).
2. Implement the minimal change to pass (**GREEN**).
3. Refactor cleanly while keeping tests green (**IMPROVE**).
4. Target **80%+ coverage** for changed logic across unit, integration, and critical E2E flows.
5. Run exact project verification commands (build/lint/test/typecheck) and inspect outputs before reporting done.

## 4. Security & Safety Defaults
- Never commit secrets, expose tokens, bypass RLS/auth/permissions, or run destructive commands without explicit authorization.
- Validate inputs at trust boundaries and preserve tenant/account isolation.

## 5. Self-Review Before Finishing
- Review the diff for `CRITICAL` / `HIGH` bugs, edge cases, unused code, and accidental scope drift.
- Use Conventional Commits format when committing, and report only verified changes, checks run, and remaining limitations.

## Full Installed ECC Plugin (Local Machine)
When running in this environment, the full native ECC 2.2.3 plugin is installed at `~/.gemini/config/plugins/ecc/` with:
- **122 rules** (`rules/`), **54 skills** (`skills/`), **99 workflows** (`~/.gemini/config/workflows/`),
- **Hooks** (`hooks.json`, `ECC_HOOK_PROFILE=minimal`), and **Shared Memory MCP** (`mcp_config.json`).