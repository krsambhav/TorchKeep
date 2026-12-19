package com.captaintorch.vault.pay

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.SystemClock
import android.widget.RemoteViews
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.captaintorch.vault.R
import com.captaintorch.vault.data.CardDesigns
import com.captaintorch.vault.data.CreditCard
import com.captaintorch.vault.data.Network
import com.captaintorch.vault.ui.SecureClipboard

/**
 * "Pay" with one card: a private notification with Number / Expiry / CVV copy buttons, so card
 * details can be copied into a payment page from the notification shade without reopening
 * (and unlocking) TorchKeep for every field.
 *
 * Deliberate, user-started exception to "decrypted data only while unlocked": the fields of ONE
 * card stay in this process's memory for at most [SESSION_MS], then are dropped. Nothing is put in
 * the notification or its intents (they only carry the field name), nothing is written to disk,
 * and the notification is hidden on the lock screen. Swiping it away, turning the screen off or
 * "Lock now" ends the session at once, and the copied fields are overwritten in memory.
 */
object PaySession {
    const val SESSION_MS = 60_000L
    private const val CHANNEL = "pay"
    private const val NOTIF_ID = 4201
    private const val ACTION = "com.captaintorch.vault.PAY_COPY"
    internal const val EXTRA_FIELD = "field"
    private const val END = "end"

    /** Number, expiry and CVV as char arrays, overwritten with zeros when the session ends. */
    private class Fields(
        val title: String, val last4: String, val number: CharArray, val expiry: CharArray?, val cvv: CharArray,
        val c1: Int, val c2: Int,
    ) {
        fun wipe() { number.fill('\u0000'); expiry?.fill('\u0000'); cvv.fill('\u0000') }
    }

    /** Turning the screen off ends the session at once. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = end(context)
    }
    @Volatile private var listening = false

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var fields: Fields? = null
    @Volatile private var endsAt = 0L
    /** Last field copied from the notification, shown as a tick in it. */
    @Volatile private var copied: String? = null

