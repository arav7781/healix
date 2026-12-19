package com.sahayak.health.core

/**
 * Checked medicine help for common over-the-counter medicines in India. Doses here are the
 * standard adult label directions; the screen shows them as written, never the model.
 * Rules:
 * - Adults and children 12 and over only. For younger children Healix gives no numbers:
 *   it points to the dosing chart on the child's pack and the pharmacist.
 * - Prescription medicines (BP, sugar, thyroid, heart, antibiotics...) get no doses and no
 *   advice to start, stop or change them: the doctor decides.
 * - Every medicine comes with who should ask a doctor first and when to get help at once.
 */
object MedicineGuide {
    data class T(val en: String, val hi: String) { fun text(hindi: Boolean) = if (hindi) hi else en }

    data class Entry(
        val id: String,
        val name: T,
        val aliases: List<String>,
        val usedFor: T,
        /** Adult and 12+ label directions; null where Healix gives no dose (prescription only). */
        val adult: T?,
        val maxDay: T?,
        val askFirst: List<T>,
        val warnings: List<T>,
        val child: T,
        val prescription: Boolean = false,
    )

    data class Answer(
        val entries: List<Entry>,
        /** A short opening line, already written for the person. */
        val intro: T,
        val child: Boolean,
        val pregnant: Boolean,
        /** Extra checked tips (e.g. for a cough, what helps without medicine). */
        val tips: List<T> = emptyList(),
    )

    private fun t(en: String, hi: String) = T(en, hi)

    private val childLabel = t(
        "Children under 12: use a children's syrup or drops and follow the dosing chart for the child's weight on the pack, with the cup or syringe that comes with it. Ask a pharmacist if unsure. A baby under 3 months with fever needs a doctor first.",
        "12 साल से छोटे बच्चे: बच्चों का सिरप या ड्रॉप लें और पैक पर बच्चे के वज़न के हिसाब से दी गई तालिका मानें, साथ आए कप या सिरिंज से। पक्का न हो तो फ़ार्मासिस्ट से पूछें। 3 महीने से छोटे बच्चे को बुखार हो तो पहले डॉक्टर को दिखाएँ।")
    private val pregnancy = t("Pregnant or breastfeeding: ask a doctor or pharmacist before taking it.", "गर्भवती हैं या दूध पिलाती हैं: लेने से पहले डॉक्टर या फ़ार्मासिस्ट से पूछें।")
    private val allergy = t("Get help at once (call 112) for swelling of the face, lips or tongue, trouble breathing, or a fast-spreading rash after taking it.",
        "लेने के बाद चेहरे, होंठ या जीभ में सूजन, साँस में दिक़्क़त, या तेज़ी से फैलते दाने हों तो तुरंत मदद लें (112)।")

