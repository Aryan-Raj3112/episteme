package com.aryan.reader.shared.opds

/**
 * Some OPDS catalogs (notably Standard Ebooks) answer an EPUB acquisition
 * URL with a tiny XHTML interstitial whose only job is to send the browser to
 * a short-lived, cookie-bound download token. Streaming that HTML as a book
 * produces a file that later fails to open as a ZIP.
 *
 * The parsing and URL resolution stay shared so Android and iOS both follow
 * the same rule; only the HTTP transport differs per platform.
 */
object SharedOpdsAcquisition {
    const val MaxMetaRefreshHops = 3

    fun isHtmlContentType(contentType: String?): Boolean {
        val value = contentType?.lowercase() ?: return false
        return "html" in value || "xhtml" in value
    }

    fun looksLikeHtmlPrefix(prefix: String): Boolean {
        val normalized = prefix.removePrefix("\uFEFF").trimStart().lowercase()
        if (normalized.isEmpty()) return false
        if (normalized.startsWith("<!doctype html")) return true
        if (normalized.startsWith("<html")) return true
        // XHTML pages commonly put an XML declaration before the root element.
        return normalized.startsWith("<?xml") && normalized.contains("<html")
    }

    /**
     * Returns the target of the first `<meta http-equiv="refresh">` in [html].
     * Attribute order, quote style and casing vary between servers, so each
     * meta tag is parsed attribute by attribute instead of matching one fixed
     * string. Only the refresh URL is returned; callers resolve it against the
     * URL that served the page.
     */
    fun metaRefreshUrl(html: String): String? {
        for (tag in MetaTagRegex.findAll(html)) {
            var httpEquiv: String? = null
            var content: String? = null
            for (attribute in MetaAttributeRegex.findAll(tag.value)) {
                val name = attribute.groupValues[1].lowercase()
                val value = attribute.groupValues[2].ifEmpty {
                    attribute.groupValues[3].ifEmpty { attribute.groupValues[4] }
                }
                when (name) {
                    "http-equiv" -> httpEquiv = value
                    "content" -> content = value
                }
            }
            if (httpEquiv?.equals("refresh", ignoreCase = true) == true) {
                refreshContentUrl(content)?.let { return it }
            }
        }
        return null
    }

    private fun refreshContentUrl(content: String?): String? {
        val match = Regex("""(?i)\burl\s*=\s*(.+)$""").find(content?.trim().orEmpty()) ?: return null
        var target = match.groupValues[1].trim().trimEnd(';').trim()
        if (target.length >= 2) {
            val first = target.first()
            val last = target.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                target = target.substring(1, target.length - 1).trim()
            }
        }
        target = target
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&#38;", "&")
            .replace("&#x26;", "&", ignoreCase = true)
        return target.takeIf { it.isNotBlank() }
    }

    /**
     * Resolves an absolute, scheme-relative, root-relative or path-relative
     * reference against [baseUrl]. Unknown/non-HTTP schemes are rejected so a
     * malformed meta refresh can never turn into a local-file read.
     */
    fun resolveUrl(baseUrl: String, reference: String): String? {
        val ref = reference.trim()
        if (ref.isEmpty()) return null
        val lower = ref.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return ref
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:")) return null

        val schemeEnd = baseUrl.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = baseUrl.substring(0, schemeEnd)
        if (!scheme.equals("http", true) && !scheme.equals("https", true)) return null
        if (lower.startsWith("//")) return "$scheme:$ref"

        val afterScheme = baseUrl.substring(schemeEnd + 3)
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isBlank()) return null
        if (ref.startsWith("/")) return "$scheme://$authority${normalizePath(ref)}"

        val baseWithoutQuery = baseUrl.substringBefore('?').substringBefore('#')
        if (ref.startsWith("?")) return baseWithoutQuery + ref
        if (ref.startsWith("#")) return baseWithoutQuery + ref

        val basePath = afterScheme.substringAfter('/', "").substringBefore('?').substringBefore('#')
        val directory = basePath.substringBeforeLast('/', "")
        val combined = if (directory.isBlank()) ref else "$directory/$ref"
        return "$scheme://$authority/${normalizePath(combined)}"
    }

    private fun normalizePath(value: String): String {
        val path = value.substringBefore('?').substringBefore('#')
        val suffix = value.substring(path.length)
        val leadingSlash = path.startsWith("/")
        val segments = ArrayDeque<String>()
        for (segment in path.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(segment)
            }
        }
        val normalized = segments.joinToString("/")
        return (if (leadingSlash) "/" else "") + normalized + suffix
    }

    private val MetaTagRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val MetaAttributeRegex = Regex(
        """([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))"""
    )
}
