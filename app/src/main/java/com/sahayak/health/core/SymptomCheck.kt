package com.sahayak.health.core

/**
 * The symptom check agent's rules: a few questions, then how urgent it is and what to do.
 *
 * It never names a disease. It does what a triage nurse's first questions do: look for
 * warning signs, weigh how long and how bad, who it is for and their conditions, and pick
 * one of four levels (call 112 now, see a doctor today, see a doctor in a day or two, look
 * after yourself at home and watch). The warning-sign questions follow common public
 * guidance (WHO, NHS, India's national health portal) for each kind of complaint.
 * Everything here is plain code, so every path is covered by tests.
 */
object SymptomCheck {

    enum class Area { FEVER, HEADACHE, COUGH_COLD, BREATHING, CHEST, STOMACH, DIZZY, BODY_PAIN, SKIN, URINE, OTHER }
    enum class Duration { TODAY, DAYS_1_3, DAYS_4_7, OVER_WEEK }
    enum class Severity { MILD, MODERATE, SEVERE }
    enum class AgeGroup { UNDER_5, CHILD, ADULT, OLDER }
    enum class Condition { PREGNANT, DIABETES, HEART, BP, LUNG, NONE }
    /** From most to least urgent. */
    enum class Level { EMERGENCY, DOCTOR_TODAY, DOCTOR_SOON, SELF_CARE }

    /** One yes/no warning-sign question; a yes sets at least [level]. */
    data class Flag(val id: String, val en: String, val hi: String, val level: Level) {
        fun text(hindi: Boolean) = if (hindi) hi else en
    }

    data class Answers(
        val area: Area,
        val age: AgeGroup,
        val duration: Duration,
        val severity: Severity,
        val flagsYes: Set<String>,
        val conditions: Set<Condition>,
        /** What the person said, in their words (for the doctor's note). */
        val said: String = "",
    )

    data class Result(
        val level: Level,
        /** Why this level, one short line each. */
        val because: List<String>,
        /** What to do now. */
        val care: List<String>,
        /** Questions to keep asking: a yes to any means get help at once. */
        val watchFor: List<String>,
        /** A short note to show or read to a doctor. */
        val doctorNote: String,
    )

    fun areaName(a: Area, hindi: Boolean): String = when (a) {
        Area.FEVER -> Lang.t(hindi, "Fever", "बुख़ार")
        Area.HEADACHE -> Lang.t(hindi, "Headache", "सिर दर्द")
        Area.COUGH_COLD -> Lang.t(hindi, "Cough or cold", "खाँसी या ज़ुकाम")
        Area.BREATHING -> Lang.t(hindi, "Breathlessness", "साँस फूलना")
        Area.CHEST -> Lang.t(hindi, "Chest pain", "सीने में दर्द")
        Area.STOMACH -> Lang.t(hindi, "Stomach problem", "पेट की तकलीफ़")
        Area.DIZZY -> Lang.t(hindi, "Dizziness or fainting", "चक्कर या बेहोशी")
        Area.BODY_PAIN -> Lang.t(hindi, "Body, joint or back pain", "बदन, जोड़ या कमर दर्द")
        Area.SKIN -> Lang.t(hindi, "Rash or itching", "दाने या खुजली")
        Area.URINE -> Lang.t(hindi, "Urine problem", "पेशाब की तकलीफ़")
        Area.OTHER -> Lang.t(hindi, "Something else", "कुछ और")
    }

    fun levelTitle(l: Level, hindi: Boolean): String = when (l) {
        Level.EMERGENCY -> Lang.t(hindi, "Get emergency help now", "अभी इमरजेंसी मदद लें")
        Level.DOCTOR_TODAY -> Lang.t(hindi, "See a doctor today", "आज ही डॉक्टर को दिखाएँ")
        Level.DOCTOR_SOON -> Lang.t(hindi, "See a doctor in the next day or two", "अगले एक-दो दिन में डॉक्टर को दिखाएँ")
        Level.SELF_CARE -> Lang.t(hindi, "Care at home and keep watch", "घर पर देखभाल करें और नज़र रखें")
    }

