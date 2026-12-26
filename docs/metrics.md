# Metrics

Eight numbers, read from `/actuator/metrics`. Two of them say whether the ranking is worth
keeping; the other six say whether the thing is healthy.

There is no dashboard. There is nobody to keep one running and nobody who would look at it, so
the honest arrangement is this page beside the endpoint. Each metric names the test that moves
it, because a counter nobody tests is a counter that quietly never rises.

## The two that matter

| Metric | What it is | What is bad |
|---|---|---|
| `confirm.rank_chosen` | A distribution of the place the confirmed slot held on the screen, tagged `chosen=from-the-ranking`. A slot the instructor picked by hand is recorded under `chosen=by-hand` with the value zero: it had no place. | A mean creeping past 2. Instructors routinely taking the fourth suggestion means the weights are wrong, not that they are fussy. |
| `manual_override_rate` | The share of confirmations that came from a slot picked by hand, derived from the counts of the same two tags above. Nothing counts an override twice. | Anything over about 0.2 sustained. People are not using the suggestions, which is the clearest statement that they do not trust them. |

`MetricsTest.theSlotTheyTookIsRecordedByTheNumberItHadOnTheScreen` confirms the top slot and then
the second one, and holds the recorded places to 1 and 2.
`MetricsTest.anHourPickedByHandIsCountedOutsideTheRankingAndShowsInTheOverrideRate` takes an hour
chosen by hand and watches the rate rise, then takes one from the list and watches it fall.

## The six that keep it running

| Metric | What it is | What is bad | Moved by |
|---|---|---|---|
| `suggestion.latency` | How long one ask took, tagged `outcome=found` or `nothing-fits`, with the median and the 99th. | p99 over 500 ms. §7.7 of the design asks for 150 ms warm, which cannot be met while every request rebuilds the snapshot; `LatencyBudgetTest` holds the number and says so. | `MetricsTest.oneLookAtTheSuggestionsIsTimedAndItsSlotsAreCounted` |
| `suggestion.candidate_count` | How many slots the ladder came back with, zero included. | A rising share of zeroes. The window or the relaxation ladder needs widening. | `MetricsTest.aSearchThatFindsNothingIsTimedUnderNothingFitsAndCountsNoSlots` |
| `suggestion.relaxation_rung` | Which rung the ladder stopped at, counted by name, `none` when nothing had to give. | One rung dominating. It names the constraint that actually binds across the institution, which is a timetable problem rather than a software one. | `MetricsTest.theRungTheLadderStoppedAtIsNamedWhetherItClimbedOrNot` |
| `confirm.conflict_rate` | The share of confirmations that found the slot already gone, derived from `confirm.outcome`. | Over 0.05. The diversity filter is offering the same hour to everybody. | `MetricsTest.aSlotGoneBeforeTheConfirmationArrivesMovesTheConflictRate` |
| `email.failure_rate`, `email.bounce_rate` | The share of emailed notices that did not reach the address, and the share refused for good, both over `email.delivery` counted per notice. | A bounce rate over 0.02, or a failure rate that does not fall back after an outage. Bounces are a reputation problem before they are a delivery problem. | `MailRefusalTest.whatBecameOfEachEmailedNoticeIsCounted` |
| `read_rate_at_T24h` | The share of a change's notices that had been read by the time the automatic reminder went out, a day before the class. Recorded once per change, and not for a reminder the instructor asked for himself. | Under 0.7. The notices are arriving but not being seen, which is the whole point of them. | `ReminderTest.howManyHadReadItByTheDayBeforeIsRecordedWhenTheRemindersGoOut` |
