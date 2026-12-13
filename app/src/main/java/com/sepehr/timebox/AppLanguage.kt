package com.sepehr.timebox

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import java.util.Locale

/**
 * In-app language. Persian is the default and English is a choice in Settings.
 * The choice is stored with the other app preferences and applied by wrapping the base context
 * of the Application, the Activity and the timer Service, so every string resource follows it.
 * Digits stay Latin ("nu-latn") so numbers look the same whether they come from a template or a resource.
 */
object AppLanguage {
    const val FA = "fa"
    const val EN = "en"
    private const val PREFS = "daymark_settings" // kept from the first prototype so existing data and settings carry over
    private const val KEY = "language"

    fun current(context: Context): String {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, FA)
        return if (value == EN) EN else FA
    }

    fun wrap(base: Context): Context {
        val locale = Locale.forLanguageTag("${current(base)}-u-nu-latn")
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    /** Saves the choice and rebuilds the screen so the new language and text direction apply at once. */
    fun set(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
        context.findActivity()?.recreate()
    }
}

fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
