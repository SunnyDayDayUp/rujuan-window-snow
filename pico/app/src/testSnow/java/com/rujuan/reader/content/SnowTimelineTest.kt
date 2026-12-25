package com.rujuan.reader.content

import com.rujuan.reader.content.WaitFor.*
import org.junit.Assert.*
import org.junit.Test

class SnowTimelineTest {
    @Test fun homecomingNeverCutsTheLineOrConsumesTwoTurns() {
        for (end in listOf(0, 2400, 7240, 9500)) {
            val c = SnowTimeline("reply",6000,0,false,end)
            if (end > 0) {
                c.advance(end - 1)
                assertFalse(c.turnPostcard())
                assertTrue(c.reading)
                c.advance(1)
            }
            assertTrue(c.turnPostcard())
            assertEquals(maxOf(end, TURN.at), c.ms)
            assertFalse(c.turnPostcard())
        }
    }

    @Test fun lateTapWaitsAtTheActualEndEvenBeyondTheSixSecondShot() {
        val c = SnowTimeline("reply",6000,0,false,7500)
        c.advance(12000)
        assertEquals(TURN,c.waiting)
        assertFalse(c.reading)
        assertFalse(c.complete)
        assertTrue(c.turnPostcard())
        assertTrue(c.complete)
    }

    @Test fun everyFloatingChoiceMatchesItsTapPosition() {
        for (i in 0..2) for (offset in listOf(-.012f,0f,.012f))
            assertEquals(i,SnowRow.index(SnowRow.x(i)+offset))
    }

    @Test fun longerNarrationEndsBeforeEnteringLettersAndVillage() {
        for ((spread, stop, readUntil) in listOf(
            Triple("seal", LETTER, 15807), Triple("cloud", VILLAGE, 8880)
        )) {
            val clock = SnowTimeline(spread, if (stop == LETTER) 14000 else 12000,
                lastShot = false, speechEndMs = readUntil)
            clock.advance(stop.at)
            assertNull(clock.waiting)
            assertTrue(clock.reading)
            clock.advance(30000)
            assertFalse(clock.reading)
            assertFalse(clock.complete)
            assertEquals(readUntil, clock.ms)
            assertTrue(clock.accept(stop))
            clock.advance(30000)
            assertTrue(clock.complete)
        }
    }

    @Test fun finalDraftDoesNotWaitForDeletedSlowAndGiveLines() {
        for (answer in listOf("nod","shake","touch","")) for (pattern in listOf("pine","moon","six","cut9")) {
            SnowTimeline("window",88000,49000,singlePick=true).run {
                stop(REPLY)
                if (answer.isEmpty()) advance(5000) else assertTrue(accept(REPLY,answer))
                assertEquals(answer,branchFor("window-52300"))
                stop(PICK)
                assertTrue(accept(PICK,pattern))
                assertFalse(accept(PICK,pattern))
                assertEquals(pattern,choice)
                advance(50000)
                assertTrue(complete)
                assertNull(waiting)
            }
        }
    }

