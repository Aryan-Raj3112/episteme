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
// ChapterWebView.kt
package com.aryan.reader.epubreader

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import android.view.ContextThemeWrapper
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.core.net.toUri
import com.aryan.reader.R
import com.aryan.reader.ReaderFontDiagnosticsTag
import com.aryan.reader.copyPlainTextToClipboard
import com.aryan.reader.getReaderTextureDataUri
import com.aryan.reader.readerFontDiagnosticSummary
import com.aryan.reader.shared.LocalEInkDisplay
import com.aryan.reader.shared.debugMarketingHighlightFillCssOrNull
import com.aryan.reader.shared.eInkHighlightCssColor
import com.aryan.reader.shared.reader.readerEInkDocumentCss
import com.aryan.reader.shared.fillCssColor
import com.aryan.reader.shared.highlightFillCss
import com.aryan.reader.shared.detectFontVariant
import com.aryan.reader.shared.familyFilenameSignature
import com.aryan.reader.shared.fontWeightCssDescriptor
import com.aryan.reader.shared.isReaderExternalHref
import com.aryan.reader.shared.normalizeReaderHref
import com.aryan.reader.shared.pdf.HIGHLIGHT_NOTE_BADGE_END_OVERHANG_FRACTION
import com.aryan.reader.shared.pdf.HIGHLIGHT_NOTE_BADGE_HEIGHT_FRACTION
import com.aryan.reader.shared.pdf.HIGHLIGHT_NOTE_BADGE_LIFT_FRACTION
import com.aryan.reader.shared.pdf.HIGHLIGHT_NOTE_BADGE_PROTRUSION_FRACTION
import com.aryan.reader.shared.readerPaletteSwatchColor
import com.aryan.reader.shared.ui.SharedSelectionMenuRect
import com.aryan.reader.shared.ui.SharedSelectionMenuSize
import com.aryan.reader.shared.ui.SharedSelectionMenuViewport
import com.aryan.reader.shared.ui.SharedReaderHighlightPaletteSpectrumButton
import com.aryan.reader.shared.ui.sharedSelectionMenuPlacement
import com.aryan.reader.paginatedreader.resolveEpubNoteHtml
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.URI

private const val TAG_LINK_NAV = "LINK_NAV"
private const val TAG_VERTICAL_JITTER = "EpubVerticalJitter"
private const val TAG_ANDROID_HIGHLIGHT_RENDER_DIAG = "AndroidHighlightRenderDiag"
private const val TAG_BLANK_PAGE_DIAG = "EpubBlankDiag"
private val READER_WEB_VIEW_JS_INTERFACES = arrayOf(
    "PageInfoReporter",
    "ProgressReporter",
    "ContentBridge",
    "HighlightBridge",
    "AutoScrollBridge",
    "CfiBridge",
    "SnippetBridge",
    "TtsBridge",
    "AiBridge",
    "FootnoteBridge",
    "LinkNavBridge"
)

private class WebViewRuntimeApplierState {
    var fontCss: String? = null
    var styleSignature: String? = null
    var tocFragmentsJson: String? = null
    var highlightsJson: String? = null
    private var unchangedUpdateCount = 0
    private var pendingUpdateCount = 0
    private var lastUnchangedUpdateLogAt = 0L
    private var lastPendingUpdateLogAt = 0L

    fun logApplied(
        chapterTitle: String,
        fontCssChanged: Boolean,
        styleChanged: Boolean,
        tocFragmentsChanged: Boolean,
        highlightsChanged: Boolean
    ) {
        if (unchangedUpdateCount > 0) {
            Timber.tag(TAG_VERTICAL_JITTER).d(
                "androidUpdate resumeAfterUnchanged count=$unchangedUpdateCount chapter='$chapterTitle'"
            )
            unchangedUpdateCount = 0
        }
        if (pendingUpdateCount > 0) {
            Timber.tag(TAG_VERTICAL_JITTER).d(
                "androidUpdate resumeAfterPending count=$pendingUpdateCount chapter='$chapterTitle'"
            )
            pendingUpdateCount = 0
        }
        lastUnchangedUpdateLogAt = System.currentTimeMillis()
        lastPendingUpdateLogAt = lastUnchangedUpdateLogAt
        Timber.tag(TAG_VERTICAL_JITTER).d(
            "androidUpdate applied chapter='$chapterTitle' fontCss=$fontCssChanged " +
                "style=$styleChanged toc=$tocFragmentsChanged highlights=$highlightsChanged"
        )
    }

    fun logUnchanged(chapterTitle: String) {
        unchangedUpdateCount++
        val now = System.currentTimeMillis()
        if (now - lastUnchangedUpdateLogAt >= 1000L) {
            Timber.tag(TAG_VERTICAL_JITTER).d(
                "androidUpdate unchanged count=$unchangedUpdateCount chapter='$chapterTitle'"
            )
            unchangedUpdateCount = 0
            lastUnchangedUpdateLogAt = now
        }
    }

    fun logPending(chapterTitle: String) {
        pendingUpdateCount++
        val now = System.currentTimeMillis()
        if (now - lastPendingUpdateLogAt >= 1000L) {
            Timber.tag(TAG_VERTICAL_JITTER).d(
                "androidUpdate pendingPageLoad count=$pendingUpdateCount chapter='$chapterTitle'"
            )
            pendingUpdateCount = 0
            lastPendingUpdateLogAt = now
        }
    }
}

private fun WebView.releaseReaderResources() {
    try {
        stopLoading()
        READER_WEB_VIEW_JS_INTERFACES.forEach { removeJavascriptInterface(it) }
        webChromeClient = null
        webViewClient = WebViewClient()
        loadDataWithBaseURL(null, "", "text/html", "UTF-8", null)
        clearHistory()
        removeAllViews()
        destroy()
    } catch (e: Exception) {
        Timber.w(e, "Failed to fully release EPUB WebView resources")
    }
}

internal data class ReaderWebViewViewportPolicy(
    val useWideViewPort: Boolean = false,
    val loadWithOverviewMode: Boolean = false
)

internal val readerResponsiveViewportPolicy = ReaderWebViewViewportPolicy()

internal fun WebSettings.applyReaderResponsiveViewportPolicy(
    policy: ReaderWebViewViewportPolicy = readerResponsiveViewportPolicy
) {
    useWideViewPort = policy.useWideViewPort
    loadWithOverviewMode = policy.loadWithOverviewMode
}

