package com.sahayak.health.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import com.sahayak.health.core.ActivityQuestion
import com.sahayak.health.core.Exercises
import com.sahayak.health.core.WorkoutParser
import com.sahayak.health.core.GateDecision
import com.sahayak.health.core.Lang
import com.sahayak.health.core.SymptomCare
import com.sahayak.health.core.Urgency
import com.sahayak.health.core.ReminderTime
import com.sahayak.health.core.Repeat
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

    /** Show the emergency card (the user still presses call). */
    object ShowEmergency : Prepared()

    /** Open the live workout camera, counting [exercise]. */
    data class OpenWorkout(val exercise: String) : Prepared()

    /** Start the symptom check agent's questions, for [area]. */
    data class SymptomCheck(val area: com.sahayak.health.core.SymptomCheck.Area) : Prepared()

    /** Run a sensor health check right here in the chat. */
    data class LabTest(val kind: com.sahayak.health.core.LabIntent.Kind) : Prepared()

    /** Something done in Healix itself, with a short card to show ([lines] under [title]). */
    data class Done(val icon: String, val title: String, val lines: List<String>, val say: String) : Prepared()
}

/**
 * The skills, as fixed Kotlin code. The model never touches the phone: it only
 * names a skill and its arguments, the safety gate decides, and this code does
 * the work. Times and contact names are worked out here, not by the model.
 */
class Skills(private val context: Context) {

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
        Tools.SET_MEDICINE_REMINDER -> prepareReminder(call.arg("medicine"), call.arg("time"), userText, hindi)
        Tools.LOG_WORKOUT -> logWorkout(call.arg("exercise"), call.arg("amount"), userText, hindi)
        Tools.ACTIVITY_SUMMARY -> activity(if (call.arg("period").lowercase().contains("week")) ActivityQuestion.Period.WEEK
            else ActivityQuestion.match(userText) ?: ActivityQuestion.Period.TODAY, hindi)
        Tools.LIVE_WORKOUT -> Prepared.OpenWorkout(Exercises.find(call.arg("exercise")) ?: Exercises.find(userText) ?: "squats")
        Tools.LAB_TEST -> Prepared.LabTest(com.sahayak.health.core.LabIntent.fromArg(call.arg("test"), userText))
        Tools.SYMPTOM_CHECK -> Prepared.SymptomCheck(
            com.sahayak.health.core.SymptomCheck.detect(call.arg("complaint") + " " + userText) ?: com.sahayak.health.core.SymptomCheck.Area.OTHER)
        else -> Prepared.Failed(Lang.t(hindi, "I can't do that yet.", "यह मैं अभी नहीं कर सकती।"))
    }

    // --- fitness -----------------------------------------------------------------

    fun logWorkout(exercise: String, amount: String, userText: String, hindi: Boolean): Prepared {
        val now = System.currentTimeMillis()
        val e = WorkoutParser.parse(userText, now) ?: WorkoutParser.parse("$amount $exercise", now)
            ?: return Prepared.Failed(Lang.t(hindi, "How much did you do? Say it like \"20 push-ups\" or \"walked 30 minutes\".",
                "कितना किया? ऐसे बताइए: \"20 पुश-अप\" या \"30 मिनट टहला\"।"))
        FitnessStore.add(context, e)
        val today = FitnessStore.summary(context, ActivityQuestion.Period.TODAY, hindi)
        val head = Lang.t(hindi, "Logged: ${e.describe(false)}", "दर्ज किया: ${e.describe(true)}")
        return Prepared.Done("dumbbell", head, today.lines().drop(1),
            Lang.t(hindi, "Nice! Logged ${e.describe(false)}.", "बढ़िया! ${e.describe(true)} दर्ज कर लिया।"))
    }

    fun activity(period: ActivityQuestion.Period, hindi: Boolean): Prepared {
        FitnessStore.startSteps(context)
        val s = FitnessStore.summary(context, period, hindi)
        val lines = s.lines()
        return Prepared.Done("chart", lines.first(), lines.drop(1), lines.first())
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
            icon = "pill",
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
            HealthLog.addReminder(context, medicine, "%02d:%02d".format(time.hour, time.minute), everyDay)
            if (everyDay) Lang.t(hindi, "Done. I'll remind you to take $medicine every day at $whenText.",
                "हो गया। मैं आपको रोज़ $whenText $medicine की याद दिलाऊँगी।")
            else Lang.t(hindi, "Done. I'll remind you to take $medicine at $whenText.",
                "हो गया। मैं आपको $whenText $medicine की याद दिलाऊँगी।")
        } catch (e: ActivityNotFoundException) {
            Lang.t(hindi, "This phone has no clock app that accepts reminders.", "इस फ़ोन में अलार्म वाला घड़ी ऐप नहीं मिला।")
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