    fun hasPermission(c: Context): Boolean =
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Starts (or replaces) the session for [card]. Returns false if notifications are off. */
    fun start(c: Context, card: CreditCard): Boolean {
        val app = c.applicationContext
        if (!hasPermission(app) || !NotificationManagerCompat.from(app).areNotificationsEnabled()) return false
        val design = CardDesigns.forCard(card.bank, card.name)
        val (c1, c2) = design?.let { it.c1.toInt() to it.c2.toInt() } ?: networkColors(card.network)
        copied = null
        fields?.wipe()
        fields = Fields(
            title = card.title.ifBlank { "Card" }, last4 = card.last4,
            number = card.number.toCharArray(), expiry = card.expiryText?.toCharArray(), cvv = card.cvv.toCharArray(), c1 = c1, c2 = c2,
        )
        if (!listening) {
            ContextCompat.registerReceiver(app, screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
        }
        endsAt = System.currentTimeMillis() + SESSION_MS
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ end(app) }, SESSION_MS)
        return post(app)
    }

    // Fallback mini-card colours, same as the app's card tiles.
    private fun networkColors(n: Network): Pair<Int, Int> = when (n) {
        Network.VISA -> 0xFF1A2B5C.toInt() to 0xFF2E4A7A.toInt()
        Network.MASTERCARD -> 0xFF2B2B2B.toInt() to 0xFF5A3A1A.toInt()
        Network.RUPAY -> 0xFF103D3A.toInt() to 0xFF1E6B4F.toInt()
        Network.AMEX -> 0xFF1C4E6B.toInt() to 0xFF3C8DAD.toInt()
        Network.DINERS -> 0xFF2A2F3A.toInt() to 0xFF4F5A6E.toInt()
        else -> 0xFF2E4A7A.toInt() to 0xFFEA580C.toInt()
    }

    /** A tiny card in the card's own colours, with a chip: no number on it. */
    private fun miniCard(c: Context, f: Fields): Bitmap {
        val d = c.resources.displayMetrics.density
        val w = (46 * d).toInt(); val h = (29 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val r = 4.5f * d
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), f.c1, f.c2, Shader.TileMode.CLAMP)
        }
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
        // soft sheen
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(0f, 0f, w.toFloat(), h * 0.5f), r, r, paint)
        // chip
        paint.shader = null
        paint.color = 0xFFE2C26A.toInt()
        cv.drawRoundRect(RectF(6 * d, 10 * d, 14 * d, 16.5f * d), 1.5f * d, 1.5f * d, paint)
        return bmp
    }

    fun end(c: Context) {
        fields?.wipe()
        fields = null
        if (listening) {
            runCatching { c.applicationContext.unregisterReceiver(screenOff) }
            listening = false
        }
        copied = null
        handler.removeCallbacksAndMessages(null)
        NotificationManagerCompat.from(c.applicationContext).cancel(NOTIF_ID)
    }

    internal fun onAction(c: Context, field: String?) {
        if (field == END) { end(c); return }
        val f = fields
        // The 60 s timer can run late if Android froze the app; the time check still ends the session.
        if (f == null || System.currentTimeMillis() > endsAt) {
            end(c)
            Toast.makeText(c, "Pay session ended. Open TorchKeep and tap Pay again.", Toast.LENGTH_SHORT).show()
            return
        }
        // A locked phone never copies: another app pressing the button gets nothing.
        val keyguard = c.getSystemService(android.app.KeyguardManager::class.java)
        if (keyguard?.isDeviceLocked == true) {
            Toast.makeText(c, "Unlock your phone to copy.", Toast.LENGTH_SHORT).show()
            return
        }
        when (field) {
            "number" -> { SecureClipboard.copy(c, String(f.number), "Card number"); copied = "Number" }
            "expiry" -> f.expiry?.let { SecureClipboard.copy(c, String(it), "Expiry"); copied = "Expiry" }
            "cvv" -> if (f.cvv.isNotEmpty()) { SecureClipboard.copy(c, String(f.cvv), "CVV"); copied = "CVV" }
        }
        post(c.applicationContext)
    }

    private fun intent(c: Context, field: String, req: Int): PendingIntent = PendingIntent.getBroadcast(
        c, req,
        Intent(c, PayCopyReceiver::class.java).setAction(ACTION).putExtra(EXTRA_FIELD, field),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Android 12+ asks for the phone unlock before running a copy button pressed while locked. */
    private fun copyAction(c: Context, label: String, field: String, req: Int) =
        NotificationCompat.Action.Builder(0, label, intent(c, field, req))
            .setAuthenticationRequired(true)
            .build()

    private fun post(c: Context): Boolean {
        val f = fields ?: return false
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pay with a card", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Copy buttons for one card while you pay. Hidden on the lock screen."
                lockscreenVisibility = Notification.VISIBILITY_SECRET
                setShowBadge(false)
            })
        }
        val leftMs = (endsAt - System.currentTimeMillis()).coerceIn(0L, SESSION_MS)
        // Minimal body: mini card, name, •••• last4, and a countdown the system ticks by itself.
        val body = RemoteViews(c.packageName, R.layout.notif_pay).apply {
            setImageViewBitmap(R.id.pay_card, miniCard(c, f))
            setTextViewText(R.id.pay_title, f.title)
            setTextViewText(R.id.pay_sub, "••••  ${f.last4}   ·   " + (copied?.let { "✓ $it copied" } ?: "tap to copy"))
            setChronometer(R.id.pay_timer, SystemClock.elapsedRealtime() + leftMs, null, true)
            setChronometerCountDown(R.id.pay_timer, true)
        }
        val b = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFEA580C.toInt())
            .setContentTitle(f.title)
            .setContentText("••••  ${f.last4}  ·  tap to copy")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(body)
            .setCustomBigContentView(body)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setTimeoutAfter(leftMs.coerceAtLeast(1L))
            .setDeleteIntent(intent(c, END, 0))
            .addAction(copyAction(c, "Number", "number", 1))
        if (f.expiry != null) b.addAction(copyAction(c, "Expiry", "expiry", 2))
        if (f.cvv.isNotEmpty()) b.addAction(copyAction(c, "CVV", "cvv", 3))
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return runCatching { NotificationManagerCompat.from(c).notify(NOTIF_ID, b.build()); true }.getOrDefault(false)
    }
}

class PayCopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        PaySession.onAction(context, intent.getStringExtra(PaySession.EXTRA_FIELD))
}