    @Test fun greetingAndFinalReplyHaveSeparateReadWindowsOnReplay() {
        repeat(2) {
            val card=SnowTimeline("reply",25000,6000,false,20320)
            card.advance(10000)
            assertTrue(card.reading)
            card.advance(4320)
            assertFalse(card.reading)
            val last=SnowTimeline("reply",45000,25000,true,38620)
            assertTrue(last.openLetter(WORD))
            last.advance(11219)
            assertTrue(last.reading)
            last.advance(1)
            assertFalse(last.reading)
        }
    }
    private fun SnowTimeline.stop(gate: WaitFor) {
        advance(99999)
        assertEquals(gate,waiting)
        assertFalse(complete)
    }
    private fun SnowTimeline.confirm(gate: WaitFor) {
        stop(gate)
        assertTrue(accept(gate))
        assertFalse(accept(gate))
    }
    @Test fun automaticCatDoesNotBlockTheFirstStory() {
        val clock=SnowTimeline("roof",25000)
        clock.stop(CAT)
        clock.advance(1750)
        clock.advance(25000)
        assertTrue(clock.complete)
    }
    @Test fun hideLetterAndActuallyDropPostcard() {
        SnowTimeline("sock",35000).run {
            confirm(ERASE); confirm(SOCK)
            advance(40000); assertTrue(complete)
        }
        SnowTimeline("post",45000).run {
            confirm(RECEIVE)
            advance(45000); assertTrue(complete)
        }
    }
    @Test fun doNotLeaveForWorkOnAnyOtherClick() {
        SnowTimeline("seal",55000).run {
            stop(LETTER)
            assertFalse(accept(SEAL))
            assertTrue(accept(LETTER))
            stop(SEAL)
            advance(90000)
            assertFalse(complete)
            assertTrue(accept(SEAL))
        }
        SnowTimeline("cloud",110000).run {
            confirm(VILLAGE)
            advance(120000); assertTrue(complete)
        }
    }
    @Test fun keepTheTwoIntervalsAndChooseExactlyOneAnswer() {
        for (branch in listOf("nod","shake","touch","")) {
            SnowTimeline("window",88000).run {
                stop(KNOCK)
                assertTrue(accept(KNOCK)); assertFalse(accept(KNOCK))
                advance(280); assertTrue(accept(KNOCK))
                advance(740); assertTrue(accept(KNOCK))
                assertEquals(listOf(0,280,1020),taps)
                confirm(MOVE)
                stop(REPLY)
                if (branch.isEmpty()) advance(5000) else assertTrue(accept(REPLY,branch))
                assertEquals(branch,answer)
                assertFalse(accept(REPLY,"shake"))
                confirm(SLOW)
                stop(PICK); assertFalse(accept(PICK,"fire")); assertTrue(accept(PICK,"cut21"))
                confirm(GIVE)
                assertEquals("cut21",choice)
                advance(40000); assertTrue(complete)
            }
        }
    }
    @Test fun reachingTheEndOfOneShotDoesNotFoldItOrStartTheNextGate() {
        SnowTimeline("roof",10000,lastShot=false).run {
            advance(20000)
            assertTrue(complete)
            assertEquals(9500,poseMs)
            assertNull(waiting)
        }
        repeat(2) {
            SnowTimeline("roof",17000,10000,lastShot=false).run {
                assertEquals(10000,poseMs)
                confirm(CAT)
                advance(5000)
                assertTrue(complete)
            }
        }
        SnowTimeline("roof",25000,17000).run {
            advance(10000)
            assertTrue(complete)
            assertEquals(25000,poseMs)
        }
    }
    @Test fun mailboxPlaysAsOneIllustrationWithoutAForcedStop() {
        SnowTimeline("post",45000,29000).run {
            advance(12000)
            assertNull(waiting)
            assertEquals(41000,poseMs)
            advance(4000)
            assertTrue(complete)
            assertEquals(45000,poseMs)
        }
    }
    @Test fun directTurnToTheWindowAnswerWorksWithoutReplayingEarlierGates() {
        SnowTimeline("window",88000,49000).run {
            stop(REPLY)
            assertTrue(accept(REPLY,"nod"))
            assertEquals("nod",branchFor("window-52300"))
            confirm(SLOW)
            stop(PICK)
            assertTrue(accept(PICK,"moon"))
            confirm(GIVE)
            assertEquals("moon",branchFor("window-72260"))
            assertEquals("",branchFor("window-77640"))
            assertTrue(taps.isEmpty())
        }
    }
    @Test fun readingFinishesOnTheLetterPageAndSnowWaitsOnTheNextPage() {
        SnowTimeline("reply",25000,6000,lastShot=false,speechEndMs=27230).run {
            advance(19000)
            assertFalse(complete)
            assertEquals(24500,poseMs)
            advance(4000)
            assertTrue(complete)
            assertEquals(27230,ms)
            assertEquals(24500,poseMs)
        }
        SnowTimeline("reply",45000,25000).run {
            stop(WORD)
            advance(900000)
            assertFalse(snowing); assertEquals(27400,poseMs)
            assertFalse(accept(TURN)); assertFalse(snowing)
            assertTrue(accept(WORD)); assertTrue(snowing)
            advance(1700); assertEquals(ms,poseMs)
            advance(45000); assertTrue(complete)
        }
    }
    @Test fun starWaitsForTheWedgeAndOneFinalPress() {
        SnowTimeline("tree-extra",12000).run {
            confirm(TREE); confirm(ROCK); confirm(AGAIN)
            stop(FIT); assertFalse(accept(LIGHT))
            assertTrue(accept(FIT)); confirm(LIGHT)
            advance(5000); assertTrue(complete)
        }
    }

