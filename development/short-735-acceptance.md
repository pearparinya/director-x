# DIRECTOR X 7.35 (1351) | Acceptance matrix

Release hold. Test names identify checks to run, not outcomes. Use Actions on the current PR commit only. The following headings were recovered from the owner's 2026-12-11 23:32 UTC development request. Review scope is separate from the V7.5 execution policy. No blanket pass is implied. Each row identifies the implementation inspected and the acceptance check or remaining gap.

## Master Control

| ID | Requirement | Code or test | Verification required |
|---|---|---|---|
| M01 | Development Objective | StudioActivity.socialShortHybrid | Complete creation through production handoff |
| M02 | Permanent Baseline Lock | ShortCatalogIdsTest, CharacterMasterUpgradeTest | Signed historical upgrade and retained bytes |
| M03 | Master Content Category V2.0 | SmartShortStoryTest.allCategoriesAndDurationsHaveValidContinuity | CAT01–24 and duration coverage |
| M04 | Smart Intelligence Core | SocialShortVideo.build, ShortViralStrategy.analyze | I01–30 below |
| M05 | Smart Auto Engine | StudioActivity.socialShortCreate | Real provider, cancellation, offline fallback |
| M06 | Advanced Story Mechanism | ShortIntelligenceV2Test.directionTechniquesAreDistinctAndOperational | 18 techniques and on-screen execution |
| M07 | Viral Story Structure | SocialShortVideo.quality | Hook, progression and payoff across 69 plots |
| M08 | Multi-Character Intelligence | ShortAudioDirector.fromHybrid | Speaker and supporting cast consistency |
| M09 | Master Identity Lock | StudioActivity.socialShortSave, ReferenceSnapshot.copyVerified | Byte equality and rendered identity |
| M10 | Comedy and Punchline Engine | ShortIntelligenceV2Test.comedyKeepsPayoffBeforeLaughter | Delivery and reaction timing |
| M11 | Thai Dialogue Engine | ShortAudioDirector.plan | 69 distinct dialogue sets and natural Thai |
| M12 | Thai Narration Engine | ShortAudioDirector.timeline | Narrator has no lip sync |
| M13 | Smart Sound Effect Engine | ShortAudioDirector.plan | Effect relevance by genre |
| M14 | Audio Timeline and Mixing | ShortAudioDirectorTest | 207 timeline cases plus audible mix |
| M15 | Duration Intelligence | SocialShortVideo.validate | 8/16/32 seconds, 1/2/4 scenes |
| M16 | Cinematic Director Engine | ShortStoryDirection.scene | Camera, hook, reaction, finish |
| M17 | Image Prompt Intelligence | SocialShortVideo.build | Start state and original identity in produced frames |
| M18 | Flow Prompt Intelligence | SocialShortVideo.build | End to start continuity, timing and no extra speech |
| M19 | Caption and Hashtag Intelligence | SocialShortVideo.build | Thai relevance, topic and author tags |
| M20 | Originality Intelligence | SmartShortStoryTest.conceptMatchingRecognizesParaphrasedActions | Repeat avoidance after catalogue exhaustion |
| M21 | Trend and Audience Intelligence | ShortTrend.fetch, ShortViralStrategyTest | Live access, time and comparable cohorts |
| M22 | Smart Random Category | ShortStoryIdeas.resolveWithFeedback | Category distribution and exploration |
| M23 | Adaptive Learning Intelligence | ShortFeedbackRegressionTest | Optional measurements, revisions and selection |
| M24 | Smart Quality Score V2.0 | ShortIntelligenceV2Test.qualityV2BoundedAndRepeatedStoryPenalized | Target 90, inspect below-target fallback |
| M25 | Simplified User Experience | StudioActivity.socialShortMenu, socialShortShow | Two choices, six result actions, nested edits |
| M26 | Real-Time Progress | StudioActivity.socialShortHybrid | Elapsed time, cancellation and stage display |
| M27 | External Production Workflow | StudioActivity.socialShortScenes, socialShortExport | External app handoff, return and actual MP4 |
| M28 | Permanent Regression Protection | StoryJobStatusTest, NavigationUpgradeTest | Prior hotfixes and all related screens |
| M29 | Final Acceptance and Testing | EpisodeExportTest, Studio validation | All acceptance cases and device evidence |
| M30 | Automatic Release Control | .github/workflows/publish-signed-release.yml | Nine green gates, merge, signing and asset verification |

## Intelligence Systems

