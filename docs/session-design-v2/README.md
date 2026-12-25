# حلقاتي — تصميم الجلسة، مراجعة قبل التنفيذ
**Status: design-only / awaiting owner acceptance.** Audited exact branch head `8c4b2ad788251fb9dee583d9ad021fd1ddd38491` (draft PR #138). All names and values in PNGs are fictional examples, not loaded student data. These are offline programmatic concept renders, NOT Android emulator captures and NOT a production UI update.

## المعاينات
| Screen | PNG |
|---|---|
| سجل الطلاب | [01](previews/01-roster.png) |
| الرأس المطوي | [02](previews/02-roster-collapsed.png) |
| المقرر | [03](previews/03-student-duty.png) |
| تعديل المقرر | [04](previews/04-picker.png) |
| التسميع | [05](previews/05-recitation.png) |
| الاعتماد | [06](previews/06-review.png) |
| بقية إجراءات الطالب | [07](previews/07-student-actions.png) |
| مكتبة الأيقونات | [08](previews/08-icons.png) |
| السجل الفاتح | [09](previews/09-roster-light.png) |
| تقييم الدرس | [10](previews/10-education.png) |
| تقييم التلاوة | [11](previews/11-tilawah.png) |

390×844 logical dimensions, 780×1688 PNG. Dark roster shows 8 full sample cards; collapsed 9, light 8. Student name/secondary status is the hit area for opening a dedicated student workspace; attendance buttons are distinct 48×48 dp targets. Preserve uploaded photos if available; duotone fallback only. Header shrinks with nested scroll; search reappears with expansion or explicit search, no main bottom navigation in session. Footer is session actions only. No automatic attendance on opening; no swipe required. The existing close/reopen confirmations and authority are unchanged.
 
## Brainstorming decision and scope
Owner approved compact independent cards, permanently visible attendance actions, Cairo, collapsible header and full-screen step flow. Compared (1) dense expandable roster (rejected: folds into scrolling and truncates names), (2) single standalone student route with steps (chosen: local state stays scoped and all actions accessible), (3) separate full-screen route for each tiny action (rejected: unnecessary back-stack and slower attendance). Screens are a visual spike for approval; no Kotlin edits. Actual mushaf stays native, same page/geometry/font and tools; no fabricated Quran page is included. This is not a new scoring policy.
 
## Visual system and references
- [Material 3 app bars](https://m3.material.io/components/app-bars/) and [Compose scroll behavior](https://developer.android.com/develop/ui/compose/components/app-bars): small bar, nested scroll, predictable pinned toolbar; use exitUntilCollapsed when summary/search expands. [Material icon buttons source](https://android.googlesource.com/platform/frameworks/support/+/55f0b8ae05dca152aa4f2de6d462b2e2179ab122/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt): 48dp target.
- [Material Symbols](https://developers.google.com/fonts/docs/material_symbols): Rounded for functional icons, original SVGs pinned to [10ecc147](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/web), Apache-2.0. [Phosphor](https://phosphoricons.com): original duotone user-circle from [2b75f3a](https://github.com/phosphor-icons/core/tree/2b75f3ad12b420c9504ef05df8d2564a28f8500e/assets/duotone), MIT. Licenses in assets. No image generation, no custom glyph paths. Only tint/sizing changes at render time. Use native VectorDrawable/ImageVector in future implementation, not web dependencies.
- [ClassDojo attendance](https://help.classdojo.com/hc/en-us/articles/203969355-How-to-Take-Attendance): quick per-student state and visible semantic status. Do not import ClassDojo's bulk attendance, rollover policy, or layout.
- [Google Classroom student grading](https://support.google.com/edu/classroom/answer/6020294?co=GENIE.Platform%3DAndroid&hl=en) and [gradebook](https://support.google.com/edu/classroom/answer/9199710?hl=en): separate list, individual evaluation, explicit commit; no copying proprietary visuals or adding classroom features.
- UI UX Pro Max local search: design-system `education attendance mobile dashboard` (density 8/motion 3), Arabic RTL typography and compact Jetpack Compose list search. Applied Minimalism/Swiss functional hierarchy, restrained teal, high density, reduced motion, semantic colors; rejected Latin Fira pairing and marketing hero because this is an Arabic operational app. Preserved actual bundled Cairo variable font (font scan confirmed family; source `source/app/src/main/res/font/cairo.ttf`); all interface labels Cairo, leave Quran font unchanged. Material rounded action symbols and Phosphor two-layer fallback replace plastic 3D imagery.
- Dark bg #101916, surface #1b2924, text #eff7f2, muted #aebeb5, primary #8ad4b3, warning #e3c88b, red #f3a7a5; light bg #f4f6f2, surface white, text #18362b, muted #4e665a, primary #186749, red #a53538. Gold accents only smart plan. 4/8 grid, 13dp card radius, 14–16sp student label with wrapping as needed, 12sp status, 24dp symbols with 48dp target. Production must use semantic tokens, not hardcoded per-screen.
- Forward/back motion 200–240ms small RTL mirrored translation+fade, progress line animates alongside steps, no motion if disabled. Commit explicit. Keep filters and LazyListState when returning. Steps are UI progress, not academic progress. No modern motion dependency needed.

## Reproduce
From this directory: `python -m pip install Pillow CairoSVG` (Pillow must include RAQM), then `python render.py`. Font comes directly from current app resource. `fetch_assets.py` records original source revisions and can regenerate SVGs/licenses. Static screens cannot prove touch, animations, responsiveness, TalkBack, actual Compose rendering or persistence. These must be checked on Android after approval. 