    @Test fun meetingWaitsForTheHandAndUsesEachResponseOnce() {
        for ((i,reply) in listOf("nod","shake","touch","").withIndex()) {
            for (pattern in listOf("pine","moon","six","cut21")) {
                SnowTimeline("window",88000,49000,true,64349,true,"window-49").run {
                    stop(REPLY)
                    advance(3100)
                    assertTrue(sceneMs() in 52200..52999)
                    assertTrue(accept(REPLY,reply))
                    assertEquals(53000+i*3000,sceneMs())
                    assertEquals(if (reply=="shake") "" else reply,branchFor("window-52300"))
                    advance(if (reply=="touch") 3999 else 2999)
                    assertTrue(ms < 56200)
                    advance(1)
                    assertEquals(56200,ms)
                    assertEquals(65000,sceneMs())
                    stop(PICK)
                    assertEquals(59400,ms)
                    advance(19750)
                    assertTrue(sceneMs() in 68250..69749)
                    assertTrue(accept(PICK,pattern))
                    assertEquals(19750,pickHeld)
                    assertEquals(70000,sceneMs())
                    advance(1850)
                    assertEquals(61250,ms)
                    assertFalse(accept(PICK,pattern))
                    advance(3098)
                    assertTrue(reading)
                    advance(1152)
                    assertTrue(complete)
                    assertEquals(73000,sceneMs())
                }
            }
        }
    }

    @Test fun rapidKnocksAreQueuedUntilTheThirdStrokeEnds() {
        SnowTimeline("window",23000,10000,cut="window-10").run {
            stop(KNOCK)
            assertTrue(accept(KNOCK))
            advance(139)
            assertFalse(accept(KNOCK))
            advance(1)
            assertTrue(accept(KNOCK))
            advance(140)
            assertTrue(accept(KNOCK))
            assertEquals(listOf(0,300,600),taps)
            advance(470)
            assertEquals(12000,sceneMs())
            advance(149)
            assertFalse(knocked)
            advance(1)
            assertTrue(knocked)
            assertEquals(14000,sceneMs())
            confirm(MOVE)
            advance(5000)
            assertTrue(complete)
            assertEquals(15100,sceneMs())
        }
    }

    @Test fun pettingAndTimingOutUseDifferentClips() {
        for (touch in listOf(false,true)) {
            SnowTimeline("roof",17000,10000,false,18829,cut="roof-10").run {
                stop(CAT)
                if (touch) assertTrue(accept(CAT)) else advance(1750)
                advance(500)
                assertEquals(if (touch) 19500 else 13200,sceneMs())
                advance(500)
                assertEquals(13700,sceneMs())
            }
        }
    }

    @Test fun directAndCarriedSealPressHaveTheSameSingleStroke() {
        for (carry in listOf(false,true)) {
            SnowTimeline("seal",55000,46000,cut="seal-46").run {
                if (carry) assertTrue(openLetter(SEAL))
                else {
                    stop(SEAL)
                    advance(22000)
                    assertEquals(46000,sceneMs())
                    assertTrue(accept(SEAL))
                }
                assertFalse(accept(SEAL))
                advance(430)
                assertEquals(46430,sceneMs())
                advance(6000)
                assertEquals(48700,sceneMs())
                assertTrue(complete)
            }
        }
    }

    @Test fun refinedCutsKeepTheLastSyllableAndShortenOnlyIdleTails() {
        for ((id,cut,end) in listOf(
            Triple("post","post-0",14350), Triple("cloud","cloud-12",30250),
            Triple("cloud","cloud-65",75000), Triple("cloud","cloud-95",100000)
        )) {
            val start = cut.substringAfter("-").toInt()*1000
            for (voice in listOf(0,end+330)) {
                SnowTimeline(id,end+1000,start,speechEndMs=voice,cut=cut,refined=true).run {
                    advance(maxOf(end,voice)-start-1)
                    assertFalse(complete)
                    advance(1)
                    assertTrue(complete)
                    assertFalse(reading)
                }
            }
        }
        SnowTimeline("roof",20000,10000,cut="roof-10",refined=true).run {
            stop(CAT)
            advance(999)
            assertEquals(CAT,waiting)
            advance(1)
            assertNull(waiting)
        }
    }