private val READER_LAYOUT_DIAGNOSTICS_JS = """
    (function () {
      function cs(el) {
        if (!el) return null;
        var s = getComputedStyle(el);
        return { h: s.height, ox: s.overflowX, oy: s.overflowY, wc: s.willChange, pos: s.position };
      }
      function rect(el) {
        if (!el) return null;
        var b = el.getBoundingClientRect();
        return [Math.round(b.left), Math.round(b.top), Math.round(b.width), Math.round(b.height)];
      }
      function heightRules() {
        var found = [];
        try {
          for (var i = 0; i < document.styleSheets.length; i++) {
            var sheet = document.styleSheets[i];
            var owner = sheet.ownerNode;
            var label = owner && owner.id ? owner.id : (owner && owner.tagName ? owner.tagName.toLowerCase() : ('sheet' + i));
            var href = sheet.href ? sheet.href.split('/').pop() : null;
            var rules;
            try { rules = sheet.cssRules; } catch (e) { found.push(label + ':' + href + ':DENIED'); continue; }
            for (var r = 0; r < rules.length; r++) {
              var rule = rules[r];
              if (!rule.selectorText || !rule.style) continue;
              var sel = rule.selectorText.toLowerCase();
              if (sel.indexOf('html') === -1 && sel.indexOf('body') === -1) continue;
              var h = rule.style.height;
              var mh = rule.style.minHeight;
              if (h || mh) found.push(label + (href ? '(' + href + ')' : '') + ' ' + sel + ' {h:' + h + ';mh:' + mh + '}');
            }
          }
        } catch (e) { found.push('scan-error:' + e); }
        return found.slice(0, 20);
      }
      function sheetState() {
        var out = [];
        try {
          for (var i = 0; i < document.styleSheets.length; i++) {
            var sheet = document.styleSheets[i];
            var owner = sheet.ownerNode;
            var label = owner && owner.id ? owner.id : (owner && owner.tagName ? owner.tagName.toLowerCase() : ('sheet' + i));
            var href = null;
            try { href = sheet.href ? sheet.href.split('/').slice(-2).join('/') : null; } catch (e) { href = 'href-err'; }
            var count = -1;
            try { count = sheet.cssRules ? sheet.cssRules.length : -1; } catch (e) { out.push(label + ':' + href + ':DENIED'); continue; }
            out.push(label + ':' + href + ':rules=' + count + (sheet.disabled ? ':DISABLED' : ''));
          }
        } catch (e) { out.push('scan-error:' + e); }
        return out.slice(0, 12);
      }
      function imageFigureRules() {
        var out = [];
        try {
          for (var i = 0; i < document.styleSheets.length; i++) {
            var sheet = document.styleSheets[i];
            var owner = sheet.ownerNode;
            var label = owner && owner.id ? owner.id : (owner && owner.tagName ? owner.tagName.toLowerCase() : ('sheet' + i));
            var rules;
            try { rules = sheet.cssRules; } catch (e) { continue; }
            for (var r = 0; r < rules.length; r++) {
              var rule = rules[r];
              if (!rule.selectorText || !rule.style) continue;
              var sel = rule.selectorText.toLowerCase();
              if (sel.indexOf('img') === -1 && sel.indexOf('figure') === -1 && sel.indexOf('aside') === -1) continue;
              var txt = '';
              try { txt = rule.style.cssText || ''; } catch (e) { txt = 'csstext-err'; }
              out.push(label + '|' + rule.selectorText.slice(0, 90) + '|{' + txt.slice(0, 160) + '}');
              if (out.length >= 24) return out;
            }
          }
        } catch (e) { out.push('scan-error:' + e); }
        return out;
      }
      var c = document.getElementById('content-container');
      var chunks = [].slice.call(document.querySelectorAll('.chunk-container'));
      function absUrl(rel) {
        try { return new URL(rel, document.baseURI).href.split('/').slice(-3).join('/'); }
        catch (e) { return 'resolve-err'; }
      }
      function imgState() {
        try {
          var imgs = [].slice.call(document.images || []);
          var broken = 0, pending = 0;
          imgs.forEach(function (im) {
            if (im.complete && im.naturalWidth === 0) broken++;
            else if (!im.complete) pending++;
          });
          return {
            total: imgs.length, broken: broken, pending: pending,
            base: (function () { try { return document.baseURI.split('/').slice(-4).join('/'); } catch (e) { return 'base-err'; } })(),
            imgVar: (function () {
              try { return getComputedStyle(document.documentElement).getPropertyValue('--reader-image-size'); }
              catch (e) { return 'err'; }
            })(),
            sample: imgs.slice(0, 5).map(function (im) {
              var r = im.getBoundingClientRect();
              var cs = getComputedStyle(im);
              var chain = [];
              var node = im.parentElement;
              var depth = 0;
              while (node && depth < 5) {
                var ncs;
                try { ncs = getComputedStyle(node); } catch (e) { break; }
                chain.push(node.tagName + ':' + Math.round(node.clientWidth) + 'x' + Math.round(node.clientHeight) + ':' + ncs.display + '/pos=' + ncs.position + '/ov=' + ncs.overflowX + ',' + ncs.overflowY + '/mw=' + ncs.maxWidth + '/mh=' + ncs.maxHeight);
                node = node.parentElement;
                depth++;
              }
              var fig = im.closest ? im.closest('figure') : null;
              var figCs = null, figRect = null;
              try {
                if (fig) { var fcs = getComputedStyle(fig); var fr = fig.getBoundingClientRect(); figCs = 'd=' + fcs.display + '/w=' + fcs.width + '/mw=' + fcs.maxWidth + '/h=' + fcs.height + '/mh=' + fcs.maxHeight + '/m=' + fcs.margin + '/pos=' + fcs.position + '/vis=' + fcs.visibility + '/op=' + fcs.opacity; figRect = Math.round(fr.width) + 'x' + Math.round(fr.height); }
              } catch (e) { figCs = 'fig-err:' + e; }
              return {
                src: ((im.getAttribute('src') || '').split('/').pop() || '').slice(-40),
                abs: absUrl(im.getAttribute('src') || ''),
                hasSrcset: !!im.getAttribute('srcset'),
                srcsetTail: ((im.getAttribute('srcset') || '').slice(-80)),
                cur: ((im.currentSrc || '').split('/').pop() || '').slice(-40),
                nat: im.naturalWidth + 'x' + im.naturalHeight,
                complete: !!im.complete,
                client: im.clientWidth + 'x' + im.clientHeight,
                offParent: (function () { try { return im.offsetParent ? im.offsetParent.tagName : 'null'; } catch (e) { return 'err'; } })(),
                rect: Math.round(r.width) + 'x' + Math.round(r.height),
                disp: cs.display, vis: cs.visibility, op: cs.opacity, pos: cs.position, fl: cs.float,
                cssW: cs.width, cssMW: cs.maxWidth, cssH: cs.height, cssMH: cs.maxHeight, cssMinW: cs.minWidth, cssMinH: cs.minHeight, objFit: cs.objectFit,
                attrWH: (im.getAttribute('width') || '?') + 'x' + (im.getAttribute('height') || '?'),
                loading: im.getAttribute('loading') || '',
                figRect: figRect, figCs: figCs,
                chain: chain.join(' < ')
              };
            })
          };
        } catch (e) { return { total: -1, err: String(e) }; }
      }
      function asideState() {
        try {
          var asides = [].slice.call(document.querySelectorAll('div.aside'));
          return {
            total: asides.length,
            sample: asides.slice(0, 5).map(function (el) {
              var r = el.getBoundingClientRect();
              var cs = getComputedStyle(el);
              return {
                rect: [Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height)].join(','),
                client: el.clientWidth + 'x' + el.clientHeight,
                scroll: el.scrollWidth + 'x' + el.scrollHeight,
                disp: cs.display, vis: cs.visibility, op: cs.opacity, pos: cs.position, fl: cs.float, clear: cs.clear,
                w: cs.width, mw: cs.maxWidth, h: cs.height, mh: cs.minHeight,
                border: cs.borderTopWidth + '/' + cs.borderTopStyle + '/' + cs.borderTopColor,
                pad: cs.padding, marg: cs.margin, overflow: cs.overflowX + ',' + cs.overflowY,
                offParent: (function () { try { return el.offsetParent ? el.offsetParent.tagName : 'null'; } catch (e) { return 'err'; } })(),
                text: ((el.textContent || '').trim().slice(0, 60)),
                chunk: (function () { var p = el.closest ? el.closest('.chunk-container') : null; return p ? (p.getAttribute('data-chunk-index') + ':' + (p.innerHTML.trim() === '' ? 'EMPTY' : 'loaded')) : 'no-chunk'; })()
              };
            })
          };
        } catch (e) { return { total: -1, err: String(e) }; }
      }
      function figureState() {
        try {
          var figs = [].slice.call(document.querySelectorAll('figure'));
          return {
            total: figs.length,
            sample: figs.slice(0, 5).map(function (el) {
              var r = el.getBoundingClientRect();
              var cs = getComputedStyle(el);
              var img = el.querySelector ? el.querySelector('img') : null;
              var imgRect = null;
              try { if (img) { var ir = img.getBoundingClientRect(); imgRect = Math.round(ir.width) + 'x' + Math.round(ir.height); } } catch (e) {}
              return {
                id: el.id || '',
                rect: [Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height)].join(','),
                client: el.clientWidth + 'x' + el.clientHeight,
                disp: cs.display, vis: cs.visibility, pos: cs.position, fl: cs.float,
                w: cs.width, mw: cs.maxWidth, h: cs.height, mh: cs.maxHeight, m: cs.margin,
                imgRect: imgRect,
                chunk: (function () { var p = el.closest ? el.closest('.chunk-container') : null; return p ? (p.getAttribute('data-chunk-index') + ':' + (p.innerHTML.trim() === '' ? 'EMPTY' : 'loaded')) : 'no-chunk'; })()
              };
            })
          };
        } catch (e) { return { total: -1, err: String(e) }; }
      }
      var vv = window.visualViewport;
      var meta = document.querySelector('meta[name="viewport"]');
      return JSON.stringify({
        iw: window.innerWidth, ih: window.innerHeight, dpr: window.devicePixelRatio,
        vvs: vv ? vv.scale : null, vvw: vv ? Math.round(vv.width) : null,
        sx: Math.round(window.scrollX || 0), sy: Math.round(window.scrollY || 0),
        seTop: document.scrollingElement ? Math.round(document.scrollingElement.scrollTop) : -1,
        se: document.scrollingElement === document.documentElement ? 'html' : (document.scrollingElement === document.body ? 'body' : 'other'),
        compat: document.compatMode,
        doctype: document.doctype ? document.doctype.name : 'none',
        htmlCount: document.getElementsByTagName('html').length,
        bodySH: document.body ? document.body.scrollHeight : null,
        htmlSH: document.documentElement.scrollHeight,
        htmlRect: rect(document.documentElement),
        bodyRect: rect(document.body),
        fontsStatus: document.fonts ? document.fonts.status : 'n/a',
        viewportMeta: meta ? meta.getAttribute('content') : null,
        html: cs(document.documentElement),
        body: cs(document.body),
        cc: cs(c),
        ccRect: rect(c),
        chunkTotal: chunks.length,
        chunkEmpty: chunks.filter(function (d) { return d.innerHTML.trim() === ''; }).length,
        chunkLens: chunks.slice(0, 8).map(function (d) { return d.innerHTML.length; }),
        images: imgState(),
        asides: asideState(),
        figures: figureState(),
        sheets: sheetState(),
        imgFigRules: imageFigureRules(),
        chunk0Rect: rect(chunks[0]),
        chunk0StyleH: chunks[0] ? (chunks[0].style.height || null) : null,
        firstChunkHeights: chunks.slice(0, 5).map(function (d) { return Math.round(d.getBoundingClientRect().height); }),
        heightRules: heightRules(),
        virt: (function () {
          try {
            if (!window.virtualization) return 'no-virt';
            return 'total=' + window.virtualization.totalChunks + ' dataLen=' + (window.virtualization.chunksData ? window.virtualization.chunksData.length : -1) + ' filled=' + (window.virtualization.chunksData ? window.virtualization.chunksData.filter(function (x) { return !!x; }).length : -1);
          } catch (e) { return 'virt-err:' + e; }
        })()
      });
    })();
""".trimIndent()

private fun dumpReaderLayoutDiagnostics(view: WebView?, reason: String) {
    if (view == null || !view.isAttachedToWindow) return
    runCatching {
        view.evaluateJavascript(READER_LAYOUT_DIAGNOSTICS_JS) { result ->
            Timber.tag(TAG_BLANK_PAGE_DIAG).d("layoutDiag reason=$reason result=${result.orEmpty()}")
        }
    }.onFailure {
        Timber.tag(TAG_BLANK_PAGE_DIAG).w(it, "layoutDiag reason=$reason failed")
    }
}

private fun getFontCssInjection(): String {
    return """
        @font-face { font-family: 'Merriweather'; src: url('file:///android_asset/fonts/merriweather.ttf'); }
        @font-face { font-family: 'Lato'; src: url('file:///android_asset/fonts/lato.ttf'); }
        @font-face { font-family: 'Lora'; src: url('file:///android_asset/fonts/lora.ttf'); }
        @font-face { font-family: 'Roboto Mono'; src: url('file:///android_asset/fonts/roboto_mono.ttf'); }
        @font-face { font-family: 'Lexend'; src: url('file:///android_asset/fonts/lexend.ttf'); }
    """.trimIndent()
}

