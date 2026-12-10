// ExternalDictionaryHelper.kt
package com.aryan.reader.epubreader

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.widget.Toast
import timber.log.Timber
import androidx.core.net.toUri
import com.aryan.reader.R

data class ExternalDictionaryApp(
    val label: String,
    val packageName: String,
    val icon: Drawable?
)

object ExternalDictionaryHelper {
    const val GOOGLE_SEARCH_PKG = "app.internal.google_search"

    /** Doubao accepts shared text (ACTION_SEND) but has no PROCESS_TEXT activity. */
    internal const val DOUBAO_PKG = "com.larus.nova"

    private val PACKAGE_BLOCKLIST = setOf(
        "com.samsung.android.samsungpassautofill",
        "com.samsung.android.samsungpass",
        "com.samsung.android.app.pass",
        "com.truecaller",
        "com.adobe.reader",
        "com.reddit.frontpage"
    )

    fun getAvailableDictionaries(context: Context): List<ExternalDictionaryApp> {
        val pm = context.packageManager
        val apps = mutableListOf<ExternalDictionaryApp>()
        val addedPackages = mutableSetOf<String>()

        val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        val textResolvers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(processTextIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(processTextIntent, 0)
        }

        textResolvers.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            if (!PACKAGE_BLOCKLIST.contains(pkg) && addedPackages.add(pkg)) {
                apps.add(ExternalDictionaryApp(
                    label = ri.loadLabel(pm).toString(),
                    packageName = pkg,
                    icon = ri.loadIcon(pm)
                ))
            }
        }