    val paracetamol = Entry(
        "paracetamol", t("Paracetamol", "पैरासिटामोल"),
        listOf("paracetamol", "paracetemol", "acetaminophen", "crocin", "dolo", "calpol", "pacimol", "calpol", "p 650", "p-650", "pcm",
            "पैरासिटामोल", "क्रोसिन", "डोलो", "कैलपोल"),
        t("Fever, headache, body ache, toothache.", "बुखार, सिरदर्द, बदन दर्द, दाँत दर्द।"),
        t("500 mg or 650 mg tablet: 1 tablet every 4 to 6 hours if needed. Never more than 1 g (two 500 mg tablets) at one time.",
            "500 mg या 650 mg की गोली: ज़रूरत हो तो हर 4 से 6 घंटे में 1 गोली। एक बार में कभी 1 g (500 mg की दो गोली) से ज़्यादा नहीं।"),
        t("No more than 4 g in 24 hours: that is 8 tablets of 500 mg, or 6 of 650 mg. Leave at least 4 hours between doses.",
            "24 घंटे में 4 g से ज़्यादा नहीं: यानी 500 mg की 8 गोली, या 650 mg की 6 गोली। दो ख़ुराक के बीच कम से कम 4 घंटे रखें।"),
        listOf(t("You have liver disease or drink alcohol most days.", "लिवर की बीमारी है या लगभग रोज़ शराब पीते हैं।"),
            t("You weigh under 50 kg (the daily limit is lower).", "वज़न 50 kg से कम है (रोज़ की सीमा कम होती है)।"), pregnancy),
        listOf(t("Many cold and flu medicines and Combiflam also contain paracetamol. Don't take two of them together.",
                "सर्दी-ज़ुकाम की कई दवाओं और कॉम्बिफ़्लैम में भी पैरासिटामोल होता है। दोनों एक साथ न लें।"),
            t("Took more than the daily limit? Go to a hospital now, even if you feel fine: liver damage shows up later.",
                "रोज़ की सीमा से ज़्यादा ले ली? ठीक लगे तब भी अभी अस्पताल जाएँ: लिवर का नुकसान बाद में दिखता है।"),
            t("Fever lasting more than 3 days, or pain lasting more than 5 days: see a doctor.", "बुखार 3 दिन से ज़्यादा, या दर्द 5 दिन से ज़्यादा रहे: डॉक्टर को दिखाएँ।"),
            allergy),
        childLabel,
    )

    val ibuprofen = Entry(
        "ibuprofen", t("Ibuprofen", "आइबुप्रोफ़ेन"),
        listOf("ibuprofen", "brufen", "ibugesic", "advil", "आइबुप्रोफ़ेन", "आइबुप्रोफेन", "ब्रूफ़ेन"),
        t("Pain: headache, body ache, toothache, period pain, sprains. Also fever.", "दर्द: सिरदर्द, बदन दर्द, दाँत दर्द, पीरियड का दर्द, मोच। बुखार भी।"),
        t("200 mg to 400 mg every 6 to 8 hours if needed, with food or milk.", "ज़रूरत हो तो हर 6 से 8 घंटे में 200 mg से 400 mg, खाने या दूध के साथ।"),
        t("No more than 1,200 mg in 24 hours unless a doctor says so.", "डॉक्टर न कहें तो 24 घंटे में 1,200 mg से ज़्यादा नहीं।"),
        listOf(t("It could be dengue (fever with body pain, rash or bleeding gums, mostly in the monsoon): use paracetamol instead and get tested.",
                "डेंगू हो सकता है (बुखार के साथ बदन दर्द, दाने या मसूड़ों से ख़ून, ज़्यादातर बरसात में): इसके बजाय पैरासिटामोल लें और जाँच कराएँ।"),
            t("You have a stomach ulcer or bleeding, kidney disease, heart disease or high BP.", "पेट में छाला या ख़ून आना, किडनी की बीमारी, दिल की बीमारी या हाई बीपी है।"),
            t("You take blood thinners or daily aspirin, or painkillers make your asthma worse.", "ख़ून पतला करने की दवा या रोज़ एस्पिरिन लेते हैं, या दर्द की दवा से दमा बढ़ता है।"),
            t("You are over 65, pregnant or breastfeeding.", "उम्र 65 से ज़्यादा है, गर्भवती हैं या दूध पिलाती हैं।")),
        listOf(t("Stop and see a doctor for black stools, vomiting blood or bad stomach pain.", "काला मल, ख़ून की उल्टी या पेट में तेज़ दर्द हो तो बंद करें और डॉक्टर को दिखाएँ।"),
            t("Combiflam already has ibuprofen in it. Don't add more.", "कॉम्बिफ़्लैम में पहले से आइबुप्रोफ़ेन है। और न लें।"), allergy),
        t("Children under 12: only a children's syrup, by the weight chart on the pack, and not when the child is dehydrated from vomiting or loose motions. Not for babies under 3 months. Ask a pharmacist.",
            "12 साल से छोटे बच्चे: सिर्फ़ बच्चों का सिरप, पैक पर वज़न की तालिका के हिसाब से, और उल्टी-दस्त से पानी की कमी हो तो नहीं। 3 महीने से छोटे बच्चे को नहीं। फ़ार्मासिस्ट से पूछें।"),
    )

