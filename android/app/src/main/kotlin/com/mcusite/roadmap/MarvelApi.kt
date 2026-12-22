package com.mcusite.roadmap

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object MarvelApi {
    val MONTHS = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )

    private val issueDetailCache = ConcurrentHashMap<String, IssueDetail>()
    private val volumePrefixCache = ConcurrentHashMap<String, String>()
    private val resolvedSourceUrlCache = ConcurrentHashMap<String, String>()
    private val getComicsDlsCache = ConcurrentHashMap<String, Pair<String, Long>>()

    fun clearCache() {
        issueDetailCache.clear()
        volumePrefixCache.clear()
        resolvedSourceUrlCache.clear()
        getComicsDlsCache.clear()
    }

    private val wpStopWords = setOf("the", "and", "of", "in", "to", "for", "a", "an", "on", "at", "by", "with", "vol", "from", "part")

    private fun wpTokenize(s: String): List<String> = stripHtmlTags(s)
        .lowercase()
        .replace("'", "")
        .replace("’", "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }

    internal data class ParsedSourceQuery(
        val series: String?,
        val volNum: Int?,
        val issueNum: Int?,
        val targetYear: Int?,
    )

    internal fun parseSourceQuery(fullTitleHint: String, yearHint: String? = null): ParsedSourceQuery {
        val cleaned = fullTitleHint.replace(Regex("\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()
        val volIssue = Regex("""^(.+?)\s+Vol\.?\s*(\d+)\s+(\d+)\b""", RegexOption.IGNORE_CASE).find(cleaned)
        val hashIssue = if (volIssue == null) Regex("""^(.+?)\s*#(\d+)\b""").find(cleaned) else null
        val series = when {
            volIssue != null -> volIssue.groupValues[1].trim()
            hashIssue != null -> hashIssue.groupValues[1].trim()
            else -> null
        }
        val volNum = volIssue?.groupValues?.get(2)?.toIntOrNull()
        val issueNum = volIssue?.groupValues?.get(3)?.toIntOrNull() ?: hashIssue?.groupValues?.get(2)?.toIntOrNull()
        val yearStr = Regex("""\b(19\d\d|20\d\d)\b""").find(yearHint.orEmpty())?.groupValues?.get(1)
            ?: Regex("""\b(19\d\d|20\d\d)\b""").find(fullTitleHint)?.groupValues?.get(1)
        return ParsedSourceQuery(series, volNum, issueNum, yearStr?.toIntOrNull())
    }

    internal fun scoreWpSearchCandidate(
        query: String,
        fullTitleHint: String,
        candidateTitleRaw: String,
        candidateUrl: String,
        yearHint: String? = null,
    ): Int {
        val candTitle = stripHtmlTags(candidateTitleRaw)
        val candLow = candTitle.lowercase()
        val qLow = query.lowercase()
        if (candTitle.isBlank() || candidateUrl.isBlank()) return -999
        if (Regex("^checklist\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(candTitle) && !qLow.contains("checklist")) return -200
        if (Regex("\\b(weekly pack|pull list|dc week|marvel week|indie week)\\b", RegexOption.IGNORE_CASE).containsMatchIn(candLow) && !qLow.contains("pack")) return -150
        if (Regex("\\b(fan edit|fan-made|w\\.i\\.p|wip)\\b", RegexOption.IGNORE_CASE).containsMatchIn(candLow) &&
            !Regex("\\b(fan edit|fan-made|wip)\\b", RegexOption.IGNORE_CASE).containsMatchIn(qLow)
        ) return -60

        val parsed = parseSourceQuery(fullTitleHint.ifBlank { query }, yearHint)
        if (!parsed.series.isNullOrBlank()) {
            val sLow = parsed.series.lowercase().replace(Regex("^(?:the|a|an)\\s+"), "").trim()
            val idx = candLow.indexOf(sLow)
            if (idx > 0) {
                val prefixTokens = wpTokenize(candLow.substring(0, idx))
                    .filter { it !in setOf("the", "a", "an", "marvel", "dc", "classic", "essential") }
                if (prefixTokens.isNotEmpty()) return -120
            }
        }

        if (parsed.volNum != null) {
            val volMatches = Regex("""\bvol\.?\s*(\d+)(?:\s*[-–]\s*(\d+))?""", RegexOption.IGNORE_CASE).findAll(candLow).toList()
            if (volMatches.isNotEmpty()) {
                val coversVol = volMatches.any { m ->
                    val a = m.groupValues[1].toIntOrNull() ?: return@any false
                    val b = m.groupValues[2].toIntOrNull() ?: a
                    parsed.volNum in a..b
                }
                if (!coversVol) return -120
            }
        }

        if (parsed.issueNum != null) {
            val num = parsed.issueNum
            val hashMatches = Regex("""#\s*0*(\d+)(?:\s*[-–]\s*0*(\d+))?""").findAll(candLow).toList()
            if (hashMatches.isNotEmpty()) {
                val coversIssue = hashMatches.any { m ->
                    val a = m.groupValues[1].toIntOrNull() ?: return@any false
                    val b = m.groupValues[2].toIntOrNull() ?: a
                    num in a..b
                }
                if (!coversIssue) return -100
            } else {
                val isCollectedOrVol = Regex("""\b(?:tpb|hc|omnibus|vol\.?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(candLow)
                if (isCollectedOrVol || !Regex("""\b0*$num\b""").containsMatchIn(candLow)) {
                    return -100
                }
            }
        }

        if (parsed.targetYear != null && !candLow.contains("facsimile")) {
            val yearRanges = Regex("""\b(19\d\d|20\d\d)(?:\s*[-–]\s*(19\d\d|20\d\d))?\b""").findAll(candLow).toList()
            if (yearRanges.isNotEmpty()) {
                val nearYear = yearRanges.any { m ->
                    val y1 = m.groupValues[1].toIntOrNull() ?: return@any false
                    val y2 = m.groupValues[2].toIntOrNull() ?: y1
                    parsed.targetYear in (y1 - 5)..(y2 + 5)
                }
                if (!nearYear) return -80
            }
        }

        val qTokens = wpTokenize(query).filter { it !in wpStopWords }
        val hintTokens = wpTokenize(fullTitleHint).filter { it !in wpStopWords }
        val cTokens = wpTokenize(candTitle).toSet()
        val urlTokens = wpTokenize(candidateUrl.replace(Regex("https?://[^/]+"), "")).toSet()
        if (qTokens.isEmpty()) return -100

        val nonNumQueryTokens = qTokens.filter { !it.all(Char::isDigit) }
        val matchedNonNum = nonNumQueryTokens.filter { it in cTokens || it in urlTokens }
        if (nonNumQueryTokens.isNotEmpty() && matchedNonNum.isEmpty()) return -50
        if (nonNumQueryTokens.size >= 2 && matchedNonNum.size.toDouble() / nonNumQueryTokens.size < 0.6) {
            if (!candLow.contains(nonNumQueryTokens.joinToString(" "))) return -20
        }

        var score = matchedNonNum.size * 14
        for (t in hintTokens) {
            if (!t.all(Char::isDigit) && t in cTokens) score += 6
        }

        if (parsed.issueNum != null) {
            val num = parsed.issueNum
            if (Regex("(?:#|\\b)0*$num\\b").containsMatchIn(candLow)) score += 32
        }

        if (parsed.targetYear != null && candLow.contains(parsed.targetYear.toString())) {
            score += 12
        }

        if (candLow.contains(nonNumQueryTokens.joinToString(" "))) score += 15
        return score
    }

    private val GETCOMICS_ANCHOR_RE = Regex("""<a\b([^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
    private val GETCOMICS_HREF_RE = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val GETCOMICS_TITLE_ATTR_RE = Regex("""title\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val GETCOMICS_DLS_URL_RE = Regex(
        """^https?://(?:www\.)?getcomics\.(?:org|info)/(?:dls/|cat\.php|share/uploads/).+""",
        RegexOption.IGNORE_CASE,
    )

    fun isGetComicsDirectDownloadUrl(url: String): Boolean = GETCOMICS_DLS_URL_RE.matches(url.trim())
    private val GETCOMICS_THIRD_PARTY_RE = Regex(
        """\b(mega|mediafire|pixeldrain|terabox|userscloud|zippyshare|dropapk|ufile|gofile|1fichier|katfile|rapidgator|uploaded|turbobit|read\s*online|torrent|magnet)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val GETCOMICS_SECTION_NUM_RE = Regex(
        """(?:\b(?:vol(?:ume)?|book|part|pt)\.?\s*#?\s*|#\s*)0*(\d{1,4})(?:\s*[-–]\s*0*(\d{1,4}))?\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun isGetComicsPostUrl(url: String): Boolean {
        val low = url.trim().lowercase()
        if (!low.startsWith("https://getcomics.org/") && !low.startsWith("http://getcomics.org/") &&
            !low.startsWith("https://www.getcomics.org/") && !low.startsWith("http://www.getcomics.org/")
        ) return false
        if ("?s=" in low || "/?s=" in low || "/dls/" in low || "/cat/" in low || "/tag/" in low || "/how-to-download" in low) {
            return false
        }
        val path = low.substringAfter("getcomics.org/").trim('/')
        return path.isNotEmpty() && !path.startsWith("page/")
    }

    internal fun extractGetComicsDirectDownloadUrl(html: String, queryHint: String = ""): String? {
        if (html.isBlank()) return null
        val targetNum = extractComicVolumeNumber(queryHint)
            ?: Regex("""#\s*0*(\d{1,4})\b""").find(queryHint)?.groupValues?.getOrNull(1)?.toIntOrNull()

        var bestHref: String? = null
        var bestScore = 0

        for (m in GETCOMICS_ANCHOR_RE.findAll(html)) {
            val attrs = m.groupValues[1]
            val rawHref = GETCOMICS_HREF_RE.find(attrs)?.groupValues?.getOrNull(1)?.trim() ?: continue
            val href = rawHref.replace("&amp;", "&")
            if (!GETCOMICS_DLS_URL_RE.matches(href)) continue

            val textLabel = stripHtmlTags(m.groupValues[2])
            val titleAttr = stripHtmlTags(GETCOMICS_TITLE_ATTR_RE.find(attrs)?.groupValues?.getOrNull(1).orEmpty())
            val combinedLabel = "$textLabel $titleAttr".lowercase().trim()
            if (GETCOMICS_THIRD_PARTY_RE.containsMatchIn(combinedLabel)) continue

            var score = when {
                "download now" in combinedLabel || "main server" in combinedLabel || "direct download" in combinedLabel -> 100
                "mirror download" in combinedLabel || "mirror server" in combinedLabel || "alternative download" in combinedLabel -> 70
                else -> 30
            }

            if (targetNum != null) {
                val ctxStart = (m.range.first - 340).coerceAtLeast(0)
                val ctx = stripHtmlTags(html.substring(ctxStart, m.range.first))
                val lastMarker = GETCOMICS_SECTION_NUM_RE.findAll(ctx).lastOrNull()
                if (lastMarker != null) {
                    val a = lastMarker.groupValues[1].toIntOrNull()
                    val b = lastMarker.groupValues.getOrNull(2)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: a
                    if (a != null && b != null) {
                        score += if (targetNum in a..b) {
                            if (a == b) 60 else 45
                        } else {
                            -40
                        }
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestHref = href
            }
        }
        return bestHref
    }

    private suspend fun resolveGetComicsDirectFromPost(postUrl: String, queryHint: String): String {
        if (!isGetComicsPostUrl(postUrl)) return postUrl
        val dlsKey = "$postUrl::${queryHint.lowercase().trim()}"
        val now = System.currentTimeMillis()
        getComicsDlsCache[dlsKey]?.let { (cachedUrl, ts) ->
            if (now - ts < 15 * 60_000L) return cachedUrl
        }
        val direct = withContext(Dispatchers.IO) {
            val html = runCatching { httpGet(postUrl) }.getOrNull() ?: return@withContext null
            extractGetComicsDirectDownloadUrl(html, queryHint)
        }
        if (!direct.isNullOrBlank()) {
            getComicsDlsCache[dlsKey] = direct to now
            return direct
        }
        return postUrl
    }

    suspend fun resolveSourcePageUrl(
        source: ComicSource,
        query: String,
        preResolvedUrl: String? = null,
        yearHint: String? = null,
    ): String {
        val pageUrl = if (!preResolvedUrl.isNullOrBlank()) {
            preResolvedUrl.trim()
        } else {
            val parsed = parseSourceQuery(query, yearHint)
            val displayFallbackQuery = if (parsed.series != null && parsed.issueNum != null) {
                "${parsed.series} #${parsed.issueNum}"
            } else query
            val fallback = buildSourceUrl(source.urlTemplate, displayFallbackQuery)
            val host = when (source.id) {
                "getcomics" -> "getcomics.org"
                "comics_codes" -> "comics.codes"
                else -> return fallback
            }
            val cleanQuery = displayFallbackQuery
                .replace(Regex("\\([^)]*\\)"), " ")
                .replace("#", " ")
                .replace(Regex("[:–—]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleanQuery.isBlank()) return fallback

            val cacheKey = "${source.id}::${cleanQuery.lowercase()}::${parsed.targetYear ?: ""}"
            resolvedSourceUrlCache[cacheKey] ?: withContext(Dispatchers.IO) {
                val candidates = buildList {
                    if (parsed.targetYear != null) add("$cleanQuery ${parsed.targetYear}")
                    add(cleanQuery)
                    val words = cleanQuery.split(" ").filter { it.isNotBlank() }
                    if (words.size > 4) add(words.take(4).joinToString(" "))
                }.distinct()

                var bestUrl: String? = null
                var bestScore = 34
                for (q in candidates) {
                    val apiUrl = "https://$host/wp-json/wp/v2/search?search=${enc(q)}&per_page=8&_fields=url,title"
                    val arr = runCatching { JSONArray(httpGet(apiUrl)) }.getOrNull() ?: continue
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val u = obj.optString("url").trim()
                        val t = obj.optString("title").trim()
                        val s = scoreWpSearchCandidate(q, query, t, u, yearHint)
                        if (s > bestScore) {
                            bestScore = s
                            bestUrl = u
                        }
                    }
                    if (bestUrl != null && bestScore >= 45) break
                }
                (bestUrl ?: fallback).also { resolvedSourceUrlCache[cacheKey] = it }
            }
        }

        return if (source.id == "getcomics") {
            resolveGetComicsDirectFromPost(pageUrl, query)
        } else {
            pageUrl
        }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun httpGet(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Earth616RoadmapAndroid/1.0")
        }
        return try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode}")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private val namedHtmlEntities = mapOf(
        "quot" to "\"",
        "amp" to "&",
        "apos" to "'",
        "lt" to "<",
        "gt" to ">",
        "nbsp" to " ",
        "ndash" to "–",
        "mdash" to "—",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "hellip" to "…",
        "bull" to "•",
    )

    internal fun stripHtmlTags(raw: String): String {
        var s = raw.replace(Regex("<[^>]*>"), " ")
        s = Regex("&#x([0-9a-fA-F]+);").replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull(16) ?: return@replace ""
            if (cp == 0x23F4 || cp == 0x23F5 || cp == 0x25C4 || cp == 0x25BA) " "
            else String(Character.toChars(cp))
        }
        s = Regex("&#(\\d+);").replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull() ?: return@replace ""
            if (cp == 0x23F4 || cp == 0x23F5 || cp == 0x25C4 || cp == 0x25BA) " "
            else String(Character.toChars(cp))
        }
        s = Regex("&([a-zA-Z]+);").replace(s) { m ->
            namedHtmlEntities[m.groupValues[1].lowercase()] ?: " "
        }
        return s
            .replace('\u00A0', ' ')
            .replace(Regex("[\u23F4\u23F5\u25C4\u25BA◄►◀▶]"), " ")
            .replace(Regex("\\(\\s*See chronology\\s*\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\(\\s+"), "(")
            .replace(Regex("\\s+\\)"), ")")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("\\s+([,.;:])"), "$1")
            .trim()
    }

    private fun toFullQualityCoverUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return trimmed
            .replace(Regex("""/scale-to-width-down/\d+"""), "")
            .replace(Regex("""/window-crop/[^?]+"""), "")
            .replace(Regex("""/smart/width/\d+/height/\d+"""), "")
    }

    fun fandomHostForPublisher(publisherId: String?, titleHint: String = ""): Pair<String, String>? {
        val low = titleHint.lowercase()
        return when (publisherId) {
            "marvel" -> "marvel.fandom.com" to "Marvel DB"
            "dc" -> "dc.fandom.com" to "DC DB"
            "image" -> "imagecomics.fandom.com" to "Image Wiki"
            "dark_horse" -> {
                if ("hellboy" in low || "b.p.r.d" in low || "bprd" in low) "hellboy.fandom.com" to "Hellboy Wiki"
                else "darkhorse.fandom.com" to "Dark Horse Wiki"
            }
            "idw" -> {
                if ("tmnt" in low || "turtle" in low || "ronin" in low) "turtlepedia.fandom.com" to "TMNT Wiki"
                else null
            }
            else -> null
        }
    }

    fun inferPublisherFromUrl(url: String?): String? {
        val low = url?.lowercase().orEmpty()
        return when {
            "dc.fandom.com" in low -> "dc"
            "marvel.fandom.com" in low -> "marvel"
            "imagecomics.fandom.com" in low -> "image"
            "darkhorse.fandom.com" in low || "hellboy.fandom.com" in low -> "dark_horse"
            "turtlepedia.fandom.com" in low -> "idw"
            else -> null
        }
    }

    private fun fetchBatchOfficialCovers(titles: List<String>): Map<String, String> {
        val result = mutableMapOf<String, String>()
        titles.distinct().chunked(40).forEach { titleChunk ->
            try {
                val fileTitles = titleChunk.joinToString("|") { "File:${it.replace(' ', '_')}.jpg" }
                val imgApiUrl = "https://marvel.fandom.com/api.php?action=query&titles=${enc(fileTitles)}&prop=imageinfo&iiprop=url&format=json"
                val imgRoot = JSONObject(httpGet(imgApiUrl))
                val imgQuery = imgRoot.optJSONObject("query") ?: return@forEach
                val normRev = mutableMapOf<String, String>()
                imgQuery.optJSONArray("normalized")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val n = arr.getJSONObject(i)
                        normRev[n.optString("to")] = n.optString("from")
                    }
                }
                imgQuery.optJSONObject("pages")?.let { pages ->
                    val keys = pages.keys()
                    while (keys.hasNext()) {
                        val p = pages.getJSONObject(keys.next())
                        val infoArr = p.optJSONArray("imageinfo") ?: continue
                        if (infoArr.length() == 0) continue
                        val info = infoArr.getJSONObject(0)
                        val fullUrl = toFullQualityCoverUrl(
                            info.optString("url").takeIf { it.isNotBlank() }
                                ?: info.optString("thumburl").takeIf { it.isNotBlank() },
                        ) ?: continue
                        val normTitle = p.optString("title")
                        val cleanTitle = normTitle.removePrefix("File:").removeSuffix(".jpg").replace('_', ' ')
                        result[cleanTitle] = fullUrl
                        normRev[normTitle]?.let { orig ->
                            val origClean = orig.removePrefix("File:").removeSuffix(".jpg").replace('_', ' ')
                            result[origClean] = fullUrl
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    fun extractWikiTitle(titleOrUrl: String): String {
        val trimmed = titleOrUrl.trim()
        val idx = trimmed.indexOf("/wiki/")
        val rawTitle = if (idx >= 0) trimmed.substring(idx + 6).substringBefore('#').substringBefore('?') else trimmed
        return runCatching { URLDecoder.decode(rawTitle, "UTF-8") }.getOrDefault(rawTitle).replace('_', ' ').trim()
    }

    private fun extractInfoboxValue(html: String, dataSource: String): String? {
        val escaped = Regex.escape(dataSource)
        val regex = Regex(
            """data-source="$escaped"[^>]*>.*?class="pi-data-value[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val match = regex.find(html) ?: return null
        val text = stripHtmlTags(match.groupValues[1])
            .replace(Regex("\\[\\d+\\]"), "")
            .trim()
        return text.takeIf { it.isNotBlank() && it != "—" && it != "-" }
    }

    private fun extractNavIssue(html: String, dataSource: String): Pair<String, String>? {
        val escaped = Regex.escape(dataSource)
        val regex = Regex(
            """<td[^>]*data-source="$escaped"[^>]*>(.*?)</td>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val match = regex.find(html) ?: return null
        val cell = match.groupValues[1]
        val linkRegex = Regex("""<a[^>]*href="/wiki/([^"#?]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        val link = linkRegex.find(cell) ?: return null
        val target = runCatching { URLDecoder.decode(link.groupValues[1], "UTF-8") }
            .getOrDefault(link.groupValues[1])
            .replace('_', ' ')
            .trim()
        val label = stripHtmlTags(link.groupValues[2]).ifBlank { target }
        return target.takeIf { it.isNotBlank() }?.let { it to label }
    }

    private fun extractCoverFromInfobox(html: String): String? {
        val figRegex = Regex(
            """data-source="Image1"[^>]*>(.*?)</figure>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val fig = figRegex.find(html)?.groupValues?.get(1) ?: return null
        val hrefMatch = Regex("""<a[^>]*href="(https://static\.wikia\.nocookie\.net/[^"]+)" """.trim(), RegexOption.IGNORE_CASE).find(fig)
        val rawUrl = hrefMatch?.groupValues?.get(1)
            ?: Regex("""data-src="(https://static\.wikia\.nocookie\.net/[^"]+)" """.trim(), RegexOption.IGNORE_CASE).find(fig)?.groupValues?.get(1)
            ?: Regex("""src="(https://static\.wikia\.nocookie\.net/[^"]+)" """.trim(), RegexOption.IGNORE_CASE).find(fig)?.groupValues?.get(1)
            ?: return null
        return toFullQualityCoverUrl(rawUrl)
    }

    private fun extractInfoboxByLabel(html: String, labelText: String): String? {
        val escaped = Regex.escape(labelText)
        val regex = Regex(
            """<h3[^>]*class="[^"]*pi-data-label[^"]*"[^>]*>\s*$escaped\s*</h3>\s*<div[^>]*class="[^"]*pi-data-value[^"]*"[^>]*>(.*?)</div>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        val match = regex.find(html) ?: return null
        val text = stripHtmlTags(match.groupValues[1])
            .replace(Regex("\\[\\d+\\]"), "")
            .trim()
        return text.takeIf { it.isNotBlank() && it != "—" && it != "-" }
    }

    private data class HtmlSection(val heading: String, val body: String)

    private fun cleanBoilerplateHtml(html: String): String = html
        .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<style\b[^>]*>.*?</style>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<aside\b[^>]*class="[^"]*portable-infobox[^"]*"[^>]*>.*?</aside>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<div\b[^>]*(?:id="toc"|class="[^"]*\btoc\b[^"]*")[^>]*>.*?</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
        .replace(Regex("""<table\b[^>]*class="[^"]*(?:mbox|ambox|notice|messagebox)[^"]*"[^>]*>.*?</table>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")

    private fun splitH2Sections(html: String): List<HtmlSection> {
        val cleaned = cleanBoilerplateHtml(html)
        val h2Regex = Regex("""<h2\b[^>]*>(.*?)</h2>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val matches = h2Regex.findAll(cleaned).toList()
        if (matches.isEmpty()) return emptyList()
        return matches.mapIndexed { idx, m ->
            val heading = stripHtmlTags(m.groupValues[1])
                .replace(Regex("""\s*\[edit\]\s*""", RegexOption.IGNORE_CASE), "")
                .trim()
            val bodyStart = m.range.last + 1
            val bodyEnd = if (idx + 1 < matches.size) matches[idx + 1].range.first else cleaned.length
            HtmlSection(heading = heading, body = cleaned.substring(bodyStart, bodyEnd))
        }
    }

    private val synopsisHeadingRegex = Regex(
        """^(?:Synopsis(?:\s+for\s+["“]?(.+?)["”]?)?|Solicit\s+Synopsis|Solicit|Plot(?:\s+Summary)?|Storyline|Premise|Summary)$""",
        RegexOption.IGNORE_CASE,
    )
    private val boilerplateParagraphRegex = Regex(
        """(?:this section (?:is empty|needs)|is a stub|help improve this|expand this section|add a synopsis|no synopsis yet)""",
        RegexOption.IGNORE_CASE,
    )

    private fun extractSynopsis(html: String): String {
        val sections = splitH2Sections(html)
        val matching = sections.mapNotNull { sec ->
            val m = synopsisHeadingRegex.matchEntire(sec.heading) ?: return@mapNotNull null
            sec to m.groupValues[1].trim()
        }
        val blocks = mutableListOf<String>()
        val blockRegex = Regex("""<(h3|h4|p)\b[^>]*>(.*?)</\1>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val multiStory = matching.size > 1
        for ((sec, storyTitle) in matching) {
            val secBlocks = mutableListOf<String>()
            for (m in blockRegex.findAll(sec.body)) {
                val tag = m.groupValues[1].lowercase()
                val clean = stripHtmlTags(m.groupValues[2])
                    .replace(Regex("""\[\d+\]"""), "")
                    .replace(Regex("""\s*\[edit\]\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (clean.isBlank() || clean.endsWith(":")) continue
                if (boilerplateParagraphRegex.containsMatchIn(clean)) continue
                if (tag == "h3" || tag == "h4") {
                    secBlocks.add("— $clean —")
                } else if (clean.length > 24) {
                    secBlocks.add(clean)
                }
            }
            if (secBlocks.any { !it.startsWith("— ") }) {
                if (multiStory && storyTitle.isNotBlank()) {
                    blocks.add("— $storyTitle —")
                }
                blocks.addAll(secBlocks)
            }
        }
        val joined = blocks.joinToString("\n\n")
        if (joined.isNotBlank()) {
            return if (joined.length > 6000) joined.take(6000).trimEnd() + "..." else joined
        }
        return extractInfoboxValue(html, "Synopsis")?.takeIf { it.length > 24 } ?: ""
    }

    private val appearancesHeadingRegex = Regex(
        """^(?:Appearing(?:\s+in\b.*)?|Characters|Main\s+Characters|Cast|Residents)$""",
        RegexOption.IGNORE_CASE,
    )
    private val charSubheadIncludeRegex = Regex(
        """\b(?:featured|supporting|antagonist|villain|other\s+character|minor\s+character|main\s+character|characters?|cast|hero(?:es)?|allies|enemies|residents)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val charSubheadExcludeRegex = Regex(
        """\b(?:races?\s+and\s+species|species|realit(?:y|ies)|locations?|items?|vehicles?|objects?|places?|events?|organizations?|weapons?|technology|equipment)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val noiseListItemRegex = Regex("""^(?:none|n/a|unknown|various|none given|\?)$""", RegexOption.IGNORE_CASE)

    private fun cleanLiText(rawLiHtml: String): String {
        // Flatten nested <ul> items into "(sub1, sub2)" instead of discarding them
        val nestedRe = Regex("""<ul\b[^>]*>(.*?)</ul>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val subItems = mutableListOf<String>()
        val mainHtml = nestedRe.replace(rawLiHtml) { m ->
            val subLiRe = Regex("""<li\b[^>]*>(.*?)</li>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            for (sm in subLiRe.findAll(m.groupValues[1])) {
                val st = stripHtmlTags(sm.groupValues[1]).replace(Regex("""\[\d+\]"""), "").trim()
                if (st.length > 1) subItems.add(st)
            }
            " "
        }
        val mainText = stripHtmlTags(mainHtml)
            .replace(Regex("""\[\d+\]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (subItems.isEmpty()) return mainText
        val joinedSubs = subItems.joinToString("; ")
        return when {
            mainText.isBlank() -> joinedSubs
            mainText.endsWith(":") -> "$mainText $joinedSubs"
            else -> "$mainText — $joinedSubs"
        }
    }

    private fun extractTopLevelListItems(containerHtml: String): List<String> {
        // Match <li> elements handling one level of nested <ul> cleanly
        val out = mutableListOf<String>()
        var idx = 0
        val lower = containerHtml.lowercase()
        while (idx < containerHtml.length) {
            val openIdx = lower.indexOf("<li", idx)
            if (openIdx < 0) break
            val openEnd = containerHtml.indexOf('>', openIdx)
            if (openEnd < 0) break
            var depth = 1
            var scan = openEnd + 1
            var closeIdx = -1
            while (scan < containerHtml.length && depth > 0) {
                val nextOpen = lower.indexOf("<li", scan)
                val nextClose = lower.indexOf("</li>", scan)
                if (nextClose < 0) break
                if (nextOpen in 0 until nextClose) {
                    depth++
                    scan = nextOpen + 3
                } else {
                    depth--
                    if (depth == 0) closeIdx = nextClose
                    scan = nextClose + 5
                }
            }
            if (closeIdx < 0) break
            val inner = containerHtml.substring(openEnd + 1, closeIdx)
            val clean = cleanLiText(inner)
            if (clean.length > 1 && !noiseListItemRegex.matches(clean)) {
                out.add(clean)
            }
            idx = closeIdx + 5
        }
        return out
    }

    private fun extractAppearances(html: String, limit: Int): List<String> {
        val sections = splitH2Sections(html).filter { appearancesHeadingRegex.matches(it.heading) }
        if (sections.isEmpty()) return emptyList()
        val items = LinkedHashSet<String>()
        val openTagRe = Regex("""<(p|h3|h4|ul|ol)\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (sec in sections) {
            var includeGroup = true
            var cursor = 0
            val body = sec.body
            val lower = body.lowercase()
            while (cursor < body.length) {
                val m = openTagRe.find(body, cursor) ?: break
                val tag = m.groupValues[1].lowercase()
                val contentStart = m.range.last + 1
                if (tag == "p" || tag == "h3" || tag == "h4") {
                    val closeTag = "</$tag>"
                    val closeIdx = lower.indexOf(closeTag, contentStart)
                    if (closeIdx < 0) { cursor = contentStart; continue }
                    val label = stripHtmlTags(body.substring(contentStart, closeIdx)).trim()
                    if (label.isNotBlank()) {
                        if (charSubheadExcludeRegex.containsMatchIn(label)) includeGroup = false
                        else if (charSubheadIncludeRegex.containsMatchIn(label)) includeGroup = true
                    }
                    cursor = closeIdx + closeTag.length
                } else {
                    val openStr = "<$tag"
                    val closeStr = "</$tag>"
                    var depth = 1
                    var scan = contentStart
                    var closeIdx = -1
                    while (scan < body.length && depth > 0) {
                        val nextOpen = lower.indexOf(openStr, scan)
                        val nextClose = lower.indexOf(closeStr, scan)
                        if (nextClose < 0) break
                        if (nextOpen in 0 until nextClose) {
                            depth++
                            scan = nextOpen + openStr.length
                        } else {
                            depth--
                            if (depth == 0) closeIdx = nextClose
                            scan = nextClose + closeStr.length
                        }
                    }
                    if (closeIdx < 0) { cursor = contentStart; continue }
                    if (includeGroup) {
                        val inner = body.substring(contentStart, closeIdx)
                        for (li in extractTopLevelListItems(inner)) {
                            items.add(li)
                            if (items.size >= limit) return items.toList()
                        }
                    }
                    cursor = closeIdx + closeStr.length
                }
            }
        }
        return items.toList()
    }

    private fun extractListSection(html: String, headingRegex: Regex, limit: Int): List<String> {
        val sections = splitH2Sections(html).filter { headingRegex.matches(it.heading) }
        if (sections.isEmpty()) return emptyList()
        val items = LinkedHashSet<String>()
        for (sec in sections) {
            for (li in extractTopLevelListItems(sec.body)) {
                if (!boilerplateParagraphRegex.containsMatchIn(li)) {
                    items.add(li)
                    if (items.size >= limit) return items.toList()
                }
            }
            if (items.isEmpty()) {
                val pRegex = Regex("""<p\b[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                for (m in pRegex.findAll(sec.body)) {
                    val clean = stripHtmlTags(m.groupValues[1]).replace(Regex("""\[\d+\]"""), "").trim()
                    if (clean.length > 10 && !boilerplateParagraphRegex.containsMatchIn(clean)) {
                        items.add(clean)
                        if (items.size >= limit) return items.toList()
                    }
                }
            }
        }
        return items.toList()
    }

    internal fun parseFandomHtmlDetail(
        host: String,
        sourceLabel: String,
        resolvedTitle: String,
        html: String,
        fallbackUrl: String? = null,
    ): IssueDetail {
        val prev = extractNavIssue(html, "PreviousIssue")
        val next = extractNavIssue(html, "NextIssue")
        val canonicalUrl = fallbackUrl
            ?: "https://$host/wiki/${enc(resolvedTitle.replace(' ', '_')).replace("%2F", "/")}"

        val notesHeadingRegex = Regex("""^(?:Notes|Continuity\s+Notes|Publication\s+Notes|Chronology\s+Notes)$""", RegexOption.IGNORE_CASE)
        val triviaHeadingRegex = Regex("""^Trivia$""", RegexOption.IGNORE_CASE)
        val parsedSynopsis = extractSynopsis(html)

        return IssueDetail(
            title = resolvedTitle,
            coverUrl = extractCoverFromInfobox(html),
            releaseDate = extractInfoboxValue(html, "ReleaseDate") ?: extractInfoboxByLabel(html, "Release Date"),
            coverDate = extractInfoboxByLabel(html, "Cover Date") ?: extractInfoboxValue(html, "CoverDate"),
            writers = extractInfoboxValue(html, "Writers1") ?: extractInfoboxByLabel(html, "Writer(s)"),
            pencilers = extractInfoboxValue(html, "Pencilers1") ?: extractInfoboxByLabel(html, "Penciler(s)"),
            inkers = extractInfoboxValue(html, "Inkers1") ?: extractInfoboxByLabel(html, "Inker(s)"),
            colorists = extractInfoboxValue(html, "Colorists1") ?: extractInfoboxByLabel(html, "Colorist(s)"),
            letterers = extractInfoboxValue(html, "Letterers1") ?: extractInfoboxByLabel(html, "Letterer(s)"),
            editors = extractInfoboxValue(html, "Editors1") ?: extractInfoboxValue(html, "Editor-in-Chief"),
            coverArtists = extractInfoboxValue(html, "CoverArtists1") ?: extractInfoboxByLabel(html, "Cover Artist(s)"),
            synopsis = parsedSynopsis,
            appearances = extractAppearances(html, 35),
            notes = extractListSection(html, notesHeadingRegex, 15),
            trivia = extractListSection(html, triviaHeadingRegex, 12),
            previousIssueTitle = prev?.first,
            previousIssueLabel = prev?.second,
            nextIssueTitle = next?.first,
            nextIssueLabel = next?.second,
            url = canonicalUrl,
            sourceLabel = sourceLabel,
        )
    }

    private fun parseFandomDbPage(host: String, sourceLabel: String, pageTitle: String, fallbackUrl: String?): IssueDetail? {
        val apiUrl = "https://$host/api.php?action=parse&page=${enc(pageTitle.replace(' ', '_'))}&prop=text|displaytitle&redirects=1&format=json"
        val root = JSONObject(httpGet(apiUrl))
        val parseObj = root.optJSONObject("parse") ?: return null
        val resolvedTitle = parseObj.optString("title", pageTitle)
        val html = parseObj.optJSONObject("text")?.optString("*") ?: return null
        return parseFandomHtmlDetail(host, sourceLabel, resolvedTitle, html, fallbackUrl)
    }

    suspend fun fetchIssueDetail(
        pageTitleOrUrl: String,
        fallbackUrl: String? = null,
        publisherId: String? = null,
    ): IssueDetail? = withContext(Dispatchers.IO) {
        val pageTitle = extractWikiTitle(pageTitleOrUrl)
        if (pageTitle.isBlank()) return@withContext null
        val effectivePub = publisherId ?: inferPublisherFromUrl(pageTitleOrUrl) ?: inferPublisherFromUrl(fallbackUrl) ?: "marvel"
        val cacheKey = "$effectivePub::$pageTitle"
        issueDetailCache[cacheKey]?.let { return@withContext it }

        val cleanedQuery = pageTitle.replace(Regex("""\bVol\s+\d+\b""", RegexOption.IGNORE_CASE), "").replace(Regex("""\s{2,}"""), " ").trim()
        val hostPair = fandomHostForPublisher(effectivePub, pageTitle)

        if (hostPair != null) {
            val (host, sourceLabel) = hostPair
            // 1. Direct publisher DB parse
            val direct = runCatching { parseFandomDbPage(host, sourceLabel, pageTitle, fallbackUrl) }.getOrNull()
            if (direct != null) {
                val withSyn = if (direct.synopsis.isBlank()) {
                    val wikiPlot = runCatching { fetchWikipediaPlotSection(cleanedQuery) }.getOrNull()
                    direct.copy(synopsis = wikiPlot ?: "No synopsis published yet for this entry.")
                } else direct
                val enriched = if (withSyn.coverUrl.isNullOrBlank()) {
                    withSyn.copy(coverUrl = fetchFallbackCover(withSyn.title))
                } else {
                    withSyn
                }
                issueDetailCache[cacheKey] = enriched
                issueDetailCache["$effectivePub::${enriched.title}"] = enriched
                return@withContext enriched
            }

            // 2. Smart search on that publisher's wiki only
            val searchCandidates = listOfNotNull(
                "$cleanedQuery Vol 1 1".takeIf { !pageTitle.contains("Vol", ignoreCase = true) },
                "$cleanedQuery Vol 1".takeIf { pageTitle.contains("Vol", ignoreCase = true) && !pageTitle.contains("Vol 1", ignoreCase = true) },
                cleanedQuery,
            ).distinct()

            for (q in searchCandidates) {
                if (q == pageTitle) continue
                val hits = runCatching { searchFandomWiki(host, sourceLabel, q, enrichOfficialCovers = host == "marvel.fandom.com", publisherId = effectivePub) }
                    .getOrDefault(emptyList())
                val bestHit = hits.firstOrNull { !it.title.contains("(disambiguation)", ignoreCase = true) }
                if (bestHit != null) {
                    val parsed = runCatching { parseFandomDbPage(host, sourceLabel, bestHit.title, bestHit.url) }.getOrNull()
                    if (parsed != null) {
                        val withSyn = if (parsed.synopsis.isBlank()) {
                            val wikiPlot = runCatching { fetchWikipediaPlotSection(cleanedQuery) }.getOrNull()
                            parsed.copy(synopsis = wikiPlot ?: "No synopsis published yet for this entry.")
                        } else parsed
                        val enriched = if (withSyn.coverUrl.isNullOrBlank()) {
                            withSyn.copy(coverUrl = fetchFallbackCover(withSyn.title))
                        } else {
                            withSyn
                        }
                        issueDetailCache[cacheKey] = enriched
                        issueDetailCache["$effectivePub::${enriched.title}"] = enriched
                        return@withContext enriched
                    }
                }
            }
        }

        // 3. Wikipedia fallback with real Plot/Synopsis section
        val wikiEntry = runCatching { fetchWikiEntry(cleanedQuery) }.getOrNull()
            ?: runCatching { searchWikipedia(cleanedQuery).firstOrNull() }.getOrNull()?.let { hit ->
                runCatching { fetchWikiEntry(hit.title) }.getOrNull()
                    ?: WikiDetail(title = hit.title, thumb = hit.thumb, extract = hit.extract, fullUrl = hit.url)
            }

        if (wikiEntry != null) {
            val cover = wikiEntry.thumb ?: fetchFallbackCover(cleanedQuery)
            val wikiDetail = IssueDetail(
                title = wikiEntry.title,
                coverUrl = cover,
                releaseDate = "Wikipedia",
                coverDate = null,
                writers = null,
                pencilers = null,
                inkers = null,
                colorists = null,
                letterers = null,
                editors = null,
                coverArtists = null,
                synopsis = wikiEntry.extract.ifBlank { "No summary available on Wikipedia." },
                appearances = emptyList(),
                notes = emptyList(),
                trivia = emptyList(),
                previousIssueTitle = null,
                previousIssueLabel = null,
                nextIssueTitle = null,
                nextIssueLabel = null,
                url = wikiEntry.fullUrl,
                sourceLabel = "Wikipedia",
            )
            issueDetailCache[cacheKey] = wikiDetail
            return@withContext wikiDetail
        }

        null
    }

    private fun resolveVolumePrefix(
        host: String,
        series: String,
        yearHint: String?,
        isAnnual: Boolean,
    ): String {
        val cacheKey = "$host|${series.lowercase()}|${yearHint.orEmpty()}|$isAnnual"
        volumePrefixCache[cacheKey]?.let { return it }

        val yearNum = yearHint?.toIntOrNull()
        // Classic Silver/Bronze/Copper series (or unspecified years) overwhelmingly belong to Vol 1
        if (yearNum == null || yearNum < 1996) {
            val vol1 = "$series Vol 1"
            volumePrefixCache[cacheKey] = vol1
            return vol1
        }

        val query = "$series $yearHint Vol"
        val url = "https://$host/api.php?action=query&list=search&srsearch=${enc(query)}&srnamespace=0&srlimit=8&format=json"
        var resolved = "$series Vol 1"
        try {
            val root = JSONObject(httpGet(url))
            val arr = root.optJSONObject("query")?.optJSONArray("search")
            if (arr != null) {
                val volRegex = Regex("""^(.+?\bVol\s+\d+)\b""", RegexOption.IGNORE_CASE)
                val targetNorm = normalizeSearch(series)
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val t = item.optString("title")
                    val snippet = item.optString("snippet")
                    val m = volRegex.find(t) ?: continue
                    val prefix = m.groupValues[1]
                    val prefixBase = normalizeSearch(prefix.substringBefore("Vol"))
                    if ((prefixBase.contains(targetNorm) || targetNorm.contains(prefixBase)) &&
                        (t.contains(yearHint) || snippet.contains(yearHint))
                    ) {
                        resolved = prefix
                        break
                    }
                }
            }
        } catch (_: Exception) {
        }
        volumePrefixCache[cacheKey] = resolved
        return resolved
    }

    suspend fun resolveMilestoneIssues(
        parsedIssues: List<ParsedIssue>,
        offset: Int = 0,
        limit: Int = 18,
        publisherId: String = "marvel",
    ): List<ResolvedIssue> = withContext(Dispatchers.IO) {
        val slice = parsedIssues.drop(offset).take(limit)
        if (slice.isEmpty()) return@withContext emptyList()
        val host = fandomHostForPublisher(publisherId, slice.firstOrNull()?.series.orEmpty())?.first
            ?: "marvel.fandom.com"

        val groups = slice.groupBy { Triple(it.series, it.yearHint, it.isAnnual) }
        val prefixMap = mutableMapOf<Triple<String, String?, Boolean>, String>()
        for (key in groups.keys) {
            prefixMap[key] = resolveVolumePrefix(host, key.first, key.second, key.third)
        }

        val candidates = slice.map { issue ->
            val prefix = prefixMap[Triple(issue.series, issue.yearHint, issue.isAnnual)] ?: "${issue.series} Vol 1"
            issue to "$prefix ${issue.number}"
        }

        val thumbMap = mutableMapOf<String, String?>()
        val urlMap = mutableMapOf<String, String>()
        val resolvedTitleMap = mutableMapOf<String, String>()

        // MediaWiki allows up to 50 titles per query
        candidates.map { it.second }.distinct().chunked(40).forEach { chunk ->
            try {
                val titlesParam = chunk.joinToString("|")
                val apiUrl = "https://$host/api.php?action=query&titles=${enc(titlesParam)}&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&redirects=1&format=json"
                val root = JSONObject(httpGet(apiUrl))
                val queryObj = root.optJSONObject("query") ?: return@forEach

                val redirects = mutableMapOf<String, String>()
                queryObj.optJSONArray("redirects")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val r = arr.getJSONObject(i)
                        redirects[r.optString("from")] = r.optString("to")
                    }
                }
                val normalized = mutableMapOf<String, String>()
                queryObj.optJSONArray("normalized")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val n = arr.getJSONObject(i)
                        normalized[n.optString("from")] = n.optString("to")
                    }
                }

                val pagesByTitle = mutableMapOf<String, JSONObject>()
                queryObj.optJSONObject("pages")?.let { pages ->
                    val keys = pages.keys()
                    while (keys.hasNext()) {
                        val p = pages.getJSONObject(keys.next())
                        if (!p.has("missing")) {
                            pagesByTitle[p.optString("title")] = p
                        }
                    }
                }

                for (cand in chunk) {
                    val step1 = normalized[cand] ?: cand
                    val finalTitle = redirects[step1] ?: step1
                    val page = pagesByTitle[finalTitle]
                    if (page != null) {
                        resolvedTitleMap[cand] = page.optString("title", finalTitle)
                        val rawThumb = page.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
                            ?: page.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
                        thumbMap[cand] = toFullQualityCoverUrl(rawThumb)
                        urlMap[cand] = page.optString("fullurl").takeIf { it.isNotBlank() }
                            ?: "https://$host/wiki/${enc(finalTitle.replace(' ', '_'))}"
                    }
                }
            } catch (_: Exception) {
            }
        }

        val resolvedTitles = candidates.map { (_, cand) -> resolvedTitleMap[cand] ?: cand }.distinct()
        val officialCoverMap = if (host == "marvel.fandom.com") fetchBatchOfficialCovers(resolvedTitles) else emptyMap()

        candidates.map { (issue, cand) ->
            val wikiTitle = resolvedTitleMap[cand] ?: cand
            val officialCover = officialCoverMap[wikiTitle] ?: officialCoverMap[cand]
            ResolvedIssue(
                displayLabel = issue.label,
                wikiTitle = wikiTitle,
                thumb = officialCover ?: thumbMap[cand],
                url = urlMap[cand] ?: "https://$host/wiki/${enc(wikiTitle.replace(' ', '_'))}",
            )
        }
    }

    private fun releaseCategoriesForPublisher(publisherId: String, year: Int, monthName: String): Pair<String, List<String>>? =
        when (publisherId) {
            "marvel" -> "marvel.fandom.com" to listOf("Category:${year},_${monthName}_Cover_Date")
            "dc" -> "dc.fandom.com" to listOf("Category:${year},_${monthName}", "Category:${year},_${monthName}_(Publication)")
            "image" -> "imagecomics.fandom.com" to listOf("Category:${year},_${monthName}_Cover_Date", "Category:${year},_${monthName}")
            "dark_horse" -> "darkhorse.fandom.com" to listOf("Category:${year},_${monthName}")
            else -> null
        }

    private fun fetchPublisherMonthReleases(
        publisherId: String,
        year: Int,
        monthName: String,
        limit: Int,
        continueToken: String? = null,
    ): Pair<List<ReleaseItem>, String?> {
        val spec = releaseCategoriesForPublisher(publisherId, year, monthName) ?: return emptyList<ReleaseItem>() to null
        val (host, categories) = spec
        for (category in categories) {
            val baseUrl = buildString {
                append("https://$host/api.php?action=query&generator=categorymembers")
                append("&gcmtitle=").append(enc(category))
                append("&gcmnamespace=0&gcmlimit=").append(limit)
                append("&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&format=json")
                if (!continueToken.isNullOrBlank()) {
                    append("&gcmcontinue=").append(enc(continueToken))
                }
            }
            val root = runCatching { JSONObject(httpGet(baseUrl)) }.getOrNull() ?: continue
            val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: continue
            val rawItems = mutableListOf<ReleaseItem>()
            val keys = pagesObj.keys()
            while (keys.hasNext()) {
                val p = pagesObj.getJSONObject(keys.next())
                val title = p.optString("title")
                if (title.isBlank()) continue
                val rawThumb = p.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
                    ?: p.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
                val url = p.optString("fullurl").takeIf { it.isNotBlank() }
                    ?: "https://$host/wiki/${enc(title.replace(" ", "_"))}"
                rawItems.add(
                    ReleaseItem(
                        title = title,
                        thumb = toFullQualityCoverUrl(rawThumb),
                        url = url,
                        publisherId = publisherId,
                    ),
                )
            }
            if (rawItems.isEmpty()) continue
            val officialCovers = if (host == "marvel.fandom.com") fetchBatchOfficialCovers(rawItems.map { it.title }) else emptyMap()
            val items = rawItems
                .map { rel -> rel.copy(thumb = officialCovers[rel.title] ?: rel.thumb) }
                .sortedBy { it.title }
            val nextContinue = root.optJSONObject("continue")?.optString("gcmcontinue")?.takeIf { it.isNotBlank() }
            return items to nextContinue
        }
        return emptyList<ReleaseItem>() to null
    }

    suspend fun fetchMonthlyReleases(
        year: Int,
        monthIndex: Int,
        continueToken: String? = null,
        favoritePublishers: Set<String> = setOf("marvel"),
    ): Pair<List<ReleaseItem>, String?> = withContext(Dispatchers.IO) {
        val monthName = MONTHS[monthIndex.coerceIn(0, 11)]
        val pubs = favoritePublishers.ifEmpty { setOf("marvel") }.filter { releaseCategoriesForPublisher(it, year, monthName) != null }
        val activePubs = pubs.ifEmpty { listOf("marvel") }
        if (activePubs.size == 1) {
            return@withContext fetchPublisherMonthReleases(activePubs.first(), year, monthName, 24, continueToken)
        }
        val perPubLimit = (24 / activePubs.size).coerceAtLeast(8)
        val perPubLists = activePubs.map { pub ->
            fetchPublisherMonthReleases(pub, year, monthName, perPubLimit, null).first
        }
        val interleaved = mutableListOf<ReleaseItem>()
        val maxLen = perPubLists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            perPubLists.forEach { list ->
                if (i < list.size) interleaved.add(list[i])
            }
        }
        interleaved to null
    }

    private val suggestionNoiseRegex = Regex(
        "\\b(TPB|HC|Omnibus|Compendium|Epic Collection|Variant|Facsimile|Annual)\\b",
        RegexOption.IGNORE_CASE,
    )

    private fun cleanSeriesTitle(raw: String): String? {
        if (suggestionNoiseRegex.containsMatchIn(raw)) return null
        val cleaned = raw
            .replace(Regex("\\s+Vol\\s+\\d+.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+#\\d+.*$"), "")
            .replace(Regex("\\s*\\([^)]*\\)"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.takeIf { it.length >= 3 }
    }

    internal fun extractSeriesSuggestions(titles: List<String>, maxCount: Int = 8): List<String> {
        val seen = HashSet<String>()
        val result = mutableListOf<String>()
        for (raw in titles) {
            val cleaned = cleanSeriesTitle(raw) ?: continue
            val key = cleaned.lowercase()
            if (seen.add(key)) {
                result.add(cleaned)
                if (result.size >= maxCount) break
            }
        }
        return result
    }

    internal fun rankSeriesSuggestions(titles: List<String>, maxCount: Int = 8): List<String> {
        val counts = LinkedHashMap<String, Int>()
        val display = HashMap<String, String>()
        for (raw in titles) {
            val cleaned = cleanSeriesTitle(raw) ?: continue
            val key = cleaned.lowercase()
            display.putIfAbsent(key, cleaned)
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts.entries
            .sortedByDescending { it.value }
            .take(maxCount)
            .map { display.getValue(it.key) }
    }

    fun dynamicFallbackSuggestions(favoritePublishers: Set<String>, maxCount: Int = 8): List<String> {
        val pubs = favoritePublishers.ifEmpty { setOf("marvel", "dc") }
        val fromFeatured = CatalogRegistry.featuredRuns
            .filter { it.publisherId in pubs }
            .map { it.title.substringBefore("(").trim() }
        val fromGuides = CatalogRegistry.guides
            .filter { it.publisherId in pubs }
            .flatMap { g -> g.catalog.roadmap.take(4).map { it.title.substringBefore("(").trim() } }
        return (fromFeatured + fromGuides)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(maxCount)
    }

    suspend fun fetchSuggestedQueries(
        maxCount: Int = 8,
        favoritePublishers: Set<String> = setOf("marvel", "dc"),
    ): List<String> = withContext(Dispatchers.IO) {
        val cal = java.util.Calendar.getInstance()
        val curYear = cal.get(java.util.Calendar.YEAR)
        val curMonth = cal.get(java.util.Calendar.MONTH)
        val prevYear = if (curMonth == 0) curYear - 1 else curYear
        val prevMonth = if (curMonth == 0) 11 else curMonth - 1

        fun queryRecentCategory(pub: String, y: Int, m: Int, limit: Int): List<String> {
            val monthName = MONTHS[m.coerceIn(0, 11)]
            val spec = releaseCategoriesForPublisher(pub, y, monthName) ?: return emptyList()
            val (host, categories) = spec
            for (cat in categories) {
                val url = "https://$host/api.php?action=query&list=categorymembers&cmtitle=${enc(cat)}&cmnamespace=0&cmsort=timestamp&cmdir=desc&cmlimit=$limit&format=json"
                val found = runCatching {
                    val root = JSONObject(httpGet(url))
                    val arr = root.optJSONObject("query")?.optJSONArray("categorymembers") ?: return@runCatching emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val t = arr.optJSONObject(i)?.optString("title").orEmpty()
                            if (t.isNotBlank()) add(t)
                        }
                    }
                }.getOrDefault(emptyList())
                if (found.isNotEmpty()) return found
            }
            return emptyList()
        }

        val pubs = favoritePublishers.ifEmpty { setOf("marvel", "dc") }.toList()
        val perPubRanked = pubs.map { pub ->
            val raw = (queryRecentCategory(pub, curYear, curMonth, 24) + queryRecentCategory(pub, prevYear, prevMonth, 16))
            val ranked = rankSeriesSuggestions(raw, 4)
            (ranked + dynamicFallbackSuggestions(setOf(pub), 4)).distinct()
        }
        val blended = mutableListOf<String>()
        val seen = HashSet<String>()
        val maxLen = perPubRanked.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in perPubRanked) {
                if (i < list.size) {
                    val item = list[i]
                    if (seen.add(item.lowercase())) {
                        blended.add(item)
                        if (blended.size >= maxCount) return@withContext blended
                    }
                }
            }
        }
        blended
    }

    suspend fun searchMarvelDb(query: String): List<LookupItem> =
        searchFandomWiki(host = "marvel.fandom.com", sourceName = "Marvel DB", query = query, enrichOfficialCovers = true, publisherId = "marvel")

    suspend fun searchDcDb(query: String): List<LookupItem> =
        searchFandomWiki(host = "dc.fandom.com", sourceName = "DC DB", query = query, enrichOfficialCovers = false, publisherId = "dc")

    suspend fun searchImageDb(query: String): List<LookupItem> =
        searchFandomWiki(host = "imagecomics.fandom.com", sourceName = "Image Wiki", query = query, enrichOfficialCovers = false, publisherId = "image")

    suspend fun searchDarkHorseDb(query: String): List<LookupItem> =
        searchFandomWiki(host = "darkhorse.fandom.com", sourceName = "Dark Horse Wiki", query = query, enrichOfficialCovers = false, publisherId = "dark_horse")

    private suspend fun searchFandomWiki(
        host: String,
        sourceName: String,
        query: String,
        enrichOfficialCovers: Boolean,
        publisherId: String = "marvel",
    ): List<LookupItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val imgUrl = "https://$host/api.php?action=query&generator=search&gsrsearch=${enc(q)}&gsrnamespace=0&gsrlimit=10&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&format=json"
        val snipUrl = "https://$host/api.php?action=query&list=search&srsearch=${enc(q)}&srnamespace=0&srlimit=10&format=json"

        val imgRoot = JSONObject(httpGet(imgUrl))
        val snippets = mutableMapOf<Int, String>()
        try {
            val snipRoot = JSONObject(httpGet(snipUrl))
            val arr = snipRoot.optJSONObject("query")?.optJSONArray("search")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    snippets[o.optInt("pageid")] = stripHtmlTags(o.optString("snippet"))
                }
            }
        } catch (_: Exception) {
        }

        val pagesObj = imgRoot.optJSONObject("query")?.optJSONObject("pages") ?: return@withContext emptyList()
        val rawList = mutableListOf<Pair<Int, LookupItem>>()
        val keys = pagesObj.keys()
        while (keys.hasNext()) {
            val p = pagesObj.getJSONObject(keys.next())
            val title = p.optString("title")
            val pageId = p.optInt("pageid")
            val idx = p.optInt("index", 99)
            val rawThumb = p.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
                ?: p.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
            val url = p.optString("fullurl").takeIf { it.isNotBlank() }
                ?: "https://$host/wiki/${enc(title.replace(" ", "_"))}"
            val extract = snippets[pageId]?.takeIf { it.isNotBlank() } ?: "$sourceName entry."
            rawList.add(idx to LookupItem(title = title, thumb = toFullQualityCoverUrl(rawThumb), extract = extract, url = url, sourceName = sourceName, publisherId = publisherId))
        }
        val sorted = rawList.sortedBy { it.first }.map { it.second }
        if (!enrichOfficialCovers) return@withContext sorted
        val officialCovers = fetchBatchOfficialCovers(sorted.map { it.title })
        sorted.map { item -> item.copy(thumb = officialCovers[item.title] ?: item.thumb) }
    }

    private val WIKI_COMIC_SIGNAL_RE = Regex(
        """\b(comics?|comic[- ]books?|graphic novels?|manga|manhwa|webtoon|superhero(?:es)?|supervillain(?:s)?|marvel comics|marvel universe|marvel cinematic|dc comics|dc universe|image comics|dark horse|idw publishing|vertigo comics|valiant comics|boom! studios|archie comics|cartoonist|fictional (?:character|superhero|team|organization|universe)|antihero|gotham city|kryptonian|justice league|issue #|miniseries|one-shot|crossover event|comic strip)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val WIKI_COMIC_QUERY_HINT_RE = Regex(
        """\b(comics?|graphic novel|manga|superhero|marvel|dc)\b""",
        RegexOption.IGNORE_CASE,
    )

    internal fun isComicWikipediaEntry(title: String, extract: String): Boolean {
        val combined = "$title $extract"
        return WIKI_COMIC_SIGNAL_RE.containsMatchIn(combined)
    }

    private fun queryWikipediaRaw(searchQuery: String, limit: Int): List<LookupItem> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc(searchQuery)}&gsrlimit=$limit&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&exchars=260&pilicense=any&format=json"
        val root = JSONObject(httpGet(url))
        val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val rawList = mutableListOf<Pair<Int, LookupItem>>()
        val keys = pagesObj.keys()
        while (keys.hasNext()) {
            val p = pagesObj.getJSONObject(keys.next())
            val idx = p.optInt("index", 99)
            val title = p.optString("title")
            val thumb = p.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
                ?: p.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
            val extract = p.optString("extract").takeIf { it.isNotBlank() } ?: "No summary snippet available."
            val fullUrl = p.optString("fullurl").takeIf { it.isNotBlank() }
                ?: "https://en.wikipedia.org/wiki/${enc(title.replace(" ", "_"))}"
            rawList.add(idx to LookupItem(title = title, thumb = thumb, extract = extract, url = fullUrl, sourceName = "Wikipedia", publisherId = ""))
        }
        return rawList.sortedBy { it.first }.map { it.second }
    }

    suspend fun searchWikipedia(query: String): List<LookupItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val biasedQuery = if (WIKI_COMIC_QUERY_HINT_RE.containsMatchIn(q)) {
            q
        } else {
            """$q (comics OR "comic book" OR "graphic novel" OR manga OR superhero)"""
        }
        val filtered = queryWikipediaRaw(biasedQuery, 20)
            .filter { isComicWikipediaEntry(it.title, it.extract) }
            .take(8)
        if (filtered.isNotEmpty()) return@withContext filtered
        queryWikipediaRaw("$q comic book", 15)
            .filter { isComicWikipediaEntry(it.title, it.extract) }
            .take(8)
    }

    private fun fetchWikipediaPlotSection(wikiTitle: String): String? {
        val secUrl = "https://en.wikipedia.org/w/api.php?action=parse&page=${enc(wikiTitle)}&prop=sections&redirects=1&format=json"
        val secRoot = runCatching { JSONObject(httpGet(secUrl)) }.getOrNull() ?: return null
        val sections = secRoot.optJSONObject("parse")?.optJSONArray("sections") ?: return null
        val plotRegex = Regex("^(?:Plot(?:\\s+summary|\\s+synopsis)?|Synopsis|Premise|Story(?:line)?|Setting\\s+and\\s+plot|Summary)$", RegexOption.IGNORE_CASE)
        var secIndex: String? = null
        for (i in 0 until sections.length()) {
            val s = sections.optJSONObject(i) ?: continue
            val line = stripHtmlTags(s.optString("line")).trim()
            if (plotRegex.matches(line)) {
                secIndex = s.optString("index").takeIf { it.isNotBlank() }
                break
            }
        }
        val idx = secIndex ?: return null
        val textUrl = "https://en.wikipedia.org/w/api.php?action=parse&page=${enc(wikiTitle)}&section=${enc(idx)}&prop=text&redirects=1&format=json"
        val textRoot = runCatching { JSONObject(httpGet(textUrl)) }.getOrNull() ?: return null
        val html = textRoot.optJSONObject("parse")?.optJSONObject("text")?.optString("*") ?: return null
        val paragraphs = mutableListOf<String>()
        val pRegex = Regex("""<p\b[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        for (m in pRegex.findAll(html)) {
            val clean = stripHtmlTags(m.groupValues[1])
                .replace(Regex("\\[\\d+\\]"), "")
                .replace(Regex("\\[citation needed\\]", RegexOption.IGNORE_CASE), "")
                .trim()
            if (clean.length > 35) paragraphs.add(clean)
        }
        val joined = paragraphs.joinToString("\n\n")
        return joined.takeIf { it.isNotBlank() }?.let {
            if (it.length > 2600) it.take(2600).trimEnd() + "..." else it
        }
    }

    suspend fun fetchWikiEntry(wikiTitle: String): WikiDetail? = withContext(Dispatchers.IO) {
        val url = "https://en.wikipedia.org/w/api.php?action=query&titles=${enc(wikiTitle)}&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&pilicense=any&redirects=1&format=json"
        val root = JSONObject(httpGet(url))
        val pagesObj = root.optJSONObject("query")?.optJSONObject("pages") ?: return@withContext null
        val keys = pagesObj.keys()
        if (!keys.hasNext()) return@withContext null
        val p = pagesObj.getJSONObject(keys.next())
        if (p.has("missing")) return@withContext null
        val resolvedTitle = p.optString("title", wikiTitle)
        val thumb = p.optJSONObject("original")?.optString("source")?.takeIf { it.isNotBlank() }
            ?: p.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.isNotBlank() }
        val plotText = fetchWikipediaPlotSection(resolvedTitle)
        val extract = plotText ?: p.optString("extract")
        WikiDetail(
            title = resolvedTitle,
            thumb = thumb,
            extract = extract,
            fullUrl = p.optString("fullurl").takeIf { it.isNotBlank() }
                ?: "https://en.wikipedia.org/wiki/${enc(resolvedTitle)}",
            hasPlot = !plotText.isNullOrBlank(),
        )
    }

    suspend fun fetchFallbackCover(rawTitle: String): String? = withContext(Dispatchers.IO) {
        val cleaned = rawTitle
            .replace(Regex("""\bVol\s+\d+\b""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (cleaned.isBlank()) return@withContext null

        // 1. Wikipedia (exact page match first, then search)
        runCatching { fetchWikiEntry(cleaned)?.thumb }.getOrNull()?.let { return@withContext it }
        runCatching {
            val wikiHit = searchWikipedia(cleaned).firstOrNull { !it.thumb.isNullOrBlank() }
            wikiHit?.thumb
        }.getOrNull()?.let { return@withContext it }

        // 2. Open Library (Internet Archive official API)
        runCatching {
            val olUrl = "https://openlibrary.org/search.json?q=${enc(cleaned)}&limit=5&fields=cover_i"
            val root = JSONObject(httpGet(olUrl))
            val docs = root.optJSONArray("docs")
            if (docs != null) {
                for (i in 0 until docs.length()) {
                    val coverId = docs.optJSONObject(i)?.optInt("cover_i", 0) ?: 0
                    if (coverId > 0) return@runCatching "https://covers.openlibrary.org/b/id/$coverId-L.jpg"
                }
            }
            null
        }.getOrNull()?.let { return@withContext it }

        // 3. Wikimedia Commons (official Wikimedia media repository)
        runCatching {
            val commonsUrl = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrsearch=${enc(cleaned)}&gsrnamespace=6&gsrlimit=4&prop=imageinfo&iiprop=url&iiurlwidth=600&format=json"
            val root = JSONObject(httpGet(commonsUrl))
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@runCatching null
            val keys = pages.keys()
            while (keys.hasNext()) {
                val p = pages.getJSONObject(keys.next())
                val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                val url = info.optString("thumburl").takeIf { it.isNotBlank() }
                    ?: info.optString("url").takeIf { it.isNotBlank() }
                if (url != null && (url.endsWith(".jpg", true) || url.endsWith(".jpeg", true) || url.endsWith(".png", true))) {
                    return@runCatching url
                }
            }
            null
        }.getOrNull()
    }
}
