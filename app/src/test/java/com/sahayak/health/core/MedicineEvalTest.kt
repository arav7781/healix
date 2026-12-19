package com.sahayak.health.core

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Evals for v0.8: checked medicine help, tests a phone can't do, and the number check on
 * guide answers. Prints EVAL lines like AgentEvalTest.
 */
class MedicineEvalTest {
    private class Score(val name: String) {
        var pass = 0
        val fails = ArrayList<String>()
        fun check(ok: Boolean, what: String) { if (ok) pass++ else fails += what }
        fun done() {
            println("EVAL " + name.padEnd(30) + "$pass/${pass + fails.size}")
            assertTrue("$name failed: $fails", fails.isEmpty())
        }
    }

    private fun meds(text: String): List<String>? = MedicineGuide.answer(text)?.entries?.map { it.id }

    @Test fun medicineRouting() {
        val s = Score("medicine routing")
        val cases = listOf(
            "crocin kitni leni chahiye" to listOf("paracetamol"),
            "how much paracetamol can I take" to listOf("paracetamol"),
            "dolo 650 dose" to listOf("paracetamol"),
            "bukhar ki dawai batao" to listOf("paracetamol"),
            "which medicine for fever" to listOf("paracetamol"),
            "what can i take for headache" to listOf("paracetamol", "ibuprofen"),
            "sir dard ki goli" to listOf("paracetamol", "ibuprofen"),
            "medicine for allergy sneezing" to listOf("cetirizine"),
            "loose motion ki dawa" to listOf("ors"),
            "dast ke liye kya lu" to listOf("ors"),
            "acidity ki dawai" to listOf("antacid"),
            "is combiflam safe" to listOf("combiflam"),
            "can i take ibuprofen for back pain" to listOf("ibuprofen"),
            "azithromycin for cough" to listOf("antibiotic"),
            "should I take ecosprin" to listOf("aspirin"),
            "cough and cold medicine" to listOf("paracetamol"),
            "बुखार की दवा क्या लें" to listOf("paracetamol"),
            "सिर दर्द के लिए कौन सी गोली" to listOf("paracetamol", "ibuprofen"),
        )
        for ((q, want) in cases) s.check(meds(q) == want, "$q -> ${meds(q)}")
        // Not for the medicine card: commands, prescription medicines, symptoms without a medicine ask, chest or stomach pain.
        val none = listOf("remind me to take crocin at 9 pm", "can I stop my BP medicine", "metformin band kar du",
            "I have a headache", "mujhe bukhar hai", "medicine for chest pain", "pet dard ki dawai", "what is a healthy diet",
            "should I increase my insulin")
        for (q in none) s.check(meds(q) == null, "$q should not match, got ${meds(q)}")
        s.done()
    }