    val combiflam = Entry(
        "combiflam", t("Combiflam (ibuprofen + paracetamol)", "कॉम्बिफ़्लैम (आइबुप्रोफ़ेन + पैरासिटामोल)"),
        listOf("combiflam", "कॉम्बिफ़्लैम", "कॉम्बिफ्लैम"),
        t("Pain and fever, when one medicine alone isn't enough.", "दर्द और बुखार, जब एक दवा से आराम न हो।"),
        t("Adults: 1 tablet up to 3 times a day, with food.", "बड़े: खाने के साथ, दिन में 3 बार तक 1 गोली।"),
        t("No more than 3 tablets in 24 hours. Don't take any other paracetamol or ibuprofen with it.", "24 घंटे में 3 गोली से ज़्यादा नहीं। साथ में कोई और पैरासिटामोल या आइबुप्रोफ़ेन न लें।"),
        listOf(t("It could be dengue: use plain paracetamol instead and get tested.", "डेंगू हो सकता है: इसके बजाय सिर्फ़ पैरासिटामोल लें और जाँच कराएँ।"),
            t("Stomach ulcer, kidney, liver or heart disease, high BP, or you take blood thinners.", "पेट का छाला, किडनी, लिवर या दिल की बीमारी, हाई बीपी, या ख़ून पतला करने की दवा।"),
            t("You are over 65, pregnant or breastfeeding.", "उम्र 65 से ज़्यादा, गर्भवती या दूध पिलाती हैं।")),
        listOf(t("Black stools or vomiting blood: stop and see a doctor at once.", "काला मल या ख़ून की उल्टी: बंद करें और तुरंत डॉक्टर को दिखाएँ।"), allergy),
        t("Children under 12: use a children's syrup made for their age instead, by the chart on the pack. Ask a pharmacist.",
            "12 साल से छोटे बच्चे: उनकी उम्र का बच्चों वाला सिरप, पैक की तालिका के हिसाब से। फ़ार्मासिस्ट से पूछें।"),
    )

    val cetirizine = Entry(
        "cetirizine", t("Cetirizine", "सेटिरिज़िन"),
        listOf("cetirizine", "cetrizine", "cetzine", "okacet", "alerid", "zyrtec", "सेटिरिज़िन", "सेट्रिज़िन"),
        t("Allergy: sneezing, runny or itchy nose, watery eyes, itchy skin, hives.", "एलर्जी: छींक, बहती या खुजली वाली नाक, आँखों से पानी, त्वचा पर खुजली, पित्ती।"),
        t("Adults and children 12+: 10 mg once a day.", "बड़े और 12+ के बच्चे: दिन में एक बार 10 mg।"),
        t("No more than 10 mg in 24 hours.", "24 घंटे में 10 mg से ज़्यादा नहीं।"),
        listOf(t("You have kidney disease or are over 65 (a lower dose is often used).", "किडनी की बीमारी है या उम्र 65 से ज़्यादा (अक्सर कम ख़ुराक दी जाती है)।"), pregnancy),
        listOf(t("It can make you sleepy: don't drive or use machines until you know, and avoid alcohol.", "इससे नींद आ सकती है: जब तक असर न जानें गाड़ी या मशीन न चलाएँ, और शराब न लें।"), allergy),
        t("Children under 12: a children's syrup by the age chart on the pack; under 2 years, a doctor first.", "12 साल से छोटे बच्चे: पैक पर उम्र की तालिका के हिसाब से बच्चों का सिरप; 2 साल से छोटे को पहले डॉक्टर।"),
    )

