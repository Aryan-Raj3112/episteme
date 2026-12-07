package com.aryan.reader.epubreader

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalDictionaryHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test
    fun `dictionary apps pin google search first`() {
        val ordered = ExternalDictionaryHelper.orderedDictionaryApps(
            apps = listOf(app("b.app", "B"), app("a.app", "A")),
            searchLabel = "Search"
        )

        assertEquals(ExternalDictionaryHelper.GOOGLE_SEARCH_PKG, ordered.first().packageName)
        assertEquals(listOf("a.app", "b.app"), ordered.drop(1).map { it.packageName })
    }

    @Test
    fun `translate apps drop the google search shortcut and keep dictionary apps`() {
        val dictionaryApp = app("dictionary.one", "Dictionary One")
        val apps = listOf(
            app(ExternalDictionaryHelper.GOOGLE_SEARCH_PKG, "Google Search"),
            dictionaryApp
        )

        assertEquals(listOf(dictionaryApp), ExternalDictionaryHelper.getAvailableTranslateApps(context, apps))
    }

    @Test
    fun `translate app merging only adds a missing share target`() {
        val dictionaryApp = app("dictionary.one", "Dictionary One")
        val doubao = app(ExternalDictionaryHelper.DOUBAO_PKG, "Doubao")
        val apps = listOf(dictionaryApp)

        val withDoubao = apps + doubao

        assertEquals(withDoubao, ExternalDictionaryHelper.mergeLookupApp(apps, doubao))
        assertSame(apps, ExternalDictionaryHelper.mergeLookupApp(apps, null))
        assertSame(withDoubao, ExternalDictionaryHelper.mergeLookupApp(withDoubao, doubao.copy(label = "Other")))
    }

    @Test
    fun `share target maps the matching installed app label`() {
        val installedPackage = context.applicationInfo.packageName
        val resolver = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = installedPackage
                applicationInfo = context.applicationInfo
            }
            nonLocalizedLabel = "豆包"
        }
        val other = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = "com.other.app" }
            nonLocalizedLabel = "Other"
        }

        val app = ExternalDictionaryHelper.shareTargetApp(
            resolvers = listOf(other, resolver),
            packageName = installedPackage,
            packageManager = context.packageManager
        )

        assertEquals(installedPackage, app?.packageName)
        assertEquals("豆包", app?.label)
    }

    @Test
    fun `share target is absent when no resolver handles shared text`() {
        assertNull(
            ExternalDictionaryHelper.shareTargetApp(
                resolvers = emptyList(),
                packageName = ExternalDictionaryHelper.DOUBAO_PKG,
                packageManager = context.packageManager
            )
        )
    }

    private fun app(packageName: String, label: String) = ExternalDictionaryApp(
        label = label,
        packageName = packageName,
        icon = null
    )
}