    private val keys: List<Pair<Area, List<String>>> = listOf(
        Area.CHEST to listOf("chest pain", "chest tight", "chest heavy", "seene", "seena", "sine me dard", "chhati", "chati me dard",
            "सीने", "सीना", "छाती में दर्द", "छाती"),
        Area.BREATHING to listOf("breathless", "short of breath", "shortness of breath", "can't breathe", "difficulty breathing", "wheez",
            "saans phool", "sans phool", "saans lene", "saans nahi", "साँस फूल", "सांस फूल", "साँस लेने", "सांस लेने"),
        Area.HEADACHE to listOf("headache", "head ache", "head pain", "migraine", "sir dard", "sar dard", "sir me dard", "sir mein dard",
            "sar me dard", "sar mein dard", "सिर दर्द", "सिरदर्द", "सर दर्द", "सिर में दर्द"),
        Area.FEVER to listOf("fever", "temperature", "bukhar", "bukhaar", "taap", "बुखार", "बुख़ार", "ताप"),
        Area.COUGH_COLD to listOf("cough", "cold", "sore throat", "runny nose", "khansi", "khaansi", "zukam", "jukam", "nazla",
            "gala kharab", "खाँसी", "खांसी", "ज़ुकाम", "जुकाम", "गला"),
        Area.STOMACH to listOf("stomach", "tummy", "loose motion", "diarrhea", "diarrhoea", "acidity", "vomit", "nausea", "constipation",
            "pet dard", "pet me dard", "pet mein dard", "dast", "ulti", "kabz", "पेट", "दस्त", "उल्टी", "एसिडिटी", "कब्ज़"),
        Area.DIZZY to listOf("dizzy", "dizziness", "giddy", "faint", "vertigo", "chakkar", "behosh", "चक्कर", "बेहोश"),
        Area.SKIN to listOf("rash", "itch", "hives", "skin", "daane", "dane", "khujli", "दाने", "खुजली", "त्वचा"),
        Area.URINE to listOf("urine", "urinat", "peeing", "burning pee", "peshab", "pesab", "पेशाब"),
        Area.BODY_PAIN to listOf("back pain", "joint", "knee", "body ache", "body pain", "muscle", "leg pain", "neck pain", "shoulder",
            "kamar dard", "ghutne", "badan dard", "jodon", "कमर दर्द", "घुटने", "बदन दर्द", "जोड़", "पैर में दर्द"),
    )

    /** Which kind of complaint the words describe, if any. */
    fun detect(text: String): Area? {
        val t = " " + text.lowercase() + " "
        return keys.firstOrNull { (_, ws) -> ws.any { t.contains(it) } }?.first
    }

    /** "for 3 days", "2 din se", "since yesterday", "ek hafte se": how long, when the words say it. */
    fun detectDuration(text: String): Duration? {
        val t = text.lowercase()
        if (listOf("today", "since morning", "just now", "aaj", "subah se", "आज", "सुबह से", "abhi").any { t.contains(it) }) return Duration.TODAY
        if (listOf("yesterday", "kal se", "कल से").any { t.contains(it) }) return Duration.DAYS_1_3
        if (listOf("week", "hafte", "hafta", "हफ़्ते", "हफ्ते", "month", "mahine", "महीने").any { t.contains(it) }) return Duration.OVER_WEEK
        Regex("(\\d+)\\s*(day|days|din|दिन)").find(t)?.let {
            val d = it.groupValues[1].toInt()
            return when { d <= 0 -> Duration.TODAY; d <= 3 -> Duration.DAYS_1_3; d <= 7 -> Duration.DAYS_4_7; else -> Duration.OVER_WEEK }
        }
        return null
    }

    private fun f(id: String, en: String, hi: String, level: Level) = Flag(id, en, hi, level)
    private val E = Level.EMERGENCY
    private val T = Level.DOCTOR_TODAY