    val ors = Entry(
        "ors", t("ORS (oral rehydration salts)", "ओआरएस (ORS घोल)"),
        listOf("ors", "electral", "oral rehydration", "rehydration", "ओआरएस", "इलेक्ट्रॉल", "jeevan jal"),
        t("Loose motions, vomiting, heat and dehydration.", "दस्त, उल्टी, गर्मी और पानी की कमी।"),
        t("Mix one packet in the amount of clean drinking water the packet says (WHO ORS: 1 litre). Sip often, a glass after each loose stool. Make a fresh batch every 24 hours.",
            "एक पैकेट को पैकेट पर लिखे जितने साफ़ पीने के पानी में घोलें (WHO ORS: 1 लीटर)। बार-बार घूँट लें, हर दस्त के बाद एक गिलास। हर 24 घंटे में नया घोल बनाएँ।"),
        t("Drink as much as you want. Don't add sugar or salt.", "जितना चाहें पिएँ। चीनी या नमक न मिलाएँ।"),
        listOf(t("You have kidney or heart failure and were told to limit fluids.", "किडनी या दिल की बीमारी में पानी कम पीने को कहा गया है।")),
        listOf(t("See a doctor today for blood in the stool, can't keep fluids down, very little urine, or loose motions for more than 2 days.",
                "मल में ख़ून, पानी भी न रुके, पेशाब बहुत कम, या 2 दिन से ज़्यादा दस्त: आज ही डॉक्टर को दिखाएँ।"),
            t("A child who is very sleepy, has sunken eyes or won't drink needs a doctor now.", "बच्चा बहुत सुस्त हो, आँखें धँसी हों या पी न रहा हो तो अभी डॉक्टर को दिखाएँ।")),
        t("Children: small sips with a spoon, after each loose stool: under 2 years about a quarter to half a cup, 2 to 10 years about half to one cup (WHO). Keep breastfeeding.",
            "बच्चे: हर दस्त के बाद चम्मच से थोड़ा-थोड़ा: 2 साल से छोटे को लगभग चौथाई से आधा कप, 2 से 10 साल को आधा से एक कप (WHO)। माँ का दूध जारी रखें।"),
    )

    val antacid = Entry(
        "antacid", t("Antacid", "एंटासिड"),
        listOf("antacid", "digene", "gelusil", "eno", "एंटासिड", "डाइजीन", "जेलुसिल", "ईनो"),
        t("Acidity, heartburn, sour burps.", "एसिडिटी, सीने में जलन, खट्टी डकार।"),
        t("Follow the dose on the pack; most are taken after meals and at bedtime.", "पैक पर लिखी मात्रा मानें; ज़्यादातर खाने के बाद और सोते समय ली जाती हैं।"),
        t("Don't use it for more than 2 weeks without seeing a doctor.", "डॉक्टर को दिखाए बिना 2 हफ़्ते से ज़्यादा न लें।"),
        listOf(t("You have kidney disease or are on a low-salt diet.", "किडनी की बीमारी है या कम नमक वाला खाना खाते हैं।"), pregnancy),
        listOf(t("Chest pain or pressure, especially spreading to the arm, jaw or back, can be the heart: call 112.", "सीने में दर्द या दबाव, ख़ासकर बाँह, जबड़े या पीठ तक जाए, दिल का हो सकता है: 112 पर फ़ोन करें।"),
            t("Black stools, vomiting blood, trouble swallowing or weight loss: see a doctor.", "काला मल, ख़ून की उल्टी, निगलने में दिक़्क़त या वज़न घटना: डॉक्टर को दिखाएँ।"),
            t("Take other medicines 2 hours apart from it.", "दूसरी दवाएँ इससे 2 घंटे के अंतर पर लें।")),
        t("Children under 12: ask a doctor or pharmacist first.", "12 साल से छोटे बच्चे: पहले डॉक्टर या फ़ार्मासिस्ट से पूछें।"),
    )

