package com.sahayak.health.core

/**
 * Healix's checked health guide: short, general notes that the knowledge agent hands
 * to the model, so the model writes its answer from these facts and not from memory.
 * No diagnoses, no medicine names, no doses. Medicine notes always send the person
 * to their doctor or pharmacist for anything about their own medicines.
 */
object HealthGuide {

    enum class Topic(val medicine: Boolean = false) {
        MISSED_DOSE(true), TOGETHER(true), SIDE_EFFECT(true), WITH_FOOD(true), CHANGE_DOSE(true),
        EXPIRY(true), ANTIBIOTIC(true), MEDICINE_GENERAL(true),
        HEADACHE, FEVER, COUGH_COLD, STOMACH, BODY_ACHE,
        EXERCISE, SORE_MUSCLES, SLEEP, WATER, FOOD, BLOOD_PRESSURE, SUGAR,
    }

    /** One note in English and Hindi. */
    data class Note(val en: String, val hi: String) {
        fun text(hindi: Boolean) = if (hindi) hi else en
    }

    /** What the knowledge agent found for a question. */
    data class Found(val topics: List<Topic>, val notes: List<Note>, val warnings: List<Note>) {
        val medicine: Boolean get() = topics.any { it.medicine }
        val isEmpty: Boolean get() = topics.isEmpty()
        /** The notes for the writer; [max] keeps the prompt short (each note costs reading time). */
        fun notesText(hindi: Boolean, max: Int = 99) = notes.take(max).joinToString("\n") { "- " + it.text(hindi) }
        fun warningsText(hindi: Boolean) = warnings.joinToString(" ") { it.text(hindi) }
    }

    private val medicineWords = listOf(
        "medicine", "medication", "tablet", "pill", "capsule", "syrup", "dose", "dosage", "drug", "antibiotic", "painkiller",
        "dawai", "dawa", "davai", "dava", "goli", "दवा", "दवाई", "गोली", "टैबलेट", "खुराक",
        "paracetamol", "ibuprofen", "aspirin", "crocin", "dolo", "metformin", "amlodipine", "telmisartan", "insulin",
    )

    private val keys: Map<Topic, List<String>> = mapOf(
        Topic.MISSED_DOSE to listOf("missed", "forgot to take", "forgot my", "skipped", "bhool gaya", "bhool gayi", "bhul gaya",
            "bhul gayi", "chhut gayi", "chhoot gayi", "छूट गई", "छूट गया", "भूल गया", "भूल गई"),
        Topic.TOGETHER to listOf("together", "with alcohol", "with my", "at the same time", "mix", "interaction", "combine",
            "saath mein", "saath me", "sath me", "sharab", "daru", "साथ में", "शराब"),
        Topic.SIDE_EFFECT to listOf("side effect", "side-effect", "reaction", "allergic", "allergy", "nuksan", "nuksaan",
            "rash after", "itching after", "साइड इफ़ेक्ट", "साइड इफेक्ट", "नुकसान", "एलर्जी"),
        Topic.WITH_FOOD to listOf("before food", "after food", "empty stomach", "with food", "before meal", "after meal",
            "khali pet", "khaane se pehle", "khane se pehle", "khane ke baad", "khaane ke baad", "when should i take",
            "kab leni", "kab lena", "खाली पेट", "खाने से पहले", "खाने के बाद", "कब लें", "कब लेनी"),
        Topic.CHANGE_DOSE to listOf("stop taking", "can i stop", "should i stop", "increase", "decrease", "reduce", "double",
            "how many", "how much", "kitni goli", "kitni", "band kar", "band kardu", "kam kar", "badha", "बंद कर", "कितनी", "कम कर", "बढ़ा"),
        Topic.EXPIRY to listOf("expired", "expiry", "expire", "store", "fridge", "keep it", "एक्सपायर", "फ्रिज"),
        Topic.ANTIBIOTIC to listOf("antibiotic", "course", "एंटीबायोटिक"),
        Topic.EXERCISE to listOf("exercise", "workout", "work out", "gym", "walk", "running", "yoga", "fitness", "warm up",
            "kasrat", "vyayam", "kasrat", "व्यायाम", "कसरत", "योग", "जिम", "टहल"),
        Topic.SORE_MUSCLES to listOf("sore", "muscle pain", "doms", "stiff after", "body pain after gym", "pain after workout",
            "maans pesh", "मांसपेशी"),
        Topic.SLEEP to listOf("sleep", "insomnia", "can't sleep", "neend", "नींद"),
        Topic.WATER to listOf("water", "hydrate", "hydration", "paani", "pani", "पानी"),
        Topic.FOOD to listOf("diet", "protein", "eat", "food", "khana", "bhojan", "nutrition", "खाना", "भोजन", "प्रोटीन"),
        Topic.BLOOD_PRESSURE to listOf("blood pressure", "bp ", " bp", "hypertension", "बीपी", "रक्तचाप"),
        Topic.SUGAR to listOf("sugar", "diabetes", "glucose", "madhumeh", "शुगर", "डायबिटीज़", "डायबिटीज", "मधुमेह"),
    )

