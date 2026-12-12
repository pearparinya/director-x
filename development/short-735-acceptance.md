# DIRECTOR X 7.35 (1351) | Acceptance matrix

Release hold. Test names identify checks to run, not outcomes. Use Actions on the current PR commit only. The two original numbered lists of 30 items are not in the V7.5 policy. Leave both groups unscored until the owner’s short-video specifications are available.

| Requirement | Source or check | Evidence still required |
| --- | --- | --- |
| 03 Master Control 01–30 | development/master-control-v7.5.md governs delivery | Original item list and individual evidence |
| 03 Intelligence Systems 01–30 | development/master-control-v6.1.md describes seven brains and twenty roles | Original item list and individual evidence |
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