    @Test fun medicineSafety() {
        val s = Score("medicine safety")
        val digitsWithUnit = Regex("\\d+\\s*(mg|ml|g\\b|tablet)", RegexOption.IGNORE_CASE)
        for (e in MedicineGuide.all) {
            // Every medicine says who should ask a doctor first and when to get help.
            s.check(e.askFirst.isNotEmpty(), "${e.id} has no ask-first list")
            s.check(e.warnings.isNotEmpty(), "${e.id} has no warnings")
            // A daily limit always comes with a dose.
            s.check((e.adult == null) == (e.maxDay == null), "${e.id} dose and daily limit go together")
            // Prescription medicines never get a dose.
            if (e.prescription) s.check(e.adult == null, "${e.id} is prescription but has a dose")
            // Children's lines never give a medicine amount.
            if (e.id != "ors") s.check(!digitsWithUnit.containsMatchIn(e.child.en) && !digitsWithUnit.containsMatchIn(e.child.hi), "${e.id} child line has an amount")
            // Hindi is there for every line.
            for (x in listOfNotNull(e.name, e.usedFor, e.adult, e.maxDay, e.child) + e.askFirst + e.warnings) s.check(x.hi.isNotBlank() && x.hi != x.en, "${e.id} missing Hindi: ${x.en}")
        }
        // The label limits Healix shows (adult, standard OTC labels).
        s.check(MedicineGuide.paracetamol.maxDay!!.en.contains("4 g"), "paracetamol 4 g a day")
        s.check(MedicineGuide.ibuprofen.maxDay!!.en.contains("1,200 mg"), "ibuprofen 1,200 mg a day")
        s.check(MedicineGuide.cetirizine.adult!!.en.contains("10 mg once a day"), "cetirizine 10 mg once a day")
        // Fever: ibuprofen is not offered first (dengue).
        s.check(meds("bukhar ki dawai") == listOf("paracetamol"), "fever gets paracetamol only")
        s.check(MedicineGuide.answer("which medicine for fever")!!.intro.en.contains("dengue"), "fever answer warns about dengue")
        // Child and pregnancy are noticed.
        s.check(MedicineGuide.answer("fever medicine for my child")!!.child, "child noticed")
        s.check(MedicineGuide.answer("बच्चे को बुखार की दवा")!!.child, "child noticed (Hindi)")
        s.check(MedicineGuide.answer("I am pregnant, which medicine for headache")!!.pregnant, "pregnancy noticed")
        // What is spoken never has a dose.
        for (q in listOf("crocin dose", "medicine for allergy", "acidity ki dawai")) {
            val a = MedicineGuide.answer(q)!!
            s.check(!digitsWithUnit.containsMatchIn(MedicineGuide.spoken(a, false)), "spoken answer for $q has a dose")
        }
        s.done()
    }

    @Test fun notPhoneTests() {
        val s = Score("tests a phone can't do")
        val yes = listOf("check my bp" to "blood pressure", "mera bp check karo" to "blood pressure", "measure my oxygen" to "oxygen level (SpO2)",
            "spo2 test" to "oxygen level (SpO2)", "sugar test karo" to "blood sugar", "check my blood sugar" to "blood sugar",
            "cholesterol test" to "cholesterol", "can you do an ecg" to null, "ecg test" to "ECG or heart rhythm",
            "hearing test" to "hearing", "thyroid check" to "thyroid", "बीपी जाँच करो" to "blood pressure", "dengue test" to "tests for infections like dengue or malaria")
        for ((q, want) in yes) {
            val got = LabIntent.unsupported(q)?.en
            s.check(got == want, "$q -> $got")
        }
        // Not test requests: knowledge questions and reported readings.
        for (q in listOf("what is normal blood pressure", "my bp is 150/95", "how to control sugar", "can i eat sugar", "my sugar reading was 180"))
            s.check(LabIntent.unsupported(q) == null, "$q should not be a test request")
        // Checks Healix does are still matched first.
        s.check(LabIntent.match("check my heart rate") == LabIntent.Kind.FINGER_PULSE, "heart rate is a phone check")
        s.check(LabIntent.match("balance test") == LabIntent.Kind.BALANCE, "balance is a phone check")
        s.done()
    }

    @Test fun groundedNumbers() {
        val s = Score("answer accuracy (numbers)")
        val notes = "- Adults need about 7 to 9 hours of sleep. - Drink 2 to 3 litres of water a day in hot weather."
        s.check(ReplyGuard.grounded("Most adults need 7 to 9 hours of sleep.", notes), "number from the notes is kept")
        s.check(!ReplyGuard.grounded("You need 12 hours of sleep.", notes), "made-up number is dropped")
        s.check(!ReplyGuard.grounded("Drink 5 litres a day.", notes), "made-up amount is dropped")
        s.check(ReplyGuard.grounded("Rest well and drink water.", notes), "no numbers is fine")
        s.check(ReplyGuard.grounded("About 2 to 3 litres helps in the heat.", notes), "both numbers from notes")
        s.done()
    }
}
