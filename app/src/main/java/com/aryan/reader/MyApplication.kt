/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader

import android.app.Application
import com.aryan.reader.agent.AndroidAgentHost
import com.aryan.reader.agent.AndroidAgentLogs
import android.content.ComponentCallbacks2
import android.util.Log
import android.webkit.WebView
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import com.aryan.reader.paginatedreader.SvgStringFetcher
import com.aryan.reader.pdf.PdfBitmapPool
import com.aryan.reader.pdf.PdfThumbnailCache
import com.aryan.reader.shared.ui.SharedAndroidMobileEpubTtsFactory
import com.aryan.reader.shared.ui.installSharedAndroidMobileEpubTtsFactory
import com.aryan.reader.shared.ui.installSharedAndroidPdfOcrAdapter
import com.aryan.reader.shared.ui.registerSharedAndroidMobileApplicationContext
import com.aryan.reader.tts.SharedMobileEpubTtsAdapter
import com.aryan.reader.pdf.SharedMobilePdfOcrAdapter
import com.aryan.reader.data.AndroidBackupRestoreCoordinator
import timber.log.Timber // Add this

class MyApplication : Application(), ImageLoaderFactory, Configuration.Provider {
    /**
     * The loader Coil built from [newImageLoader], kept so [onTrimMemory] can drop decoded
     * covers without constructing a second, unused loader just to clear its cache.
     */
    @Volatile
    private var imageLoader: ImageLoader? = null

    /**
     * The screen that is in front, for the agent's look-and-press ops.
     *
     * Those ops need a window to read and a window to draw into a screenshot, and a view
     * hierarchy is reachable from an Activity, not from a Context. Held weakly: a leaked
     * Activity is worse than a missing screenshot.
     */
    @Volatile
    private var currentActivity: java.lang.ref.WeakReference<android.app.Activity>? = null

    // WorkManager auto-init is disabled in the manifest so initialization
    // happens on first use through SafeWorkManager. This only supplies the
    // configuration; it never touches JobScheduler itself.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()
        registerSharedAndroidMobileApplicationContext(this)
        // Pro installs Play Integrity (debug: debug provider); OSS is a no-op.
        installAppCheck()
        installSharedAndroidMobileEpubTtsFactory(
            SharedAndroidMobileEpubTtsFactory(::SharedMobileEpubTtsAdapter)
        )
        installSharedAndroidPdfOcrAdapter(SharedMobilePdfOcrAdapter)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            // Tracked until the activity is destroyed, not until it pauses: a dozing screen
            // pauses the app but its hierarchy is still there to read, and an agent poking
            // at a stopped screen learns more than an agent told there is no screen.
            override fun onActivityCreated(activity: android.app.Activity, state: android.os.Bundle?) {
                currentActivity = java.lang.ref.WeakReference(activity)
            }

            override fun onActivityDestroyed(activity: android.app.Activity) {
                if (currentActivity?.get() === activity) currentActivity = null
            }

            override fun onActivityStarted(activity: android.app.Activity) = Unit
            override fun onActivityResumed(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, state: android.os.Bundle) = Unit
        })
        AndroidAgentLogs.install(this)
        AndroidAgentHost.install(this)
        AndroidBackupRestoreCoordinator.start(this)
        // The coordinator uses application lifecycle callbacks only; it never
        // retains an Activity.  MainViewModel supplies the signed-in Pro and
        // sync-enabled eligibility once Firebase entitlement is known.
        CloudFolderHeadListenerCoordinator.install(this)
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
            WebView.setWebContentsDebuggingEnabled(true)
        }
    }

    /** The resumed screen, or null when the app is in the background. */
    fun screen(): android.app.Activity? = currentActivity?.get()

    override fun newImageLoader(): ImageLoader {
        Timber.d("MyApplication: Creating custom ImageLoader with SvgStringFetcher.")
        return ImageLoader.Builder(this)
            .components {
                add(SvgStringFetcher.Factory())
                add(SvgDecoder.Factory())
            }
            .build()
            .also { imageLoader = it }
    }

    /**
     * Returns the process's largest reclaimable caches before it runs out of room.
     *
     * Android raises memory pressure here while the process is still alive. The library Flow maps
     * every recent_files row inside a Room transaction, and #224 shows that projection failing on a
     * cursor String at 0.037 % free, so the Java-heap part of the fix is dropping the cached
     * `RecentFileItem`/`SharedBookItem` mappings (one full library generation can be pinned there).
     * Coil's cover cache (a quarter of the heap by default), the PDF thumbnail cache and the PDF
     * bitmap pool hold decoded pixels, which are native on API 26+, but still add process pressure
     * and are Java-heap allocations on older devices.
     *
     * On API 34+ the OS only delivers the background levels, so this is headroom for the next
     * projection rather than a rescue for a heap that is already exhausted; see
     * docs/crashlytics-triage.md #224 for the remaining heap-dump work.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
            -> releaseCaches()
        }
    }

    /** Pre-API 14 callback and the belt to [onTrimMemory]'s braces. */
    override fun onLowMemory() {
        super.onLowMemory()
        releaseCaches()
    }

    private fun releaseCaches() {
        AndroidLibraryProjectionAdapter.clearCaches()
        imageLoader?.memoryCache?.clear()
        PdfThumbnailCache.clear()
        PdfBitmapPool.clear()
    }
}
