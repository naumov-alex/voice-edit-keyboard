package org.schabi.parakeetype.ui

import android.app.Application
import android.app.LocaleManager
import android.content.res.Configuration
import android.os.LocaleList
import org.assertj.core.api.Assertions.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.schabi.parakeetype.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru", application = Application::class)
class AppStringResourceTest {
    private val app = RuntimeEnvironment.getApplication()
    private val localeManager = requireNotNull(app.getSystemService(LocaleManager::class.java))

    @Test
    fun `English app language takes precedence over a Russian keyboard window`() {
        localeManager.applicationLocales = LocaleList.forLanguageTags("en-US")
        val keyboard = app.createConfigurationContext(Configuration().apply {
            setLocales(LocaleList.forLanguageTags("ru"))
        })

        assertThat(keyboard.getString(R.string.status_no_speech)).contains("попробуйте ещё раз")
        assertThat(keyboard.getAppString(R.string.status_no_speech)).contains("try again")
    }

    @Test
    fun `the system language is used when the app has no override`() {
        localeManager.applicationLocales = LocaleList.getEmptyLocaleList()
        val keyboard = app.createConfigurationContext(Configuration().apply {
            setLocales(LocaleList.forLanguageTags("en-US"))
        })

        assertThat(keyboard.getString(R.string.status_no_speech)).contains("try again")
        assertThat(keyboard.getAppString(R.string.status_no_speech)).contains("попробуйте ещё раз")
    }
}
