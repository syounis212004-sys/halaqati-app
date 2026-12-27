---
name: antigravity-mastery
description: Master workflow and architecture playbook for Google Antigravity + Gemini 4 Neon (inspired by the ATLAS full-stack agent course). Use when designing agentic workflows, optimizing model routing, writing lean AGENTS.md files, structuring modular skills, running /swarm parallel workers, adding gemini-decision scoring filters, enforcing hooks.json safety locks, or orchestrating cross-model reviews.
---
# Antigravity Mastery Playbook

## 1. Core Harness Mindset
- Treat the model as the chef and **Antigravity** as the full kitchen: always wire filesystem access, terminal verification, browser auditing, MCP servers, and multimodal APIs instead of relying on single-turn chat prompts.
- Connect via official Antigravity (`agy`) CLI (or inside T3 Code via `Settings → Providers → Antigravity`) to stay 100% Google ToS compliant.

## 2. Model Routing & Thinking Levels
| Task | Model / Mode | Thinking Effort | Rationale |
| :--- | :--- | :--- | :--- |
| Architecture, planning, complex brainstorming | `Gemini 4 Neon` | `High` | Deep reasoning without burning quota excessively |
| 99% of daily coding, editing, writing | `Gemini 4 Neon` | `Medium` | Fast, reliable, and sufficient for execution |
| Quota stretching / high-volume small edits | `Orchestrator (Neon)` | Auto-split | Neon handles planning & hard calls; delegates reads/searches/basic edits to `Gemini 4 Hydrogen` |
| Mature, SOP-driven repetitive tasks | `Gemini 4 Hydrogen` | `Low` / `Medium` | Maximum speed once specs & SOPs are locked |
| Bulk triage, filtering, scoring (100s–10,000s rows) | `gemini-decision-1` / `gemini-decision-2` API | 0 output tokens | Sub-second calibrated `0–100%` scores at `$0.00` output cost |
| High-taste UI/UX design | `Claude Opus 5.5` (cross-harness delegation) | `Medium` / `High` | Superior visual taste paired with motion/UI craft skills |
| Plan & final-output cold-eyes review | `Claude Fable 5.2` (cross-harness review) | `High` | Cross-lab second opinion catches blind spots and visual/copy bugs |

**Cross-Model Rule:** Always have a model from a different lab review major plans or final deliverables before shipping.

## 3. Lean `AGENTS.md` + Progressive Skills Architecture
- **Keep `AGENTS.md` under 50–60 lines.** Never dump long prompts or procedures into `AGENTS.md` (it bloats context, degrades reasoning, and raises cost every turn).
- Include ONLY 4 sections in `AGENTS.md`:
  1. **Architecture & Separation of Concerns** (where folders/modules live).
  2. **Verification Commands** (exact test/build/lint commands).
  3. **Model & Skill Routing** (which model/skill handles each job).
  4. **Non-Negotiable Safety Rules** (hard guardrails that must never be bypassed).
- Put all detailed procedures into focused, single-phase skills inside `.agents/skills/<name>/SKILL.md` so Antigravity loads them progressively on demand.

## 4. Structured Engineering Loop
1. **Grill & Clarify** (`grill-me`): Interview ruthlessly to resolve design ambiguities before writing code.
2. **Spec** (`to-spec`): Synthesize decisions into a crisp specification (`SPEC.md`).
3. **Tickets** (`to-tickets`): Slice into vertical tracer-bullet tickets with explicit dependencies.
4. **Parallel Fan-Out** (`/swarm`): Launch isolated parallel workers for independent deliverables.
5. **Verify & Ratchet**: Run automated checks + visual browser inspection before declaring done.

## 5. High-Speed Filtering with `gemini-decision`
- Whenever a workflow processes large lists (leads, PRs, support tickets, logs, UI quality checks), insert a **Decision Model** gate before calling expensive generative models.
- Feed structured text, JSON, PDF, or screenshots + weighted boolean/score questions; route only top-scoring winners (e.g., `>= 0.85`) to expensive build/generation stages.

## 6. Multimodal & Browser Tooling
- **Studio Stills (`Nano Banana 3`) + Video (`Veo 3.1`):** Lock a generated still as the start-frame into `Veo 3.1` for morph-free 8s reels. Use the 6-part prompt formula: *Camera & Lens → Physical Anchor → Subject → Lighting & Kelvin → Surfaces & Texture → Guardrails (no text/logos/morphing)*.
- **Browser Auditing:** Prefer agent-native lightweight browser CLIs (`ardia browse` when available) or `Firecrawl Local` (`cargo install firecrawl-local`) for clean Markdown extraction and DOM/screenshot audits.

## 7. Hard Safety Locks (`hooks.json`)
- Enforce irreversible boundaries at the harness/hook level (`.agents/hooks.json` `PreToolUse`), not just in prose:
  - **Draft-only outreach:** Block outbound send/DM/SMS transport verbs; export staged drafts + manifest instead.
  - **Zero guessed contacts/data:** Require verbatim `source.url` provenance for extracted contacts or metrics.
  - **Visual verification before shipping:** Inspect live rendered output (0 console errors, 0 layout overlaps).