    /** The warning-sign questions for each kind of complaint (2 to 4, most serious first). */
    fun flags(area: Area): List<Flag> = when (area) {
        Area.FEVER -> listOf(
            f("stiff_neck", "Is there a stiff neck, confusion, or a rash that doesn't fade when pressed?", "क्या गर्दन में अकड़न, उलझन, या दबाने पर न मिटने वाले दाने हैं?", E),
            f("bleeding", "Any bleeding from gums or nose, blood in vomit, or black stools?", "क्या मसूड़ों या नाक से ख़ून, उल्टी में ख़ून, या काला मल है?", E),
            f("breath", "Is there trouble breathing?", "क्या साँस लेने में दिक़्क़त है?", E),
            f("dry", "Very little urine, or unable to keep fluids down?", "क्या बहुत कम पेशाब आ रहा है, या पानी भी नहीं रुक रहा?", T),
        )
        Area.HEADACHE -> listOf(
            f("thunder", "Did it start suddenly, like the worst headache ever?", "क्या यह अचानक शुरू हुआ, अब तक का सबसे तेज़ दर्द?", E),
            f("stroke", "Any weakness or numbness, face drooping, or trouble speaking or seeing?", "क्या कमज़ोरी या सुन्नपन, चेहरा टेढ़ा, या बोलने या देखने में दिक़्क़त है?", E),
            f("neck_fever", "Fever with a stiff neck?", "क्या बुख़ार के साथ गर्दन में अकड़न है?", E),
            f("injury", "Did it start after a fall or a blow to the head?", "क्या यह गिरने या सिर पर चोट के बाद शुरू हुआ?", T),
        )
        Area.COUGH_COLD -> listOf(
            f("blue", "Trouble breathing, or lips or face turning blue?", "क्या साँस में दिक़्क़त, या होंठ या चेहरा नीला पड़ रहा है?", E),
            f("blood", "Coughing up blood?", "क्या खाँसी में ख़ून आ रहा है?", T),
            f("chest", "Chest pain when breathing or coughing?", "क्या साँस लेते या खाँसते समय सीने में दर्द है?", T),
        )
        Area.BREATHING -> listOf(
            f("speak", "Too breathless to speak in full sentences, or lips turning blue?", "क्या इतनी साँस फूली है कि पूरा वाक्य न बोल पाएँ, या होंठ नीले पड़ रहे हैं?", E),
            f("chest", "Chest pain, or a racing or pounding heart with it?", "क्या साथ में सीने में दर्द, या दिल बहुत तेज़ धड़क रहा है?", E),
            f("worse", "Getting worse quickly over minutes or hours?", "क्या यह कुछ मिनट या घंटों में तेज़ी से बिगड़ रहा है?", E),
            f("legs", "Swollen legs, or breathless when lying flat?", "क्या पैरों में सूजन है, या लेटने पर साँस फूलती है?", T),
        )
        Area.CHEST -> listOf(
            f("heavy", "Is the pain heavy or tight, or spreading to the arm, jaw, neck or back?", "क्या दर्द भारी या कसाव जैसा है, या बाँह, जबड़े, गर्दन या पीठ तक जा रहा है?", E),
            f("sweat", "With sweating, breathlessness, sickness or fainting?", "क्या साथ में पसीना, साँस फूलना, जी मिचलाना या बेहोशी है?", E),
            f("rest", "Did it start at rest, or has it lasted more than 15 minutes?", "क्या यह आराम में शुरू हुआ, या 15 मिनट से ज़्यादा रहा?", E),
        )
        Area.STOMACH -> listOf(
            f("blood", "Vomiting blood, or black or bloody stools?", "क्या उल्टी में ख़ून, या काला या ख़ूनी मल है?", E),
            f("severe", "Very bad pain that doesn't ease, or a hard, swollen belly?", "क्या बहुत तेज़ दर्द जो कम नहीं होता, या पेट सख़्त और फूला हुआ है?", E),
            f("dry", "Can't keep water down, very little urine, or very dizzy?", "क्या पानी भी नहीं रुक रहा, बहुत कम पेशाब, या बहुत चक्कर?", T),
            f("fever", "High fever with it?", "क्या साथ में तेज़ बुख़ार है?", T),
        )
        Area.DIZZY -> listOf(
            f("stroke", "Any weakness or numbness, face drooping, or slurred speech?", "क्या कमज़ोरी या सुन्नपन, चेहरा टेढ़ा, या लड़खड़ाती बोली है?", E),
            f("chest", "Chest pain, breathlessness, or a racing heart?", "क्या सीने में दर्द, साँस फूलना, या दिल बहुत तेज़ धड़कना है?", E),
            f("fainted", "Did you faint or black out?", "क्या आप बेहोश हुए या आँखों के आगे अँधेरा छाया?", T),
            f("fall", "Did you fall and hurt yourself?", "क्या आप गिरे और चोट लगी?", T),
        )
        Area.BODY_PAIN -> listOf(
            f("injury", "After a fall or injury, can't move it or put weight on it?", "क्या गिरने या चोट के बाद उसे हिला नहीं पा रहे या उस पर वज़न नहीं डाल पा रहे?", T),
            f("hot_joint", "A red, hot, swollen joint, or fever with the pain?", "क्या जोड़ लाल, गरम और सूजा है, या दर्द के साथ बुख़ार है?", T),
            f("calf", "One calf swollen, warm and painful?", "क्या एक पिंडली सूजी, गरम और दर्द वाली है?", T),
            f("numb", "New numbness in the legs, or trouble controlling bladder or bowels?", "क्या पैरों में नया सुन्नपन, या पेशाब या मल पर क़ाबू नहीं?", E),
        )
        Area.SKIN -> listOf(
            f("swell", "Swelling of the lips, face or tongue, or trouble breathing?", "क्या होंठ, चेहरा या जीभ सूज रहे हैं, या साँस में दिक़्क़त है?", E),
            f("fever", "A rash with fever, or a rash that doesn't fade when pressed?", "क्या दानों के साथ बुख़ार है, या दबाने पर दाने नहीं मिटते?", T),
            f("spread", "Spreading fast, blisters, or skin peeling?", "क्या तेज़ी से फैल रहे हैं, छाले हैं, या त्वचा उतर रही है?", T),
        )
        Area.URINE -> listOf(
            f("none", "Unable to pass urine at all?", "क्या पेशाब बिल्कुल नहीं हो रहा?", T),
            f("kidney", "Fever, shivering, or pain in the side or back?", "क्या बुख़ार, कँपकँपी, या कमर के किनारे दर्द है?", T),
            f("blood", "Blood in the urine?", "क्या पेशाब में ख़ून है?", T),
        )
        Area.OTHER -> listOf(
            f("very_unwell", "Feeling very unwell, confused, or too weak to get up?", "क्या तबीयत बहुत ख़राब है, उलझन है, या उठने की ताक़त नहीं?", T),
            f("worse", "Getting worse quickly?", "क्या हालत तेज़ी से बिगड़ रही है?", T),
        )
    }

