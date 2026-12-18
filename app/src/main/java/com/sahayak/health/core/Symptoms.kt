package com.sahayak.health.core

/**
 * Everyday symptoms ("I have a headache", "bukhar hai") get calm general advice and
 * the warning signs to watch for, not the emergency card. No diagnosis, no medicine
 * names or doses: Healix never changes medicines.
 *
 * The emergency card still opens for red-flag words (RedFlags) and when the person's
 * own words sound urgent (Urgency).
 */
object Urgency {
    private val words = listOf(
        "severe", "unbearable", "worst", "sudden", "very bad", "very high", "extreme", "emergency", "ambulance",
        "help me", "accident", "bleeding", "blood", "can't move", "cannot move", "confused", "confusion", "collapse",
        "fell down", "fall down", "head injury", "hit my head", "stiff neck", "numb", "weakness on one side", "vomiting blood",
        "bahut tez", "bahut zyada", "bahut jyada", "asahniya", "achanak", "khoon", "chot", "bachao", "madad karo",
        "बहुत तेज़", "बहुत तेज", "बहुत ज़्यादा", "बहुत ज्यादा", "असहनीय", "अचानक", "खून", "ख़ून", "चोट", "बचाओ", "मदद करो", "एम्बुलेंस",
    )

    /** True when the words themselves sound like an emergency. */
    fun urgent(text: String): Boolean {
        if (RedFlags.check(text) != null) return true
        val t = text.lowercase()
        return words.any { t.contains(it) }
    }
}

object SymptomCare {
    enum class Kind { HEADACHE, FEVER, COUGH_COLD, STOMACH, BODY_ACHE }

    private val keys = mapOf(
        Kind.HEADACHE to listOf("headache", "head ache", "head pain", "head is paining", "migraine", "sir dard", "sar dard", "sir me dard",
            "sir mein dard", "sar me dard", "sar mein dard", "sir dukh", "सिर दर्द", "सिरदर्द", "सर दर्द", "सिर में दर्द", "सर में दर्द"),
        Kind.FEVER to listOf("fever", "temperature", "bukhar", "bukhaar", "taap", "बुखार", "बुख़ार", "ताप"),
        Kind.COUGH_COLD to listOf("cough", "cold", "sore throat", "runny nose", "khansi", "khaansi", "zukam", "jukam", "nazla", "gala kharab",
            "खाँसी", "खांसी", "ज़ुकाम", "जुकाम", "गला ख़राब", "गला खराब"),
        Kind.STOMACH to listOf("stomach ache", "stomach pain", "tummy", "loose motion", "diarrhea", "diarrhoea", "acidity", "gas problem",
            "vomit", "nausea", "pet dard", "pet me dard", "pet mein dard", "dast", "ulti", "पेट दर्द", "पेट में दर्द", "दस्त", "उल्टी", "एसिडिटी"),
        Kind.BODY_ACHE to listOf("body ache", "body pain", "tired", "weakness", "fatigue", "badan dard", "thakan", "kamzori",
            "बदन दर्द", "थकान", "कमज़ोरी", "कमजोरी"),
    )

    /** Which everyday symptom the words mention, if any. */
    fun match(text: String): Kind? {
        val t = text.lowercase()
        return Kind.values().firstOrNull { k -> keys.getValue(k).any { t.contains(it) } }
    }