private fun buildCustomFontCssForWebView(customFontPath: String?, phase: String): String {
    if (customFontPath == null) return ""

    val fontFile = File(customFontPath)
    val signature = fontFile.nameWithoutExtension.familyFilenameSignature()
    val siblings = fontFile.parentFile?.listFiles()?.filter {
        it.isFile && it.extension.lowercase() in setOf("ttf", "otf", "woff", "woff2") &&
            it.nameWithoutExtension.familyFilenameSignature() == signature
    } ?: listOf(fontFile)

    Timber.tag(ReaderFontDiagnosticsTag).i(
        "webview.$phase.customCss.start basePath='${fontFile.absolutePath}' " +
            "exists=${fontFile.exists()} bytes=${fontFile.length()} " +
            readerFontDiagnosticSummary(fontFile.nameWithoutExtension) +
            " siblings=${siblings.joinToString { it.name }}"
    )

    val css = siblings.mapNotNull { sibling ->
        val variant = sibling.nameWithoutExtension.detectFontVariant()
        if (variant == null) {
            Timber.tag(ReaderFontDiagnosticsTag).w(
                "webview.$phase.customCss.skipNoVariant file='${sibling.name}' " +
                    readerFontDiagnosticSummary(sibling.nameWithoutExtension)
            )
            return@mapNotNull null
        }

        val weight = sibling.nameWithoutExtension.fontWeightCssDescriptor(variant.weight)
        val style = if (variant.style == FontStyle.Italic) "italic" else "normal"
        Timber.tag(ReaderFontDiagnosticsTag).i(
            "webview.$phase.customCss.face file='${sibling.name}' fontWeight='$weight' fontStyle='$style' " +
                readerFontDiagnosticSummary(sibling.nameWithoutExtension)
        )
        "@font-face { font-family: 'CustomFont'; src: url('file://${sibling.absolutePath}'); font-weight: $weight; font-style: $style; }"
    }.joinToString(" ")

    val faceCount = Regex("@font-face").findAll(css).count()
    Timber.tag(ReaderFontDiagnosticsTag).i(
        "webview.$phase.customCss.done faceCount=$faceCount cssLength=${css.length}"
    )
    return css
}

/**
 * The one JavaScript call that switches the chapter WebView's e-ink rules on or off.
 *
 * `css` empty means "not a mono panel": the page then sheds the class and the style block,
 * which is what makes turning the display profile off restore the previous appearance
 * exactly instead of leaving greyed images behind.
 */
internal fun readerEInkScript(css: String, textHex: String, darkPage: Boolean): String {
    val enabled = css.isNotEmpty()
    return "javascript:window.applyReaderEInk(" +
        enabled + ", " +
        org.json.JSONObject.quote(css) + ", " +
        org.json.JSONObject.quote(textHex) + ", " +
        org.json.JSONObject.quote(eInkHighlightCssColor(darkPage)) + ");"
}

private const val TxtFormatTraceTag = "TxtFormatTrace"

private fun String.txtFormatTracePreview(maxLength: Int = 220): String {
    // Truncate first: previews must stay allocation-bounded even when the
    // caller passes a chapter-sized string.
    val truncated = take(maxLength)
    val suffix = if (length > maxLength) "..." else ""
    return truncated
        .replace("\\", "\\\\")
        .replace("\r", "\\r")
        .replace("\n", "\\n")
        .replace("\t", "\\t")
        .plus(suffix)
        .replace("\"", "\\\"")
}

private fun getJsToInject(context: Context): String {
    val assetScript = try {
        context.assets.open("epub_reader.js").use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                reader.readText()
            }
        }
    } catch (e: Exception) {
        Timber.e(e, "Error reading epub_reader.js from assets")
        "" // Return empty string on error
    }
    if (assetScript.isEmpty()) return assetScript
    return noteBadgeConfigJs() + assetScript
}

/**
 * The note mark's geometry, handed to the injected script instead of being retyped in it.
 *
 * The asset cannot import Kotlin, and a second hand-maintained copy of these fractions is exactly
 * the kind of drift that makes one surface disagree with the other three. The script reads
 * `window.__readerNoteBadgeConfig` and falls back to its own literals only if this never ran.
 */
private fun noteBadgeConfigJs(): String =
    "window.__readerNoteBadgeConfig={" +
        "sizeFraction:${HIGHLIGHT_NOTE_BADGE_HEIGHT_FRACTION}," +
        "protrusionFraction:${HIGHLIGHT_NOTE_BADGE_PROTRUSION_FRACTION}," +
        "overhangFraction:${HIGHLIGHT_NOTE_BADGE_END_OVERHANG_FRACTION}," +
        "liftFraction:${HIGHLIGHT_NOTE_BADGE_LIFT_FRACTION}" +
        "};"


@Suppress("unused")
class AutoScrollJsBridge(
    private val callback: () -> Unit
) {
    @JavascriptInterface
    fun onChapterEnd() {
        Timber.d("Bridge: onChapterEnd called from JavaScript. Invoking callback.")
        callback()
    }
}

@Suppress("unused")
class TtsJsBridge(
    private val scope: CoroutineScope,
    private val ttsStructuredTextHandler: suspend (String) -> Unit
) {
    @JavascriptInterface
    fun onStructuredTextExtracted(json: String) {
        Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("JS Bridge received JSON. Length: ${json.length}")
        if (json.isNotBlank() && json != "[]") {
            scope.launch(kotlinx.coroutines.Dispatchers.Default) {
                ttsStructuredTextHandler(json)
            }
        } else {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").w("JS Bridge received empty or blank JSON. This may trigger a chapter skip.")
            scope.launch(kotlinx.coroutines.Dispatchers.Default) {
                ttsStructuredTextHandler("[]")
            }
        }
    }
}

@Suppress("unused")
class HighlightJsBridge(
    private val onCreateCallback: (String, String, String, HighlightStyle) -> Unit,
    private val onClickCallback: ((String, String, Int, Int, Int, Int) -> Unit)? = null // Renamed
) {
    @JavascriptInterface
    fun onHighlightCreated(cfi: String, text: String, colorId: String, styleId: String) {
        onCreateCallback(cfi, text, colorId, HighlightStyle.fromId(styleId))
    }

    @JavascriptInterface
    fun onHighlightClicked(
        cfi: String,
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ) {
        onClickCallback?.invoke(cfi, text, left, top, right, bottom)
    }
}

@Suppress("unused")
class ContentBridge(
    private val onChunkRequested: (index: Int) -> Unit
) {
    @JavascriptInterface
    fun requestChunk(index: Int) {
        onChunkRequested(index)
    }
}

@Suppress("unused")
class CfiJsBridge(
    private val onCfiReady: (String) -> Unit,
    private val onCfiForBookmarkReady: (String) -> Unit,
    private val onScrollFinishedCallback: (Boolean) -> Unit
) {
    @JavascriptInterface
    fun onCfiExtracted(jsonResponse: String) {
        try {
            // --- ADDED LOG ---
            Timber.tag("PosSaveDiag")
                .d("CfiJsBridge.onCfiExtracted: Raw JSON received from JS: $jsonResponse")

            val json = JSONObject(jsonResponse)
            val cfi = json.optString("cfi", "/4")
            val logArray = json.optJSONArray("log")

            Timber.d("--- Start CFI Save Diagnostics ---")
            Timber.d("Received CFI for saving: $cfi")
            if (logArray != null) {
                for (i in 0 until logArray.length()) {
                    Timber.d(logArray.getString(i))
                }
            } else {
                Timber.d("No log array received. Raw response: $jsonResponse")
            }
            Timber.d("--- End CFI Save Diagnostics ---")

            if (cfi.isNotBlank()) {
                onCfiReady(cfi)
            }
        } catch (e: Exception) {
            Timber.tag("PosSaveDiag")
                .e(e, "CfiJsBridge.onCfiExtracted: Error parsing CFI JSON response: $jsonResponse")
            onCfiReady("/4")
        }
    }

    @JavascriptInterface
    fun onCfiForBookmarkExtracted(jsonResponse: String) {
        try {
            val json = JSONObject(jsonResponse)
            val cfi = json.optString("cfi")
            val logArray = json.optJSONArray("log")

            Timber.d("--- Start CFI Diagnostics (Bookmark) ---")
            Timber.d("Received CFI for bookmark: $cfi")
            if (logArray != null) {
                for (i in 0 until logArray.length()) {
                    Timber.d(logArray.getString(i))
                }
            } else {
                Timber.d("No log array received. Raw response: $jsonResponse")
            }
            Timber.d("--- End CFI Diagnostics (Bookmark) ---")

            if (cfi != null) {
                onCfiForBookmarkReady(cfi)
            }
        } catch (e: Exception) {
            Timber.e(e, "Error parsing CFI JSON for bookmark: $jsonResponse")
        }
    }

    @JavascriptInterface
    fun onScrollFinished(success: Boolean) {
        Timber.tag("BookmarkDiagnosis").d("JS reported scroll finished. Success: $success")
        onScrollFinishedCallback(success)
    }
}

@Suppress("unused")
class SnippetJsBridge(
    private val onSnippetReady: (String, String) -> Unit
) {
    @JavascriptInterface
    fun onSnippetExtracted(cfi: String, snippet: String) {
        Timber.d("SnippetJsBridge.onSnippetExtracted received. CFI: '$cfi', Snippet: '$snippet'")
        onSnippetReady(cfi, snippet)
    }
}

@Suppress("unused")
class ProgressJsBridge(
    private val onTopChunkUpdated: (Int) -> Unit
) {
    private var lastReportedChunk = -1

    @JavascriptInterface
    fun updateTopChunk(chunkIndex: Int) {
        if (chunkIndex != lastReportedChunk) {
            lastReportedChunk = chunkIndex
            onTopChunkUpdated(chunkIndex)
        }
    }
}

private data class CustomMenuState(
    val selectedText: String,
    val selectionBounds: Rect,
    val finishActionModeCallback: () -> Unit,
    val cfi: String? = null,
    val isExistingHighlight: Boolean = false,
    val note: String? = null,
    val selectedColor: HighlightColor? = null,
    val selectedStyle: HighlightStyle = HighlightStyle.BACKGROUND
)

