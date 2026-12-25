package com.rujuan.reader.content

import com.rujuan.reader.content.WaitFor.*
import kotlin.math.PI
import kotlin.math.roundToInt

// Keep the three silhouettes in the dark gap above the child's hand.
internal object SnowRow {
    const val y = .079f
    private const val center = -.028f
    private const val step = .032f
    fun x(index: Int) = center + (index - 1) * step
    fun index(x: Float) = ((x-center)/step + 1).roundToInt().coerceIn(0,2)
}

// Centre of SnowCrystal at 7.10 s in the tilted PaperProps frame, metres.
internal object SnowCatch {
    const val x = -.01105f
    const val y = -.0398f
    const val z = .01923f

    // The visitor and SnowCrystal are animated in the tilted shot. Express
    // that trajectory in PaperProps space so one pattern survives the catch.
    data class Pose(val x: Float, val y: Float, val z: Float, val roll: Float)
    fun approach(seconds: Float): Pose {
        val reach = 1f-smooth(seconds/1.85f)
        val fall = smooth((seconds-6.25f)/.73f)
        val bob = .0007176f*(1f-kotlin.math.cos(seconds*PI.toFloat()/4f))
        val rest = 1f-fall
        return Pose(x + .010908f*rest + .016649f*reach,
            y + (.020109f+.009736f*reach+bob)*rest,
            z + (.072194f+.000681f*reach+.07f*bob)*rest,
            (-27f+48f*smooth((seconds-4.9f)/1.3f))*rest)
    }
}

// Preserve the reader's rhythm where possible. Land the last flash
// between the spoken clue and the reveal even for very slow taps.
internal fun firstTap(rhythm: List<Float>) = (4.85f-rhythm.last()).coerceIn(.4f,3.18f)

internal fun letterTilt(age: Float) =
    -4f * smooth(age/.22f) * (1f-smooth((age-.32f)/.43f))

// Seconds 3.56, 5.02, 6.48 and 8.00 in the ingredient animation.
internal fun mixingStep(ms: Int) = when (ms-35000) {
    in 3560 until 5020 -> "正在配料 · 1/3 云朵"
    in 5020 until 6480 -> "正在配料 · 2/3 冷风"
    in 6480 until 8000 -> "正在配料 · 3/3 纸片"
    in 8000 until 9600 -> "雪花正在成形"
    else -> ""
}

internal enum class WaitFor(val at: Int, val text: String) {
    CAT(12700, "摸摸橘猫"), ERASE(9000, "擦掉这一行"), SOCK(19950, "把信放进红袜"),
    RECEIVE(22000, "接住雪花"),
    LETTER(8920, "捡起厚信封"), SEAL(48500, "按下红印 · 确认"),
    VILLAGE(7650, "走进极地工坊"), KNOCK(13200, "敲窗"),
    MOVE(16800, "让到窗边"),
    REPLY(52200, "回应孩子"), SLOW(67800, "托住雪花"), PICK(71800, "挑一片雪"), GIVE(72200, "递给小手"),
    TURN(3960, "翻开贺卡"), WORD(27400, "最喜欢的东西"), TREE(1000, "拉出树枝"),
    ROCK(6370, "按一下树干"), AGAIN(7390, "再按一下"), FIT(8410, "垫上小楔子"), LIGHT(9360, "按稳，点亮星星")
}

