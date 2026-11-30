/*
 * Selects unique winners for an eligible lottery draw. The repository persists and delivers results.
 */
package com.example.campreservation

import kotlin.random.Random

/** Outcome values available to lottery callers. The draw assigns WON or LOST, and the UI also recognizes DECLINED. */
enum class LotteryOutcome { WON, LOST, DECLINED }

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
