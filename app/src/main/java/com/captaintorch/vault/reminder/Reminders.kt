package com.captaintorch.vault.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.captaintorch.vault.MainActivity
import com.captaintorch.vault.R
import com.captaintorch.vault.data.CreditCard
import com.captaintorch.vault.security.DeviceKey
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Card payment due reminders.
 *
 * The vault itself can't be read in the background (its key needs the user's fingerprint or screen lock),
 * so each card with a reminder keeps a minimal schedule here: card title, due rule, reminder days and time.
 * No number, expiry or CVV. The schedule is encrypted with [DeviceKey], a hardware key of its own.
 * On the lock screen the notification hides even the title.
 */
object Reminders {
    private const val PREFS = "reminders"
    private const val KEY_SEALED = "sealed"
    private const val KEY_LEGACY = "entries" // plain JSON, builds 28 and earlier
    private const val KEY_FIRED = "fired"
    /** Notification channel. Its sound, vibration and importance are the user's to change in system settings. */
    const val CHANNEL = "due_dates"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun encode(list: List<ReminderEntry>): String = JSONArray().apply {
        list.forEach { e ->
            put(JSONObject().put("id", e.id).put("title", e.title).put("days", JSONArray(e.days)).put("at", e.at).apply {
                e.dueDay?.let { put("dueDay", it) }; e.billDay?.let { put("billDay", it) }; e.dueAfterBill?.let { put("dueAfterBill", it) }
            })
        }
    }.toString()

    private fun decode(json: String): List<ReminderEntry> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ReminderEntry(
                id = o.getString("id"), title = o.getString("title"),
                dueDay = if (o.has("dueDay")) o.getInt("dueDay") else null,
                billDay = if (o.has("billDay")) o.getInt("billDay") else null,
                dueAfterBill = if (o.has("dueAfterBill")) o.getInt("dueAfterBill") else null,
                days = o.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.getInt(it) } }
                    ?: listOf(o.getInt("daysBefore")), // legacy entry
                at = o.optInt("at", CreditCard.DEFAULT_REMIND_AT),
            )
        }
    }

    private fun save(c: Context, list: List<ReminderEntry>) {
        val sealed = Base64.encodeToString(DeviceKey.seal(encode(list).toByteArray()), Base64.NO_WRAP)
        prefs(c).edit().putString(KEY_SEALED, sealed).remove(KEY_LEGACY).apply()
    }

    fun entries(c: Context): List<ReminderEntry> {
        val p = prefs(c)
        p.getString(KEY_SEALED, null)?.let { s ->
            return runCatching { decode(String(DeviceKey.open(Base64.decode(s, Base64.NO_WRAP)))) }.getOrDefault(emptyList())
        }
        // Older builds kept the schedule as plain text: move it into the encrypted form once.
        val legacy = p.getString(KEY_LEGACY, null) ?: return emptyList()
        val list = runCatching { decode(legacy) }.getOrDefault(emptyList())
        runCatching { save(c, list) }
        return list
    }

    /** Call whenever the vault changes (while unlocked). */
    fun sync(c: Context, cards: List<CreditCard>) {
        val list = cards.mapNotNull(ReminderEntry::of)
        if (list != entries(c) || prefs(c).contains(KEY_LEGACY)) runCatching { save(c, list) }
        schedule(c)
    }

    fun clear(c: Context) {
        prefs(c).edit().clear().apply()
        DeviceKey.delete()
        schedule(c)
    }

    private fun fired(c: Context): MutableSet<String> = prefs(c).getStringSet(KEY_FIRED, emptySet())!!.toMutableSet()

    /** Android 11 has no "Alarms & reminders" switch: exact alarms are always allowed there. */
    fun exactAllowed(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    fun canBeOnTime(c: Context): Boolean = exactAllowed(c.getSystemService(AlarmManager::class.java))

    fun batteryRestricted(c: Context): Boolean =
        !c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    /** Sets one alarm for the earliest pending reminder (or now, if one was missed earlier today). */
    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            c, 0, Intent(c, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi)
        val next = ReminderPlan.nextAlarm(entries(c), LocalDateTime.now(), fired(c)) ?: return
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // On time when "Alarms & reminders" is allowed; otherwise Android may hold it back a little in Doze.
        if (exactAllowed(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Posts whatever is due now and not yet shown, then schedules the next one. */
    fun fire(c: Context) {
        val now = LocalDateTime.now()
        val done = fired(c)
        val fmt = DateTimeFormatter.ofPattern("EEE, d MMM")
        ReminderPlan.due(entries(c), now, done).forEach { r ->
            val days = ChronoUnit.DAYS.between(now.toLocalDate(), r.due)
            val body = when (days) {
                0L -> "Payment due today"
                1L -> "Payment due tomorrow · ${r.due.format(fmt)}"
                else -> "Payment due in $days days · ${r.due.format(fmt)}"
            }
            notify(c, r.key.hashCode(), r.entry.title, body)
            done += r.key
        }
        // Keep the shown set small: only recent keys matter
        val cutoff = now.toLocalDate().minusDays(70)
        val keep = done.filter { k -> runCatching { !java.time.LocalDate.parse(k.substringAfter('@')).isBefore(cutoff) }.getOrDefault(false) }.toSet()
        prefs(c).edit().putStringSet(KEY_FIRED, keep).apply()
        schedule(c)
    }

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Card due dates", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Reminders before a credit card payment is due"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            })
        }
    }

    /** System screen for the reminder channel: sound (tone), vibration, pop-up. */
    fun soundSettings(c: Context): Intent {
        ensureChannel(c)
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
    }

    /** Shows a sample reminder now. Returns false if notifications are off. */
    fun test(c: Context): Boolean {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return false
        val ch = c.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)
        if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) return false
        notify(c, 4100, "Test reminder", "This is how a payment reminder will look and sound")
        return true
    }

    private fun notify(c: Context, id: Int, title: String, body: String) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(c)
        val open = PendingIntent.getActivity(
            c, id, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val public = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("TorchKeep")
            .setContentText("A card payment is due soon")
            .build()
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFEA580C.toInt())
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { NotificationManagerCompat.from(c).notify(id, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.fire(context)
}

/** Alarms are cleared on reboot, time change, app update or "Alarms & reminders" being allowed; set the next one again. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Reminders.schedule(context)
}