| ID | Intelligence | Code or test | Verification required |
|---|---|---|---|
| I01 | Audience | ShortViralStrategy.analyze | Same duration and topic with positive reach |
| I02 | Trend | ShortTrend.verified | Article verification does not establish popularity |
| I03 | Hook | ShortStoryDirection.scene | Visible opening within two seconds |
| I04 | Curiosity | ShortStoryDirection.mystery_reveal technique | Question and resolution need editorial review |
| I05 | Retention | ShortStoryIdeas.observedScore | Compare observed completion and watch ratios |
| I06 | Creative Story | SmartShortStoryTest.threeDistinctMechanismsPerConcreteGenre | Check 23 × 3 plots |
| I07 | Comedy | ShortAudioDirector.plan | Genre-specific tone |
| I08 | Punchline | ShortAudioDirectorTest.comedyPreservesPunchlineAndDistinctSpeakers | Spoken payoff retained |
| I09 | Twist | ShortStoryDirection.choose | Reveals appropriate to the event |
| I10 | Multi-Character | ShortAudioDirector.fromHybrid | Reject unknown speakers and missing cast |
| I11 | Dialogue | ShortAudioDirector.compactSpeech | Preserve meaning and negation |
| I12 | Narration | ShortAudioDirector.timeline | NARRATOR speech and lip sync flag |
| I13 | Voice | SocialShortVideo.build | Voice identities require rendered audio |
| I14 | Sound Effect | ShortAudioDirector.timeline | Check effect after speech |
| I15 | Laughter | ShortIntelligenceV2Test.comedyKeepsPayoffBeforeLaughter | Correct source and timing |
| I16 | Music | ShortAudioDirector.plan | Genre fit and originality |
| I17 | Audio Timing | ShortAudioDirector.validate | Speech bounds and collisions |
| I18 | Audio Mixing | ShortAudioDirector.timeline | Low music and ducking require listening |
| I19 | Camera | ShortStoryDirection.scene | Camera instruction in each scene |
| I20 | Reaction | ShortStoryDirection.scene | Reaction after event |
| I21 | Emotion | SocialShortVideo.quality | Lexical cues alone cannot verify acting |
| I22 | Continuity | SmartShortStoryTest.rejectBrokenContinuity | Exact scene boundaries and rendered consistency |
| I23 | Originality | SocialShortVideo.conceptSimilarity | Paraphrase and history checks |
| I24 | Loop | ShortStoryDirection.choose | End must really return to opening |
| I25 | Share | ShortStoryIdeas.observedScore | Shares per reach, sparse cohorts |
| I26 | Caption | SocialShortVideo.validate | Nonempty captions and manual relevance review |
| I27 | Hashtag | SocialShortVideo.build | Topic and default tags, editorial review needed |
| I28 | Quality | SocialShortVideo.quality | Sum of ten criteria and threshold |
| I29 | Adaptive Learning | ShortFeedback.aggregate, ShortStoryIdeas.observedScore | Eleven signals and missing observations |
| I30 | Viral Strategy | ShortViralStrategy.refresh | Save, edit, reopen, expiry and no guaranteed views |

## Cross-cutting checks

| Requirement | Source or check | Evidence still required |
| --- | --- | --- |
| 04 Reach, shares, likes | ShortFeedback.record, IntelligenceAdaptiveLearning.validMeasurement | Required whole counts, zero reach, corrupt restore |
| 04 Comments, views, followers, rewatches | ShortFeedback.measurement, ShortFeedbackRegressionTest | Optional whole counts, absent vs zero, per-key mean and sample size |
| 04 Revenue (THB), watch time (s), average view duration (s), completion (0–1) | ShortFeedback.aggregate, ShortFeedbackRegressionTest | Totals vs clip means, invalid input and latest revision |
| 05 Selection and audience | ShortStoryIdeas.resolveWithFeedback, ShortViralStrategyTest, SmartShortStoryTest | Same topic and duration, exploration, sparse data, repetition and model bias |
| 06 References | ShortTrend, ShortFeedbackRegressionTest | Live publisher checks, outages, irrelevant content and expiration. No popularity inference |
| 07 Save, edit, reopen, restore | ShortViralStrategy.refresh, refreshSurvivesDiskReopenFeedbackAndTrendEditsWithoutReplacingMaster | Device form round trip and process restart |
| 08 Catalogue, quality, direction | SmartShortStoryTest, ShortIntelligenceV2Test, ShortStoryDetailsTest | 24 choices, 69 stories and dialogues, 18 techniques, V2 target 90 |
| 08 Audio | ShortAudioDirectorTest.everyCataloguePlotPreservesAllSpeechWithinSceneBudget | 23 concrete genres × 3 seeds × 3 timeline groupings |
| 08 Prior features and hotfixes | Full regression, signed upgrade and acceptance | API, products, modes, navigation, progress, update and data preservation |
| 09 Layout and navigation | StoryJobStatusTest, dashboard and social matrices | 320/360/393/411 dp × 100/115/130/150%, remaining screens and states |
| 10–12 Release | Nine Actions runs on one SHA and signed device results | Require complete checks, API 34/35, prior data, merge, signature, asset hash and download |
