package com.captaintorch.vault.ui

import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {

    @Test fun newInstallFollowsThePhone() {
        val a = Appearance(FakePrefs())
        assertEquals(ThemeChoice.LIGHT, a.resolved(systemDark = false))
        assertEquals(ThemeChoice.DARK, a.resolved(systemDark = true))
    }

    @Test fun oldLightSwitchKeepsClassicAndEmber() {
        val prefs = FakePrefs("dark" to false)
        assertEquals(ThemeChoice.CLASSIC, Appearance(prefs).resolved(systemDark = true))
        Appearance(prefs).pickTheme(ThemeChoice.SYSTEM)
        val later = Appearance(prefs) // after a restart
        assertEquals(ThemeChoice.CLASSIC, later.resolved(systemDark = false))
        assertEquals(ThemeChoice.EMBER, later.resolved(systemDark = true))
    }

    @Test fun oldDarkSwitchKeepsEmber() =
        assertEquals(ThemeChoice.EMBER, Appearance(FakePrefs("dark" to true)).resolved(systemDark = false))

    @Test fun quickButtonReturnsToTheThemesPickedLast() {
        val a = Appearance(FakePrefs())
        a.pickTheme(ThemeChoice.BEIGE)
        a.pickTheme(ThemeChoice.BLACK)
        a.toggle(systemDark = false)
        assertEquals(ThemeChoice.BEIGE, a.theme)
        a.toggle(systemDark = false)
        assertEquals(ThemeChoice.BLACK, a.theme)
    }

    @Test fun everyChoiceSurvivesARestart() {
        val prefs = FakePrefs()
        Appearance(prefs).apply { pickAccent(AccentChoice.ROSE); pickFont(FontChoice.INTER); pickSize(TextSize.LARGE) }
        val a = Appearance(prefs)
        assertEquals(listOf(AccentChoice.ROSE, FontChoice.INTER, TextSize.LARGE), listOf(a.accent, a.font, a.size))
    }

    /** WCAG AA (4.5:1) for every text colour on every background it is used on, in all six themes. */
    @Test fun textIsReadableInEveryTheme() {
        val low = mutableListOf<String>()
        fun check(what: String, fg: Color, bg: Color) {
            val (hi, lo) = listOf(fg.luminance(), bg.luminance()).sortedDescending()
            val r = (hi + 0.05f) / (lo + 0.05f)
            if (r < 4.5f) low += "$what %.2f".format(r)
        }
        ThemeChoice.entries.filter { it != ThemeChoice.SYSTEM }.map(Palettes::of).forEach { p ->
            val n = p.choice.label
            listOf("page" to p.bg, "panel" to p.surface, "menu" to p.elevated, "field" to p.field, "focused field" to p.fieldFocus).forEach { (b, bg) ->
                check("$n text on $b", p.text, bg)
                check("$n muted on $b", p.muted, bg)
            }
            listOf(p.bg, p.surface).forEach { bg -> check("$n danger", p.danger, bg); check("$n warn", p.warn, bg); check("$n button", p.text, p.fill.compositeOver(bg)) }
            check("$n hero", p.heroText, p.heroBg); check("$n hero warn", p.heroWarn, p.heroBg)
            AccentChoice.entries.forEach { a -> check("$n on ${a.label}", p.onAccent, p.accent(a)); check("$n ${a.label} on page", p.accent(a), p.bg); check("$n ${a.label} on menu", p.accent(a), p.elevated) }
        }
        assertTrue(low.joinToString("\n"), low.isEmpty())
    }

    @Test fun existingUserWhoNeverToggledKeepsOriginalThemes() {
        val a = Appearance(FakePrefs(), existingUser = true)
        assertEquals(ThemeChoice.CLASSIC, a.resolved(systemDark = false))
        assertEquals(ThemeChoice.EMBER, a.resolved(systemDark = true))
    }

    @Test fun freshInstallGetsNewThemes() {
        val a = Appearance(FakePrefs())
        assertEquals(ThemeChoice.LIGHT, a.resolved(systemDark = false))
        assertEquals(ThemeChoice.DARK, a.resolved(systemDark = true))
    }
}

private class FakePrefs(vararg start: Pair<String, Any>) : SharedPreferences {
    private val map = mutableMapOf(*start)
    override fun getAll() = map
    override fun getString(k: String, d: String?) = map[k] as String? ?: d
    override fun getStringSet(k: String, d: MutableSet<String>?) = d
    override fun getInt(k: String, d: Int) = map[k] as Int? ?: d
    override fun getLong(k: String, d: Long) = map[k] as Long? ?: d
    override fun getFloat(k: String, d: Float) = map[k] as Float? ?: d
    override fun getBoolean(k: String, d: Boolean) = map[k] as Boolean? ?: d
    override fun contains(k: String) = k in map
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit() = object : SharedPreferences.Editor {
        private fun put(k: String, v: Any?) = apply { if (v == null) map.remove(k) else map[k] = v }
        override fun putString(k: String, v: String?) = put(k, v)
        override fun putStringSet(k: String, v: MutableSet<String>?) = this
        override fun putInt(k: String, v: Int) = put(k, v)
        override fun putLong(k: String, v: Long) = put(k, v)
        override fun putFloat(k: String, v: Float) = put(k, v)
        override fun putBoolean(k: String, v: Boolean) = put(k, v)
        override fun remove(k: String) = put(k, null)
        override fun clear() = apply { map.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }
}