    fun assess(a: Answers, hindi: Boolean): Result {
        var level = Level.SELF_CARE
        val because = ArrayList<String>()
        fun raise(to: Level, why: String) {
            if (to.ordinal < level.ordinal) level = to
            if (to.ordinal <= Level.DOCTOR_SOON.ordinal) because += why
        }
        // 1. Warning signs.
        for (fl in flags(a.area)) if (fl.id in a.flagsYes) raise(fl.level, Lang.t(hindi, "You said yes to: ", "आपने हाँ कहा: ") + fl.text(hindi))
        // 2. Some complaints always deserve a doctor's look.
        when (a.area) {
            Area.CHEST -> raise(Level.DOCTOR_TODAY, Lang.t(hindi, "Chest pain should always be checked by a doctor.", "सीने का दर्द हमेशा डॉक्टर को दिखाना चाहिए।"))
            Area.BREATHING -> raise(if (a.severity == Severity.MILD) Level.DOCTOR_SOON else Level.DOCTOR_TODAY,
                Lang.t(hindi, "New breathlessness needs a doctor's check.", "नई साँस फूलने की तकलीफ़ डॉक्टर को दिखानी चाहिए।"))
            Area.FEVER -> if (a.age == AgeGroup.UNDER_5) raise(Level.DOCTOR_TODAY,
                Lang.t(hindi, "Fever in a child under 5 should be seen today.", "5 साल से छोटे बच्चे का बुख़ार आज ही दिखाएँ।"))
            else -> {}
        }
        // 3. How bad.
        if (a.severity == Severity.SEVERE) raise(Level.DOCTOR_TODAY, Lang.t(hindi, "You said it is severe.", "आपने कहा कि तकलीफ़ बहुत ज़्यादा है।"))
        // 4. How long.
        when (a.duration) {
            Duration.OVER_WEEK -> raise(Level.DOCTOR_SOON, Lang.t(hindi, "It has lasted more than a week.", "यह एक हफ़्ते से ज़्यादा से है।"))
            Duration.DAYS_4_7 -> if (a.area == Area.FEVER) raise(Level.DOCTOR_TODAY,
                Lang.t(hindi, "Fever for more than 3 days should be checked (in India, also for dengue and malaria).",
                    "3 दिन से ज़्यादा का बुख़ार दिखाना चाहिए (भारत में डेंगू और मलेरिया के लिए भी)।"))
                else if (a.severity != Severity.MILD) raise(Level.DOCTOR_SOON, Lang.t(hindi, "It has lasted 4 days or more and isn't mild.", "यह 4 दिन या ज़्यादा से है और हल्का नहीं है।"))
            else -> {}
        }
        // 5. Who it is for.
        val risky = a.conditions - Condition.NONE
        if (a.severity != Severity.MILD && (a.age == AgeGroup.OLDER || a.age == AgeGroup.UNDER_5 || risky.isNotEmpty())) {
            val who = when {
                Condition.PREGNANT in risky -> Lang.t(hindi, "during pregnancy", "गर्भावस्था में")
                a.age == AgeGroup.OLDER -> Lang.t(hindi, "at 60 or older", "60 या ज़्यादा उम्र में")
                a.age == AgeGroup.UNDER_5 -> Lang.t(hindi, "in a young child", "छोटे बच्चे में")
                else -> Lang.t(hindi, "with a long-term condition", "पुरानी बीमारी के साथ")
            }
            raise(Level.DOCTOR_SOON, Lang.t(hindi, "Moderate symptoms $who are worth a doctor's check.", "$who मध्यम तकलीफ़ डॉक्टर को दिखाना ठीक है।"))
        }
        if (Condition.PREGNANT in risky && a.area in setOf(Area.STOMACH, Area.FEVER, Area.HEADACHE, Area.DIZZY))
            raise(Level.DOCTOR_TODAY, Lang.t(hindi, "During pregnancy this should be checked today.", "गर्भावस्था में यह आज ही दिखाना चाहिए।"))

        if (level == Level.SELF_CARE) because += Lang.t(hindi, "No warning signs, and it sounds mild or moderate and recent.",
            "कोई चेतावनी के लक्षण नहीं, और तकलीफ़ हल्की या मध्यम और नई लगती है।")

        return Result(level, because.distinct().take(4), care(a.area, level, hindi), watch(a.area, hindi), note(a, level, hindi))
    }