internal fun highlightsJsonForWebView(userHighlights: List<UserHighlight>): String {
    // What the document is about to be told. The fill is the whole question when a highlight paints in
    // the wrong tone, and "did the alpha survive the trip" is not answerable from either end alone.
    userHighlights.forEach { highlight ->
        logHighlightTrace(
            "payload id=${highlight.id} chapter=${highlight.chapterIndex} style=${highlight.style.id} " +
                "colorId=${highlight.color.id} colorArgb=${highlight.colorArgb?.let { String.format("#%08X", it) }} " +
                "fill=${highlight.fillCssColor()} quoteChars=${highlight.text.length} " +
                "offsets=${highlight.locator.startOffset}..${highlight.locator.endOffset} " +
                "block=${highlight.locator.blockIndex} " +
                // locator.cfi is the field the document reads (`locator.cfi || highlight.cfi`), so it is
                // the one that decides where the highlight lands. Logging only highlight.cfi reported a
                // value no part of placement consumes, which made a correctly repaired highlight look
                // like it was still carrying the position it was created with.
                "locatorCfi=${highlight.locator.cfi} cfi=${highlight.cfi}"
        )
    }
    val jsonArray = org.json.JSONArray()
    userHighlights.forEach { highlight ->
        val obj = JSONObject()
        obj.put("id", highlight.id)
        obj.put("cfi", highlight.cfi)
        obj.put("text", highlight.text)
        obj.put("cssClass", highlight.color.cssClass)
        obj.put("colorId", highlight.color.id)
        obj.put("style", highlight.style.id)
        val forcedFillCss = debugMarketingHighlightFillCssOrNull()
        highlight.colorArgb?.let { argb ->
            obj.put("colorArgb", argb)
            // A forced marketing fill replaces the stored tone here too; otherwise the inline
            // `colorCss` would beat the payload and keep painting the book's original yellow.
            obj.put("colorCss", forcedFillCss ?: argb.highlightFillCss())
        }
        if (forcedFillCss != null && highlight.colorArgb == null) {
            obj.put("colorCss", forcedFillCss)
        }
        // The tone the other surfaces fill with, alpha included. Sent for every highlight, palette or
        // custom, so a highlight looks the same here as it does in pagination and scrolling. Without
        // it the WebView painted stored colours fully opaque and palette colours tinted, which is how
        // the same book showed one highlight at two different tones.
        obj.put("fillCss", forcedFillCss ?: highlight.fillCssColor())
        // The note mark is drawn by the document, so it has to be told which highlights carry one.
        // Its colour is fixed (HIGHLIGHT_NOTE_MARK_CSS_COLOR) and lives in the document, not in the
        // payload: a mark that took its colour from the highlight is invisible on a yellow one. The
        // note text itself never leaves the app.
        if (!highlight.note.isNullOrBlank()) {
            obj.put("hasNote", true)
        }
        obj.put("chapterIndex", highlight.chapterIndex)
        obj.put(
            "locator",
            JSONObject().apply {
                highlight.locator.chapterIndex?.let { put("chapterIndex", it) }
                highlight.locator.chapterId?.let { put("chapterId", it) }
                highlight.locator.href?.let { put("href", it) }
                highlight.locator.pageIndex?.let { put("pageIndex", it) }
                highlight.locator.startOffset?.let { put("startOffset", it) }
                highlight.locator.endOffset?.let { put("endOffset", it) }
                highlight.locator.blockIndex?.let { put("blockIndex", it) }
                highlight.locator.charOffset?.let { put("charOffset", it) }
                highlight.locator.textQuote?.let { put("textQuote", it) }
                highlight.locator.cfi?.let { put("cfi", it) }
            }
        )
        jsonArray.put(obj)
    }
    return jsonArray.toString()
}

@Suppress("unused")
class AiJsBridge(
    private val scope: CoroutineScope, private val onContentReady: suspend (String) -> Unit
) {
    @JavascriptInterface
    fun onContentExtractedForSummarization(text: String) {
        Timber.d("Content extracted for summarization, length: ${text.length}")
        if (text.isNotBlank()) {
            scope.launch {
                onContentReady(text)
            }
        }
    }
}

@Suppress("unused")
class FootnoteJsBridge(
    private val resolveFootnoteLinkCallback: (String) -> String? = { null },
    private val onFootnoteRequestCallback: (String) -> Unit
) {
    @JavascriptInterface
    fun resolveFootnoteLink(href: String): String? = resolveFootnoteLinkCallback(href)

    @JavascriptInterface
    fun onFootnoteRequested(htmlContent: String) {
        Timber.tag("FootnoteDiag").d("Kotlin Bridge received footnote content. Length: ${htmlContent.length}")
        onFootnoteRequestCallback(htmlContent)
    }
}

internal fun resolveWebViewFootnoteLink(baseUrl: String, href: String): String? {
    return runCatching {
        val resolved = URI(baseUrl).resolve(href)
        if (!resolved.scheme.equals("file", ignoreCase = true)) return null
        val anchor = resolved.fragment?.takeIf(String::isNotBlank) ?: return null
        val targetUri = URI(resolved.scheme, resolved.authority, resolved.path, resolved.query, null)
        val targetFile = File(targetUri)
        if (!targetFile.isFile) return null
        resolveEpubNoteHtml(
            sourceHtml = "",
            targetHtml = targetFile.readText(),
            href = href,
            anchor = anchor,
            sourceIsNoteref = true,
            targetBaseUri = targetFile.toURI().toString()
        )
    }.getOrNull()
}