    @Test fun refinedKnocksShowThePromptAndPlayAllThreeStrokes() {
        SnowTimeline("window",23000,10000,cut="window-10",refined=true).run {
            stop(KNOCK)
            assertEquals(11000,ms)
            repeat(3) {
                assertTrue(accept(KNOCK))
                advance(150)
                assertEquals(12000,sceneMs())
                advance(150)
            }
            assertTrue(knocked)
            advance(1100)
            assertEquals(15100,sceneMs())
            confirm(MOVE)
            assertEquals(15900,ms)
            advance(700)
            assertTrue(complete)
        }
    }

    @Test fun refinedMeetingLeavesBothIdlePosesWithoutJumpingOrClippingSpeech() {
        for (hold in listOf(0,401,1600,2719,3199)) {
            for (pattern in listOf("pine","moon","six","cut21")) {
                SnowTimeline("window",88000,49000,true,64349,true,"window-49",true,59109).run {
                    stop(REPLY)
                    advance(hold)
                    val beforeReply = sceneMs()
                    assertTrue(accept(REPLY,"touch"))
                    assertEquals(beforeReply,sceneMs())
                    advance(700)
                    assertEquals(59700,sceneMs())
                    stop(PICK)
                    advance(hold)
                    val beforePick = sceneMs()
                    assertTrue(accept(PICK,pattern))
                    assertEquals(beforePick,sceneMs())
                    advance(4199)
                    assertFalse(complete)
                    advance(1)
                    if (pattern=="six") {
                        assertTrue(reading)
                        advance(1249)
                        assertFalse(complete)
                        advance(1)
                    }
                    assertTrue(complete)
                    assertFalse(reading)
                }
            }
        }
    }

    @Test fun longerCatPromptAndEarlierVoiceStayInSync() {
        for (pet in listOf(false,true)) {
            SnowTimeline("roof",17000,10000,false,18529,cut="roof-10",
                refined=true,polished=true).run {
                stop(CAT)
                advance(1299)
                assertEquals(CAT,waiting)
                if (pet) assertTrue(accept(CAT)) else advance(1)
                assertNull(waiting)
                assertEquals(if (pet) 19000 else 12700,sceneMs())
                advance(850)
                assertEquals(13550,ms)
                advance(4978)
                assertTrue(reading)
                advance(1)
                assertTrue(complete)
            }
        }
    }

    @Test fun catchHoldsPositionAndAngleUntilTheReaderChooses() {
        val rest = SnowCatch.Pose(SnowCatch.x,SnowCatch.y,SnowCatch.z,0f)
        assertEquals(rest,SnowCatch.approach(7f))
        assertEquals(rest,SnowCatch.approach(7.1f))
        assertTrue(SnowCatch.approach(6.5f).y > rest.y)
        assertTrue(SnowCatch.approach(6.5f).z > rest.z)
    }

    @Test fun envelopeTiltsOnlyOnceAndReturnsToFloor() {
        assertEquals(0f,letterTilt(-1f),.00001f)
        assertEquals(-4f,letterTilt(.26f),.00001f)
        assertTrue(letterTilt(.55f) in -4f..0f)
        assertEquals(0f,letterTilt(.76f),.00001f)
        assertEquals(0f,letterTilt(10f),.00001f)
    }

    @Test fun recipeLabelsFollowEachFlightAndEndWithThePage() {
        assertEquals("",mixingStep(38559))
        assertTrue(mixingStep(38560).contains("1/3"))
        assertTrue(mixingStep(40020).contains("2/3"))
        assertTrue(mixingStep(41480).contains("3/3"))
        assertEquals("雪花正在成形",mixingStep(43000))
        assertEquals("",mixingStep(44600))
    }
}
