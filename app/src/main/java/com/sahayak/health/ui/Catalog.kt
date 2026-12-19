package com.sahayak.health.ui

import com.sahayak.health.core.LabIntent

/**
 * Every phone health check Healix offers, in one place for the home screen, the record,
 * the checks list and the walkthrough. [key] is how results are saved (LabStore).
 * [band] is the usual range when there is an agreed one; otherwise results are compared
 * only with the person's own earlier results.
 */
data class CheckInfo(
    val kind: LabIntent.Kind,
    val key: String,
    val icon: Ic,
    val en: String, val hi: String,
    val unitEn: String, val unitHi: String,
    val sensorEn: String, val sensorHi: String,
    val howEn: String, val howHi: String,
    val whyEn: String, val whyHi: String,
    val band: Pair<Double, Double>? = null,
    val lowerIsBetter: Boolean = false,
    val minutes: Int = 1,
)

object Catalog {
    val checks = listOf(
        CheckInfo(LabIntent.Kind.FINGER_PULSE, "pulse_finger", Ic.HEART, "Heart rate", "दिल की धड़कन", "beats a minute", "धड़कन प्रति मिनट",
            "Camera + flash", "कैमरा + फ़्लैश",
            "Fingertip on the back camera and flash for 30 seconds, sitting still.", "30 सेकंड पीछे के कैमरा और फ़्लैश पर उँगली, स्थिर बैठकर।",
            "Each heartbeat changes how much light passes through your fingertip. Also gives heart rate variability.",
            "हर धड़कन से उँगली से गुज़रने वाली रोशनी बदलती है। धड़कनों का अंतर (HRV) भी मिलता है।",
            band = 50.0 to 100.0),
        CheckInfo(LabIntent.Kind.FINGER_PULSE, "hrv", Ic.PULSE, "Heart rate variability", "धड़कनों का अंतर (HRV)", "ms (RMSSD)", "ms (RMSSD)",
            "Camera + flash", "कैमरा + फ़्लैश",
            "Measured during the heart rate check when the signal is good.", "धड़कन की जाँच में, अच्छे सिग्नल पर मापा जाता है।",
            "How much the time between beats varies; it rises with rest and fitness and falls with stress and illness. Compare with your own readings.",
            "धड़कनों के बीच का समय कितना बदलता है; आराम और फ़िटनेस से बढ़ता, तनाव और बीमारी से घटता है। अपनी रीडिंग से तुलना करें।"),
        CheckInfo(LabIntent.Kind.BREATHING, "breathing", Ic.LUNGS, "Breathing rate", "साँस की रफ़्तार", "breaths a minute", "साँस प्रति मिनट",
            "Motion sensor", "मोशन सेंसर",
            "Lie down with the phone on your chest for 60 seconds.", "लेटकर 60 सेकंड फ़ोन छाती पर रखें।",
            "The phone feels your chest rise and fall.", "फ़ोन छाती का उठना-गिरना महसूस करता है।",
            band = 12.0 to 20.0),
        CheckInfo(LabIntent.Kind.WALK_TEST, "walk_test", Ic.WALK, "Walk test (Up and Go)", "चलने की जाँच (उठो और चलो)", "seconds", "सेकंड",
            "Motion sensor", "मोशन सेंसर",
            "Stand up from a chair, walk 3 metres, turn, walk back and sit, phone in your pocket.",
            "कुर्सी से उठें, 3 मीटर चलें, मुड़ें, वापस आकर बैठें, फ़ोन जेब में।",
            "A standard falls check: 12 seconds or more is a sign of higher fall risk (CDC STEADI).",
            "गिरने के ख़तरे की मानक जाँच: 12 सेकंड या ज़्यादा ख़तरे का संकेत है (CDC STEADI)।",
            band = 0.0 to 12.0, lowerIsBetter = true),
        CheckInfo(LabIntent.Kind.SIT_TO_STAND, "sit_to_stand", Ic.CHAIR, "Leg strength (5 chair stands)", "पैरों की ताक़त (5 बार उठना)", "seconds", "सेकंड",
            "Motion sensor", "मोशन सेंसर",
            "Stand up from a chair and sit 5 times, phone held to your chest.", "फ़ोन छाती से लगाकर कुर्सी से 5 बार उठें-बैठें।",
            "Leg strength for daily life; over about 15 seconds is linked with more falls.",
            "रोज़ के कामों के लिए पैरों की ताक़त; 15 सेकंड से ज़्यादा गिरने के ख़तरे से जुड़ा है।",
            band = 0.0 to 15.0, lowerIsBetter = true),
        CheckInfo(LabIntent.Kind.BALANCE, "balance", Ic.BALANCE, "Balance", "संतुलन", "sway (lower is steadier)", "हिलना (कम यानी ज़्यादा स्थिर)",
            "Motion sensor", "मोशन सेंसर",
            "Stand with feet together for 20 seconds, phone held flat to your chest.", "20 सेकंड पैर मिलाकर खड़े रहें, फ़ोन छाती से लगाकर।",
            "How much your body sways; compare with your own earlier results.", "शरीर कितना हिलता है; अपने पिछले नतीजों से तुलना करें।",
            lowerIsBetter = true),
        CheckInfo(LabIntent.Kind.STEADINESS, "steadiness", Ic.HAND, "Hand steadiness", "हाथ की स्थिरता", "shake (lower is steadier)", "कंपन (कम यानी ज़्यादा स्थिर)",
            "Motion sensor", "मोशन सेंसर",
            "Hold the phone flat at arm's length for 15 seconds.", "15 सेकंड फ़ोन हाथ सीधा करके सपाट पकड़ें।",
            "Measures hand shake; a change over time is worth mentioning to a doctor.", "हाथ का कंपन मापता है; समय के साथ बदलाव हो तो डॉक्टर को बताएँ।",
            lowerIsBetter = true),
        CheckInfo(LabIntent.Kind.TAPPING, "tapping", Ic.TAP, "Finger tapping speed", "उँगली की रफ़्तार", "taps a second", "टैप प्रति सेकंड",
            "Touch screen", "टच स्क्रीन",
            "Tap two circles in turn as fast as you can for 10 seconds, each hand.", "10 सेकंड दो गोलों पर बारी-बारी जितना तेज़ हो टैप करें, हर हाथ से।",
            "Speed and rhythm of fine movement; compare with your own earlier results.", "बारीक हरकत की रफ़्तार और लय; अपने पिछले नतीजों से तुलना करें।"),
        CheckInfo(LabIntent.Kind.REACTION, "reaction", Ic.BOLT, "Reaction time", "प्रतिक्रिया समय", "milliseconds", "मिलीसेकंड",
            "Touch screen", "टच स्क्रीन",
            "Tap as soon as the circle turns green, 5 times.", "गोला हरा होते ही टैप करें, 5 बार।",
            "Alertness; it slows with tiredness, poor sleep and some medicines.", "सतर्कता; थकान, कम नींद और कुछ दवाओं से धीमी होती है।",
            lowerIsBetter = true),
        CheckInfo(LabIntent.Kind.NEAR_VISION, "near_vision", Ic.EYE, "Near vision", "पास की नज़र", "", "",
            "Screen", "स्क्रीन",
            "Say which way the letter E points, each eye, phone 40 cm away.", "E किस तरफ़ है बताइए, हर आँख से, फ़ोन 40 सेमी दूर।",
            "Reading vision; a drop is a reason for an eye check.", "पढ़ने की नज़र; कम हो तो आँखों की जाँच करवाएँ।"),
        CheckInfo(LabIntent.Kind.FACE_PULSE, "pulse_face", Ic.FACE, "Heart rate from your face (experimental)", "चेहरे से धड़कन (प्रयोग)", "beats a minute", "धड़कन प्रति मिनट",
            "Front camera", "सामने का कैमरा",
            "Look at the front camera in good light for 30 seconds.", "अच्छी रोशनी में 30 सेकंड सामने के कैमरे को देखें।",
            "Tiny colour changes in your face; less accurate than the fingertip.", "चेहरे के रंग में बारीक बदलाव; उँगली से कम सटीक।",
            band = 50.0 to 100.0),
    )

    fun byKind(k: LabIntent.Kind) = checks.firstOrNull { it.kind == k }
    fun byKey(k: String) = checks.firstOrNull { it.key == k }
}
