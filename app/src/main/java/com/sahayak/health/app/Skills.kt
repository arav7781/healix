package com.sahayak.health.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import com.sahayak.health.core.ContactMatcher
import com.sahayak.health.core.GateDecision
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCare
import com.sahayak.health.core.Urgency
import com.sahayak.health.core.ReminderTime
import com.sahayak.health.core.Repeat
import com.sahayak.health.core.TextMatch
import com.sahayak.health.core.TimeResolver
import com.sahayak.health.core.ToolCall
import com.sahayak.health.core.Tools
import java.util.Calendar

/**
 * One button on a question card. [run] does the work and returns what to say.
 * [keywords] are spoken answers that pick this button ("roz", "ek baar").
 */
data class Choice(val label: String, val primary: Boolean, val keywords: List<String> = emptyList(), val run: () -> String)

/** A tool call that is ready to run, after the phone-side details were looked up. */
sealed class Prepared {
    /** Show a card with [title], [detail] and buttons; nothing happens until one is pressed. */
    data class Ask(
        val icon: String,
        val title: String,
        val detail: String,
        val choices: List<Choice>,
        val cancelLabel: String,
        val cancelMessage: String,
    ) : Prepared()

    /** Safe to run straight away. */
    data class RunNow(val run: () -> String) : Prepared()

    /** Could not prepare; tell the user [message]. */
    data class Failed(val message: String) : Prepared()

    /** The contacts permission is needed first. */
    object NeedsContactsPermission : Prepared()

    /** Show the emergency card (the user still presses call). */
    object ShowEmergency : Prepared()
}

/**
 * The skills, as fixed Kotlin code. The model never touches the phone: it only
 * names a skill and its arguments, the safety gate decides, and this code does
 * the work. Times and contact names are worked out here, not by the model.
 */
class Skills(private val context: Context) {

    private val paymentWords = listOf("pay", "upi", "bank", "wallet", "paytm", "phonepe", "bhim")

    fun prepare(decision: GateDecision, userText: String, hindi: Boolean): Prepared = when (decision) {
        is GateDecision.Block -> Prepared.Failed(decision.reason)
        is GateDecision.Allow -> prepareCall(decision.call, userText, hindi)
        is GateDecision.Confirm -> prepareCall(decision.call, userText, hindi)
    }

    private fun prepareCall(call: ToolCall, userText: String, hindi: Boolean): Prepared = when (call.tool) {
        Tools.REPLY -> Prepared.RunNow { call.arg("text") }
        // The model can over-react to an everyday symptom: the emergency card opens only
        // when the person's own words sound urgent; otherwise calm advice.
        Tools.EMERGENCY_HELP -> if (Urgency.urgent(userText)) Prepared.ShowEmergency else {
            val kind = SymptomCare.match(userText)
            Prepared.RunNow { if (kind != null) SymptomCare.advice(kind, hindi) else SymptomCare.gentleCheck(hindi) }
        }
        Tools.OPEN_APP -> prepareOpenApp(call.arg("app"), hindi)
        Tools.SET_MEDICINE_REMINDER -> prepareReminder(call.arg("medicine"), call.arg("time"), userText, hindi)
        Tools.CALL_CONTACT -> prepareContactCall(call.arg("name"), hindi)
        else -> Prepared.Failed(Lang.t(hindi, "I can't do that yet.", "यह मैं अभी नहीं कर सकती।"))
    }

    // --- set_medicine_reminder -------------------------------------------------

