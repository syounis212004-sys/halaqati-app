# Onboarding checkpoint — layered CI and first integration

Run 46233460623 compiled a debug APK of 32,761,173 bytes. Unit testing reported 300 completed, 73 failures with Robolectric MavenArtifactFetcher/HttpURLConnection exceptions. This does not establish that the underlying tests pass. Apply the cached SDK35 runtime approach from RC115, explicit Maven Central endpoint, retained APK before tests, instrumentation compilation and separate screenshot generation even after unit failure; aggregate evidence in a final job. No retry loop for genuine compile/assertion failures, no release signing or production configuration.

The native signed-out pager now connects to the existing AuthScreen with a local presentation-only login/register route and local role selection. Protected auth states remain unchanged. The 19 storyboard chapter data are shared with previews; visual tests attempt 38 PNGs. These are scene studies, not validated real app replicas. The Quran fixture remains withheld pending verified mark tests; no generated Quran text. This is a first integration, not final acceptance: real screen fixtures, actual auth lifecycle tests, richer animation, device/offline measurements, human visual review and committed graph refresh remain pending. Existing theme is reused. No production publishing.


Historical RC115 checkpoint only. Superseded by docs/onboarding/PORT_V29119.md for the active branch.
