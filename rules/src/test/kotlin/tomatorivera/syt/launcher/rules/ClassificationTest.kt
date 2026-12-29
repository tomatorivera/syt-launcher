package tomatorivera.syt.launcher.rules

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlin.system.measureTimeMillis
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val instagram = Target.App("com.instagram.android")
private val twitter = Target.App("com.twitter.android")
private val youtube = Target.Domain("youtube.com")
private val mobileYoutube = Target.Domain("m.youtube.com")

private fun hours(from: Int, to: Int, days: Set<DayOfWeek> = ScheduledSlot.EVERY_DAY) =
    ScheduledSlot(TimeSlot(LocalTime.of(from, 0), LocalTime.of(to, 0)), days)

private fun blocking(id: Long, vararg slots: ScheduledSlot, targets: Set<Target> = setOf(instagram), isActive: Boolean = true) =
    BlockDuringRule(id, "Block $id", isActive, targets, slots.toList())

private fun allowing(id: Long, vararg slots: ScheduledSlot, targets: Set<Target> = setOf(instagram), isActive: Boolean = true) =
    AllowOnlyRule(id, "Allow $id", isActive, targets, slots.toList())

private fun dnd(id: Long, targets: Set<Target> = setOf(instagram)) = DoNotDisturbRule(id, "Focus $id", true, targets)

private fun rules(vararg rules: Rule) = Restrictions(rules.toList())

class ClassificationTest {
    /** [before] to [after] loosens, and the way back tightens. */
    private fun assertLoosens(before: Restrictions, after: Restrictions) {
        assertEquals(ChangeKind.Loosening, classify(before, after))
        assertEquals(ChangeKind.Tightening, classify(after, before))
    }

    private fun assertNeutral(before: Restrictions, after: Restrictions) {
        assertEquals(ChangeKind.Neutral, classify(before, after))
        assertEquals(ChangeKind.Neutral, classify(after, before))
    }

    @Test
    fun deletingARuleLoosens() = assertLoosens(rules(blocking(1, hours(9, 17))), rules())

    @Test
    fun deactivatingARuleLoosens() =
        assertLoosens(rules(blocking(1, hours(9, 17))), rules(blocking(1, hours(9, 17), isActive = false)))

    @Test
    fun removingTargetsLoosens() = assertLoosens(
        rules(blocking(1, hours(9, 17), targets = setOf(instagram, twitter))),
        rules(blocking(1, hours(9, 17))),
    )

    @Test
    fun shrinkingABlockDuringSlotLoosens() =
        assertLoosens(rules(blocking(1, hours(9, 17))), rules(blocking(1, hours(9, 16))))

    @Test
    fun wideningAnAllowedSlotLoosens() = assertLoosens(rules(allowing(1, hours(13, 14))), rules(allowing(1, hours(13, 15))))

    @Test
    fun aNewAllowOnlyRuleThatAddsTimeLoosens() =
        assertLoosens(rules(allowing(1, hours(13, 14))), rules(allowing(1, hours(13, 14)), allowing(2, hours(20, 21))))

    @Test
    fun theFirstAllowOnlyRuleOfATargetTightens() = assertLoosens(rules(allowing(1, hours(13, 14))), rules())

    @Test
    fun movingAnAllowedSlotIsMixedAndLoosens() {
        val before = rules(allowing(1, hours(13, 14)))
        val after = rules(allowing(1, hours(14, 15)))

        assertEquals(ChangeKind.Loosening, classify(before, after))
        assertEquals(ChangeKind.Loosening, classify(after, before))
    }

