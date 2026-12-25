package dev.cardiag.asking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanPlanTest {
    private val ENGINE = 0x7E0

    /** A pretend car: request id -> (payload hex -> reply bytes or a refusal code). Anything else is silent. */
    private object Silent

    private class Car {
        val modules = mutableMapOf<Int, MutableMap<String, Any>>()
        var accepts22 = mutableSetOf<Int>()
        fun module(id: Int, accept22: Boolean = false) = modules.getOrPut(id) { mutableMapOf() }.also { if (accept22) accepts22 += id }

        fun answer(r: Request): Answer {
            val hex = r.payload.joinToString("") { "%02X".format(it) }
            val m = modules[r.to]
            val reply: Any? = when {
                m != null && m[hex] === Silent -> null
                m == null -> null
                m.containsKey(hex) -> m[hex]
                r.service == 0x22 -> if (r.to in accepts22) 0x31 else 0x11
                r.service == 0x21 || r.service == 0x1A -> 0x12
                else -> null
            }
            return when (reply) {
                null -> Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)
                is Int -> Answer(r, Outcome.REFUSED, reply, 3, byteArrayOf(0x7F, r.service.toByte(), reply.toByte()), 0, r.to + 8)
                else -> {
                    @Suppress("UNCHECKED_CAST") val b = (reply as List<Int>).map { it.toByte() }.toByteArray()
                    Answer(r, Outcome.ANSWERED, null, b.size, b, 0, r.to + 8)
                }
            }
        }
    }

    private fun run(plan: ScanPlan, car: Car, limit: Int = 1_000_000): List<Request> {
        val asked = mutableListOf<Request>()
        while (asked.size < limit) {
            val r = plan.next() ?: break
            asked += r
            plan.answered(car.answer(r))
        }
        return asked
    }

    /** What a scan with a first check to the engine asked after its address sweep (which asks 22 F190 at every other id too). */
    private fun afterSweep(asked: List<Request>) = asked.drop(1 + ((0x700..0x7F7).count() - 2) * 3)

    private fun key(r: Request) = "%03X:".format(r.to) + r.payload.joinToString("") { "%02X".format(it) }

    private fun engineOnly(): Car = Car().apply {
        module(ENGINE).also {
            it["0100"] = listOf(0x41, 0x00, 0x80, 0x00, 0x00, 0x00) // only PID 01
            it["0101"] = listOf(0x41, 0x01, 0, 0, 0, 0)
            it["0900"] = listOf(0x49, 0x00, 0x40, 0, 0, 0) // type 02
            it["0902"] = listOf(0x49, 0x02, 1)
            it["1A80"] = listOf(0x5A, 0x80, 1)
        }
    }

    @Test fun engineThatRefuses22AsksAboutSixHundredAndNeverSweeps22() {
        val car = engineOnly()
        val plan = ScanPlan(firstCheck = true, engineId = ENGINE)
        val asked = run(plan, car)
        assertEquals(ScanPlan.Phase.DONE, plan.phase)
        assertEquals(true, plan.firstCheckPassed)
        assertEquals(listOf(ENGINE), plan.modules)
        val m = asked.filter { it.to == ENGINE }
        assertEquals(4, m.count { it.service == 0x22 })
        assertEquals(listOf(0xF190, 0xF187, 0xF189, 0xF18C), m.filter { it.service == 0x22 }.map { (it.payload[1].toInt() and 0xFF shl 8) or (it.payload[2].toInt() and 0xFF) })
        assertTrue("about 600: ${m.size}", m.size in 500..700)
        assertEquals(asked.size, plan.asked)
    }

    @Test fun sweepNeverAsksTheEnginesIdsOrTheBroadcast() {
        val car = engineOnly()
        val asked = run(ScanPlan(true, ENGINE), car)
        val firstCheck = asked[0]
        assertEquals(ENGINE, firstCheck.to)
        val sweepEnd = asked.indexOfFirst { it.to == ENGINE && it.service == 0x01 && it !== firstCheck }
        val sweep = asked.subList(1, sweepEnd)
        assertEquals((0x700..0x7F7).count { it != ENGINE && it != 0x7DF } * 3, sweep.size)
        assertTrue(sweep.none { it.to == ENGINE || it.to == 0x7DF })
        assertEquals(sweep.map { it.to }, sweep.map { it.to }.sorted())
        // D52: a third question, 22 F190, after 01 00 and 1A 80, at every id
        val three = listOf(listOf(1, 0), listOf(0x1A, 0x80), listOf(0x22, 0xF1, 0x90))
        assertEquals(three, sweep.take(3).map { it.payload.map { b -> b.toInt() and 0xFF } })
        assertTrue(sweep.chunked(3).all { c -> c.map { it.payload.map { b -> b.toInt() and 0xFF } } == three && c.all { it.to == c[0].to } })
    }

    /** D54: a scan stops after its modules; only a plan made for the long sweep asks every Mode 22 id. */
    @Test fun withoutTheLongSweepAModuleThatAccepts22IsAskedOnlyTheProbes() {
        val car = engineOnly()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val plan = ScanPlan(true, ENGINE)
        val q22 = afterSweep(run(plan, car)).filter { it.to == 0x7E1 && it.service == 0x22 }
        assertEquals(4, q22.size)
        assertEquals(ScanPlan.Phase.DONE, plan.phase)
        val p = plan.progress()
        assertEquals(4, p.step)
        assertEquals(listOf(0x7E1), p.mode22)
        assertEquals(listOf(ENGINE, 0x7E1), p.modules.map { it.id })
        assertTrue(p.modules.all { it.done && it.asked == it.total })
        assertEquals(0, p.longTotal)
    }

    @Test fun moduleThatAccepts22IsAskedAll65536IdsF1First() {
        val car = engineOnly()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val asked = run(ScanPlan(true, ENGINE, longSweep = true), car)
        val q22 = afterSweep(asked).filter { it.to == 0x7E1 && it.service == 0x22 }
        assertEquals(65_536, q22.size)
        val ids = q22.map { ((it.payload[1].toInt() and 0xFF) shl 8) or (it.payload[2].toInt() and 0xFF) }
        assertEquals(65_536, ids.toSet().size)
        assertEquals(listOf(0xF190, 0xF187, 0xF189, 0xF18C), ids.take(4))
        val rest = ids.drop(4)
        assertTrue(rest.take(252).all { it in 0xF100..0xF1FF })
        assertTrue(rest.drop(252).none { it in 0xF100..0xF1FF })
        assertEquals(0, rest[252])
    }

    @Test fun modePidsFollowTheSupportLists() {
        val car = Car()
        car.module(ENGINE).also {
            it["0100"] = listOf(0x41, 0x00, 0x80, 0x00, 0x00, 0x01) // PID 01 and 20
            it["0120"] = listOf(0x41, 0x20, 0x80, 0x00, 0x00, 0x01) // PID 21 and 40
            it["0140"] = listOf(0x41, 0x40, 0x00, 0x00, 0x00, 0x00)
            it["0900"] = listOf(0x49, 0x00, 0xC0, 0x00, 0x00, 0x00) // types 01 02
        }
        val m = run(ScanPlan(true, ENGINE), car).filter { it.to == ENGINE }.map { key(it).drop(4) }
        val i = { s: String -> m.indexOf(s) }
        assertTrue(i("0100") < i("0120") && i("0120") < i("0140") && i("0140") < i("0101"))
        assertTrue(m.contains("0101") && m.contains("0121"))
        assertFalse(m.contains("0141"))
        assertTrue(m.containsAll(listOf("020200", "020100", "022100")))
        assertFalse(m.contains("020200") && m.count { it == "020200" } > 1)
        assertTrue(m.contains("0901") && m.contains("0902") && !m.contains("0903"))
        assertTrue(m.contains("03") && m.contains("07"))
    }

    @Test fun noFollowUpsWhenTheListIsNotAnswered() {
        val car = Car()
        car.module(ENGINE).also { it["0100"] = 0x12; it["0900"] = 0x12 }
        val m = run(ScanPlan(true, ENGINE), car).filter { it.to == ENGINE }.map { key(it).drop(4) }
        assertTrue(m.none { it.startsWith("01") && it != "0100" })
        assertTrue(m.none { it.startsWith("02") && it != "020200" })
        assertTrue(m.none { it.startsWith("09") && it != "0900" })
    }

    @Test fun unknownCarFirstCheckGoesToTheBroadcastAndFindsTheAnswerer() {
        val car = Car()
        car.module(0x7E2)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val firstReplies = ScanPlan(true, null)
        val first = firstReplies.next()!!
        assertEquals(0x7DF, first.to)
        firstReplies.answered(Answer(first, Outcome.ANSWERED, null, 6, byteArrayOf(0x41, 0, 0, 0, 0, 0), 0, 0x7EA))
        assertEquals(listOf(0x7E2), firstReplies.modules)
        val asked = mutableListOf<Request>()
        while (true) { val r = firstReplies.next() ?: break; asked += r; firstReplies.answered(car.answer(r)) }
        assertTrue(asked.none { it.to == 0x7DF })
        assertEquals(0x7E2, asked.first { it.service == 0x03 }.to) // the answering module is a found module
        assertTrue(asked.indexOfFirst { it.to == 0x7E2 } > asked.indexOfFirst { it.to == 0x7E3 }) // not swept, scanned after the sweep
    }

    @Test fun firstCheckThatFailsStopsEverything() {
        for (o in listOf(Outcome.NO_REPLY, Outcome.CUT_SHORT, Outcome.GAP, Outcome.OTHER_ID)) {
            val plan = ScanPlan(true, ENGINE)
            val r = plan.next()!!
            plan.answered(Answer(r, o, null, 0, ByteArray(0), 0))
            assertEquals(false, plan.firstCheckPassed)
            assertNull(plan.next())
            assertEquals(ScanPlan.Phase.DONE, plan.phase)
        }
    }

    @Test fun refusedFirstCheckPasses() {
        val plan = ScanPlan(true, ENGINE)
        val r = plan.next()!!
        plan.answered(Answer(r, Outcome.REFUSED, 0x11, 3, byteArrayOf(0x7F, 1, 0x11), 0, 0x7E8))
        assertEquals(true, plan.firstCheckPassed)
        assertEquals(listOf(ENGINE), plan.modules)
    }

    @Test fun withoutFirstCheckItGoesStraightToTheSweep() {
        val plan = ScanPlan(false, ENGINE)
        assertNull(plan.firstCheckPassed)
        assertEquals(ScanPlan.Phase.SWEEP, plan.phase)
        assertEquals(0x700, plan.next()!!.to)
    }

    @Test fun waitIs150DuringTheSweepAnd1500Otherwise() {
        val plan = ScanPlan(true, ENGINE)
        assertEquals(1_500, plan.waitMs)
        val r = plan.next()!!
        plan.answered(Answer(r, Outcome.ANSWERED, null, 6, byteArrayOf(0x41, 0, 0, 0, 0, 0), 0, 0x7E8))
        plan.next()
        assertEquals(150, plan.waitMs)
        val car = engineOnly()
        var guard = 0
        while (plan.phase == ScanPlan.Phase.SWEEP && guard++ < 10_000) { val q = plan.next() ?: break; plan.answered(car.answer(q)) }
        plan.next()
        assertEquals(ScanPlan.Phase.MODULES, plan.phase)
        assertEquals(1_500, plan.waitMs)
    }

    @Test fun resumeContinuesWhereItStoppedWithIdenticalOrder() {
        val car = troubled()
        car.module(0x7E1, accept22 = false)["0100"] = listOf(0x41, 0x00, 0x80, 0, 0, 0)
        val whole = ScanPlan(true, ENGINE)
        val wholeAnswers = mutableListOf<Answer>()
        val wholeAsked = mutableListOf<Request>()
        while (true) { val r = whole.next() ?: break; wholeAsked += r; val a = car.answer(r); wholeAnswers += a; whole.answered(a) }

        for (cut in listOf(1, 1_000, 1_300, 741, wholeAsked.size - 20, wholeAsked.size - 3)) {
            val resumed = ScanPlan.resume(true, ENGINE, wholeAnswers.take(cut))
            assertEquals(cut, resumed.asked)
            val rest = mutableListOf<Request>()
            while (true) { val r = resumed.next() ?: break; rest += r; resumed.answered(car.answer(r)) }
            assertEquals("cut $cut", wholeAsked.drop(cut).map(::key), rest.map(::key))
            assertEquals(whole.modules, resumed.modules)
            assertEquals(whole.asked, resumed.asked)
        }
    }

    /**
     * Requests never sent (the car uses the id, or the board refused) are not modules heard, are kept in results.csv
     * like any answer, and a scan resumed from what was kept goes on exactly where it stopped.
     */
    @Test fun requestsNeverSentAreNotHeardAndResumeExactly() {
        val car = engineOnly()
        val plan = ScanPlan(true, ENGINE)
        val answers = mutableListOf<Answer>()
        val asked = mutableListOf<Request>()
        while (true) {
            val r = plan.next() ?: break
            asked += r
            val a = if (r.to in 0x700..0x70F) Answer(r, Outcome.NOT_SENT, if (r.to % 2 == 0) null else Answer.REFUSED_BY_BOARD, 0, ByteArray(0), 0)
            else car.answer(r)
            answers += a
            plan.answered(a)
        }
        assertEquals(listOf(ENGINE), plan.modules)
        val kept = answers.map { dev.cardiag.scan.ScanFolder.answerOf(String(dev.cardiag.scan.ScanFolder.rowOf(it)).trimEnd('\n'))!! }
        assertEquals(answers.map { it.outcome }, kept.map { it.outcome })
        for (cut in listOf(10, 30, 49, 60)) {
            val resumed = ScanPlan.resume(true, ENGINE, kept.take(cut))
            assertEquals(cut, resumed.resumedAnswers)
            val rest = mutableListOf<Request>()
            while (true) { val r = resumed.next() ?: break; rest += r; resumed.answered(car.answer(r)) }
            assertEquals("cut $cut", asked.drop(cut).map(::key), rest.map(::key))
        }
    }

    @Test fun aModuleThatOnlyCutsShortIsFound() {
        val plan = ScanPlan(false, ENGINE)
        val r = plan.next()!!
        plan.answered(Answer(r, Outcome.CUT_SHORT, null, 20, byteArrayOf(0x41, 0), 0, r.to + 8))
        val s = plan.next()!!
        plan.answered(Answer(s, Outcome.NOT_SENT, null, 0, ByteArray(0), 0))
        repeat(400) { val q = plan.next() ?: return@repeat; plan.answered(Answer(q, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)) }
        assertEquals(listOf(r.to), plan.modules)
    }

    @Test fun resumeOfSixtySixThousandAnswersIsFast() {
        val car = engineOnly()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val plan = ScanPlan(true, ENGINE, longSweep = true)
        val answers = mutableListOf<Answer>()
        while (true) { val r = plan.next() ?: break; val a = car.answer(r); answers += a; plan.answered(a) }
        assertTrue(answers.size > 66_000)
        val t = System.nanoTime()
        val resumed = ScanPlan.resume(true, ENGINE, answers.dropLast(5), longSweep = true)
        assertTrue("took ${(System.nanoTime() - t) / 1_000_000} ms", (System.nanoTime() - t) < 5_000_000_000L)
        assertEquals(5, generateSequence { resumed.next()?.also { resumed.answered(car.answer(it)) } }.count())
    }

    @Test fun totalGrowsWhen22OpensUp() {
        val car = engineOnly()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val plan = ScanPlan(true, ENGINE, longSweep = true)
        var maxTotal = 0
        var n = 0
        while (true) { val r = plan.next() ?: break; plan.answered(car.answer(r)); maxTotal = maxOf(maxTotal, plan.total); n++ }
        assertTrue(plan.total >= plan.asked)
        assertTrue(maxTotal >= 65_536)
        assertEquals(plan.asked, plan.total)
    }

    /**
     * D54: a scan made before the long sweep was a step of its own went on into a module's Mode 22 sweep. Resumed under
     * today's plan, it stops at the first sweep row, which is set aside, and goes on with the next module.
     */
    @Test fun anOldScanStopsAtItsMode22Sweep() {
        val car = engineOnly()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        car.module(0x7E2)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val old = ScanPlan(true, ENGINE, longSweep = true)
        val answers = mutableListOf<Answer>()
        // the old plan: 7E1's sweep came before 7E2, as long sweep's does only after every module; cut it into 7E1's sweep
        val upTo7E1Sweep = run(ScanPlan(true, ENGINE), car).takeWhile { it.to != 0x7E2 || it.service != 0x01 }
        for (r in upTo7E1Sweep) answers += car.answer(r)
        answers += car.answer(Request.of(0x7E1, 0x22, 0xF1, 0x00)!!)
        val resumed = ScanPlan.resume(true, ENGINE, answers)
        assertEquals(answers.size - 1, resumed.resumedAnswers)
        assertEquals(0x7E2, resumed.next()!!.to)
        assertTrue(old.next() != null)
    }

    @Test fun moduleSilentOnAllFourProbesGetsNo22Sweep() {
        val car = engineOnly()
        car.module(0x7E1)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        for (p in listOf("22F190", "22F187", "22F189", "22F18C")) car.modules[0x7E1]!![p] = Silent
        val asked = afterSweep(run(ScanPlan(true, ENGINE), car)).filter { it.to == 0x7E1 && it.service == 0x22 }
        assertEquals(4, asked.size)
    }

    /** Refuses [services] and the Mode 22 probes with [code], as 7C6 did in the first scan on the car (2026-12-22). */
    private fun refusesAlike(car: Car, code: Int, vararg services: String) {
        val m = car.module(0x7E1)
        for (s in services) m[s] = code
        for (p in listOf("22F190", "22F187", "22F189", "22F18C")) m[p] = code
        for (b in 0..255) { m["1A%02X".format(b)] = Silent; m["21%02X".format(b)] = if (b < 28) Silent else code }
    }

    private val EVERY = arrayOf("0100", "020200", "03", "07", "0900", "0600", "0A", "1800FF00", "1802FF00", "1901FF", "1902FF", "190A", "1903")

    private fun offered(car: Car): List<Int> = ScanPlan(true, ENGINE).also { run(it, car) }.progress().mode22

    @Test fun aModuleThatRefusesEverythingAlikeIsNotOfferedTheLongSweep() {
        val car = engineOnly()
        refusesAlike(car, 0x22, *EVERY)
        car.modules[0x7E1]!!["1A88"] = listOf(0x5A, 0x88, 0xFF, 0xFF) // the one answer it gave
        assertEquals(emptyList<Int>(), offered(car))
        val asked = afterSweep(run(ScanPlan(true, ENGINE, longSweep = true), car)).filter { it.to == 0x7E1 && it.service == 0x22 }
        assertEquals("only the probes", 4, asked.size)
    }

    @Test fun aModuleThatRefusesEverythingButAnswersAProbeIsOffered() {
        val car = engineOnly()
        refusesAlike(car, 0x22, *EVERY)
        car.modules[0x7E1]!!["22F187"] = listOf(0x62, 0xF1, 0x87, 0x31)
        assertEquals(listOf(0x7E1), offered(car))
    }

    @Test fun aModuleThatRefusesMode22UnlikeTheRestIsOffered() {
        val car = engineOnly()
        refusesAlike(car, 0x22, *EVERY)
        car.modules[0x7E1]!!["22F187"] = 0x31
        assertEquals("one probe refused unlike the others", listOf(0x7E1), offered(car))
        refusesAlike(car, 0x22, *EVERY)
        car.modules[0x7E1]!!["03"] = 0x11
        assertEquals("another service refused as unsupported", listOf(0x7E1), offered(car))
    }

    @Test fun aModuleThatAnswersOtherServicesIsOffered() {
        val car = engineOnly()
        refusesAlike(car, 0x31, *EVERY)
        car.modules[0x7E1]!!["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        car.modules[0x7E1]!!["03"] = listOf(0x43, 0x00)
        assertEquals(listOf(0x7E1), offered(car))
    }

    @Test fun aModuleSilentOnMostServicesIsOffered() {
        val car = engineOnly()
        refusesAlike(car, 0x31) // only 21 and the probes are refused: too little to tell
        assertEquals(listOf(0x7E1), offered(car))
    }

    @Test fun moduleRefusingOneProbeWith0x31GetsTheSweep() {
        val car = engineOnly()
        car.module(0x7E1)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        car.modules[0x7E1]!!["22F190"] = 0x31
        for (p in listOf("22F187", "22F189", "22F18C")) car.modules[0x7E1]!![p] = 0x11
        val asked = afterSweep(run(ScanPlan(true, ENGINE, longSweep = true), car)).filter { it.to == 0x7E1 && it.service == 0x22 }
        assertEquals(65_536, asked.size)
    }

    @Test fun resumeOfAnUnknownCarScanSkipsTheFoundModuleInTheSweep() {
        val car = Car()
        car.module(ENGINE)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        car.module(0x7E1)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val whole = ScanPlan(true, null)
        val answers = mutableListOf<Answer>()
        val asked = mutableListOf<Request>()
        while (true) {
            val r = whole.next() ?: break
            asked += r
            val a = if (r.to == 0x7DF) Answer(r, Outcome.ANSWERED, null, 6, byteArrayOf(0x41, 0, 0, 0, 0, 0), 0, 0x7E8) else car.answer(r)
            answers += a; whole.answered(a)
        }
        val resumed = ScanPlan.resume(true, null, answers.take(100))
        assertEquals(100, resumed.resumedAnswers)
        assertEquals(listOf(ENGINE), resumed.modules)
        val rest = mutableListOf<Request>()
        while (true) { val r = resumed.next() ?: break; rest += r; resumed.answered(car.answer(r)) }
        assertEquals(asked.drop(100).map(::key), rest.map(::key))
        val sweepSize = ((0x700..0x7F7).count() - 2) * 3
        assertTrue(asked.subList(1, 1 + sweepSize).none { it.to == ENGINE || it.to == 0x7DF })
        assertEquals(ENGINE, asked[1 + sweepSize].to)
    }

    @Test fun resumeStopsAtTheFirstAnswerThePlanWouldNotAsk() {
        val car = engineOnly()
        val whole = ScanPlan(true, ENGINE)
        val answers = mutableListOf<Answer>()
        while (true) { val r = whole.next() ?: break; val a = car.answer(r); answers += a; whole.answered(a) }
        val foreign = Answer(Request.of(0x7E3, 0x03)!!, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)
        val done = answers.take(500) + foreign + answers.drop(501)
        val resumed = ScanPlan.resume(true, ENGINE, done)
        assertEquals(500, resumed.resumedAnswers)
        assertEquals(500, resumed.asked)
        assertEquals(key(answers[500].request), key(resumed.next()!!))
    }

    @Test fun mode09ChainsLikeMode01() {
        val car = Car()
        car.module(ENGINE).also {
            it["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
            it["0900"] = listOf(0x49, 0x00, 0x80, 0x00, 0x00, 0x01) // type 01 and 20
            it["0920"] = listOf(0x49, 0x20, 0x80, 0x00, 0x00, 0x01) // type 21 and 40
            it["0940"] = listOf(0x49, 0x40, 0, 0, 0, 0)
        }
        val m = run(ScanPlan(true, ENGINE), car).filter { it.to == ENGINE && it.service == 0x09 }.map { key(it).drop(4) }
        assertEquals(listOf("0900", "0920", "0940", "0901", "0921"), m)
    }

    @Test fun anEngineIdOutsideTheModuleRangeIsRefused() {
        assertTrue(runCatching { ScanPlan(true, 0x123) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { ScanPlan(true, 0x7F8) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue("the broadcast is not a module", runCatching { ScanPlan(true, 0x7DF) }.exceptionOrNull() is IllegalArgumentException)
        ScanPlan(true, 0x7F7)
    }

    // D52

    @Test fun theSweepFindsAModuleThatOnlyAnswers22F190EvenWithARefusal() {
        val car = engineOnly()
        car.module(0x7C0).also { it["0100"] = Silent; it["1A80"] = Silent; it["22F190"] = 0x11 }
        val plan = ScanPlan(true, ENGINE)
        run(plan, car)
        assertEquals(listOf(ENGINE, 0x7C0), plan.modules)
        val car2 = engineOnly()
        car2.module(0x7C0).also { it["0100"] = Silent; it["1A80"] = Silent; it["22F190"] = Silent }
        val plan2 = ScanPlan(true, ENGINE)
        run(plan2, car2)
        assertEquals(listOf(ENGINE), plan2.modules)
    }

    @Test fun theSweepWaitsOneHundredFiftyOnTheThirdQuestionToo() {
        val plan = ScanPlan(false, ENGINE)
        repeat(2) { val r = plan.next()!!; plan.answered(Answer(r, Outcome.NO_REPLY, null, 0, ByteArray(0), 0)) }
        val third = plan.next()!!
        assertEquals(0x22, third.service)
        assertEquals(150, plan.waitMs)
        assertEquals(3, plan.sweepTotal / ((0x700..0x7F7).count() - 2))
    }

    private fun troubled(): Car = engineOnly().apply {
        modules[ENGINE]!!.also {
            it["0600"] = listOf(0x46, 0x00, 0xC0, 0x00, 0x00, 0x01) // MIDs 01, 02 and 20
            it["0620"] = listOf(0x46, 0x20, 0x80, 0x00, 0x00, 0x00) // MID 21
            // 19 02: availability mask FF, then code + status records: a repeat, then a record cut short
            it["1902FF"] = listOf(0x59, 0x02, 0xFF, 0x12, 0x34, 0x56, 0x2F, 0xAB, 0xCD, 0xEF, 0x08, 0x12, 0x34, 0x56, 0x2F, 0x01, 0x02)
        }
    }

    @Test fun eachModuleIsAskedTheD52QuestionsBeforeMode22InOrder() {
        val m = run(ScanPlan(true, ENGINE), troubled()).filter { it.to == ENGINE }.map { key(it).drop(4) }
        // after 21 FF and before the Mode 22 probe, so a module that takes 22 does not keep its codes for an hour
        val tail = m.subList(m.indexOf("21FF") + 1, m.indexOf("22F190"))
        assertEquals(listOf(listOf("22F190", "22F187", "22F189", "22F18C")), listOf(m.takeLast(4)))
        assertEquals(listOf(
            "0600", "0620", "0601", "0602", "0621",
            "0A",
            "1800FF00", "1802FF00",
            "1901FF", "1902FF", "190A", "1903",
            "1904123456FF", "1906123456FF", "1904ABCDEFFF", "1906ABCDEFFF",
        ), tail)
    }

    @Test fun noD52FollowUpsWhenTheirListIsNotAnswered() {
        for (how in listOf<Any>(0x12, Silent)) {
            val car = troubled()
            car.modules[ENGINE]!!.also { it["0600"] = how; it["1902FF"] = how }
            val m = run(ScanPlan(true, ENGINE), car).filter { it.to == ENGINE }.map { key(it).drop(4) }
            assertEquals(listOf("0600"), m.filter { it.startsWith("06") })
            assertEquals(listOf("1901FF", "1902FF", "190A", "1903"), m.filter { it.startsWith("19") })
            assertTrue(m.containsAll(listOf("0A", "1800FF00", "1802FF00")))
        }
    }

    @Test fun troubleCodesComeBeforeTheLongMode22Sweep() {
        val car = troubled()
        car.module(0x7E1, accept22 = true)["0100"] = listOf(0x41, 0x00, 0, 0, 0, 0)
        val m = afterSweep(run(ScanPlan(true, ENGINE, longSweep = true), car)).filter { it.to == 0x7E1 }.map { key(it).drop(4) }
        assertTrue(m.indexOf("1903") < m.indexOf("22F190"))
        assertTrue(m.indexOf("22F190") > m.size - 65_536 - 1)
        assertEquals("22", m.last().take(2))
    }

    @Test fun atMostThirtyTwoCodesAreFollowedUpInReplyOrder() {
        val car = engineOnly()
        val records = (0 until 40).flatMap { listOf(0x10, it, 0x00, 0x08) }
        car.modules[ENGINE]!!["1902FF"] = listOf(0x59, 0x02, 0xFF) + records
        val m = run(ScanPlan(true, ENGINE), car).filter { it.to == ENGINE }.map { key(it).drop(4) }
        val follow = m.filter { it.startsWith("1904") || it.startsWith("1906") }
        assertEquals(64, follow.size)
        assertEquals((0 until 32).flatMap { listOf("190410%02X00FF".format(it), "190610%02X00FF".format(it)) }, follow)
    }

    @Test fun theTotalCountsTheD52QuestionsBeforeAModuleIsAsked() {
        val plan = ScanPlan(true, ENGINE)
        val r = plan.next()!!
        plan.answered(engineOnly().answer(r))
        val perModule = 1 + 1 + 2 + 1 + 256 + 256 + 4 + /* D52: */ 1 + 1 + 2 + 4
        assertEquals(1 + ((0x700..0x7F7).count() - 2) * 3 + perModule, plan.total)
        val car = troubled()
        var n = 0
        while (true) { val q = plan.next() ?: break; plan.answered(car.answer(q)); n++; assertTrue(plan.total >= plan.asked) }
        assertEquals(plan.asked, plan.total)
    }
}