    private fun care(area: Area, level: Level, hindi: Boolean): List<String> {
        if (level == Level.EMERGENCY) return listOf(
            Lang.t(hindi, "Call 112 now, or have someone take you to the nearest hospital.", "अभी 112 पर फ़ोन करें, या किसी से पास के अस्पताल ले चलने को कहें।"),
            Lang.t(hindi, "Don't drive yourself. Stay with someone.", "ख़ुद गाड़ी न चलाएँ। किसी के साथ रहें।"),
            Lang.t(hindi, "Don't eat or drink much until a doctor sees you.", "डॉक्टर के देखने तक ज़्यादा कुछ न खाएँ-पिएँ।"),
        )
        val base = when (area) {
            Area.FEVER -> listOf(Lang.t(hindi, "Rest, drink plenty of fluids, wear light clothes.", "आराम करें, ख़ूब तरल लें, हल्के कपड़े पहनें।"),
                Lang.t(hindi, "Check your temperature morning and evening and note it.", "सुबह-शाम तापमान नापें और लिख लें।"))
            Area.HEADACHE -> listOf(Lang.t(hindi, "Rest in a quiet, dim room and drink water.", "शांत, कम रोशनी वाले कमरे में आराम करें और पानी पिएँ।"),
                Lang.t(hindi, "Eat on time and sleep well; less screen time helps.", "समय पर खाएँ, अच्छी नींद लें; स्क्रीन कम देखें।"))
            Area.COUGH_COLD -> listOf(Lang.t(hindi, "Warm fluids, steam and rest.", "गरम तरल, भाप और आराम।"),
                Lang.t(hindi, "Cover coughs and wash hands to protect others.", "खाँसते समय मुँह ढकें और हाथ धोएँ।"))
            Area.BREATHING -> listOf(Lang.t(hindi, "Sit upright and rest; avoid smoke and dust.", "सीधे बैठकर आराम करें; धुएँ और धूल से बचें।"))
            Area.CHEST -> listOf(Lang.t(hindi, "Rest and avoid exertion until a doctor has checked you.", "डॉक्टर के देखने तक आराम करें और मेहनत न करें।"))
            Area.STOMACH -> listOf(Lang.t(hindi, "Sip water or ORS often; eat light, plain food.", "पानी या ORS थोड़ा-थोड़ा बार-बार पिएँ; हल्का सादा खाना।"),
                Lang.t(hindi, "Wash hands before eating and after the toilet.", "खाने से पहले और शौच के बाद हाथ धोएँ।"))
            Area.DIZZY -> listOf(Lang.t(hindi, "Sit or lie down at once when dizzy; get up slowly.", "चक्कर आए तो तुरंत बैठ या लेट जाएँ; धीरे उठें।"),
                Lang.t(hindi, "Drink water and don't skip meals.", "पानी पिएँ और खाना न छोड़ें।"))
            Area.BODY_PAIN -> listOf(Lang.t(hindi, "Rest the sore part; gentle movement as pain allows.", "दर्द वाले हिस्से को आराम दें; दर्द के हिसाब से हल्की हरकत।"),
                Lang.t(hindi, "A warm or cold pack can ease it.", "गरम या ठंडी सिकाई से आराम मिल सकता है।"))
            Area.SKIN -> listOf(Lang.t(hindi, "Keep the skin clean and dry; don't scratch.", "त्वचा साफ़ और सूखी रखें; खुजलाएँ नहीं।"),
                Lang.t(hindi, "Think about any new soap, food or medicine before it started.", "सोचें कि शुरू होने से पहले कोई नया साबुन, खाना या दवा तो नहीं ली।"))
            Area.URINE -> listOf(Lang.t(hindi, "Drink more water through the day.", "दिन भर ज़्यादा पानी पिएँ।"))
            Area.OTHER -> listOf(Lang.t(hindi, "Rest, drink water and eat light food.", "आराम करें, पानी पिएँ और हल्का खाना खाएँ।"))
        }
        val next = when (level) {
            Level.DOCTOR_TODAY -> Lang.t(hindi, "Visit a doctor or clinic today. Take this note with you.", "आज ही डॉक्टर या क्लिनिक जाएँ। यह नोट साथ ले जाएँ।")
            Level.DOCTOR_SOON -> Lang.t(hindi, "Book a visit with a doctor in the next day or two.", "अगले एक-दो दिन में डॉक्टर से मिलें।")
            else -> Lang.t(hindi, "If it isn't better in 3 days, or gets worse, see a doctor.", "3 दिन में ठीक न हो या बिगड़े तो डॉक्टर को दिखाएँ।")
        }
        return base + next + Lang.t(hindi, "Healix doesn't suggest medicines; ask your doctor or pharmacist.", "हीलिक्स दवा नहीं सुझाती; डॉक्टर या फ़ार्मासिस्ट से पूछें।")
    }