    @Test
    fun aSlotThatCrossesMidnightIsComparedOnBothDays() {
        val night = ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(9, 0)), setOf(SUNDAY))
        val untilEight = ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(8, 0)), setOf(SUNDAY))
        // Sunday's night ends on Monday, past the end of the week that starts on Monday.
        assertLoosens(rules(blocking(1, night)), rules(blocking(1, untilEight)))
        assertLoosens(rules(blocking(1, night), blocking(2, hours(0, 9, setOf(MONDAY)))), rules(blocking(2, hours(0, 9, setOf(MONDAY)))))
        // The same stretch written as two slots is no change.
        val split = rules(
            blocking(1, ScheduledSlot(TimeSlot(LocalTime.of(23, 0), LocalTime.of(0, 0)), setOf(SUNDAY))),
            blocking(2, hours(0, 9, setOf(MONDAY))),
        )
        assertNeutral(rules(blocking(1, night)), split)
    }

    @Test
    fun removingADoNotDisturbRuleLoosens() = assertLoosens(rules(dnd(1)), rules())

    @Test
    fun aDoNotDisturbRuleCountsEvenWhereASlotAlreadyBlocksWithoutIt() {
        // Blocked from 9 to 17 either way; the rest of the day only the DND rule blocks, and only with DND on.
        val slot = blocking(1, hours(9, 17))
        assertLoosens(rules(slot, dnd(2)), rules(slot))
    }

    @Test
    fun inactiveRulesAreAsGoodAsMissing() {
        val inactive = blocking(1, hours(9, 17), isActive = false)
        assertNeutral(rules(inactive), rules())
        assertNeutral(rules(inactive), rules(blocking(1, hours(10, 11), isActive = false)))
        assertNeutral(rules(), rules(allowing(1, hours(13, 14), isActive = false)))
    }

    @Test
    fun renamingIsNeutral() =
        assertNeutral(rules(blocking(1, hours(9, 17))), rules(blocking(1, hours(9, 17)).copy(name = "Work")))

    @Test
    fun aRuleThatOnlyRepeatsAnotherIsNeutral() =
        assertNeutral(rules(blocking(1, hours(9, 17))), rules(blocking(1, hours(9, 17)), blocking(2, hours(10, 11))))

    @Test
    fun aSubdomainLeftOutOfAnAllowanceIsNoticed() {
        val both = rules(allowing(1, hours(13, 14), targets = setOf(youtube)), allowing(2, hours(20, 21), targets = setOf(mobileYoutube)))
        val wide = rules(allowing(1, hours(13, 14), targets = setOf(youtube)))

        assertLoosens(wide, both)
    }

    private fun prompts(vararg targets: Target, minLength: Int = DEFAULT_MIN_REASON_LENGTH) =
        Restrictions(emptyList(), reasonPrompts = targets.map(::ReasonPrompt), minReasonLength = minLength)

    @Test
    fun removingAReasonPromptLoosensAndAddingOneTightens() = assertLoosens(prompts(instagram, youtube), prompts(youtube))

    @Test
    fun loweringTheMinimumLengthLoosensAndRaisingItTightens() = assertLoosens(prompts(minLength = 100), prompts(minLength = 50))

    @Test
    fun swappingThePromptOfOneTargetForAnotherLoosens() =
        assertEquals(ChangeKind.Loosening, classify(prompts(instagram), prompts(twitter)))

    @Test
    fun aPromptStillCoveredByItsDomainIsNeutralToRemove() = assertNeutral(prompts(youtube, mobileYoutube), prompts(youtube))

    @Test
    fun lookingOnlyAtTheEdgesAgreesWithLookingAtEveryMinute() {
        val random = Random(33)
        fun randomRule(id: Long): Rule {
            val targets = setOf<Target>(youtube, mobileYoutube, instagram).filter { random.nextBoolean() }.toSet() + youtube
            val start = LocalTime.of(random.nextInt(24), random.nextInt(60))
            val end = start.plusMinutes(random.nextLong(1, 1439))
            val days = DayOfWeek.entries.filter { random.nextBoolean() }.toSet() + FRIDAY
            val slot = ScheduledSlot(TimeSlot(start, end), days)
            return if (random.nextBoolean()) allowing(id, slot, targets = targets) else blocking(id, slot, targets = targets)
        }
        val week = (0L until 7 * 1440).map { LocalDate.of(2024, 1, 1).atStartOfDay().plusMinutes(it) }
        repeat(20) {
            val before = rules(randomRule(1), randomRule(2))
            val after = if (random.nextBoolean()) rules(before.rules[0], randomRule(2)) else rules(before.rules[0], before.rules[1], randomRule(3))
            val differences = listOf(youtube, mobileYoutube, instagram).flatMap { target ->
                week.map { at ->
                    (evaluate(before, target, at) is Access.Blocked) to (evaluate(after, target, at) is Access.Blocked)
                }
            }
            val expected = when {
                (true to false) in differences -> ChangeKind.Loosening
                (false to true) in differences -> ChangeKind.Tightening
                else -> ChangeKind.Neutral
            }
            assertEquals(expected, classify(before, after), "$before -> $after")
        }
    }

    @Test
    fun thirtyTargetsAndTwentyRulesTakeLessThanASecond() {
        val targets = (1..30).map { Target.App("app.$it") }
        val many = (1..20L).map { id ->
            val start = LocalTime.of((id % 20).toInt(), id.toInt())
            val slot = ScheduledSlot.everyDay(TimeSlot(start, start.plusHours(3)))
            val some = targets.filterIndexed { index, _ -> (index + id) % 2 == 0L }.toSet<Target>()
            if (id % 3 == 0L) allowing(id, slot, targets = some) else blocking(id, slot, targets = some)
        }
        val before = Restrictions(many)
        val after = Restrictions(many + blocking(21, hours(0, 23, setOf(SATURDAY)), hours(23, 0, setOf(SATURDAY)), targets = targets.toSet()))
        lateinit var kind: ChangeKind

        val millis = measureTimeMillis { kind = classify(before, after) }

        assertEquals(ChangeKind.Tightening, kind)
        assertTrue(millis < 1000, "took $millis ms")
    }
}