    fun advice(kind: Kind, hindi: Boolean): String = when (kind) {
        Kind.HEADACHE -> Lang.t(hindi,
            "Sorry you have a headache. Rest in a quiet, dim room, drink some water, and eat something if you skipped a meal. " +
                "Screens, poor sleep and stress often make it worse.\n\n" +
                "Get medical help now if it's the worst headache you've ever had, came on suddenly, follows a head injury, " +
                "or comes with fever and a stiff neck, weakness, confusion, or trouble speaking or seeing. " +
                "If headaches keep coming back, see a doctor.",
            "सिर दर्द के लिए अफ़सोस है। शांत, कम रोशनी वाले कमरे में आराम करें, पानी पिएँ, और खाना छूटा हो तो कुछ खा लें। " +
                "स्क्रीन, कम नींद और तनाव से यह बढ़ सकता है।\n\n" +
                "तुरंत डॉक्टर की मदद लें अगर यह अब तक का सबसे तेज़ दर्द है, अचानक शुरू हुआ, सिर पर चोट के बाद हुआ, " +
                "या साथ में बुख़ार और गर्दन में अकड़न, कमज़ोरी, उलझन, या बोलने या देखने में दिक़्क़त है। बार-बार हो तो डॉक्टर को दिखाएँ।")
        Kind.FEVER -> Lang.t(hindi,
            "Rest, drink plenty of fluids and wear light clothes. A thermometer reading helps the doctor if you need one.\n\n" +
                "See a doctor if the fever lasts more than 3 days or is very high. Get help now for a stiff neck, a rash that doesn't fade, " +
                "confusion, trouble breathing, or any fever in a baby under 3 months.",
            "आराम करें, ख़ूब पानी और तरल लें और हल्के कपड़े पहनें। थर्मामीटर से नापा तापमान डॉक्टर के काम आता है।\n\n" +
                "बुख़ार 3 दिन से ज़्यादा रहे या बहुत तेज़ हो तो डॉक्टर को दिखाएँ। गर्दन में अकड़न, न मिटने वाले दाने, " +
                "उलझन, साँस में दिक़्क़त, या 3 महीने से छोटे बच्चे को बुख़ार हो तो तुरंत मदद लें।")
        Kind.COUGH_COLD -> Lang.t(hindi,
            "Warm fluids, steam and rest usually help a cold or cough settle in a week or two.\n\n" +
                "See a doctor if a cough lasts more than 3 weeks. Get help now for trouble breathing, chest pain, or coughing up blood.",
            "गरम पानी या तरल, भाप और आराम से सर्दी-खाँसी अक्सर एक-दो हफ़्ते में ठीक हो जाती है।\n\n" +
                "खाँसी 3 हफ़्ते से ज़्यादा रहे तो डॉक्टर को दिखाएँ। साँस में दिक़्क़त, सीने में दर्द या खाँसी में ख़ून हो तो तुरंत मदद लें।")
        Kind.STOMACH -> Lang.t(hindi,
            "Sip water or ORS often, eat light, plain food, and rest.\n\n" +
                "Get medical help if the pain is severe or keeps getting worse, you can't keep water down, there's blood in vomit or stool, " +
                "or there are signs of dehydration like very little urine or dizziness.",
            "पानी या ORS थोड़ा-थोड़ा बार-बार पिएँ, हल्का सादा खाना खाएँ और आराम करें।\n\n" +
                "दर्द बहुत तेज़ हो या बढ़ता जाए, पानी भी न रुके, उल्टी या मल में ख़ून हो, या पानी की कमी के लक्षण " +
                "(बहुत कम पेशाब, चक्कर) हों तो डॉक्टर की मदद लें।")
        Kind.BODY_ACHE -> Lang.t(hindi,
            "Rest, drink water, eat regular meals and try to sleep well tonight.\n\n" +
                "If the tiredness or aches last more than two weeks, or come with fever, weight loss or breathlessness, see a doctor.",
            "आराम करें, पानी पिएँ, समय पर खाना खाएँ और आज रात अच्छी नींद लें।\n\n" +
                "थकान या दर्द दो हफ़्ते से ज़्यादा रहे, या साथ में बुख़ार, वज़न कम होना या साँस फूलना हो तो डॉक्टर को दिखाएँ।")
    }

    /** When the model asked for the emergency card but nothing in the words sounds urgent. */
    fun gentleCheck(hindi: Boolean): String = Lang.t(hindi,
        "I'm here. If you feel very unwell, are hurt, or it's getting worse quickly, call 112 or ask someone near you for help. " +
            "Otherwise, tell me a little more about how you feel.",
        "मैं यहीं हूँ। अगर तबीयत बहुत ख़राब है, चोट लगी है या हालत जल्दी बिगड़ रही है, तो 112 पर फ़ोन करें या पास में किसी से मदद माँगें। " +
            "नहीं तो मुझे थोड़ा और बताइए कि कैसा लग रहा है।")
}