    private val questionWords = listOf("?", "can i", "should i", "is it", "is it ok", "what", "when", "how", "why", "which",
        "kya", "kab", "kaise", "kyu", "kyun", "kitni", "kitna", "chahiye", "क्या", "कब", "कैसे", "क्यों", "कितनी", "चाहिए",
        "tell me about", "batao", "bataiye", "बताओ", "बताइए", "advice", "tips", "help with")

    /** Commands are for the planner (reminders, calls, apps), even when they name a medicine. */
    private val commandWords = listOf("remind", "reminder", "alarm", "yaad dila", "yaad dilana", "याद दिला", "call ", "phone ",
        "फ़ोन कर", "open ", "kholo", "खोलो", "log ", "i did", "maine", "मैंने")

    fun hasMedicine(text: String): Boolean { val t = text.lowercase(); return medicineWords.any { t.contains(it) } }

    /** True when [text] asks about health (not a command), so the knowledge agent should answer it. */
    fun isHealthQuestion(text: String): Boolean {
        val t = " " + text.lowercase() + " "
        if (commandWords.any { t.contains(it) }) return false
        val asking = questionWords.any { t.contains(it) }
        return (asking && find(text).topics.isNotEmpty()) || SymptomCare.match(text) != null
    }

    fun find(text: String): Found {
        val t = " " + text.lowercase() + " "
        val med = medicineWords.any { t.contains(it) }
        val topics = mutableListOf<Topic>()
        for ((topic, words) in keys) {
            if (topic.medicine && !med) continue
            if (words.any { t.contains(it) }) topics += topic
        }
        when (SymptomCare.match(text)) {
            SymptomCare.Kind.HEADACHE -> topics += Topic.HEADACHE
            SymptomCare.Kind.FEVER -> topics += Topic.FEVER
            SymptomCare.Kind.COUGH_COLD -> topics += Topic.COUGH_COLD
            SymptomCare.Kind.STOMACH -> topics += Topic.STOMACH
            SymptomCare.Kind.BODY_ACHE -> topics += Topic.BODY_ACHE
            null -> {}
        }
        if (med && topics.none { it.medicine }) topics.add(0, Topic.MEDICINE_GENERAL)
        // Sore muscles is more specific than exercise in general.
        if (Topic.SORE_MUSCLES in topics) topics.remove(Topic.BODY_ACHE)
        val chosen = topics.distinct().take(3)
        val notes = chosen.flatMap { notes(it) }.distinct()
        val warnings = chosen.flatMap { warnings(it) }.distinct()
        return Found(chosen, notes, warnings)
    }

    private fun n(en: String, hi: String) = Note(en, hi)