    private fun prepareReminder(medicine: String, modelTime: String, userText: String, hindi: Boolean): Prepared {
        val now = Calendar.getInstance()
        val nowMinutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val time = TimeResolver.resolve(userText, modelTime, nowMinutes)
            ?: return Prepared.Failed(Lang.t(hindi,
                "What time should I remind you? Say it like \"8 PM\" or \"subah 8 baje\".",
                "किस समय याद दिलाऊँ? ऐसे बोलिए: \"रात 8 बजे\" या \"सुबह 8 बजे\"।"))
        val whenText = TimeResolver.spoken(time, hindi)
        val inText = untilText(time.minutesFromNow, hindi)
        val daily = Choice(Lang.t(hindi, "Every day", "रोज़"), primary = true,
            keywords = listOf("every day", "everyday", "daily", "roz", "rozana", "har din", "रोज़", "रोज", "हर दिन")) {
            setReminder(medicine, time, true, hindi)
        }
        val once = Choice(Lang.t(hindi, "Just once", "सिर्फ़ एक बार"), primary = time.repeat == Repeat.ONCE,
            keywords = listOf("once", "one time", "just once", "only today", "ek baar", "ek bar", "sirf", "एक बार", "सिर्फ़")) {
            setReminder(medicine, time, false, hindi)
        }
        val choices = when (time.repeat) {
            Repeat.DAILY -> listOf(daily.copy(label = Lang.t(hindi, "Set daily reminder", "रोज़ का रिमाइंडर लगाएँ")))
            Repeat.ONCE -> listOf(once.copy(label = Lang.t(hindi, "Set reminder", "रिमाइंडर लगाएँ")))
            Repeat.UNKNOWN -> listOf(daily, once)
        }
        val detail = when (time.repeat) {
            Repeat.DAILY -> Lang.t(hindi, "Every day at $whenText", "रोज़ $whenText")
            Repeat.ONCE -> "$whenText · $inText"
            Repeat.UNKNOWN -> Lang.t(hindi, "$whenText · next one $inText. Every day, or just once?",
                "$whenText · अगली बार $inText। रोज़, या सिर्फ़ एक बार?")
        }
        return Prepared.Ask(
            icon = "💊",
            title = Lang.t(hindi, "Reminder: $medicine", "याद दिलाना: $medicine"),
            detail = detail,
            choices = choices,
            cancelLabel = Lang.t(hindi, "Cancel", "रहने दें"),
            cancelMessage = Lang.t(hindi, "Okay, I didn't set a reminder.", "ठीक है, मैंने रिमाइंडर नहीं लगाया।"),
        )
    }