    val antibiotic = Entry(
        "antibiotic", t("Antibiotics", "एंटीबायोटिक"),
        listOf("antibiotic", "azithromycin", "azithro", "azee", "amoxicillin", "amoxycillin", "augmentin", "ciprofloxacin", "cipro", "ofloxacin", "doxycycline",
            "cefixime", "एंटीबायोटिक", "एज़िथ्रोमाइसिन"),
        t("Infections caused by bacteria, only when a doctor prescribes them.", "बैक्टीरिया के इंफ़ेक्शन, सिर्फ़ डॉक्टर के लिखने पर।"),
        null, null,
        listOf(t("Antibiotics need a doctor's prescription. Healix gives no doses for them.", "एंटीबायोटिक के लिए डॉक्टर का पर्चा चाहिए। हीलिक्स इनकी ख़ुराक नहीं बताती।")),
        listOf(t("They don't help colds, flu, most coughs or most loose motions, which are caused by viruses.", "ये सर्दी, फ़्लू, ज़्यादातर खाँसी या ज़्यादातर दस्त में मदद नहीं करते, जो वायरस से होते हैं।"),
            t("Never take leftover antibiotics or someone else's.", "बची हुई या किसी और की एंटीबायोटिक कभी न लें।"),
            t("If a doctor prescribed one, take it exactly as written and finish the course.", "डॉक्टर ने लिखी है तो बिल्कुल वैसे ही लें और पूरा कोर्स करें।"), allergy),
        t("Children: only as a doctor prescribes.", "बच्चे: सिर्फ़ डॉक्टर के लिखने पर।"),
        prescription = true,
    )

    val aspirin = Entry(
        "aspirin", t("Aspirin", "एस्पिरिन"),
        listOf("aspirin", "disprin", "ecosprin", "एस्पिरिन", "डिस्प्रिन", "इकोस्प्रिन"),
        t("Low-dose aspirin (like Ecosprin) is taken for the heart, only on a doctor's advice.", "कम ख़ुराक वाली एस्पिरिन (जैसे इकोस्प्रिन) दिल के लिए, सिर्फ़ डॉक्टर की सलाह पर ली जाती है।"),
        null, null,
        listOf(t("Don't start or stop daily aspirin yourself: your doctor decides.", "रोज़ की एस्पिरिन ख़ुद शुरू या बंद न करें: यह डॉक्टर तय करते हैं।")),
        listOf(t("For everyday pain or fever, paracetamol is usually the safer choice.", "रोज़ के दर्द या बुखार के लिए आमतौर पर पैरासिटामोल ज़्यादा सुरक्षित है।"),
            t("It can cause stomach bleeding: black stools or vomiting blood need a doctor at once.", "इससे पेट में ख़ून आ सकता है: काला मल या ख़ून की उल्टी हो तो तुरंत डॉक्टर।"), allergy),
        t("Never give aspirin to children or teenagers unless a doctor says so.", "डॉक्टर न कहें तो बच्चों या किशोरों को एस्पिरिन कभी न दें।"),
        prescription = true,
    )

    val all = listOf(paracetamol, ibuprofen, combiflam, cetirizine, ors, antacid, antibiotic, aspirin)

    /** Medicines that only a doctor should start, stop or change. */
    private val prescriptionWords = listOf("metformin", "amlodipine", "telmisartan", "losartan", "atorvastatin", "rosuvastatin", "insulin",
        "glimepiride", "levothyroxine", "thyronorm", "eltroxin", "clopidogrel", "warfarin", "bp medicine", "bp ki dawai", "bp ki dawa",
        "sugar ki dawai", "sugar ki dawa", "sugar medicine", "thyroid medicine", "बीपी की दवा", "शुगर की दवा", "steroid", "prednisolone", "sleeping pill")