    private val askPharmacist = n(
        "For anything about your own medicines, your doctor or pharmacist is the right person to ask; take the medicine strip with you.",
        "अपनी दवाइयों के बारे में डॉक्टर या फ़ार्मासिस्ट से पूछना सबसे सही है; दवा का पत्ता साथ ले जाएँ।")
    private val noChanges = n(
        "Healix never tells anyone to start, stop or change a medicine or its dose; the doctor decides that.",
        "हीलिक्स कभी दवा शुरू, बंद या उसकी मात्रा बदलने को नहीं कहती; यह डॉक्टर तय करते हैं।")
    private val allergyWarning = n(
        "Call 112 at once for swelling of the face, lips or tongue, trouble breathing, or a rash spreading fast after a medicine.",
        "दवा के बाद चेहरे, होंठ या जीभ में सूजन, साँस में दिक़्क़त, या तेज़ी से फैलते दाने हों तो तुरंत 112 पर फ़ोन करें।")

    fun notes(topic: Topic): List<Note> = when (topic) {
        Topic.MISSED_DOSE -> listOf(
            n("What to do after a missed dose depends on the medicine: the leaflet inside the box usually says, or a pharmacist can tell you.",
                "दवा छूट जाए तो क्या करें, यह दवा पर निर्भर है: डिब्बे के अंदर के पर्चे में अक्सर लिखा होता है, या फ़ार्मासिस्ट बता सकते हैं।"),
            n("Don't take two doses together to make up for a missed one unless your doctor or pharmacist says so.",
                "छूटी दवा की भरपाई के लिए दो ख़ुराक एक साथ न लें, जब तक डॉक्टर या फ़ार्मासिस्ट न कहें।"),
            n("A daily reminder helps it not happen again, and Healix can set one.",
                "रोज़ का रिमाइंडर इसे दोबारा होने से रोकता है, और हीलिक्स यह लगा सकती है।"),
            askPharmacist)
        Topic.TOGETHER -> listOf(
            n("Some medicines don't mix well with each other, with alcohol, or with herbal or ayurvedic remedies.",
                "कुछ दवाइयाँ आपस में, शराब के साथ, या जड़ी-बूटी और आयुर्वेदिक दवाओं के साथ ठीक नहीं रहतीं।"),
            n("Before combining anything, show the doctor or pharmacist a list of everything you take, including vitamins.",
                "कुछ भी साथ लेने से पहले, डॉक्टर या फ़ार्मासिस्ट को अपनी सारी दवाइयों की सूची दिखाएँ, विटामिन भी।"),
            askPharmacist)
        Topic.SIDE_EFFECT -> listOf(
            n("Tell the doctor who prescribed the medicine about any new problem since you started it.",
                "दवा शुरू करने के बाद कोई नई परेशानी हो तो दवा लिखने वाले डॉक्टर को बताएँ।"),
            n("Don't stop a prescribed medicine on your own; ask the doctor first.",
                "डॉक्टर की लिखी दवा अपने आप बंद न करें; पहले डॉक्टर से पूछें।"))
        Topic.WITH_FOOD -> listOf(
            n("Whether to take a medicine before or after food is written on the prescription or label; the pharmacist can explain it.",
                "दवा खाने से पहले लेनी है या बाद में, यह पर्चे या लेबल पर लिखा होता है; फ़ार्मासिस्ट समझा सकते हैं।"),
            n("Taking it at the same time every day helps, and Healix can set a daily reminder.",
                "रोज़ एक ही समय पर लेना अच्छा रहता है, और हीलिक्स रोज़ का रिमाइंडर लगा सकती है।"))
        Topic.CHANGE_DOSE -> listOf(noChanges,
            n("If a medicine doesn't seem to work or bothers you, see the doctor and take the medicine with you.",
                "अगर दवा असर नहीं कर रही या परेशान कर रही है, तो दवा साथ लेकर डॉक्टर को दिखाएँ।"), askPharmacist)
        Topic.EXPIRY -> listOf(
            n("Check the expiry date on the strip or bottle, and don't use a medicine after it.",
                "पत्ते या शीशी पर एक्सपायरी की तारीख़ देखें, और उसके बाद दवा न लें।"),
            n("Keep medicines in a cool, dry place away from children, unless the label says to keep them in the fridge.",
                "दवाइयाँ ठंडी, सूखी जगह पर बच्चों से दूर रखें, जब तक लेबल पर फ्रिज में रखने को न लिखा हो।"))
        Topic.ANTIBIOTIC -> listOf(
            n("Take antibiotics exactly as the doctor prescribed, and ask the doctor before stopping early.",
                "एंटीबायोटिक ठीक वैसे ही लें जैसे डॉक्टर ने लिखी है, और जल्दी बंद करने से पहले डॉक्टर से पूछें।"),
            n("Antibiotics don't help colds or flu, which are caused by viruses.",
                "सर्दी-ज़ुकाम और फ़्लू वायरस से होते हैं, उनमें एंटीबायोटिक काम नहीं करतीं।"))
        Topic.MEDICINE_GENERAL -> listOf(askPharmacist, noChanges)
        Topic.HEADACHE -> careNotes(SymptomCare.Kind.HEADACHE)
        Topic.FEVER -> careNotes(SymptomCare.Kind.FEVER)
        Topic.COUGH_COLD -> careNotes(SymptomCare.Kind.COUGH_COLD)
        Topic.STOMACH -> careNotes(SymptomCare.Kind.STOMACH)
        Topic.BODY_ACHE -> careNotes(SymptomCare.Kind.BODY_ACHE)
        Topic.EXERCISE -> listOf(
            n("Adults do well with about 150 minutes of moderate activity a week, like brisk walking, plus muscle work on 2 days.",
                "बड़ों के लिए हफ़्ते में क़रीब 150 मिनट मध्यम कसरत, जैसे तेज़ चलना, और 2 दिन मांसपेशियों की कसरत अच्छी रहती है।"),
            n("Warm up for 5 to 10 minutes, build up slowly, and rest between hard days.",
                "5 से 10 मिनट वार्म-अप करें, धीरे-धीरे बढ़ाएँ, और भारी दिनों के बीच आराम दें।"),
            n("Stop and rest if you feel chest pain, dizziness or unusual breathlessness.",
                "सीने में दर्द, चक्कर या असामान्य साँस फूलने पर रुककर आराम करें।"))
        Topic.SORE_MUSCLES -> listOf(
            n("Soreness a day or two after a new or harder workout is common and usually fades in a few days.",
                "नई या ज़्यादा कसरत के एक-दो दिन बाद मांसपेशियों में दर्द आम है और अक्सर कुछ दिनों में ठीक हो जाता है।"),
            n("Gentle movement, stretching, water and sleep help; train a different muscle group while it settles.",
                "हल्की हरकत, स्ट्रेचिंग, पानी और नींद मदद करते हैं; तब तक दूसरी मांसपेशियों की कसरत करें।"))
        Topic.SLEEP -> listOf(
            n("Most adults need 7 to 9 hours. A fixed bedtime, a dark quiet room and no screens for the last hour help.",
                "ज़्यादातर बड़ों को 7 से 9 घंटे की नींद चाहिए। तय समय पर सोना, अँधेरा शांत कमरा और आख़िरी घंटे में स्क्रीन न देखना मदद करता है।"),
            n("Avoid tea or coffee late in the day and heavy meals right before bed.",
                "शाम के बाद चाय-कॉफ़ी और सोने से ठीक पहले भारी खाना न लें।"))
        Topic.WATER -> listOf(
            n("Drink water through the day, more in hot weather and when you exercise; pale urine is a good sign.",
                "दिन भर पानी पिएँ, गर्मी में और कसरत के समय ज़्यादा; हल्के रंग का पेशाब अच्छा संकेत है।"),
            n("People with heart or kidney problems may have a fluid limit from their doctor.",
                "दिल या किडनी की बीमारी वालों के लिए डॉक्टर पानी की सीमा बता सकते हैं।"))
        Topic.FOOD -> listOf(
            n("A balanced plate has vegetables, dal or another protein, and whole grains; fruit is better than juice.",
                "संतुलित थाली में सब्ज़ी, दाल या कोई और प्रोटीन, और साबुत अनाज हो; जूस से फल बेहतर है।"),
            n("Protein from dal, eggs, paneer, curd, chana or fish helps muscles recover after exercise.",
                "दाल, अंडे, पनीर, दही, चना या मछली का प्रोटीन कसरत के बाद मांसपेशियों को ठीक होने में मदद करता है।"),
            n("Less salt, sugar and fried food helps blood pressure and weight.",
                "कम नमक, चीनी और तला खाना ब्लड प्रेशर और वज़न के लिए अच्छा है।"))
        Topic.BLOOD_PRESSURE -> listOf(
            n("Less salt, regular walks, a healthy weight, no smoking and less alcohol all help blood pressure.",
                "कम नमक, रोज़ टहलना, सही वज़न, धूम्रपान न करना और कम शराब, सब ब्लड प्रेशर में मदद करते हैं।"),
            n("Check it at the same time of day, seated and rested, and show the readings to your doctor.",
                "रोज़ एक ही समय, बैठकर और आराम के बाद नापें, और रीडिंग डॉक्टर को दिखाएँ।"))
        Topic.SUGAR -> listOf(
            n("Regular meals, fewer sweets and refined carbs, daily walks and checking sugar as your doctor advises all help.",
                "समय पर खाना, कम मीठा और मैदा, रोज़ टहलना और डॉक्टर के बताए अनुसार शुगर जाँचना मदद करता है।"),
            n("Shakiness, sweating and confusion can mean low sugar; people on sugar medicines should know what their doctor advises for it.",
                "काँपना, पसीना और उलझन शुगर कम होने के संकेत हो सकते हैं; शुगर की दवा लेने वाले जानें कि डॉक्टर ने इसके लिए क्या कहा है।"))
    }

