# Halaqati Android — Gemini / Antigravity Discovery Guide

Repository: `syounis212004-sys/halaqati-app` (editable native Android source is `source/`: Kotlin, Jetpack Compose, Material 3, Room, Supabase).

1. **Follow [`AGENTS.md`](AGENTS.md) first** — mandatory rules (Graphify query-first before source searches, Ponytail & TDD workflow, token budget, Arabic/RTL preservation, and Git/Supabase safeguards) apply verbatim.
2. **Use [`SKILLS_INDEX.md`](SKILLS_INDEX.md) as the single source of truth** to discover and load skills progressively (read only the matching `SKILL.md`, not all references at once):
   - Core workflow & engineering: `.agents/skills/{ecc,antigravity-mastery,to-spec,to-tickets,implement-spec,diagnosing-bugs,writing-for-agents,grill-me,improve-codebase-architecture}/`
   - UI anti-slop & design pipeline: `.agents/skills/anti-slop-ui/` and `.agents/skills/ui-design-pipeline/` (canonical links to `.claude/skills/`)
   - Motion & UI craft: `.agents/skills/{emil-design-eng,animate,review-animations,break-ui,fix-layout-shift,learn-taste}/`
   - Project-specific & knowledge: `.agents/skills/halaqati-app-development/` and `.agents/skills/graphify/`
3. **Never modify** `source/`, Supabase schema/data, `.github/workflows/`, or the 49 hash-verified vendored skills in `.claude/skills/` during skills/documentation tasks.
4. Reply to the user in Arabic unless asked otherwise.