    private fun untilText(minutes: Int, hindi: Boolean): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (hindi) {
            when {
                h == 0 -> "$m मिनट में"
                m == 0 -> "$h घंटे में"
                else -> "$h घंटे $m मिनट में"
            }
        } else {
            when {
                h == 0 -> "in $m min"
                m == 0 -> "in $h h"
                else -> "in $h h $m min"
            }
        }
    }

    private fun setReminder(medicine: String, time: ReminderTime, everyDay: Boolean, hindi: Boolean): String {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, time.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, Lang.t(hindi, "Take $medicine", "$medicine लेने का समय"))
            if (everyDay) {
                putExtra(AlarmClock.EXTRA_DAYS, arrayListOf(
                    Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                    Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY,
                ))
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val whenText = TimeResolver.spoken(time, hindi)
        return try {
            context.startActivity(intent)
            if (everyDay) Lang.t(hindi, "Done. I'll remind you to take $medicine every day at $whenText.",
                "हो गया। मैं आपको रोज़ $whenText $medicine की याद दिलाऊँगी।")
            else Lang.t(hindi, "Done. I'll remind you to take $medicine at $whenText.",
                "हो गया। मैं आपको $whenText $medicine की याद दिलाऊँगी।")
        } catch (e: ActivityNotFoundException) {
            Lang.t(hindi, "This phone has no clock app that accepts reminders.", "इस फ़ोन में अलार्म वाला घड़ी ऐप नहीं मिला।")
        }
    }

    // --- call_contact ----------------------------------------------------------

    private data class Contact(val name: String, val number: String)

    private fun prepareContactCall(spokenName: String, hindi: Boolean): Prepared {
        val granted = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return Prepared.NeedsContactsPermission
        val contacts = readContacts()
        if (contacts.isEmpty()) {
            return Prepared.Failed(Lang.t(hindi, "I can't find any contacts with phone numbers.", "फ़ोन में कोई नंबर वाला संपर्क नहीं मिला।"))
        }
        val matches = ContactMatcher.find(spokenName, contacts) { it.name }.map { it.item }
        val cancel = Lang.t(hindi, "Okay, I won't call.", "ठीक है, मैं फ़ोन नहीं करूँगी।")
        return when {
            matches.isEmpty() -> Prepared.Failed(Lang.t(hindi,
                "I couldn't find \"$spokenName\" in your contacts. Try the name as it's saved in your phone.",
                "आपके संपर्कों में \"$spokenName\" नहीं मिला। जिस नाम से नंबर सेव है, वही बोलिए।"))
            matches.size == 1 -> {
                val c = matches.first()
                Prepared.Ask(
                    icon = "📞",
                    title = Lang.t(hindi, "Call ${c.name}?", "${c.name} को फ़ोन करें?"),
                    detail = c.number,
                    choices = listOf(Choice(Lang.t(hindi, "Call", "फ़ोन करें"), primary = true) { dial(c, hindi) }),
                    cancelLabel = Lang.t(hindi, "Cancel", "रहने दें"),
                    cancelMessage = cancel,
                )
            }
            else -> Prepared.Ask(
                icon = "📞",
                title = Lang.t(hindi, "Which one should I call?", "किसे फ़ोन करूँ?"),
                detail = Lang.t(hindi, "More than one contact fits \"$spokenName\".", "\"$spokenName\" से कई संपर्क मिलते हैं।"),
                choices = matches.map { c -> Choice("${c.name} · ${c.number}", primary = false, keywords = listOf(c.name)) { dial(c, hindi) } },
                cancelLabel = Lang.t(hindi, "Cancel", "रहने दें"),
                cancelMessage = cancel,
            )
        }
    }

    private fun readContacts(): List<Contact> {
        val list = mutableListOf<Contact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                list.add(Contact(name, number))
            }
        }
        return list.distinctBy { it.name }
    }

    /** Opens the dialer with the number filled in. The user presses the green button to call. */
    private fun dial(contact: Contact, hindi: Boolean): String {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(contact.number)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Lang.t(hindi, "Opening the dialer for ${contact.name}. Press the green button to call.",
                "${contact.name} का नंबर डायलर में खुल गया है। फ़ोन करने के लिए हरा बटन दबाइए।")
        } catch (e: ActivityNotFoundException) {
            Lang.t(hindi, "This phone has no dialer app.", "इस फ़ोन में डायलर ऐप नहीं मिला।")
        }
    }

    // --- open_app ----------------------------------------------------------------

    private data class App(val label: String, val packageName: String)

    private fun prepareOpenApp(spokenName: String, hindi: Boolean): Prepared {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
            .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
        val match = TextMatch.best(spokenName, apps, { it.label })
            ?: return Prepared.Failed(Lang.t(hindi, "I couldn't find an app called \"$spokenName\".", "\"$spokenName\" नाम का ऐप नहीं मिला।"))
        val lower = (match.label + " " + match.packageName).lowercase()
        if (paymentWords.any { lower.contains(it) }) {
            return Prepared.Failed(Lang.t(hindi, "I don't open payment or banking apps.", "मैं पेमेंट या बैंक वाले ऐप नहीं खोलती।"))
        }
        return Prepared.RunNow {
            val intent = pm.getLaunchIntentForPackage(match.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent == null) Lang.t(hindi, "I couldn't open ${match.label}.", "${match.label} नहीं खुल पाया।")
            else {
                context.startActivity(intent)
                Lang.t(hindi, "Opening ${match.label}.", "${match.label} खोल रही हूँ।")
            }
        }
    }

    companion object {
        /** Opens the dialer with an emergency or helpline number (the user still presses call). */
        fun dialNumber(context: Context, number: String) {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}
