package com.golpoton.synchronicity.sync

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import com.golpoton.synchronicity.data.model.AppLanguage
import java.util.Locale

/**
 * Reads and updates the per-app locale via Android 13+'s system [LocaleManager],
 * keeping the in-app language picker synchronized with Android System Settings.
 */
object LocaleHelper {

    /** Returns the currently configured per-app [AppLanguage], or [AppLanguage.SYSTEM] if unset. */
    fun getSelectedLanguage(context: Context): AppLanguage {
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return AppLanguage.SYSTEM
        val locales = localeManager.applicationLocales
        if (locales.isEmpty) return AppLanguage.SYSTEM
        return when (locales.get(0)?.language?.lowercase(Locale.ROOT)) {
            "cs" -> AppLanguage.CS
            "de" -> AppLanguage.DE
            "es" -> AppLanguage.ES
            "en" -> AppLanguage.EN
            else -> AppLanguage.SYSTEM
        }
    }

    /** Applies [language] to the app via [LocaleManager], triggering configuration/activity refresh if changed. */
    fun setAppLanguage(context: Context, language: AppLanguage) {
        if (getSelectedLanguage(context) == language) return
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
        val localeList = when (language) {
            AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
            AppLanguage.EN -> LocaleList.forLanguageTags("en")
            AppLanguage.CS -> LocaleList.forLanguageTags("cs")
            AppLanguage.DE -> LocaleList.forLanguageTags("de")
            AppLanguage.ES -> LocaleList.forLanguageTags("es")
        }
        localeManager.applicationLocales = localeList
    }
}