    /** The emergency questions, as things to watch for: a later "yes" means get help at once. */
    private fun watch(area: Area, hindi: Boolean): List<String> =
        flags(area).filter { it.level == Level.EMERGENCY }.map { it.text(hindi) }
            .ifEmpty { listOf(Lang.t(hindi, "Getting much worse, confusion, trouble breathing, or fainting?", "हालत बहुत बिगड़ना, उलझन, साँस में दिक़्क़त या बेहोशी?")) }

    private fun note(a: Answers, level: Level, hindi: Boolean): String {
        val dur = when (a.duration) {
            Duration.TODAY -> Lang.t(hindi, "since today", "आज से")
            Duration.DAYS_1_3 -> Lang.t(hindi, "for 1 to 3 days", "1 से 3 दिन से")
            Duration.DAYS_4_7 -> Lang.t(hindi, "for 4 to 7 days", "4 से 7 दिन से")
            Duration.OVER_WEEK -> Lang.t(hindi, "for more than a week", "एक हफ़्ते से ज़्यादा से")
        }
        val sev = when (a.severity) {
            Severity.MILD -> Lang.t(hindi, "mild", "हल्की")
            Severity.MODERATE -> Lang.t(hindi, "moderate", "मध्यम")
            Severity.SEVERE -> Lang.t(hindi, "severe", "बहुत ज़्यादा")
        }
        val age = when (a.age) {
            AgeGroup.UNDER_5 -> Lang.t(hindi, "child under 5", "5 साल से छोटा बच्चा")
            AgeGroup.CHILD -> Lang.t(hindi, "child 5 to 17", "5 से 17 साल")
            AgeGroup.ADULT -> Lang.t(hindi, "adult 18 to 59", "18 से 59 साल")
            AgeGroup.OLDER -> Lang.t(hindi, "60 or older", "60 या ज़्यादा")
        }
        val yes = flags(a.area).filter { it.id in a.flagsYes }.map { it.text(hindi) }
        val cond = (a.conditions - Condition.NONE).map { c ->
            when (c) {
                Condition.PREGNANT -> Lang.t(hindi, "pregnant", "गर्भवती")
                Condition.DIABETES -> Lang.t(hindi, "diabetes", "डायबिटीज़")
                Condition.HEART -> Lang.t(hindi, "heart disease", "दिल की बीमारी")
                Condition.BP -> Lang.t(hindi, "high BP", "हाई बीपी")
                Condition.LUNG -> Lang.t(hindi, "asthma or lung disease", "दमा या फेफड़े की बीमारी")
                Condition.NONE -> ""
            }
        }
        val sb = StringBuilder()
        sb.append(areaName(a.area, hindi)).append(", ").append(sev).append(", ").append(dur).append(". ")
        sb.append(Lang.t(hindi, "Who: ", "किसके लिए: ")).append(age)
        if (cond.isNotEmpty()) sb.append("; ").append(cond.joinToString(", "))
        sb.append(".")
        if (a.said.isNotBlank()) sb.append(Lang.t(hindi, " In their words: \"", " उनके शब्दों में: \"")).append(a.said.trim().take(160)).append("\".")
        if (yes.isNotEmpty()) sb.append(Lang.t(hindi, " Warning signs: ", " चेतावनी के लक्षण: ")).append(yes.joinToString(" ")).append(" ")
        sb.append(Lang.t(hindi, " Healix advice: ", " हीलिक्स की सलाह: ")).append(levelTitle(level, hindi)).append(".")
        return sb.toString().replace("  ", " ").trim()
    }
}
