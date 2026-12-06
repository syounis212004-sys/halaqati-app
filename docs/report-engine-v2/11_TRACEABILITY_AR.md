# تتبع القرارات إلى التنفيذ والاختبارات
كل ID مفصل في 01؛ هذه خريطة مجموعات وليست نتيجة تشغيل. كل ID يحصل acceptance criterion مستقل عند PR.
| IDs | المرحلة | الاختبارات |
|---|---|---|
| R1-01 | P2 | T01,T22 |
| R1-02..06 | P2 | T02,T03,T04,T17 |
| R1-07..09 | P2 | T21,T25 |
| R1-10..14 | P2 | T05,T18 |
| R1-15..17 | P2 | T14 |
| R1-18..19 | P2 | T21 |
| R1-20 | P7 | T20 |
| R1-21..22 | P1,P3 | T06,T08,T16 |
| R1-23..24 | P0–P9 | T25,T26,T16 |
| R2-01..05 | P4,P1 | T06,T12,T22 |
| R2-06..13 | P4 | T12,T21,T28 |
| R2-14..21 | P4,P5 | T05,T10,T11,T17,T18 |
| R2-22..26 | P2,P4 | T04,T21,T28 |
| R2-27..31 | P4,P6 | T12,T16,T27,T28 |
| R2-32..36 | P4 | T05,T12,T16,T18 |
| R2-37..40 | P4 | T14,T26 |
| R2-41..44 | P4 | T12,T14,T26 |
| R2-45..52 | P4,P5 | T10,T11,T16,T23 |
| R3-01..18 | P5 | T10,T11,T19,T24 |
| R3-19..28 | P6 | T09,T13,T24,T27 |
| R3-29..34 | P7 | T16,T20 |
| R3-35..42 | P1,P3 | T06,T07,T08,T16 |
| R3-43..51 | P1,P3,P8 | T07,T09,T15,T26 |
| R3-52..57 | P0–P9 | T16,T20,T24,T26 |
| R3-58..67 | P0–P9 | T01–T29 |
## Bug → gate
REP-01 T01; REP-02/GEM-01 T02/T03/T17; REP-03/GEM-03 T05/T18; REP-04/05/09/10/11/12 T11/T19; REP-06/18 T10; REP-07/19 T05; REP-08/17 T12/T21; REP-13 T06; REP-14/CT-01 T08; REP-15/GEM-02/REP-21 T14/T09; REP-16/20 T13/T09; REP-22 T15; REP-23 P3/P4 module extraction + T26; REP-24 T09/T07; REP-25 T04; GEM-04 T19/T25/T29; GEM-05 T08/T15.
## Open decisions (not approved)
ADR-A canonical snapshot consistency across REST pages and sources; ADR-B historical evidence gaps/membership timestamps; ADR-C attendance denominator/late/excused and relevant session; ADR-D ties/default sort and point attribution; ADR-E libraries and PDF measurement; ADR-F archive schema/retention/auth lease; ADR-G numeric budgets based on benchmark; ADR-H shared computation implementation strategy; ADR-I phase fallback route and range precedence. Owners: engineering prepares evidence; Gemini reviews; owner resolves product tradeoffs.