package com.vortexwc.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import java.util.Locale

/** The language of the app. Android 13 keeps it with its own settings; before that, the app does. */
object Language {
    /** The same ones as in res/xml/locales_config.xml, each by its own name. */
    val NAMES = linkedMapOf(
        "es" to "Español",
        "en" to "English",
        "pt" to "Português",
        "fr" to "Français",
        "de" to "Deutsch",
        "it" to "Italiano",
    )
    private const val FILE = "language"
    private const val KEY = "tag"
    private val ownSetting = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    /** Null while the app follows the system. */
    fun chosen(context: Context): String? {
        val tag = if (ownSetting) preferences(context).getString(KEY, null) else manager(context).applicationLocales[0]?.language
        return tag?.takeIf { it in NAMES }
    }

    fun choose(activity: Activity, tag: String?) {
        if (tag == chosen(activity)) return
        if (ownSetting) {
            preferences(activity).edit().putString(KEY, tag).apply()
            activity.recreate()
        } else {
            // Android updates the open screens by itself.
            manager(activity).applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /** The phone was updated to Android 13: hands it the language chosen before. */
    fun migrate(context: Context) {
        if (ownSetting) return
        val tag = preferences(context).getString(KEY, null) ?: return
        manager(context).applicationLocales = LocaleList.forLanguageTags(tag)
        preferences(context).edit().clear().apply()
    }

    /** The context to read texts from. The one of the application does not know the choice before Android 13. */
    fun localized(context: Context): Context {
        if (!ownSetting) return context
        val tag = chosen(context)
        // Also for what is written with the default one, such as decimals.
        Locale.setDefault(if (tag == null) Resources.getSystem().configuration.locales[0] else Locale(tag))
        if (tag == null) return context
        val change = Configuration().apply {
            fontScale = 0f // means "not changed", like the rest
            setLocale(Locale(tag))
        }
        return context.createConfigurationContext(change)
    }

    private fun preferences(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun manager(context: Context) = context.getSystemService(LocaleManager::class.java)
}

/** A screen in the chosen language. */
abstract class LocalizedActivity : ComponentActivity() {
    private var shown: String? = null

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Language.localized(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shown = Language.chosen(this)
    }

    override fun onStart() {
        super.onStart()
        // The language was changed in a screen opened from this one.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && shown != Language.chosen(this)) recreate()
    }
}

/** Shows the language chosen and lets the user change it. */
@Composable
fun LanguageRow() {
    val activity = LocalContext.current as Activity
    LocalConfiguration.current // follows a change made in the settings of the phone
    PickerRow(
        label = stringResource(R.string.language),
        options = listOf<Pair<String?, String>>(null to stringResource(R.string.language_system)) + Language.NAMES.toList(),
        selected = Language.chosen(activity),
        icon = R.drawable.ic_language,
        onSelect = { Language.choose(activity, it) }
    )
}
