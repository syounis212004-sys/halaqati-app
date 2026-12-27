---
name: anti-slop-ui
description: Unified Anti-Slop UI design, review, audit, and linting skill (consolidated from 9 overlapping anti-slop skills including anti-ai-slop-ui, anti-slop, design-anti-slop, design-slop, frontend-craft, no-slop-design, no-slop-ui, ui-anti-slop, and ui-anti-slop-codex). Prevents generic AI-generated UI while strictly respecting existing repository design systems (such as HalaqatiTheme, Cairo, RTL, Material 3).
---

# Anti-Slop UI (Unified Canonical Skill)

This skill consolidates 9 overlapping anti-slop repositories into **one canonical, zero-loss, deduplicated skill** with clean progressive disclosure and **zero broken links**.

## When to Use
- Designing, building, auditing, refactoring, or reviewing any UI surface (Android Compose screens, web apps, dashboards, landing pages, forms, tables, onboarding flows).
- Removing generic "AI slop" patterns (convergent purple/indigo gradients, nested card soup, empty marketing copy, fake metrics, inconsistent tokens, missing states, broken RTL/mobile layouts).
- Locking a **Visual Contract** before editing UI code (especially in Codex, Claude Code, Gemini, and ChatGPT).

## Workflow (Repo Truth First)
1. **Inspect Repo Design Truth:** Read existing theme, tokens, components, and `DESIGN.md` (if present). In `halaqati-app`, `HalaqatiTheme`, `CairoTypography`, `HalaqatiPalette`, RTL mirroring, and 48dp touch targets are mandatory.
2. **Classify Surface & Lock a Visual Contract:**
   ```md
   Visual Contract
   - Surface: (landing | app | dashboard | admin | mobile | docs | editor)
   - User job:
   - Design source: (existing repo UI | DESIGN.md | user reference | inferred family)
   - Density:
   - Layout & CRUD mode: (inline | modal | drawer | dedicated page)
   - Required states: (loading | empty | error | offline | stale | populated)
   - Forbidden tells (specific to this surface):
   - Verification plan:
   ```
3. **Audit Against Anti-Slop Tells & Craft Floor:**
   - **Visual & Color:** Avoid unrequested purple/neon gradients, poor contrast, decorative glass blur, or inconsistent icon families.
   - **Structure & Density:** Eliminate nested card-inside-card clutter, oversized empty hero spacing in operational tools, and persistent create forms beside scanning tables.
   - **Copy & Data:** Replace vague hype copy and fake metrics with real domain states and clear empty/error/offline messaging.
   - **States & Edge Cases:** Always handle empty, loading, error, long Arabic/Latin text, large font scale, and RTL/LTR directionality.
4. **Verify Visually:** Pair with `.claude/skills/ui-design-pipeline/SKILL.md`, `.agents/skills/break-ui/SKILL.md`, `.agents/skills/fix-layout-shift/SKILL.md`, and `.agents/skills/review-animations/SKILL.md`.

## Progressive Reference Map (All Unique Content Preserved)

### Core Codex & Operational Protocols (`ui-anti-slop-codex`)
- `references/ui-anti-slop-codex/references/design-md-protocol.md`
- `references/ui-anti-slop-codex/references/surface-contracts.md`
- `references/ui-anti-slop-codex/references/reference-families.md`
- `references/ui-anti-slop-codex/references/codex-verification.md`

### Research-Backed Audit, Craft & Unslop (`anti-slop`)
- `references/anti-slop/workflows/` (`create.md`, `audit.md`, `refine.md`)
- `references/anti-slop/references/` (`core-contract.md`, `rubric.md`, `slop-patterns.md`, `tells.md`, `findings.md`, `craft.md`, `details.md`, `color.md`, `typography.md`, `layout.md`, `components.md`, `accessibility.md`, `interaction.md`, `design-systems.md`, `design-principles.md`, `striking-or-odd.md`, `values.md`)
- `references/anti-slop/references/unslop/` (`method.md`, `signs.md`, `tokens.md`, `effects.md`, `visuals.md`)
- `references/anti-slop/examples/` (`audit-report.md`, `create-briefs.md`, `refine-targeted.md`, `no-op.md`)

### Checklists, Rubrics & Templates (`anti-ai-slop-ui`)
- `references/anti-ai-slop-ui/checklists/` (`ui_review_checklist.md`, `dashboard_checklist.md`, `landing_page_checklist.md`, `accessibility_basics.md`)
- `references/anti-ai-slop-ui/rubrics/` (`ai_slop_score.md`, `distinctiveness_score.md`, `implementation_readiness_score.md`)
- `references/anti-ai-slop-ui/templates/` (`design_brief_template.md`, `design_tokens_template.json`, `ui_generation_output.md`, `ui_review_output.md`)
- `references/anti-ai-slop-ui/references/` (`anti_slop_patterns.md`, `layout_patterns.md`, `motion_rules.md`, `typography_guidance.md`, `visual_directions.md`)
- `references/anti-ai-slop-ui/examples/` (`bad_to_good_dashboard.md`, `bad_to_good_landing.md`, `native_macos_utility_example.md`, `prompt_examples.md`)

### Additional Consolidated Pattern Libraries
- `references/no-slop-design/references/` (47 senior product-design reference sheets across web & mobile)
- `references/no-slop-ui/` (banned patterns, colour palettes, stack recipes, before/after examples)
- `references/design-anti-slop/` (conceptual/structural/visual patterns + pre-gen/post-gen/polish workflows)
- `references/design-slop/references/` (`slop-patterns.md`, `before-after-examples.md`)
- `references/frontend-craft/references/` (`slop-tells.md`, `craft-checklist.md`, `design-foundations.md`)
- `references/sources/` (verbatim original `SKILL.md` files from all 9 consolidated skills)

### Scripts (Optional Local Helpers)
- `scripts/anti-ai-slop-ui__ui_lint.py` - static UI anti-slop linter (Python 3)
- `scripts/no-slop-ui__validate_skill_repo.py` - skill validation helper
- `scripts/design-slop__validate.sh` / `scripts/design-slop__build_skill.py` - upstream validation/packaging helpers

### Licenses
Preserved under `licenses/` (MIT licenses from upstream authors).