    private val medicineAsk = listOf("medicine", "medication", "tablet", "pill", "capsule", "syrup", "dose", "dosage", "painkiller", "drug",
        "what can i take", "what should i take", "what to take", "kya lu", "kya loon", "kya le", "kya khau", "kya khaun", "kaunsi", "konsi", "kon si",
        "dawai", "dawa", "davai", "dava", "goli", "दवा", "दवाई", "गोली", "कौन सी", "क्या लूँ", "क्या लें", "खुराक", "ख़ुराक")

    private val commandWords = listOf("remind", "reminder", "alarm", "yaad dila", "याद दिला", "log ", "maine li", "i took ", "i have taken")

    private val childWords = listOf("child", "baby", " kid", " son ", "daughter", "infant", "toddler", "bachcha", "bacche", "bachche", "baccha", "beta ", "beti",
        "बच्च", "बेटा", "बेटी", "शिशु")
    private val pregnantWords = listOf("pregnan", "garbhvati", "garbhavati", "गर्भवती", "breastfeed", "doodh pila", "दूध पिला")

    private enum class Need { FEVER, LOOSE, ACIDITY, ALLERGY, COLD, PAIN }

    private val needWords = mapOf(
        Need.FEVER to listOf("fever", "bukhar", "bukhaar", "taap", "बुखार", "बुख़ार"),
        Need.PAIN to listOf("headache", "head ache", "sir dard", "sar dard", "सिर दर्द", "सिरदर्द", "body ache", "body pain", "badan dard", "बदन दर्द",
            "toothache", "tooth pain", "daant", "दाँत", "दांत", "period pain", "cramps", "back pain", "kamar dard", "कमर दर्द", "pain", "dard", "दर्द"),
        Need.ALLERGY to listOf("allergy", "sneez", "chheenk", "छींक", "itch", "khujli", "खुजली", "hives", "runny nose", "naak beh", "नाक बह", "एलर्जी"),
        Need.LOOSE to listOf("loose motion", "diarrh", "dast", "दस्त", "vomit", "ulti", "उल्टी", "dehydrat", "पानी की कमी"),
        Need.ACIDITY to listOf("acidity", "heartburn", "gas", "jalan", "जलन", "एसिडिटी", "खट्टी डकार", "khatti dakar"),
        Need.COLD to listOf("cough", "cold", "khansi", "khaansi", "खाँसी", "खांसी", "zukam", "jukam", "ज़ुकाम", "जुकाम", "sore throat", "gala"),
    )

    private fun has(t: String, words: List<String>) = words.any { t.contains(it) }

    /** True when the text is about a prescription medicine (its doses and changes stay with the doctor). */
    fun isPrescription(text: String): Boolean = has(text.lowercase(), prescriptionWords)