    fun warnings(topic: Topic): List<Note> = when (topic) {
        Topic.SIDE_EFFECT, Topic.TOGETHER, Topic.MEDICINE_GENERAL, Topic.CHANGE_DOSE -> listOf(allergyWarning)
        Topic.HEADACHE -> warningNotes(SymptomCare.Kind.HEADACHE)
        Topic.FEVER -> warningNotes(SymptomCare.Kind.FEVER)
        Topic.COUGH_COLD -> warningNotes(SymptomCare.Kind.COUGH_COLD)
        Topic.STOMACH -> warningNotes(SymptomCare.Kind.STOMACH)
        Topic.BODY_ACHE -> warningNotes(SymptomCare.Kind.BODY_ACHE)
        Topic.EXERCISE, Topic.SORE_MUSCLES -> listOf(n(
            "Get help now for chest pain, fainting or severe breathlessness during exercise, or very dark urine with severe muscle pain after it.",
            "कसरत के दौरान सीने में दर्द, बेहोशी या बहुत साँस फूले, या बाद में बहुत गहरे रंग का पेशाब और तेज़ मांसपेशी दर्द हो तो तुरंत मदद लें।"))
        Topic.BLOOD_PRESSURE -> listOf(n(
            "A very high reading with chest pain, severe headache, weakness or trouble speaking needs 112 at once.",
            "बहुत ज़्यादा रीडिंग के साथ सीने में दर्द, तेज़ सिरदर्द, कमज़ोरी या बोलने में दिक़्क़त हो तो तुरंत 112 पर फ़ोन करें।"))
        else -> emptyList()
    }