// The clock keeps the source spread's time base for poses, props and WAV IDs.
// Only gates in this half-open interval can block the reader on this page.
internal class SnowTimeline(
    val id: String, endMs: Int, startMs: Int = 0, lastShot: Boolean = true,
    private val speechEndMs: Int = 0, val singlePick: Boolean = false,
    val cut: String = "", val refined: Boolean = false,
    private val commonSpeechEndMs: Int = speechEndMs, val polished: Boolean = false
) {
    // Keep source milliseconds for voice IDs and navigation. Shorter book
    // demonstrations never change the interactive workshop's clock.
    // Only the six-armed crystal has a recorded response after delivery.
    private val silentDelivery get() = refined && cut == "window-49" && choice.isNotEmpty() && choice != "six"
    private val activeSpeechEnd get() = if (silentDelivery) commonSpeechEndMs else speechEndMs
    private val finishMs get() = if (silentDelivery) maxOf(commonSpeechEndMs,63600) else normalEnd
    private val normalEnd = maxOf(speechEndMs, when(cut) {
        "post-0" -> if (refined) 14350 else endMs
        "cloud-95" -> if (refined) 100000 else endMs
        "sock-0" -> 19300
        "sock-22" -> 31500
        "seal-14" -> 40300
        "seal-46" -> 51200
        "cloud-12" -> if (refined) 30250 else 30900
        "cloud-35" -> 44600
        "cloud-65" -> if (refined) 75000 else 76500
        "window-10" -> if (refined) 16600 else 18100
        "window-40" -> 45700
        "window-49" -> if (refined) 64850 else 65500
        else -> endMs
    })
    // The old continuous clip folds the set flat over its last 410 ms.
    // Hold the last open frame while the reader decides when to turn.
    private val lastPose = if (lastShot) endMs else maxOf(startMs, endMs - 500)
    private val stops = run {
        when (id) {
            "roof" -> listOf(CAT)
            "sock" -> listOf(ERASE, SOCK)
            "post" -> listOf(RECEIVE)
            "seal" -> listOf(LETTER, SEAL)
            "cloud" -> listOf(VILLAGE)
            "window" -> listOf(KNOCK, MOVE, REPLY, SLOW, PICK, GIVE)
            "reply" -> listOf(TURN, WORD)
            "tree-extra" -> listOf(TREE, ROCK, AGAIN, FIT, LIGHT)
            else -> error("Unknown spread $id")
        }
    }.filter { it.at in startMs until endMs && !(singlePick && (it == SLOW || it == GIVE)) }
    // Gate ownership follows the original cut, even when the new reading runs longer.
    private fun stopAt(gate: WaitFor) = when {
        refined && cut == "window-10" && gate == KNOCK -> 11000
        refined && cut == "window-10" && gate == MOVE -> 15900
        cut == "sock-0" && gate == SOCK -> 17100
        cut == "window-49" && gate == PICK -> 59400
        stops.size == 1 && (gate == LETTER || gate == VILLAGE || gate == TURN) -> maxOf(gate.at, speechEndMs)
        else -> gate.at
    }
    var ms = startMs
        private set
    private var index = 0
    val waiting get() = stops.getOrNull(index)?.takeIf { stopAt(it) == ms }
    val complete get() = ms == finishMs && waiting == null
    private var pet = false
    private var knockInput = -1000
    val knockAge get() = if (waiting != KNOCK) 300 else
        held - (taps.lastOrNull { it <= held } ?: -300)
    val knocked get() = taps.size == 3 && waiting != KNOCK
    private fun finishKnocks() {
        ms = 14400
        held = 0
        index++
    }
    // Sample clips by event. Waiting never repeats a nod, tap, or handoff.
    fun sceneMs(): Int = when (cut) {
        "window-49" -> 49000 + meetingPose()
        "window-10" -> 10000 + when {
            waiting == KNOCK -> (knockAge.coerceIn(0, 300)*4000/300)
            knocked -> 4000 + (ms-14400).coerceIn(0,1100)
            else -> 0
        }
        "roof-10" -> if (pet && ms in 12700..13699) 19000 + ms-12700 else ms
        "seal-46" -> 46000 + (ms-48500).coerceAtLeast(0)
        else -> ms
    }
    // Ease out of the exact held breath. Both ends of each idle loop
    // match the neutral response pose. Recover the 150 ms within the shot.
    private var replyHeld = 0
    private fun settle(start: Int, period: Int, phase: Int, age: Int): Int {
        val end = if (phase < period/2) 0 else period
        return start + phase + ((end-phase)*smooth(age/150f)).roundToInt()
    }
    private fun responseAge(age: Int) = if (!refined) age else
        age - (150*(1-smooth((age-150)/550f))).roundToInt()
    private fun meetingPose(): Int = when {
        waiting == REPLY -> 3200 + (held / 4) % 800
        ms < 52200 -> ms-49000
        refined && ms < 52350 -> settle(3200,800,(replyHeld/4)%800,ms-52200)
        ms < 56200 -> (when(answer) {
            "nod" -> 4000
            "shake" -> 7000
            "touch" -> 10000
            else -> 13000
        }) + minOf(2999, responseAge(ms-52200))
        waiting == PICK -> 19250 + (held / 2) % 1500
        ms < 59400 -> 16000 + ms-56200
        refined && ms < 59550 -> settle(19250,1500,(pickHeld/2)%1500,ms-59400)
        else -> 21000 + minOf(3000, responseAge(ms-59400))
    }
    val reading get() = ms < activeSpeechEnd
    // An early tap is an intention to turn, never a cue to seek past speech.
    fun turnPostcard(): Boolean {
        if (id != "reply" || reading) return false
        if (ms < TURN.at) advance(TURN.at - ms)
        return accept(TURN)
    }
    var held = 0
        private set
    val taps = mutableListOf<Int>()
    var answer = ""
        private set
    var pickHeld = 0
        private set
    var choice = ""
        private set
    var snowing = false
        private set

    // When clicking a printed word takes us to the next shot, use that
    // click exactly once. Opening the shot by a page turn waits at the word.
    fun openLetter(pending: WaitFor?): Boolean {
        require(id == "reply" || id == "seal")
        advance(finishMs - ms)
        return (pending == WaitFor.SEAL || pending == WaitFor.WORD) && accept(checkNotNull(pending))
    }

    fun advance(delta: Int) {
        require(delta >= 0)
        val wait = waiting
        if (wait != null) {
            held += delta
            if (cut == "window-10" && taps.size == 3 && wait == KNOCK && held >= taps.last()+300) {
                finishKnocks()
                return
            }
            if ((wait == WaitFor.CAT && held >= (if (polished) 1300 else if (refined) 1000 else 1750)) || (wait == WaitFor.REPLY && held >= 5000)) accept(wait, if (wait == WaitFor.CAT) "timeout" else "")
        } else {
            // Only the mitten response runs longer than 3 s. Skip the unused
            // tail of the shared slot once the shorter reply's pose has settled.
            val skip = if (cut == "window-49" && answer != "touch" &&
                ms < 55200 && ms + delta >= 55200) 1000 else 0
            ms = (ms + delta + skip).coerceAtMost(stops.getOrNull(index)?.let(::stopAt) ?: finishMs)
        }
    }

    fun accept(expected: WaitFor, value: String = ""): Boolean {
        if (expected != waiting) return false
        when (expected) {
            WaitFor.CAT -> pet = value != "timeout"
            WaitFor.KNOCK -> {
                if (cut == "window-10") {
                    if (taps.size == 3 || held-knockInput < 140) return false
                    knockInput = held
                    taps.add(maxOf(held, (taps.lastOrNull() ?: -300)+300))
                    return true
                }
                if (taps.isNotEmpty() && held - taps.last() < 140) return false
                taps.add(held)
                if (taps.size < 3) return true
                ms = 14400
            }
            WaitFor.REPLY -> {
                if (value !in listOf("nod", "shake", "touch", "")) return false
                replyHeld = held
                answer = value
            }
            WaitFor.PICK -> {
                if (value !in cuts && value !in WorkshopState.freeCuts) return false
                pickHeld = held
                choice = value
            }
            WaitFor.WORD -> snowing = true
            else -> Unit
        }
        held = 0
        index++
        return true
    }

    // Select by cue ID so editing a subtitle cannot disconnect a response.
    fun branchFor(stem: String): String = when (stem) {
        "window-52300" -> if (cut == "window-49" && answer == "shake") "" else answer
        "window-72260" -> when (choice) {
            "pine", "" -> ""
            "moon", "six" -> choice
            else -> "own"
        }
        else -> ""
    }

    val poseMs: Int get() = when {
        waiting == WaitFor.KNOCK && taps.isNotEmpty() && held-taps.last() < 240 ->
            (if (taps.size == 1) 13390 else 13660) + held-taps.last()
        else -> minOf(ms,lastPose)
    }
}

/** The room keeps its own clock so the last voice line and snow continue during the pull. */
internal fun pulledTree(pullMs: Int) = SnowTimeline("tree-extra",12000).also {
    it.advance(WaitFor.TREE.at)
    it.accept(WaitFor.TREE)
    it.advance(pullMs)
}
