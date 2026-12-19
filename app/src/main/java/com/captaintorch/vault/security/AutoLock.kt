package com.captaintorch.vault.security

enum class AutoLock(val label: String, private val backgroundDelayMs: Long?) {
    IMMEDIATELY("Immediately", 0L),
    AFTER_1_MINUTE("After 1 minute", 60_000L),
    AFTER_5_MINUTES("After 5 minutes", 300_000L),
    AFTER_15_MINUTES("After 15 minutes", 900_000L),
    WHEN_DEVICE_LOCKS("When device locks", null);

    fun delayMs(external: Boolean): Long? =
        if (this == IMMEDIATELY && external) EXTERNAL_GRACE_MS else backgroundDelayMs

    fun isExpired(elapsedMs: Long, external: Boolean): Boolean {
        val delay = delayMs(external) ?: return false
        return elapsedMs >= delay
    }

    companion object {
        private const val EXTERNAL_GRACE_MS = 120_000L

        fun fromName(name: String?): AutoLock =
            entries.firstOrNull { it.name == name } ?: IMMEDIATELY
    }
}