        val colorDictIntent = Intent("colordict.intent.action.SEARCH")
        val colorResolvers = pm.queryIntentActivities(colorDictIntent, 0)
        colorResolvers.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            if (!PACKAGE_BLOCKLIST.contains(pkg) && addedPackages.add(pkg)) {
                apps.add(ExternalDictionaryApp(
                    label = ri.loadLabel(pm).toString(),
                    packageName = pkg,
                    icon = ri.loadIcon(pm)
                ))
            }
        }

        return orderedDictionaryApps(
            apps = apps,
            searchLabel = context.getString(R.string.dict_app_label_search)
        )
    }

    /** Google Search stays pinned first; installed apps follow alphabetically. */
    internal fun orderedDictionaryApps(
        apps: List<ExternalDictionaryApp>,
        searchLabel: String
    ): List<ExternalDictionaryApp> {
        return listOf(
            ExternalDictionaryApp(
                label = searchLabel,
                packageName = GOOGLE_SEARCH_PKG,
                icon = null
            )
        ) + apps.sortedBy { it.label }
    }

    /**
     * Translate targets: the dictionary-capable apps plus a share-only app such
     * as Doubao. The Google Search shortcut is a dictionary/search affordance,
     * not a translator, so it stays out of this list.
     */
    fun getAvailableTranslateApps(
        context: Context,
        dictionaryApps: List<ExternalDictionaryApp>
    ): List<ExternalDictionaryApp> {
        val apps = dictionaryApps.filterNot { it.packageName == GOOGLE_SEARCH_PKG }
        val shareTarget = shareTargetApp(
            resolvers = querySharedTextResolvers(context),
            packageName = DOUBAO_PKG,
            packageManager = context.packageManager
        )
        return mergeLookupApp(apps, shareTarget)
    }

    private fun querySharedTextResolvers(context: Context): List<ResolveInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        }
    }

    /** Package-manager lookup kept separate so the filtering/label mapping is testable. */
    internal fun shareTargetApp(
        resolvers: List<ResolveInfo>,
        packageName: String,
        packageManager: PackageManager
    ): ExternalDictionaryApp? {
        val resolver = resolvers.firstOrNull { it.activityInfo?.packageName == packageName } ?: return null
        return ExternalDictionaryApp(
            label = resolver.loadLabel(packageManager).toString(),
            packageName = packageName,
            icon = resolver.loadIcon(packageManager)
        )
    }

    internal fun mergeLookupApp(
        apps: List<ExternalDictionaryApp>,
        extra: ExternalDictionaryApp?
    ): List<ExternalDictionaryApp> {
        if (extra == null || apps.any { it.packageName == extra.packageName }) return apps
        return apps + extra
    }

    fun launchDictionary(context: Context, packageName: String, query: String) {
        if (packageName.isEmpty()) return
        val pm = context.packageManager
        try {
            if (packageName == GOOGLE_SEARCH_PKG) {
                launchSearch(context, packageName, query)
                return
            }

            val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, query)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                setPackage(packageName)
                // Only add NEW_TASK if we don't have an Activity context,
                // preventing task switch animations for NoDisplay apps like Notification Dictionary
                if (context.getActivity() == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            if (processTextIntent.resolveActivity(pm) != null) {
                context.startActivity(processTextIntent)
                return
            }

            val dictIntent = Intent("colordict.intent.action.SEARCH").apply {
                putExtra("EXTRA_QUERY", query)
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (dictIntent.resolveActivity(pm) != null) {
                context.startActivity(dictIntent)
                return
            }

            if (packageName == "it.t_arn.aard2") {
                val aardIntent = Intent("aard2.lookup").apply {
                    putExtra("query", query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(aardIntent)
                return
            }

            launchGenericSend(context, packageName, query)

        } catch (e: Exception) {
            Timber.e(e, "Failed to launch dictionary app: $packageName")
            Toast.makeText(context, context.getString(R.string.error_opening_dictionary), Toast.LENGTH_SHORT).show()
        }
    }

    fun launchTranslate(context: Context, packageName: String, query: String) {
        if (packageName.isEmpty()) return
        val pm = context.packageManager
        try {
            if (packageName == GOOGLE_SEARCH_PKG) {
                launchSearch(context, packageName, query)
                return
            }

            // Generic text processing intent
            val processTextIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_PROCESS_TEXT, query)
                putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                setPackage(packageName)
                if (context.getActivity() == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }

            if (processTextIntent.resolveActivity(pm) != null) {
                context.startActivity(processTextIntent)
                return
            }

            launchGenericSend(context, packageName, query)
        } catch (e: Exception) {
            Timber.e(e, "Failed to launch translate app: $packageName")
            Toast.makeText(context, context.getString(R.string.error_opening_translate), Toast.LENGTH_SHORT).show()
        }
    }

    fun launchSearch(context: Context, packageName: String, query: String) {
        try {
            if (packageName == GOOGLE_SEARCH_PKG) {
                val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                    putExtra(SearchManager.QUERY, query)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(searchIntent)
                return
            }

            val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, query)
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(searchIntent)
                return
            }

            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                data = "https://www.google.com/search?q=${Uri.encode(query)}".toUri()
                setPackage(packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (viewIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(viewIntent)
                return
            }

            launchGenericSend(context, packageName, query)
        } catch (e: Exception) {
            Timber.e(e, "Failed to launch search app: $packageName")
            Toast.makeText(context, context.getString(R.string.error_opening_search), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchGenericSend(context: Context, packageName: String, query: String) {
        val sendIntent = Intent(Intent.ACTION_SEND)
        sendIntent.type = "text/plain"
        sendIntent.putExtra(Intent.EXTRA_TEXT, query)
        sendIntent.setPackage(packageName)
        sendIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        try {
            context.startActivity(sendIntent)
        } catch (e: Exception) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                context.startActivity(launchIntent)
            } else {
                throw e
            }
        }
    }

    fun getAvailableSearchApps(context: Context): List<ExternalDictionaryApp> {
        val pm = context.packageManager
        val apps = mutableListOf<ExternalDictionaryApp>()
        val addedPackages = mutableSetOf<String>()

        val webSearchIntent = Intent(Intent.ACTION_WEB_SEARCH)
        val searchResolvers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(webSearchIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(webSearchIntent, 0)
        }
        searchResolvers.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            if (!PACKAGE_BLOCKLIST.contains(pkg) && addedPackages.add(pkg)) {
                apps.add(
                    ExternalDictionaryApp(
                        label = ri.loadLabel(pm).toString(),
                        packageName = pkg,
                        icon = ri.loadIcon(pm)
                    )
                )
            }
        }

        val browserIntent = Intent(Intent.ACTION_VIEW, "http://".toUri()).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val browserResolvers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(browserIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.queryIntentActivities(browserIntent, 0)
        }
        browserResolvers.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            if (!PACKAGE_BLOCKLIST.contains(pkg) && addedPackages.add(pkg)) {
                apps.add(
                    ExternalDictionaryApp(
                        label = ri.loadLabel(pm).toString(),
                        packageName = pkg,
                        icon = ri.loadIcon(pm)
                    )
                )
            }
        }

        return apps.sortedBy { it.label }
    }

    private fun Context.getActivity(): android.app.Activity? {
        var currentContext = this
        while (currentContext is android.content.ContextWrapper) {
            if (currentContext is android.app.Activity) {
                return currentContext
            }
            currentContext = currentContext.baseContext
        }
        return null
    }
}