package org.schabi.parakeetype.ui

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.LocaleManagerCompat

/** Resolves text using the app language even in an input-method window. */
@Composable
internal fun appStringResource(@StringRes id: Int): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration, id) { context.getAppString(id) }
}

internal fun Context.getAppString(@StringRes id: Int): String {
    val app = applicationContext ?: this
    val locales = LocaleManagerCompat.getApplicationLocales(app).unwrap() as? LocaleList
    if (locales == null || locales.isEmpty) return app.getString(id)

    return app.createConfigurationContext(Configuration().apply { setLocales(locales) }).getString(id)
}