    /**
     * Medicine help for [text], or null when it isn't a question about these medicines (or
     * it is a command, or about a prescription medicine, which the guide answers instead).
     */
    fun answer(text: String): Answer? {
        val t = " " + text.lowercase() + " "
        if (has(t, commandWords)) return null
        if (has(t, prescriptionWords) && !has(t, all.flatMap { it.aliases })) return null
        val child = has(t, childWords)
        val pregnant = has(t, pregnantWords)
        val named = all.filter { e -> e.aliases.any { t.contains(it) } }
        if (named.isNotEmpty()) {
            val names = named.joinToString(", ") { it.name.en }
            val namesHi = named.joinToString(", ") { it.name.hi }
            return Answer(named.take(2), t("Here is how $names is used safely. Read your pack's label too; it comes first.",
                "$namesHi को सुरक्षित तरीक़े से ऐसे लेते हैं। अपने पैक का लेबल भी पढ़ें; वही पहले है।"), child, pregnant)
        }
        if (!has(t, medicineAsk)) return null
        val need = Need.values().firstOrNull { has(t, needWords.getValue(it)) } ?: return null
        // Stomach and chest pain need the symptom check (or 112), not a painkiller.
        if (need == Need.PAIN && has(t, listOf("stomach", "pet ", "pet me", "पेट", "chest", "seene", "सीने", "सीना", "chhati", "छाती"))) return null
        return when (need) {
            Need.FEVER -> Answer(listOf(paracetamol), t("For fever, paracetamol is the usual first choice. Avoid ibuprofen and aspirin until dengue is ruled out.",
                "बुखार में आमतौर पर पहले पैरासिटामोल ली जाती है। जब तक डेंगू न हो यह पक्का न हो, आइबुप्रोफ़ेन और एस्पिरिन न लें।"), child, pregnant,
                listOf(t("Drink plenty of fluids and rest. A fever above 103°F (39.4°C), or lasting more than 3 days, needs a doctor.",
                    "ख़ूब पानी पिएँ और आराम करें। 103°F (39.4°C) से ज़्यादा बुखार, या 3 दिन से ज़्यादा, हो तो डॉक्टर को दिखाएँ।")))
            Need.PAIN -> Answer(listOf(paracetamol, ibuprofen), t("For everyday pain, paracetamol is the usual first choice. Ibuprofen also helps but isn't right for everyone.",
                "रोज़ के दर्द में आमतौर पर पहले पैरासिटामोल ली जाती है। आइबुप्रोफ़ेन भी मदद करती है, पर सबके लिए ठीक नहीं।"), child, pregnant)
            Need.ALLERGY -> Answer(listOf(cetirizine), t("For allergy symptoms, cetirizine is a common choice.", "एलर्जी के लक्षणों में सेटिरिज़िन आम तौर पर ली जाती है।"), child, pregnant)
            Need.LOOSE -> Answer(listOf(ors), t("For loose motions or vomiting, ORS matters most: it replaces lost water and salts. Antibiotics usually aren't needed.",
                "दस्त या उल्टी में सबसे ज़रूरी ORS है: यह शरीर से निकला पानी और नमक लौटाता है। आमतौर पर एंटीबायोटिक की ज़रूरत नहीं होती।"), child, pregnant)
            Need.ACIDITY -> Answer(listOf(antacid), t("For acidity, an antacid can help, along with smaller meals and not lying down right after eating.",
                "एसिडिटी में एंटासिड मदद कर सकता है, साथ में थोड़ा-थोड़ा खाना और खाने के तुरंत बाद न लेटना।"), child, pregnant)
            Need.COLD -> Answer(listOf(paracetamol), t("For a cough or cold, no medicine cures it; most get better in a week. Paracetamol helps with fever or aches.",
                "खाँसी-ज़ुकाम की कोई दवा इसे ठीक नहीं करती; ज़्यादातर एक हफ़्ते में ठीक हो जाते हैं। बुखार या दर्द में पैरासिटामोल मदद करती है।"), child, pregnant,
                listOf(t("Warm fluids, steam and rest help. Honey soothes a cough (not for babies under 1). Antibiotics don't help a cold.",
                    "गरम पानी या काढ़ा, भाप और आराम मदद करते हैं। शहद खाँसी में आराम देता है (1 साल से छोटे बच्चे को नहीं)। सर्दी में एंटीबायोटिक काम नहीं करती।"),
                    t("See a doctor for trouble breathing, a cough lasting over 3 weeks, or coughing blood.", "साँस में दिक़्क़त, 3 हफ़्ते से ज़्यादा खाँसी, या खाँसी में ख़ून हो तो डॉक्टर को दिखाएँ।")))
        }
    }

    /** What is spoken aloud: short, and never a dose. */
    fun spoken(a: Answer, hindi: Boolean): String {
        val e = a.entries.first()
        return a.intro.text(hindi) + " " + if (e.prescription) (if (hindi) "विवरण स्क्रीन पर है।" else "The details are on the screen.")
            else (if (hindi) "मात्रा और सावधानियाँ स्क्रीन पर हैं।" else "The dose and cautions are on the screen.")
    }
}