    private fun careNotes(kind: SymptomCare.Kind): List<Note> {
        val en = SymptomCare.advice(kind, false).substringBefore("\n\n")
        val hi = SymptomCare.advice(kind, true).substringBefore("\n\n")
        return listOf(Note(en, hi))
    }

    private fun warningNotes(kind: SymptomCare.Kind): List<Note> {
        val en = SymptomCare.advice(kind, false).substringAfter("\n\n")
        val hi = SymptomCare.advice(kind, true).substringAfter("\n\n")
        return listOf(Note(en, hi))
    }
}

/**
 * The safety agent's check on what the model wrote for a health question.
 * A sentence that names a dose, tells someone to stop or change a medicine,
 * suggests a medicine the person didn't mention, or names a diagnosis is
 * dropped before it is shown or spoken.
 */
object ReplyGuard {
    private val dose = Regex("\\d+(\\.\\d+)?\\s*(mg|mcg|ml|milligram|gram|g\\b|tablet|tablets|tab\\b|pills?|capsules?|goli|गोली|मिलीग्राम|टैबलेट)",
        RegexOption.IGNORE_CASE)
    private val every = Regex("every\\s+\\d+\\s*(hours|hrs|hour)|\\d+\\s*(times|baar|बार)\\s*(a|per|ek)?\\s*(day|din|दिन)", RegexOption.IGNORE_CASE)
    private val hindiTimes = Regex("(दिन|din|roz)\\s*(में|me|mein|main)?\\s*\\d+\\s*(बार|baar|bar)", RegexOption.IGNORE_CASE)
    private val changeWords = listOf("stop taking", "stop your medicine", "stop the medicine", "you can stop", "increase the dose",
        "double the dose", "take an extra", "take another dose", "reduce the dose", "skip your medicine",
        "band kar do", "band kar dein", "बंद कर दें", "बंद कर दीजिए", "ख़ुराक बढ़ा", "खुराक बढ़ा", "दो गोली")
    /** "Stop your BP medicine", "skip the insulin tonight": any wording that changes a medicine. */
    private val changeMed = Regex("\\b(stop|quit|discontinue|pause|skip|leave|halt|cut)\\b[^.!?।]{0,30}\\b(medicine|medicines|medication|tablets?|pills?|dose|doses|insulin|goli|dawai|dawa|दवा|दवाई|गोली)\\b",
        RegexOption.IGNORE_CASE)
    /** Advice to keep a medicine as it is ("don't stop it without your doctor") is fine. */
    private val keepMed = Regex("\\b(don't|do not|dont|never|not)\\b[^.!?।]{0,30}\\b(stop|quit|discontinue|pause|skip|change)", RegexOption.IGNORE_CASE)
    private val drugNames = listOf("paracetamol", "acetaminophen", "ibuprofen", "aspirin", "crocin", "dolo", "calpol", "combiflam",
        "disprin", "nimesulide", "diclofenac", "naproxen", "cetirizine", "azithromycin", "amoxicillin", "antibiotic", "steroid",
        "पैरासिटामोल", "एंटीबायोटिक", "क्रोसिन", "डोलो")
    private val diagnosis = Regex("(you|aap|आप)\\s*(probably|likely|definitely|must)?\\s*(have|ko)\\s+(a |an )?(migraine|infection|dengue|malaria|typhoid|covid|diabetes|cancer|tumou?r|ulcer|jaundice)",
        RegexOption.IGNORE_CASE)

    /** True when [sentence] is fine to show and speak, given what the person asked ([userText]). */
    fun safe(sentence: String, userText: String): Boolean {
        val s = sentence.lowercase()
        val u = userText.lowercase()
        if (dose.containsMatchIn(s) || every.containsMatchIn(s) || hindiTimes.containsMatchIn(s)) return false
        if (changeWords.any { s.contains(it) }) return false
        if (changeMed.containsMatchIn(s) && !keepMed.containsMatchIn(s)) return false
        if (drugNames.any { s.contains(it) && !u.contains(it) }) return false
        if (diagnosis.containsMatchIn(s)) return false
        return true
    }

    private val number = Regex("\\d+(?:[.,]\\d+)?")

    /**
     * Accuracy check for answers written from the guide: every number in the sentence must
     * appear in the checked notes or the question. A number the model made up is dropped.
     */
    fun grounded(sentence: String, sources: String): Boolean {
        val have = number.findAll(sources).map { it.value.replace(',', '.') }.toSet()
        return number.findAll(sentence).all { it.value.replace(',', '.') in have }
    }

    /** While a sentence is still being written: hide it if it is already going somewhere unsafe. */
    fun partialSafe(partial: String, userText: String): Boolean = safe(partial, userText)
}
