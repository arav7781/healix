package com.sahayak.health.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SymptomsTest {
    @Test fun everydayHeadacheIsNotAnEmergency() {
        for (t in listOf("I m having headache", "Just headache", "sir dard ho raha hai", "मेरे सिर में दर्द है", "I have a headache")) {
            assertEquals(t, SymptomCare.Kind.HEADACHE, SymptomCare.match(t))
            assertFalse(t, Urgency.urgent(t))
            assertNull(t, RedFlags.check(t))
        }
    }

    @Test fun otherEverydaySymptoms() {
        assertEquals(SymptomCare.Kind.FEVER, SymptomCare.match("mujhe bukhar hai"))
        assertEquals(SymptomCare.Kind.COUGH_COLD, SymptomCare.match("khansi aa rahi hai"))
        assertEquals(SymptomCare.Kind.STOMACH, SymptomCare.match("pet mein dard hai"))
        assertNull(SymptomCare.match("kitne baje hain"))
    }

    @Test fun urgentWordsStillEscalate() {
        assertNotNull(RedFlags.check("worst headache of my life"))
        assertTrue(Urgency.urgent("sudden severe headache and I can't see properly"))
        assertTrue(Urgency.urgent("bahut tez sir dard"))
        assertTrue(Urgency.urgent("I have chest pain"))
        assertTrue(Urgency.urgent("hit my head and now headache"))
    }

    @Test fun adviceNamesWarningSignsAndNoMedicine() {
        for (k in SymptomCare.Kind.values()) for (hi in listOf(false, true)) {
            val a = SymptomCare.advice(k, hi)
            assertTrue(a.length > 80)
            assertFalse(a.lowercase().contains("paracetamol"))
            assertFalse(a.lowercase().contains("mg"))
        }
    }
}
