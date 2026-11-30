/*
 * Implements in-memory winner selection for campsite lotteries.
 * The repository persists draw results, but the owner screen has no draw action yet.
 */
package com.example.campreservation

import kotlin.random.Random

/**
 * Final result assigned to a lottery entry after the draw.
 */
enum class LotteryOutcome { WON, LOST }

/**
 * Selects winners by randomly shuffling distinct entrant IDs and assigning the available slots.
 *
 * @constructor Creates a lottery system with an injectable random source.
 * @param random Source of randomness used to shuffle entrant IDs.
 */
class LotterySystem(private val random: Random = Random.Default) {
    /**
     * Assigns a result to each distinct entrant after registration closes.
     * A repeated or premature draw causes an [IllegalStateException]. A nonpositive
     * winner count causes an [IllegalArgumentException].
     *
     * @param lottery Lottery that supplies the cutoff and number of available slots.
     * @param entrantIds IDs of the entrants in the draw. Duplicate IDs share a single entry.
     * @param now Draw time in epoch milliseconds.
     * @return One result per distinct entrant ID.
     */
    fun draw(lottery: Lottery, entrantIds: Collection<String>, now: Long): Map<String, LotteryOutcome> {
        check(!lottery.drawn) { "This lottery has already been drawn" }
        check(now >= lottery.registrationClosesAt) { "Registration is still open" }
        require(lottery.winnerCount > 0) { "A lottery needs at least one winner slot" }
        val pool = entrantIds.distinct().shuffled(random)
        return pool.mapIndexed { index, id ->
            id to if (index < lottery.winnerCount) LotteryOutcome.WON else LotteryOutcome.LOST
        }.toMap()
    }
}
