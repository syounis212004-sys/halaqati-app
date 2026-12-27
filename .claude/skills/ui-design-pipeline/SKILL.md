---
name: ui-design-pipeline
description: Unified end-to-end UI design pipeline (consolidated from ui-master and 14 Universal UI Skills v2 stage modules). Orchestrates Brief -> Surface/Mode -> Design Read -> Reference Analysis -> Design Dials -> Tokens -> Composition -> Implementation -> Motion -> Responsive -> Accessibility -> Visual QA -> Visual Critic -> Pre-Flight. Repo design systems (such as HalaqatiTheme / Cairo / RTL / M3) always take precedence over generic web rules.
---

# UI Design Pipeline (Unified Orchestrator)

This skill consolidates `ui-master` and 14 single-file Universal UI Skills v2 modules into one progressive-disclosure skill with **zero missing dependencies** and **repo-truth precedence**.

## Repository Precedence (Important for Halaqati Android)
- On `halaqati-app` (`source/`, Kotlin + Jetpack Compose + Material 3), **existing repo truth always overrides generic web rules**:
  - Use `HalaqatiTheme`, `CairoTypography`, `HalaqatiPalette`, `LocalHalaqatiSpacing`, RTL layout, and 48dp minimum touch targets.
  - Pair with existing installed skills: `.claude/skills/android-design/SKILL.md`, `.claude/skills/mobile-android-design/SKILL.md`, `.claude/skills/ui-ux-pro-max/SKILL.md`, `.claude/skills/halaqati-motion-guidance/SKILL.md`, `.claude/skills/wnb-compose-animation/SKILL.md`, and `.agents/skills/emil-design-eng/SKILL.md`.
  - **Harmonized rule on pills & icon backgrounds:** Avoid decorative pill spam and unnecessary tinted icon boxes on **web marketing/landing pages**. Inside **native Android Compose operational apps** (like Halaqati), approved status badges, filter chips, duty pills, and ringed header icons are permitted when defined by the repo's design system.

## Dependency Map (Fixes `ui-master` Missing References)
The original `ui-master` referenced 7 skills that are **not installed** in this repository (`ui-assets`, `ui-cinematic-motion`, `ui-flutter`, `ui-media-composition`, `ui-react`, `ui-scroll-storytelling`, `ui-web`). Use these verified local mappings instead:

| Pipeline Stage | Local Reference / Skill |
| :--- | :--- |
| Creative Direction / Design Read | `references/stages/ui-creative-director.md` |
| Reference Analysis | `references/stages/ui-reference-first.md` |
| Design Direction | `references/stages/ui-design-direction.md` |
| Design Dials (1-10 tuning) | `references/stages/ui-design-dials.md` |
| Persistent Design Memory / Tokens | `references/stages/ui-design-memory.md` |
| Composition & Layout Systems | `references/stages/ui-composition-engine.md` |
| Components & Design System | `references/stages/ui-components-design-system.md` |
| Responsive Layout | `references/stages/ui-layout-responsive.md` |
| Mobile-Specific UI | `references/stages/ui-mobile.md` + `android-design` / `mobile-android-design` |
| Android/Compose Implementation *(replaces missing `ui-flutter`/`ui-web`/`ui-react`)* | `android-design`, `mobile-android-design`, `frontend-ui-engineering` |
| Motion & Animation *(replaces missing `ui-cinematic-motion`)* | `references/stages/ui-motion.md` + `.agents/skills/animate/SKILL.md` + `.agents/skills/review-animations/SKILL.md` + `halaqati-motion-guidance` |
| Accessibility | `references/stages/ui-accessibility.md` + `frontend-ui-engineering/references/accessibility-checklist.md` |
| Visual QA & Worst-Case Testing | `references/stages/ui-visual-qa.md` + `.agents/skills/break-ui/SKILL.md` + `.agents/skills/fix-layout-shift/SKILL.md` |
| Visual Critic Loop (Score >= 8) | `references/stages/ui-visual-critic.md` |
| Final Binary Pre-Flight Gate | `references/stages/ui-preflight.md` |
| Anti-Slop Audit & Patterns | `.claude/skills/anti-slop-ui/SKILL.md` |
| Optional Web-Only Media/Scroll *(previously missing `ui-assets`, `ui-media-composition`, `ui-scroll-storytelling`)* | Handle inline only for web landing pages; **skip** for native Android operational screens. |

## Core Pipeline Sequence
1. **Brief & Visitor Mode:** Classify surface (`Persuade` | `Operate` | `Read` | `Experience`). Match density and controls to mode.
2. **Ground in Repo Truth:** Inspect theme, tokens, navigation, and screenshots before designing.
3. **Design Read & Reference Analysis:** Load `ui-creative-director.md` and `ui-reference-first.md`.
4. **Dials, Tokens & Composition:** Load `ui-design-dials.md`, `ui-design-memory.md`, `ui-composition-engine.md`, and `ui-components-design-system.md`.
5. **Implementation:** Follow platform rules (`ui-mobile.md` + `android-design` for Android Compose; `frontend-ui-engineering` for web).
6. **Motion, Responsive & Accessibility:** Verify reduced-motion support, RTL mirroring, scalable fonts, and 48dp touch targets.
7. **Adversarial Critic & QA Loop:** Run `ui-visual-qa.md` + `ui-visual-critic.md` (target >= 8/10) and `anti-slop-ui`.
8. **Binary Pre-Flight:** Confirm every applicable gate in `ui-preflight.md` passes before shipping.

## Preserved Source Archive
Original verbatim text of all 15 consolidated modules is preserved under `references/stages/` (including `references/stages/ui-master.md` for reference).