@Suppress("unused")
class LinkNavJsBridge(
    private val currentChapterTitle: String,
    private val onInternalLinkClick: (String) -> Unit
) {
    @JavascriptInterface
    fun onLinkClicked(href: String, epubType: String, linkText: String) {
        Timber.tag(TAG_LINK_NAV)
            .d("[JS-CLICK] href='$href', epub:type='$epubType', label='$linkText' | currentChapter='$currentChapterTitle'")
        onInternalLinkClick(href)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ChapterWebView(
    key: Any,
    initialHtmlContent: String,
    baseUrl: String,
    totalChunks: Int,
    userHighlights: List<UserHighlight>,
    onHighlightCreated: (String, String, String, HighlightStyle) -> Unit,
    onHighlightDeleted: (String) -> Unit,
    onChunkRequested: (Int) -> Unit,
    chapterTitle: String,
    isDarkTheme: Boolean,
    effectiveBg: androidx.compose.ui.graphics.Color,
    effectiveText: androidx.compose.ui.graphics.Color,
    initialScrollTarget: ChapterScrollPosition?,
    initialPageScrollY: Int?,
    initialCfi: String?,
    initialChunkIndex: Int,
    onTopChunkUpdated: (Int) -> Unit,
    currentFontSize: Float,
    currentLineHeight: Float,
    currentParagraphGap: Float,
    currentImageSize: Float,
    currentHorizontalMargin: Float,
    currentVerticalMargin: Float,
    currentFontWeight: Int,
    currentLetterSpacing: Float,
    hideImages: Boolean,
    onChapterInitiallyScrolled: () -> Unit,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onPotentialScroll: () -> Unit,
    onOverScrollTop: (dragAmount: Float) -> Unit,
    onOverScrollBottom: (dragAmount: Float) -> Unit,
    onReleaseOverScrollTop: () -> Unit,
    onReleaseOverScrollBottom: () -> Unit,
    onScrollStateUpdate: (scrollY: Int, scrollHeight: Int, clientHeight: Int, activeFragmentId: String?) -> Unit,
    onWebViewInstanceCreated: (WebView) -> Unit,
    onCfiGenerated: (cfi: String) -> Unit,
    onBookmarkCfiGenerated: (cfi: String) -> Unit,
    onSnippetForBookmarkReady: (cfi: String, snippet: String) -> Unit,
    onScrollFinished: (Boolean) -> Unit = {},
    ttsScope: CoroutineScope,
    tocFragments: List<String>,
    initialFragmentId: String? = null,
    initialImageSource: String? = null,
    initialImageOriginalSource: String? = null,
    initialImageOrdinal: Int = 0,
    onTtsTextReady: suspend (String) -> Unit,
    isProUser: Boolean,
    isOss: Boolean = false,
    onShowDictionaryUpsellDialog: () -> Unit,
    onWordSelectedForAiDefinition: (String) -> Unit,
    onTranslate: (String) -> Unit,
    onSearch: (String) -> Unit,
    onNoteRequested: (String?) -> Unit,
    onContentReadyForSummarization: suspend (String) -> Unit,
    onFootnoteRequested: (String) -> Unit,
    currentFontFamily: ReaderFont,
    customFontPath: String? = null,
    epubFontFaceCss: String = "",
    currentTextAlign: ReaderTextAlign,
    onHighlightClicked: () -> Unit,
    onAutoScrollChapterEnd: () -> Unit = {},
    activeHighlightPalette: List<Int>,
    onUpdatePalette: (Int, Int) -> Unit,
    onInternalLinkClick: (String) -> Unit,
    onWebViewDisposed: (WebView) -> Unit = {},
    activeTextureId: String? = null,
    activeTextureAlpha: Float = 0.55f
) {
    Timber.d(
        "RenderChapterViaWebView for '$chapterTitle', Key: $key, isDarkTheme: $isDarkTheme, initialScrollTarget: $initialScrollTarget"
    )

    var showExternalLinkDialog by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val density = LocalDensity.current
    var localWebViewRef by remember { mutableStateOf<WebView?>(null) }

    // This WebView builds its own document shell, so the panel class and the desaturation
    // rules are pushed into the page instead of arriving in the initial HTML.
    val eInkProfile = LocalEInkDisplay.current
    val eInkCss = remember(eInkProfile.monochromeContent) {
        if (eInkProfile.monochromeContent) readerEInkDocumentCss() else ""
    }

    var customMenuState by remember { mutableStateOf<CustomMenuState?>(null) }
    // Uptime of the touch that dismissed the custom selection menu, so the WebView tap that
    // arrived with it does not also toggle the reader bars.
    var selectionMenuDismissedAtUptime by remember { mutableStateOf(0L) }

    val jsToInject = remember(context) { getJsToInject(context) }

    var showPaletteManager by remember { mutableStateOf(false) }
    val latestUserHighlights by rememberUpdatedState(userHighlights)

    val textureBase64 by remember(activeTextureId) {
        mutableStateOf(
            getReaderTextureDataUri(context, activeTextureId)
        )
    }

    val currentOnSnippetForBookmarkReady by rememberUpdatedState(onSnippetForBookmarkReady)
    val currentOnCfiGenerated by rememberUpdatedState(onCfiGenerated)
    val currentOnBookmarkCfiGenerated by rememberUpdatedState(onBookmarkCfiGenerated)
    val currentOnScrollFinished by rememberUpdatedState(onScrollFinished)

    LaunchedEffect(currentFontSize, currentLineHeight) {
        localWebViewRef?.evaluateJavascript(
            "javascript:if(window.getSelection) window.getSelection().removeAllRanges();", null
        )
    }

    val highlightsJson = remember(userHighlights) { highlightsJsonForWebView(userHighlights) }

    if (showExternalLinkDialog != null) {
        val urlToShow = showExternalLinkDialog!!
        AlertDialog(
            onDismissRequest = { showExternalLinkDialog = null },
            title = { Text(stringResource(R.string.dialog_external_link_title)) },
            text = { Text(stringResource(R.string.dialog_external_link_desc, urlToShow)) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, urlToShow.toUri())
                        try {
                            context.startActivity(intent)
                        } catch (e: ActivityNotFoundException) {
                            Timber.e(e, "No activity found to handle intent for URL: $urlToShow")
                            Toast.makeText(context, context.getString(R.string.error_no_browser), Toast.LENGTH_LONG).show()
                        }
                        showExternalLinkDialog = null
                    }) { Text(stringResource(R.string.action_open)) }
                    TextButton(onClick = {
                        val copied = copyPlainTextToClipboard(
                            context = context,
                            label = context.getString(R.string.clip_label_copied_link),
                            text = urlToShow
                        )
                        if (!copied) {
                            Toast.makeText(context, context.getString(R.string.error_copy_to_clipboard), Toast.LENGTH_SHORT).show()
                        }
                        showExternalLinkDialog = null
                    }) { Text(stringResource(R.string.action_copy)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showExternalLinkDialog = null }) { Text(stringResource(R.string.action_cancel)) }
            })
    }

    Box(modifier = modifier.fillMaxSize()) {

        LaunchedEffect(isDarkTheme, effectiveBg, effectiveText, textureBase64, activeTextureAlpha, eInkCss) {
            val bgHex = String.format("#%06X", (0xFFFFFF and effectiveBg.toArgb()))
            val textHex = String.format("#%06X", (0xFFFFFF and effectiveText.toArgb()))
            localWebViewRef?.setBackgroundColor(effectiveBg.toArgb())
            localWebViewRef?.evaluateJavascript("javascript:window.applyReaderTheme($isDarkTheme, '$bgHex', '$textHex', ${textureBase64?.let { "'$it'" } ?: "null"}, ${activeTextureAlpha.coerceIn(0f, 1f)});", null)
            localWebViewRef?.evaluateJavascript(readerEInkScript(eInkCss, textHex, isDarkTheme), null)
        }

        key(
            key,
            currentFontSize,
            currentLineHeight,
            currentParagraphGap,
            currentImageSize,
            currentHorizontalMargin,
            currentVerticalMargin,
            currentFontWeight,
            currentLetterSpacing,
            currentFontFamily,
            currentTextAlign,
            hideImages
        ) {
            val runtimeApplierState = remember { WebViewRuntimeApplierState() }
            var isReaderRuntimeReady by remember { mutableStateOf(false) }

            AndroidView(
                factory = { ctx ->
                Timber.d(
                    "InteractiveWebView factory for $chapterTitle (Key: $key), isDarkTheme: $isDarkTheme, initialScroll: $initialScrollTarget"
                )
                // Selection handles and the platform text highlight are framework drawables
                // resolved against this context's theme; the app theme is a bare AppCompat one, so
                // they would be the platform teal on a greyscale panel.
                val viewContext = if (eInkProfile.monochromeContent) {
                    ContextThemeWrapper(
                        ctx,
                        if (isDarkTheme) R.style.Theme_Reader_EInkInk else R.style.Theme_Reader_EInkPaper
                    )
                } else {
                    ctx
                }
                @Suppress("unused") val webView = InteractiveWebView(
                    context = viewContext,
                    onSingleTap = onTap,
                    onPotentialScroll = onPotentialScroll,
                    onOverScrollTop = onOverScrollTop,
                    onOverScrollBottom = onOverScrollBottom,
                    onReleaseOverScrollTop = onReleaseOverScrollTop,
                    onReleaseOverScrollBottom = onReleaseOverScrollBottom,
                    onShowCustomSelectionMenu = { text, bounds, finishCallback ->
                        if (text.isNotBlank() && !bounds.isEmpty) {
                            customMenuState = CustomMenuState(
                                selectedText = text,
                                selectionBounds = Rect(bounds),
                                finishActionModeCallback = finishCallback,
                                isExistingHighlight = false
                            )
                        } else {
                            customMenuState = null
                            finishCallback()
                        }
                    },
                    onHideCustomSelectionMenu = {
                        if (customMenuState?.isExistingHighlight != true) {
                            customMenuState = null
                        }
                    },
                    shouldSuppressSingleTapForDown = { downTimeUptimeMillis ->
                        if (customMenuState != null) {
                            // The touch reached the WebView while the selection menu was still
                            // up: hide the menu now (the WebView itself keeps handling the
                            // selection/handles) and consume the tap instead of toggling bars.
                            selectionMenuDismissedAtUptime = android.os.SystemClock.uptimeMillis()
                            customMenuState?.finishActionModeCallback?.invoke()
                            customMenuState = null
                            true
                        } else {
                            // The popup already dismissed itself on this same outside touch.
                            selectionMenuDismissTapMatches(downTimeUptimeMillis, selectionMenuDismissedAtUptime)
                        }
                    }).apply {
                    localWebViewRef = this
                    onWebViewInstanceCreated(this)
                    val debugWebViewId = System.identityHashCode(this).toString(16)
                    addJavascriptInterface(
                        PageInfoBridge { scrollY, scrollHeight, clientHeight, activeFragmentId ->
                            this.post { onScrollStateUpdate(scrollY, scrollHeight, clientHeight, activeFragmentId) }
                        }, "PageInfoReporter"
                    )
                    addJavascriptInterface(
                        ProgressJsBridge { chunkIndex ->
                            this.post { onTopChunkUpdated(chunkIndex) }
                        }, "ProgressReporter"
                    )
                    addJavascriptInterface(ContentBridge { index ->
                        this.post { onChunkRequested(index) }
                    }, "ContentBridge")

                    addJavascriptInterface(
                        HighlightJsBridge(
                            onCreateCallback = { cfi, text, colorId, style ->
                                this.post { onHighlightCreated(cfi, text, colorId, style) }
                            },
                            onClickCallback = { cfi, text, left, top, right, bottom ->
                                this.post {
                                    onHighlightClicked()
                                    localWebViewRef?.evaluateJavascript(
                                        "javascript:if(window.getSelection) window.getSelection().removeAllRanges();",
                                        null
                                    )
                                    onNoteRequested(cfi)
                                }
                            }
                        ), "HighlightBridge"
                    )

                    addJavascriptInterface(
                        AutoScrollJsBridge {
                            this.post { onAutoScrollChapterEnd() }
                        }, "AutoScrollBridge"
                    )

                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage?): Boolean {
                            consoleMessage?.let {
                                val message = it.message()
                                when {
                                    // The document always console.logs its highlight diagnostics, so this
                                    // is the delivery path on Android and needs no JS interface. Anything
                                    // tagged HIGHLIGHT_SHIFT is a highlight decision worth reading.
                                    message.startsWith("HIGHLIGHT_SHIFT") -> {
                                        logHighlightTrace(
                                            "js ${message.substringAfter("HIGHLIGHT_SHIFT").trimStart()}"
                                        )
                                    }

                                    message.startsWith("WEB_HIGHLIGHT:") -> {
                                        logHighlightTrace(
                                            "js ${message.substringAfter("WEB_HIGHLIGHT:").trimStart()}"
                                        )
                                    }

                                    message.startsWith("LINK_NAV:") -> {
                                        Timber.tag(TAG_LINK_NAV)
                                            .d("JS -> ${message.substringAfter("LINK_NAV: ")}")
                                    }

                                    message.startsWith("FootnoteDiag:") -> {
                                        Timber.tag("FootnoteDiag")
                                            .d("JS -> ${message.substringAfter("FootnoteDiag: ")}")
                                    }

                                    message.startsWith("TTS_CHAPTER_CHANGE_DIAG:") -> {
                                        Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("JS -> ${message.substringAfter("TTS_CHAPTER_CHANGE_DIAG: ")}")
                                    }

                                    message.startsWith("BookmarkDiagnosis") -> {
                                        Timber.tag("BookmarkDiagnosis")
                                            .d("JS -> ${message.substringAfter("BookmarkDiagnosis: ")}")
                                    }

                                    message.startsWith("TTS_LIST_DIAG:") -> {
                                        Timber.tag("TTS_LIST_DIAG").d("JS -> ${message.substringAfter("TTS_LIST_DIAG: ")}")
                                    }

                                    message.startsWith("CFI_DIAGNOSIS:") -> {
                                        Timber.d(
                                            "JS -> ${message.substringAfter("CFI_DIAGNOSIS: ")}"
                                        )
                                    }

                                    message.startsWith("ImageDiagnosis") -> {
                                        Timber.d("JS -> $message")
                                    }

                                    message.startsWith("EpubBlankDiag:") -> {
                                        Timber.tag(TAG_BLANK_PAGE_DIAG)
                                            .d("JS -> ${message.substringAfter("EpubBlankDiag: ")}")
                                    }

                                    message.startsWith("TTS_HIGHLIGHT_DIAGNOSIS:") -> {
                                        Timber.d(
                                            "JS -> ${message.substringAfter("TTS_HIGHLIGHT_DIAGNOSIS: ")}"
                                        )
                                    }

                                    message.startsWith("PosSaveDiag:") -> {
                                        Timber.tag("PosSaveDiag")
                                            .d("JS -> ${message.substringAfter("PosSaveDiag: ")}")
                                    }

                                    message.startsWith("HIGHLIGHT_DEBUG:") -> {
                                        Timber.d(
                                            "JS -> ${message.substringAfter("HIGHLIGHT_DEBUG: ")}"
                                        )
                                    }

                                    message.startsWith("$TAG_ANDROID_HIGHLIGHT_RENDER_DIAG:") -> {
                                        Timber.tag(TAG_ANDROID_HIGHLIGHT_RENDER_DIAG)
                                            .d("JS -> ${message.substringAfter("$TAG_ANDROID_HIGHLIGHT_RENDER_DIAG: ")}")
                                    }

                                    message.startsWith("ReaderFontDiagnosis") -> {
                                        Timber.d(
                                            "JS -> ${message.substringAfter("ReaderFontDiagnosis: ")}"
                                        )
                                    }

                                    message.startsWith("TxtFormatTrace:") -> {
                                        Timber.tag(TxtFormatTraceTag)
                                            .d("JS -> ${message.substringAfter("TxtFormatTrace: ")}")
                                    }

                                    message.startsWith("NavDiag:") -> {
                                        Timber.tag("NavDiag")
                                            .d("JS -> ${message.substringAfter("NavDiag: ")}")
                                    }

                                    message.startsWith("AutoScrollDiagnosis") -> {
                                        Timber.d(
                                            "JS -> ${message.substringAfter("AutoScrollDiagnosis: ")}"
                                        )
                                    }

                                    message.startsWith("FRAG_NAV_DEBUG") -> {
                                        Timber.tag("FRAG_NAV_DEBUG")
                                            .d("JS -> ${message.substringAfter("FRAG_NAV_DEBUG: ")}")
                                    }

                                    message.startsWith("$TAG_VERTICAL_JITTER:") -> {
                                        Timber.tag(TAG_VERTICAL_JITTER)
                                            .d("webView=$debugWebViewId chapter='$chapterTitle' JS -> ${message.substringAfter("$TAG_VERTICAL_JITTER: ")}")
                                    }

                                    else -> {
                                        Timber.d(
                                            "[${it.sourceId()}:${it.lineNumber()}] ${it.message()}"
                                        )
                                    }
                                }
                            }
                            return true
                        }
                    }
                    addJavascriptInterface(
                        CfiJsBridge(
                            onCfiReady = { cfi -> this.post { currentOnCfiGenerated(cfi) } },
                            onCfiForBookmarkReady = { cfi -> this.post { currentOnBookmarkCfiGenerated(cfi) } },
                            onScrollFinishedCallback = { success ->
                                this.post { currentOnScrollFinished(success) }
                            }
                        ), "CfiBridge"
                    )

                    addJavascriptInterface(
                        SnippetJsBridge { cfi, snippet ->
                            this.post { currentOnSnippetForBookmarkReady(cfi, snippet) }
                        }, "SnippetBridge"
                    )
                    addJavascriptInterface(TtsJsBridge(ttsScope, onTtsTextReady), "TtsBridge")
                    addJavascriptInterface(
                        AiJsBridge(ttsScope, onContentReadyForSummarization), "AiBridge"
                    )

                    addJavascriptInterface(
                        FootnoteJsBridge(
                            resolveFootnoteLinkCallback = { href ->
                                resolveWebViewFootnoteLink(baseUrl, href)
                            },
                            onFootnoteRequestCallback = { html ->
                                this.post { onFootnoteRequested(html) }
                            }
                        ), "FootnoteBridge"
                    )

                    addJavascriptInterface(
                        LinkNavJsBridge(chapterTitle) { href ->
                            this.post { onInternalLinkClick(href) }
                        }, "LinkNavBridge"
                    )

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?, request: WebResourceRequest?
                        ): Boolean {
                            val rawUrl = request?.url?.toString()
                            val url = rawUrl?.let(::normalizeReaderHref)
                            if (url != null && isReaderExternalHref(url)) {
                                Timber.tag(TAG_LINK_NAV)
                                    .d("[EXTERNAL-INTERCEPT] url='$url' from chapter '$chapterTitle'")
                                showExternalLinkDialog = url
                                return true
                            }
                            if (url != null && url.startsWith("file://")) {
                                Timber.tag(TAG_LINK_NAV)
                                    .d("[INTERNAL-LINK-INTERCEPTED] url='$url' from chapter '$chapterTitle'")
                                onInternalLinkClick(url)
                                return true
                            }
                            if (url != null) {
                                Timber.tag(TAG_LINK_NAV)
                                    .d("[INTERNAL-LINK-PASSED] url='$url' from chapter '$chapterTitle' - allowing WebView to handle")
                            }
                            return false
                        }

                        override fun onLoadResource(view: WebView?, url: String?) {
                            super.onLoadResource(view, url)
                            if (url?.contains(".jpg", true) == true || url?.contains(
                                    ".jpeg",
                                    true
                                ) == true || url?.contains(
                                    ".png",
                                    true
                                ) == true || url?.contains(
                                    ".gif",
                                    true
                                ) == true || url?.contains(
                                    ".svg",
                                    true
                                ) == true || url?.contains("image", true) == true
                            ) {
                                Timber.d(
                                    "WebView is attempting to load resource: $url"
                                )
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: android.webkit.WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            // File-backed chapters resolve images relative to the
                            // extraction base; log subresource failures so missing
                            // illustrations point at the failing URL, not the parser.
                            if (request?.isForMainFrame == false) {
                                Timber.tag(TAG_BLANK_PAGE_DIAG).w(
                                    "subresourceError chapter='$chapterTitle' url=${request.url} " +
                                        "code=${error?.errorCode} desc=${error?.description}"
                                )
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            errorResponse: android.webkit.WebResourceResponse?
                        ) {
                            super.onReceivedHttpError(view, request, errorResponse)
                            if (request?.isForMainFrame == false) {
                                Timber.tag(TAG_BLANK_PAGE_DIAG).w(
                                    "subresourceHttpError chapter='$chapterTitle' url=${request.url} " +
                                        "status=${errorResponse?.statusCode}"
                                )
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            Timber.d(
                                "onPageFinished. Injecting CSS and Font: ${currentFontFamily.fontFamilyName}"
                            )
                            view?.let { webView ->
                                listOf(600L, 3_000L).forEach { delayMillis ->
                                    webView.postDelayed(
                                        { dumpReaderLayoutDiagnostics(webView, "pageFinished+${delayMillis}ms") },
                                        delayMillis
                                    )
                                }
                            }

                            view?.evaluateJavascript(jsToInject, null)

                            val bgHex = String.format("#%06X", (0xFFFFFF and effectiveBg.toArgb()))
                            val textHex =
                                String.format("#%06X", (0xFFFFFF and effectiveText.toArgb()))
                            view?.evaluateJavascript("javascript:window.applyReaderTheme($isDarkTheme, '$bgHex', '$textHex', ${textureBase64?.let { "'$it'" } ?: "null"}, ${activeTextureAlpha.coerceIn(0f, 1f)});",
                                null)
                            view?.evaluateJavascript(readerEInkScript(eInkCss, textHex, isDarkTheme), null)

                            val fragmentsJson = org.json.JSONArray(tocFragments).toString()
                            Timber.tag("FRAG_NAV_DEBUG")
                                .d("onPageFinished: Re-injecting TOC_FRAGMENTS: $fragmentsJson")
                            view?.evaluateJavascript(
                                "javascript:window.TOC_FRAGMENTS = $fragmentsJson;",
                                null
                            )

                            view?.evaluateJavascript(
                                "javascript:setTimeout(window.auditTocFragments, 500);",
                                null
                            )

                            view?.evaluateJavascript(
                                """
                                    javascript:(function() {
                                        if (window.__readerInternalLinkBridgeInstalled) return;
                                        window.__readerInternalLinkBridgeInstalled = true;
                                        document.addEventListener('click', function(event) {
                                            var target = event.target;
                                            var anchor = target && target.closest ? target.closest('a[href]') : null;
                                            if (!anchor && target && target.parentElement && target.parentElement.closest) {
                                                anchor = target.parentElement.closest('a[href]');
                                            }
                                            if (!anchor) return;
                                            var rawHref = anchor.getAttribute('href') || '';
                                            if (!rawHref) return;
                                            if (/^(https?:|mailto:|tel:|sms:|geo:|javascript:)/i.test(rawHref)) return;
                                            if (/^\/\//.test(rawHref)) return;
                                            event.preventDefault();
                                            var resolvedHref = anchor.href || rawHref;
                                            if (window.LinkNavBridge && window.LinkNavBridge.onLinkClicked) {
                                                window.LinkNavBridge.onLinkClicked(
                                                    resolvedHref,
                                                    anchor.getAttribute('epub:type') || '',
                                                    anchor.textContent || ''
                                                );
                                            }
                                        }, true);
                                    })();
                                """.trimIndent(),
                                null
                            )

                            view?.evaluateJavascript(
                                "javascript:window.CURRENT_HIGHLIGHTS = '${
                                    escapeJsString(
                                        highlightsJson
                                    )
                                }'; window.HighlightBridgeHelper.restoreHighlights(window.CURRENT_HIGHLIGHTS);", null
                            )

                            val fontCss = getFontCssInjection().replace("\n", " ")
                            val customFontCss = buildCustomFontCssForWebView(customFontPath, "initial")
                            val combinedCss = listOf(fontCss, customFontCss, epubFontFaceCss)
                                .filter { it.isNotBlank() }
                                .joinToString(separator = " ")
                            val escapedCombinedCss = escapeJsString(combinedCss)

                            val injectFontJs =
                                "var style = document.createElement('style'); style.id='injectedFonts'; style.innerHTML = \"$escapedCombinedCss\"; document.head.appendChild(style);"
                            view?.evaluateJavascript("javascript:$injectFontJs") {
                                Timber.d("CSS Injection result: $it")
                            }

                            val fontNameForJs = if (customFontPath != null) {
                                "CustomFont"
                            } else if (currentFontFamily == ReaderFont.ORIGINAL) {
                                ""
                            } else {
                                currentFontFamily.fontFamilyName
                            }

                            runtimeApplierState.fontCss = combinedCss
                            runtimeApplierState.styleSignature = listOf(
                                currentFontSize,
                                currentLineHeight,
                                fontNameForJs,
                                currentTextAlign.cssValue,
                                currentParagraphGap,
                                currentImageSize,
                                currentHorizontalMargin,
                                currentVerticalMargin,
                                currentFontWeight,
                                currentLetterSpacing,
                                hideImages
                            ).joinToString(separator = "|")
                            runtimeApplierState.tocFragmentsJson = fragmentsJson
                            runtimeApplierState.highlightsJson = highlightsJson

                            view?.evaluateJavascript(
                                "javascript:window.updateReaderStyles($currentFontSize, $currentLineHeight, '$fontNameForJs', '${currentTextAlign.cssValue}', $currentParagraphGap, $currentImageSize, $currentHorizontalMargin, $currentVerticalMargin, $currentFontWeight, $currentLetterSpacing, $hideImages);",
                                null
                            )

                            view?.evaluateJavascript(
                                """
                                    javascript:setTimeout(function() {
                                        var p = document.querySelector('p.reader-txt-preformatted') || document.querySelector('p');
                                        if (!p) {
                                            console.log('TxtFormatTrace: event=android_webview_computed noParagraph=true');
                                            return;
                                        }
                                        var style = window.getComputedStyle(p);
                                        var textPreview = (p.textContent || '').slice(0, 180).replace(/\r/g, '\\r').replace(/\n/g, '\\n').replace(/\t/g, '\\t');
                                        console.log(
                                            'TxtFormatTrace: event=android_webview_computed class=' + p.className +
                                            ' whiteSpace=' + style.whiteSpace +
                                            ' textIndent=' + style.textIndent +
                                            ' textAlign=' + style.textAlign +
                                            ' fontFamily=' + style.fontFamily +
                                            ' textPreview=' + textPreview
                                        );
                                    }, 250);
                                """.trimIndent(),
                                null
                            )

                            view?.evaluateJavascript(
                                "javascript:window.checkImagesForDiagnosis();", null
                            )

                            view?.evaluateJavascript(
                                "javascript:window.virtualization.init($initialChunkIndex, $totalChunks);",
                                null
                            )

                            @Suppress("VariableNeverRead") var scrollActionTaken = false

                            if (!initialCfi.isNullOrBlank()) {
                                val cfiJsCommand = "javascript:window.scrollToCfi('$initialCfi');"
                                Timber.tag("NavDiag").d("WebView onPageFinished: Triggering scroll to initialCfi: $initialCfi")
                                view?.evaluateJavascript(cfiJsCommand) {
                                    onChapterInitiallyScrolled()
                                    scrollActionTaken = true
                                }
                            } else if (!initialFragmentId.isNullOrBlank()) {
                                Timber.tag("NavDiag").d("WebView onPageFinished: Scrolling to Element ID: $initialFragmentId")
                                val js = """
                                    (function() {
                                        var targetId = '$initialFragmentId';
                                        var el = document.getElementById(targetId) || document.querySelector('[name="' + targetId + '"]');
                                        if (el) {
                                            var targetScrollY = window.scrollY + el.getBoundingClientRect().top - (window.VIEWPORT_PADDING_TOP + 10);
                                            window.scrollTo({ top: targetScrollY, behavior: 'auto' });
                                            return -2;
                                        }
                                        if (window.virtualization && window.virtualization.chunksData) {
                                            for (var i = 0; i < window.virtualization.chunksData.length; i++) {
                                                var chunkHtml = window.virtualization.chunksData[i];
                                                if (chunkHtml && (chunkHtml.indexOf('id="' + targetId + '"') !== -1 || chunkHtml.indexOf('name="' + targetId + '"') !== -1 || chunkHtml.indexOf("id='" + targetId + "'") !== -1 || chunkHtml.indexOf("name='" + targetId + "'") !== -1)) {
                                                    return i;
                                                }
                                            }
                                        }
                                        return -1;
                                    })()
                                """.trimIndent()

                                view?.evaluateJavascript(js) { result ->
                                    val chunkIdx = result?.toIntOrNull() ?: -1
                                    if (chunkIdx >= 0) {
                                        onChunkRequested(chunkIdx)
                                        val scrollJs = """
                                            (function() {
                                                var chunkIndex = $chunkIdx;
                                                var fragmentId = '$initialFragmentId';
                                                setTimeout(function() {
                                                    var chunkDiv = document.querySelector('.chunk-container[data-chunk-index="' + chunkIndex + '"]');
                                                    if (chunkDiv && chunkDiv.innerHTML === "" && window.virtualization && window.virtualization.chunksData[chunkIndex]) {
                                                        chunkDiv.innerHTML = window.virtualization.chunksData[chunkIndex];
                                                        chunkDiv.style.height = "";
                                                    }
                                                    setTimeout(function() {
                                                        var el = document.getElementById(fragmentId) || document.querySelector('[name="' + fragmentId + '"]');
                                                        if (el) {
                                                            var targetScrollY = window.scrollY + el.getBoundingClientRect().top - (window.VIEWPORT_PADDING_TOP + 10);
                                                            window.scrollTo({ top: targetScrollY, behavior: 'auto' });
                                                        } else if (chunkDiv) {
                                                            var targetScrollY = window.scrollY + chunkDiv.getBoundingClientRect().top - window.VIEWPORT_PADDING_TOP;
                                                            window.scrollTo({ top: targetScrollY, behavior: 'auto' });
                                                        }
                                                    }, 50);
                                                }, 200);
                                            })()
                                        """.trimIndent()
                                        view.evaluateJavascript(scrollJs, null)
                                    }
                                }
                                onChapterInitiallyScrolled()
                                scrollActionTaken = true
                            } else if (!initialImageSource.isNullOrBlank()) {
                                val imageJsCommand =
                                    "javascript:window.scrollToReaderImageSource('${escapeJsString(initialImageSource)}', $initialImageOrdinal, '${escapeJsString(initialImageOriginalSource.orEmpty())}');"
                                Timber.tag("NavDiag").d("WebView onPageFinished: Scrolling to image source: $initialImageSource")
                                view?.evaluateJavascript(imageJsCommand) {
                                    onChapterInitiallyScrolled()
                                    scrollActionTaken = true
                                }
                            } else if (initialScrollTarget != null) {
                                val scrollJsCommand = when (initialScrollTarget) {
                                    ChapterScrollPosition.END -> "javascript:window.scrollToChapterEnd();"
                                    else -> "javascript:window.scrollToChapterStart();"
                                }
                                Timber.tag("NavDiag").d("WebView onPageFinished: Executing initial scroll to target: $initialScrollTarget")
                                view?.evaluateJavascript(scrollJsCommand) {
                                    onChapterInitiallyScrolled()
                                    scrollActionTaken = true
                                }
                            } else if (initialPageScrollY != null && initialPageScrollY > 0) {
                                val scrollJsCommand =
                                    "javascript:window.scrollToSpecificY($initialPageScrollY);"
                                Timber.tag("NavDiag").d("WebView onPageFinished: Executing initial scroll to Y: $initialPageScrollY")
                                view?.evaluateJavascript(scrollJsCommand) {
                                    onChapterInitiallyScrolled()
                                    scrollActionTaken = true
                                }
                            } else {
                                Timber.tag("NavDiag").d("WebView onPageFinished: No specific scroll, defaulting to start.")
                                view?.evaluateJavascript("javascript:window.scrollToChapterStart();") {
                                    onChapterInitiallyScrolled()
                                    scrollActionTaken = true
                                }
                            }

                            view?.clearFocus()
                            view?.evaluateJavascript(
                                "javascript:if(window.getSelection) window.getSelection().removeAllRanges();",
                                null
                            )
                            isReaderRuntimeReady = true
                            Timber.tag(TAG_VERTICAL_JITTER)
                                .d("androidPageFinished runtimeReady webView=$debugWebViewId chapter='$chapterTitle'")
                        }
                    }
                    settings.apply {
                        javaScriptEnabled = true
                        allowFileAccess = true
                        allowContentAccess = true
                        domStorageEnabled = true
                        layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
                        setNeedInitialFocus(false)
                        setSupportZoom(false)
                        builtInZoomControls = false
                        displayZoomControls = false
                        applyReaderResponsiveViewportPolicy()
                        Timber.tag(TAG_BLANK_PAGE_DIAG).d(
                            "webViewSettings wideViewPort=$useWideViewPort overviewMode=$loadWithOverviewMode " +
                                "textZoom=$textZoom layoutAlgorithm=$layoutAlgorithm"
                        )
                    }
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    // Opaque reader background from the first frame: a transparent
                    // WebView shows the window behind it during every chapter
                    // reload, which reads as a white flash.
                    this.setBackgroundColor(effectiveBg.toArgb())
                    Timber.d(
                        "WebView loading initial data with base URL: $baseUrl (Key: $key)"
                    )
                    val txtTraceContainsPreWrap = initialHtmlContent.contains("white-space: pre-wrap") || initialHtmlContent.contains("white-space:pre-wrap")
                    val txtTraceContainsTxtClass = initialHtmlContent.contains("reader-txt-preformatted")
                    val txtTraceContainsInlinePreWrap = initialHtmlContent.contains("white-space: pre-wrap !important")
                    val txtTraceContainsAlbumMarker = initialHtmlContent.contains("===========CD 1=============")
                    Timber.tag(TAG_BLANK_PAGE_DIAG).d(
                        "webviewLoad key=${key.toString().txtFormatTracePreview()} baseUrl=${baseUrl.orEmpty().txtFormatTracePreview()} " +
                            "htmlChars=${initialHtmlContent.length} " +
                            "hasViewportMeta=${initialHtmlContent.contains("name=\"viewport\"")} " +
                            "chunkContainers=${initialHtmlContent.split("class='chunk-container'").size - 1}"
                    )
                    Timber.tag(TxtFormatTraceTag).d(
                        "event=android_webview_load key=${key.toString().txtFormatTracePreview()} baseUrl=${baseUrl.orEmpty().txtFormatTracePreview()} " +
                            "htmlChars=${initialHtmlContent.length} newlines=${initialHtmlContent.count { it == '\n' }} " +
                            "containsPreWrap=$txtTraceContainsPreWrap containsTxtClass=$txtTraceContainsTxtClass " +
                            "containsInlinePreWrap=$txtTraceContainsInlinePreWrap containsAlbumMarker=$txtTraceContainsAlbumMarker " +
                            "preview=${initialHtmlContent.txtFormatTracePreview()}"
                    )
                    loadDataWithBaseURL(baseUrl, initialHtmlContent, "text/html", "UTF-8", null)
                }
                webView
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { releasedWebView ->
                isReaderRuntimeReady = false
                if (localWebViewRef === releasedWebView) {
                    localWebViewRef = null
                }
                customMenuState?.finishActionModeCallback?.invoke()
                customMenuState = null
                onWebViewDisposed(releasedWebView)
                releasedWebView.releaseReaderResources()
            },
            update = { webView ->
                localWebViewRef = webView
                onWebViewInstanceCreated(webView)
                if (!isReaderRuntimeReady) {
                    runtimeApplierState.logPending(chapterTitle)
                } else {
                    val fontCss = getFontCssInjection().replace("\n", " ")
                    val customFontCss = buildCustomFontCssForWebView(customFontPath, "runtime")
                    val combinedCss = listOf(fontCss, customFontCss, epubFontFaceCss)
                        .filter { it.isNotBlank() }
                        .joinToString(separator = " ")
                    val fontNameForJs = if (customFontPath != null) {
                        "CustomFont"
                    } else if (currentFontFamily == ReaderFont.ORIGINAL) {
                        ""
                    } else {
                        currentFontFamily.fontFamilyName
                    }
                    val fragmentsJson = org.json.JSONArray(tocFragments).toString()
                    val styleSignature = listOf(
                        currentFontSize,
                        currentLineHeight,
                        fontNameForJs,
                        currentTextAlign.cssValue,
                        currentParagraphGap,
                        currentImageSize,
                        currentHorizontalMargin,
                        currentVerticalMargin,
                        currentFontWeight,
                        currentLetterSpacing,
                        hideImages
                    ).joinToString(separator = "|")
                    val fontCssChanged = runtimeApplierState.fontCss != combinedCss
                    val styleChanged = runtimeApplierState.styleSignature != styleSignature
                    val tocFragmentsChanged = runtimeApplierState.tocFragmentsJson != fragmentsJson
                    val highlightsChanged = runtimeApplierState.highlightsJson != highlightsJson

                    if (fontCssChanged || styleChanged || tocFragmentsChanged || highlightsChanged) {
                        runtimeApplierState.logApplied(
                            chapterTitle = chapterTitle,
                            fontCssChanged = fontCssChanged,
                            styleChanged = styleChanged,
                            tocFragmentsChanged = tocFragmentsChanged,
                            highlightsChanged = highlightsChanged
                        )
                    } else {
                        runtimeApplierState.logUnchanged(chapterTitle)
                    }

                    if (fontCssChanged) {
                        runtimeApplierState.fontCss = combinedCss
                        val escapedCombinedCss = escapeJsString(combinedCss)
                        val injectFontJs =
                            "var style = document.getElementById('injectedFonts'); if(!style) { style = document.createElement('style'); style.id='injectedFonts'; document.head.appendChild(style); } style.innerHTML = \"$escapedCombinedCss\";"
                        webView.evaluateJavascript("javascript:$injectFontJs", null)
                    }

                    if (tocFragmentsChanged) {
                        runtimeApplierState.tocFragmentsJson = fragmentsJson
                        Timber.tag("FRAG_NAV_DEBUG").d("Injecting TOC_FRAGMENTS via setter: $fragmentsJson")
                        webView.evaluateJavascript(
                            "javascript:window.setTocFragments($fragmentsJson);",
                            null
                        )
                    }

                    if (styleChanged) {
                        runtimeApplierState.styleSignature = styleSignature
                        webView.evaluateJavascript(
                            "javascript:window.updateReaderStyles($currentFontSize, $currentLineHeight, '$fontNameForJs', '${currentTextAlign.cssValue}', $currentParagraphGap, $currentImageSize, $currentHorizontalMargin, $currentVerticalMargin, $currentFontWeight, $currentLetterSpacing, $hideImages);",
                            null
                        )
                    }

                    if (highlightsChanged) {
                        runtimeApplierState.highlightsJson = highlightsJson
                        val escapedHighlights = escapeJsString(highlightsJson)
                        webView.evaluateJavascript(
                            "javascript:window.CURRENT_HIGHLIGHTS = '${escapedHighlights}'; window.HighlightBridgeHelper.restoreHighlights(window.CURRENT_HIGHLIGHTS);",
                            null
                        )
                    }
                }
            }
            )
        }

        // Custom Selection Menu Popup
        customMenuState?.let { state ->
            val configuration = LocalConfiguration.current
            val selectionMenuMaxHeight = (configuration.screenHeightDp.dp - 32.dp).coerceAtLeast(160.dp)
            val popupPositionProvider =
                remember(state.selectionBounds, density, state.isExistingHighlight) {
                    object : PopupPositionProvider {
                        override fun calculatePosition(
                            anchorBounds: IntRect,
                            windowSize: IntSize,
                            layoutDirection: LayoutDirection,
                            popupContentSize: IntSize
                        ): IntOffset {
                            val marginPx = with(density) { 16.dp.toPx() }
                            val gapPx = with(density) {
                                if (state.isExistingHighlight) 16.dp.toPx() else 60.dp.toPx()
                            }
                            val placement = sharedSelectionMenuPlacement(
                                viewport = SharedSelectionMenuViewport(windowSize.width, windowSize.height),
                                popup = SharedSelectionMenuSize(popupContentSize.width, popupContentSize.height),
                                selection = SharedSelectionMenuRect(
                                    left = state.selectionBounds.left.toFloat(),
                                    top = state.selectionBounds.top.toFloat(),
                                    right = state.selectionBounds.right.toFloat(),
                                    bottom = state.selectionBounds.bottom.toFloat()
                                ),
                                marginPx = marginPx,
                                gapPx = gapPx
                            )
                            return IntOffset(placement.x, placement.y)
                        }
                    }
                }

            var selectedHighlightStyle by remember(state.cfi, state.selectedStyle) {
                mutableStateOf(if (state.selectedStyle == HighlightStyle.BACKGROUND) loadPreferredHighlightStyle(context) else state.selectedStyle)
            }
            Popup(
                popupPositionProvider = popupPositionProvider, onDismissRequest = {
                    selectionMenuDismissedAtUptime = android.os.SystemClock.uptimeMillis()
                    state.finishActionModeCallback()
                    customMenuState = null
                }) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .heightIn(max = selectionMenuMaxHeight)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 12.dp, bottom = 2.dp, start = 10.dp, end = 10.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HighlightStyle.entries.forEach { style ->
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .size(32.dp)
                                        .background(
                                            if (selectedHighlightStyle == style) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selectedHighlightStyle == style) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .pointerInput(style) {
                                            detectTapGestures {
                                                selectedHighlightStyle = style
                                                savePreferredHighlightStyle(context, style)
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(id = highlightStyleIconRes(style)),
                                        contentDescription = style.id,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .padding(vertical = 8.dp, horizontal = 10.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            activeHighlightPalette.forEachIndexed { index, colorArgb ->
                                val colorCss = colorArgb.highlightFillCss()
                                val colorEnum = legacyHighlightColorForArgb(colorArgb)
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp)
                                        .size(28.dp)
                                        .background(readerPaletteSwatchColor(androidx.compose.ui.graphics.Color(colorArgb)), CircleShape)
                                        .pointerInput(colorArgb) {
                                            detectTapGestures(onTap = {
                                                Timber.d("Kotlin: Color clicked. Existing? ${state.isExistingHighlight}")
                                                if (state.isExistingHighlight && state.cfi != null) {
                                                    localWebViewRef?.evaluateJavascript(
                                                        "javascript:window.HighlightBridgeHelper.updateHighlightStyle('${state.cfi}', '${colorEnum.cssClass}', '$colorArgb', '$colorCss', '${selectedHighlightStyle.id}');",
                                                        null
                                                    )
                                                } else {
                                                    localWebViewRef?.evaluateJavascript(
                                                        "javascript:window.HighlightBridgeHelper.createUserHighlight('${colorEnum.cssClass}', '$colorArgb', '$colorCss', '${selectedHighlightStyle.id}');",
                                                        null
                                                    )
                                                }
                                                state.finishActionModeCallback()
                                                localWebViewRef?.clearFocus()
                                                customMenuState = null
                                            }, onLongPress = {
                                                showPaletteManager = true
                                            })
                                        })
                            }

                            Spacer(modifier = Modifier.width(8.dp))
                            SharedReaderHighlightPaletteSpectrumButton(
                                onClick = { showPaletteManager = true }, size = 28.dp
                            )
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PaginatedTextSelectionMenu(
                                onCopy = {
                                val copied = copyPlainTextToClipboard(
                                    context = context,
                                    label = context.getString(R.string.clip_label_copied_text),
                                    text = state.selectedText
                                )
                                if (!copied) {
                                    Toast.makeText(context, context.getString(R.string.error_copy_to_clipboard), Toast.LENGTH_SHORT).show()
                                }
                                state.finishActionModeCallback()
                                localWebViewRef?.clearFocus()
                                localWebViewRef?.evaluateJavascript(
                                    "javascript:if(window.getSelection) window.getSelection().removeAllRanges();",
                                    null
                                )
                                customMenuState = null
                            },
                                onSelectAll = null,
                                onDictionary = {
                                    val textToDefine = state.selectedText
                                    if (textToDefine.isNotBlank()) {
                                        onWordSelectedForAiDefinition(textToDefine)
                                    }
                                    customMenuState = null
                                },
                                onTranslate = {
                                    val textToDefine = state.selectedText
                                    if (textToDefine.isNotBlank()) {
                                        onTranslate(textToDefine)
                                    }
                                    customMenuState = null
                                },
                                onSearch = {
                                    val textToDefine = state.selectedText
                                    if (textToDefine.isNotBlank()) {
                                        onSearch(textToDefine)
                                    }
                                    customMenuState = null
                                },
                                onNote = { style ->
                                    savePreferredHighlightStyle(context, style)
                                    if (state.isExistingHighlight && state.cfi != null) {
                                        onNoteRequested(state.cfi)
                                    } else {
                                        onNoteRequested(null)
                                        localWebViewRef?.evaluateJavascript(
                                            "javascript:window.HighlightBridgeHelper.createUserHighlight('${HighlightColor.YELLOW.cssClass}', '${HighlightColor.YELLOW.color.toArgb()}', '${HighlightColor.YELLOW.color.toArgb().highlightFillCss()}', '${style.id}');", null
                                        )
                                    }
                                    state.finishActionModeCallback()
                                    customMenuState = null
                                },
                                onHighlight = null,
                                onTts = {
                                    localWebViewRef?.evaluateJavascript(
                                        "javascript:window.TtsBridgeHelper.extractAndRelayTextFromSelection();",
                                        null
                                    )
                                    state.finishActionModeCallback()
                                    localWebViewRef?.clearFocus()
                                    localWebViewRef?.evaluateJavascript(
                                        "javascript:if(window.getSelection) window.getSelection().removeAllRanges();",
                                        null
                                    )
                                    customMenuState = null
                                },
                                onDelete = if (state.isExistingHighlight && state.cfi != null) {
                                    {
                                        val highlightToDelete = userHighlights.find { h ->
                                            h.cfi == state.cfi || h.cfi.split("|").contains(state.cfi)
                                        }
                                        if (highlightToDelete != null) {
                                            val cssClassToDelete = highlightToDelete.color.cssClass
                                            localWebViewRef?.evaluateJavascript(
                                                "javascript:window.HighlightBridgeHelper.removeHighlightByCfi('${escapeJsString(highlightToDelete.cfi)}', '$cssClassToDelete');", null
                                            )
                                            onHighlightDeleted(highlightToDelete.cfi)
                                        }
                                        state.finishActionModeCallback()
                                        customMenuState = null
                                    }
                                } else null,
                                isProUser = isProUser,
                                isOss = isOss,
                                existingNote = state.note,
                                selectedColorArgb = state.selectedColor?.color?.toArgb()
                            )
                        }
                    }
                }
            }
        }
        if (showPaletteManager) {
            PaletteManagerDialog(
                currentPalette = activeHighlightPalette,
                onDismiss = { showPaletteManager = false },
                onSave = { newPalette ->
                    newPalette.forEachIndexed { index, color ->
                        onUpdatePalette(index, color)
                    }
                    showPaletteManager = false
                })
        }
    }
}
