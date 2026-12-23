package com.mcusite.roadmap

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

data class Era(
    val id: String,
    val num: String,
    val title: String,
    val years: String,
    val overview: String,
)

data class Milestone(
    val id: String,
    val era: String,
    val year: String,
    val title: String,
    val issues: String,
    val cover: String?,
    val issueBadge: String?,
    val wiki: String,
    val summary: String,
    val verdict: String,
    val verdictLabel: String,
    val skipNote: String,
    val links: Map<String, String> = emptyMap(),
)

data class Track(
    val id: String,
    val label: String,
    val ids: Set<String>?,
    val note: String,
)

data class Catalog(
    val eras: List<Era>,
    val roadmap: List<Milestone>,
    val tracks: List<Track>,
    val searchMeta: Map<String, String>,
)

data class ReleaseItem(
    val title: String,
    val thumb: String?,
    val url: String,
    val publisherId: String = "marvel",
)

data class LookupItem(
    val title: String,
    val thumb: String?,
    val extract: String,
    val url: String,
    val sourceName: String,
    val publisherId: String = "marvel",
)

data class WikiDetail(
    val title: String,
    val thumb: String?,
    val extract: String,
    val fullUrl: String,
    val hasPlot: Boolean = false,
)

data class A11ySettings(
    val fontScale: Float = 1.0f,
    val highContrast: Boolean = false,
    val dyslexiaSpacing: Boolean = false,
)

data class UserProfile(
    val displayName: String = "Reader",
    val avatarPresetId: String = "spidey",
    val customAvatarPath: String? = null,
    val favoritePublishers: Set<String> = setOf("marvel", "dc", "dark_horse", "image"),
    val onboardingCompleted: Boolean = false,
)

fun copyAvatarToAppStorage(context: Context, uri: Uri): String? = runCatching {
    val dest = File(context.filesDir, "profile_avatar.jpg")
    context.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { output -> input.copyTo(output) }
    } ?: return null
    dest.absolutePath
}.getOrNull()

data class LibraryFolder(
    val uri: String,
    val label: String,
)

fun parseLibraryFoldersJson(raw: String): List<LibraryFolder> = runCatching {
    val arr = JSONArray(raw)
    buildList {
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val uri = o.optString("uri").trim()
            if (uri.isNotBlank() && seen.add(uri)) {
                add(LibraryFolder(uri = uri, label = o.optString("label").ifBlank { "Folder" }))
            }
        }
    }
}.getOrDefault(emptyList())

fun libraryFoldersToJsonArray(folders: List<LibraryFolder>): JSONArray = JSONArray().apply {
    folders.distinctBy { it.uri }.forEach { f ->
        put(JSONObject().put("uri", f.uri).put("label", f.label))
    }
}

data class ComicLibraryEntry(
    val id: String,
    val title: String,
    val filePath: String,
    val format: String,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val fromFolder: Boolean = false,
    val folderUri: String? = null,
    val originalFileName: String? = null,
    val coverUrl: String? = null,
    val matchedWikiTitle: String? = null,
    val matchedUrl: String? = null,
    val matchedMilestoneId: String? = null,
    val metadataMatched: Boolean = false,
    val savedZoom: Float = 1f,
    val bookmarkedPages: Set<Int> = emptySet(),
)

private val SERIES_ISSUE_HASH_RE = Regex("#(\\d+)")
private val SERIES_ISSUE_KW_RE = Regex("(?i)\\b(?:vol\\.?|volume|issue|book|part|ch\\.?)\\s*(\\d+)")
private val SERIES_ISSUE_TAIL_RE = Regex("\\s(\\d+)$")

private fun parseSeriesIssueKey(raw: String?): Pair<String, Int>? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        .replace('_', ' ')
        .trim()
    val match = SERIES_ISSUE_HASH_RE.find(cleaned)
        ?: SERIES_ISSUE_KW_RE.find(cleaned)
        ?: SERIES_ISSUE_TAIL_RE.find(cleaned)
        ?: return null
    val num = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
    val series = cleaned.substring(0, match.range.first)
        .lowercase()
        .replace(Regex("[^a-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (series.isBlank()) return null
    return series to num
}

private val FANDOM_VOL_ISSUE_RE = Regex("""^(.*?)\s+Vol\.?\s*(\d+)\s+#?(\d+(?:\.\d+)?)\s*$""", RegexOption.IGNORE_CASE)
private val COLLECTION_TITLE_RE = Regex("""\b(collection|omnibus|compendium|tpb|hc|edition|masterworks|book|anthology|treasury)\b""", RegexOption.IGNORE_CASE)

fun formatComicDisplayTitle(raw: String): String {
    val trimmed = raw.trim()
    val m = FANDOM_VOL_ISSUE_RE.matchEntire(trimmed) ?: return trimmed
    val prefix = m.groupValues[1].trim()
    val seriesVol = m.groupValues[2]
    val num = m.groupValues[3]
    if (prefix.isBlank()) return trimmed
    return when {
        COLLECTION_TITLE_RE.containsMatchIn(prefix) -> "$prefix Vol. $num"
        seriesVol == "1" -> "$prefix #$num"
        else -> "$prefix (Vol. $seriesVol) #$num"
    }
}

fun findNextLibraryComic(
    current: ComicLibraryEntry,
    library: List<ComicLibraryEntry>,
): ComicLibraryEntry? {
    val unread = library.filter {
        it.id != current.id && (it.totalPages <= 0 || it.currentPage < it.totalPages - 1)
    }
    if (unread.isEmpty()) return null
    val currentParsed = parseSeriesIssueKey(current.title)
        ?: parseSeriesIssueKey(current.originalFileName)
    if (currentParsed != null) {
        val (seriesKey, issueNum) = currentParsed
        val sequel = unread.mapNotNull { cand ->
            val parsed = parseSeriesIssueKey(cand.title)
                ?: parseSeriesIssueKey(cand.originalFileName)
                ?: return@mapNotNull null
            if (parsed.first == seriesKey && parsed.second > issueNum) {
                parsed.second to cand
            } else null
        }.minByOrNull { it.first }?.second
        if (sequel != null) return sequel
    }
    return unread.firstOrNull()
}

fun computeReadingStreak(
    dates: Set<String>,
    today: LocalDate = LocalDate.now(),
): Int {
    if (dates.isEmpty()) return 0
    val parsed = dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
    var cursor = when {
        today in parsed -> today
        today.minusDays(1) in parsed -> today.minusDays(1)
        else -> return 0
    }
    var streak = 0
    while (cursor in parsed) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return streak
}

data class CustomListItem(
    val type: String, // "milestone" | "comic"
    val refId: String,
    val title: String,
)

data class CustomReadingList(
    val id: String,
    val name: String,
    val note: String = "",
    val items: List<CustomListItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

fun toggleItemInCustomLists(
    lists: List<CustomReadingList>,
    listId: String,
    item: CustomListItem,
): List<CustomReadingList> = lists.map { cur ->
    if (cur.id != listId) cur
    else {
        val exists = cur.items.any { it.type == item.type && it.refId == item.refId }
        val nextItems = if (exists) {
            cur.items.filterNot { it.type == item.type && it.refId == item.refId }
        } else {
            cur.items + item
        }
        cur.copy(items = nextItems)
    }
}

fun customListsToJsonArray(lists: List<CustomReadingList>): JSONArray {
    val arr = JSONArray()
    lists.forEach { list ->
        val itemsArr = JSONArray()
        list.items.forEach { it ->
            itemsArr.put(
                JSONObject()
                    .put("type", it.type)
                    .put("refId", it.refId)
                    .put("title", it.title),
            )
        }
        arr.put(
            JSONObject()
                .put("id", list.id)
                .put("name", list.name)
                .put("note", list.note)
                .put("items", itemsArr)
                .put("createdAt", list.createdAt),
        )
    }
    return arr
}

fun parseCustomListsJsonArray(arr: JSONArray?): List<CustomReadingList> {
    if (arr == null) return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name").trim()
            if (name.isBlank()) continue
            val itemsArr = o.optJSONArray("items")
            val items = buildList {
                if (itemsArr != null) {
                    for (j in 0 until itemsArr.length()) {
                        val io = itemsArr.optJSONObject(j) ?: continue
                        val type = io.optString("type").ifBlank { "milestone" }
                        val refId = io.optString("refId")
                        val title = io.optString("title")
                        if (refId.isNotBlank() && title.isNotBlank()) {
                            add(CustomListItem(type = type, refId = refId, title = title))
                        }
                    }
                }
            }
            add(
                CustomReadingList(
                    id = o.optString("id").ifBlank { "list_${System.currentTimeMillis()}_$i" },
                    name = name,
                    note = o.optString("note").trim(),
                    items = items,
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                ),
            )
        }
    }
}

private val COMIC_ARCHIVE_EXT_RE = Regex("\\.(cbz|cbr|cbt|cb7|cbs|cba|zip|rar|7z|tar|pdf|epub)$", RegexOption.IGNORE_CASE)
private val BRACKET_TAG_RE = Regex("\\[[^\\]]*]")
private val PAREN_TAG_RE = Regex("\\([^)]*\\)")
private val COMIC_QUERY_NOISE_RE = Regex(
    "\\b(?:of\\s+\\d+|g85|collection|omnibus|tpb|trade paperback|complete|edition|deluxe|hardcover|hc|vol(?:ume)?|book|digital|getcomics|empire|kileko|minutemen|dcp|webrip|c2c|hd|fixed|repack|scan)\\b",
    RegexOption.IGNORE_CASE,
)

fun cleanComicFileName(raw: String): String {
    var s = raw.trim()
        .replace(COMIC_ARCHIVE_EXT_RE, "")
        .replace('_', ' ')
        .replace(BRACKET_TAG_RE, " ")
        .replace(PAREN_TAG_RE, " ")
    s = s.replace(Regex("""\s+[-–—]\s*$"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim(' ', '-', '_', '.', '–', '—')
    return s.ifBlank { raw.replace(COMIC_ARCHIVE_EXT_RE, "").trim() }
}

fun buildComicLookupQuery(raw: String): String {
    val clean = cleanComicFileName(raw)
    val stripped = clean
        .replace(Regex("""\s+[-–—]\s+|:\s*"""), " ")
        .replace(COMIC_QUERY_NOISE_RE, " ")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
    return stripped.ifBlank { clean }
}

private val COMIC_IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif")

fun isComicImageEntry(name: String): Boolean {
    if (name.endsWith("/")) return false
    val norm = name.replace('\\', '/')
    if (norm.startsWith("__MACOSX/", ignoreCase = true)) return false
    val base = norm.substringAfterLast('/')
    if (base.startsWith(".") || base.isBlank()) return false
    val ext = base.substringAfterLast('.', "").lowercase()
    return ext in COMIC_IMAGE_EXTS
}

fun naturalComicCompare(a: String, b: String): Int {
    val la = a.lowercase()
    val lb = b.lowercase()
    var ia = 0
    var ib = 0
    while (ia < la.length && ib < lb.length) {
        val ca = la[ia]
        val cb = lb[ib]
        if (ca.isDigit() && cb.isDigit()) {
            var ea = ia
            while (ea < la.length && la[ea].isDigit()) ea++
            var eb = ib
            while (eb < lb.length && lb[eb].isDigit()) eb++
            val sa = la.substring(ia, ea).trimStart('0')
            val sb = lb.substring(ib, eb).trimStart('0')
            if (sa.length != sb.length) return sa.length.compareTo(sb.length)
            val cmp = sa.compareTo(sb)
            if (cmp != 0) return cmp
            val lenCmp = (ea - ia).compareTo(eb - ib)
            if (lenCmp != 0) return lenCmp
            ia = ea
            ib = eb
        } else {
            if (ca != cb) return ca.compareTo(cb)
            ia++
            ib++
        }
    }
    return la.length.compareTo(lb.length)
}

data class ParsedIssue(
    val series: String,
    val yearHint: String?,
    val number: Int,
    val isAnnual: Boolean,
    val label: String,
)

data class ResolvedIssue(
    val displayLabel: String,
    val wikiTitle: String,
    val thumb: String?,
    val url: String,
)

data class IssueDetail(
    val title: String,
    val coverUrl: String?,
    val releaseDate: String?,
    val coverDate: String? = null,
    val writers: String?,
    val pencilers: String?,
    val inkers: String?,
    val colorists: String?,
    val letterers: String?,
    val editors: String?,
    val coverArtists: String?,
    val synopsis: String,
    val appearances: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val trivia: List<String> = emptyList(),
    val previousIssueTitle: String?,
    val previousIssueLabel: String?,
    val nextIssueTitle: String?,
    val nextIssueLabel: String?,
    val url: String,
    val sourceLabel: String? = null,
)

data class ComicSource(
    val id: String,
    val name: String,
    val urlTemplate: String,
    val isDirectDownload: Boolean = false,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val publishers: Set<String> = emptySet(),
)

val BUILT_IN_SOURCES: List<ComicSource> = listOf(
    ComicSource(
        id = "getcomics",
        name = "GetComics",
        urlTemplate = "https://getcomics.org/?s={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
    ComicSource(
        id = "comics_codes",
        name = "Comics.codes",
        urlTemplate = "https://comics.codes/?s={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
)

val BUILT_IN_DB_SOURCES: List<ComicSource> = listOf(
    ComicSource(
        id = "marvel_db",
        name = "Marvel Database",
        urlTemplate = "https://marvel.fandom.com/wiki/Special:Search?query={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("marvel"),
    ),
    ComicSource(
        id = "cmro",
        name = "CMRO",
        urlTemplate = "https://cmro.travis-starnes.com/search.php?search={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("marvel"),
    ),
    ComicSource(
        id = "dc_db",
        name = "DC Database",
        urlTemplate = "https://dc.fandom.com/wiki/Special:Search?query={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("dc"),
    ),
    ComicSource(
        id = "image_db",
        name = "Image Comics Wiki",
        urlTemplate = "https://imagecomics.fandom.com/wiki/Special:Search?query={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("image"),
    ),
    ComicSource(
        id = "dark_horse_db",
        name = "Dark Horse Wiki",
        urlTemplate = "https://darkhorse.fandom.com/wiki/Special:Search?query={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("dark_horse"),
    ),
    ComicSource(
        id = "idw_db",
        name = "TMNT / IDW Wiki",
        urlTemplate = "https://turtlepedia.fandom.com/wiki/Special:Search?query={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
        publishers = setOf("idw"),
    ),
    ComicSource(
        id = "locg",
        name = "League of Comic Geeks",
        urlTemplate = "https://leagueofcomicgeeks.com/search?keyword={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
    ComicSource(
        id = "gcd",
        name = "Grand Comics Database",
        urlTemplate = "https://www.comics.org/searchNew/?q={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
    ComicSource(
        id = "openlibrary",
        name = "Open Library",
        urlTemplate = "https://openlibrary.org/search?q={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
    ComicSource(
        id = "wikipedia",
        name = "Wikipedia",
        urlTemplate = "https://en.wikipedia.org/wiki/Special:Search?search={query}",
        isDirectDownload = false,
        enabled = true,
        builtIn = true,
    ),
)

fun filterDbSourcesForPublisher(dbSources: List<ComicSource>, publisherId: String?): List<ComicSource> =
    dbSources.filter { src ->
        src.enabled && (src.publishers.isEmpty() || publisherId.isNullOrBlank() || publisherId in src.publishers)
    }

fun buildSourceUrl(template: String, query: String): String {
    if (!template.contains("{query}")) return template
    val encoded = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
    return template.replace("{query}", encoded)
}

private val SEARCH_ALIASES = listOf(
    Regex("\\bspidey\\b") to "spider man",
    Regex("\\bspiderman\\b") to "spider man",
    Regex("\\bxmen\\b") to "x men",
    Regex("\\bironman\\b") to "iron man",
    Regex("\\bantman\\b") to "ant man",
    Regex("\\bwolvie\\b") to "wolverine",
    Regex("\\bcap\\b") to "captain america",
    Regex("\\bff\\b") to "fantastic four",
    Regex("\\bdr\\b") to "doctor",
    Regex("\\basm\\b") to "amazing spider man",
)

fun normalizeSearch(input: String?): String {
    var s = (input ?: "").lowercase()
        .replace(Regex("['’`]"), "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
    for ((regex, replacement) in SEARCH_ALIASES) {
        s = s.replace(regex, replacement)
    }
    return s.replace(Regex("\\s+"), " ").trim()
}

fun buildMilestoneHaystack(item: Milestone, era: Era?, meta: String?): String {
    val raw = listOf(
        item.title,
        item.issues,
        item.summary,
        item.skipNote,
        item.year,
        item.verdictLabel,
        item.wiki,
        era?.title.orEmpty(),
        era?.years.orEmpty(),
        meta.orEmpty(),
    ).joinToString(" ")
    return normalizeSearch(raw)
}

fun matchesMilestone(item: Milestone, era: Era?, meta: String?, query: String): Boolean {
    val norm = normalizeSearch(query)
    if (norm.isEmpty()) return true
    val tokens = norm.split(" ").filter { it.isNotEmpty() }
    val hay = buildMilestoneHaystack(item, era, meta)
    return tokens.all { hay.contains(it) }
}

private val RANGE_REGEX = Regex("#(\\d+)\\s*[–-]\\s*(\\d+)")
private val SINGLE_ISSUE_REGEX = Regex("#\\d+")
private val YEAR_PAREN_REGEX = Regex("\\((\\d{4})\\)")
private val SKIP_TAIL_REGEX = Regex("·\\s*(?:Skips?|Optional\\s+Parallel|Optional\\s+Prior|Side\\s+Tracks?):.*$", RegexOption.IGNORE_CASE)
private val SKIP_PAREN_REGEX = Regex("\\((?:[^)]*\\b(?:Skip|alternate)\\b[^)]*)\\)", RegexOption.IGNORE_CASE)
private val ISSUE_TOKEN_REGEX = Regex("#(\\d+)(?:\\s*[–-]\\s*(\\d+))?")

private fun expandSeriesAlias(raw: String): String {
    var s = raw.trim()
        .replace(Regex("^plus\\s+", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^\\d+\\s+"), "")
        .trim()
    s = s.replace(Regex("^ASM$", RegexOption.IGNORE_CASE), "Amazing Spider-Man")
    s = s.replace(Regex("^Spec\\.\\s*Spider-Man$", RegexOption.IGNORE_CASE), "Spectacular Spider-Man")
    s = s.replace(Regex("^AvX:\\s*", RegexOption.IGNORE_CASE), "Avengers vs. X-Men: ")
    return s.trim()
}

fun parseMilestoneIssues(issuesStr: String, maxTotal: Int = 60): List<ParsedIssue> {
    if (issuesStr.isBlank()) return emptyList()
    var cleaned = issuesStr
        .replace(SKIP_TAIL_REGEX, "")
        .replace(SKIP_PAREN_REGEX, "")
        .trim()
    // Strip trailing unmatched '(' if any
    val rawParts = cleaned.split(Regex("[→;·&]|,(?=\\s*(?:Annual\\b|[A-Za-z]))|\\s*,\\s*(?=#)"))
    val results = mutableListOf<ParsedIssue>()
    var lastBaseSeries = ""
    var lastYearHint: String? = null

    for (rawPart in rawParts) {
        if (results.size >= maxTotal) break
        val part = rawPart.trim().trimEnd(')', '(').trim()
        if (part.isEmpty()) continue
        if (part.contains("One-Shots", ignoreCase = true) || part.contains("Minis", ignoreCase = true)) continue

        val yearMatch = YEAR_PAREN_REGEX.find(part)
        var yearHint = yearMatch?.groupValues?.get(1)
        val withoutParens = part.replace(Regex("\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()

        val firstToken = ISSUE_TOKEN_REGEX.find(withoutParens)
        if (firstToken == null) {
            // Standalone title without #number (e.g. "Avengers Finale", "X-Men: Alpha", "Annihilation Prologue")
            val standalone = expandSeriesAlias(withoutParens)
            if (standalone.isNotBlank() && !standalone.contains("alternate", ignoreCase = true)) {
                lastBaseSeries = standalone
                lastYearHint = yearHint ?: lastYearHint
            }
            continue
        }

        val prefixRaw = withoutParens.substring(0, firstToken.range.first).trim()
        val isAnnual = prefixRaw.equals("Annual", ignoreCase = true) ||
            prefixRaw.endsWith(" Annual", ignoreCase = true)

        val seriesName = when {
            prefixRaw.isEmpty() -> lastBaseSeries
            prefixRaw.equals("Annual", ignoreCase = true) -> {
                if (lastBaseSeries.isNotBlank()) "$lastBaseSeries Annual" else "Annual"
            }
            else -> {
                val expanded = expandSeriesAlias(prefixRaw)
                if (!isAnnual) lastBaseSeries = expanded
                else lastBaseSeries = expanded.removeSuffix(" Annual").trim()
                expanded
            }
        }
        if (seriesName.isBlank()) continue

        if (yearHint == null && prefixRaw.isEmpty()) {
            yearHint = lastYearHint
        } else if (yearHint != null) {
            lastYearHint = yearHint
        } else if (prefixRaw.isNotBlank() && !prefixRaw.equals("Annual", ignoreCase = true)) {
            lastYearHint = null
        }

        for (match in ISSUE_TOKEN_REGEX.findAll(withoutParens)) {
            val start = match.groupValues[1].toIntOrNull() ?: continue
            val end = match.groupValues[2].toIntOrNull() ?: start
            if (end < start || end - start > 300) continue
            for (num in start..end) {
                if (results.size >= maxTotal) break
                results.add(
                    ParsedIssue(
                        series = seriesName,
                        yearHint = yearHint,
                        number = num,
                        isAnnual = isAnnual,
                        label = "$seriesName #$num",
                    ),
                )
            }
        }
    }
    return results
}

fun estimateScope(issues: String): String {
    var total = 0
    for (m in RANGE_REGEX.findAll(issues)) {
        val a = m.groupValues[1].toIntOrNull() ?: continue
        val b = m.groupValues[2].toIntOrNull() ?: continue
        if (b >= a && b - a < 400) total += (b - a + 1)
    }
    if (total == 0) {
        val singles = SINGLE_ISSUE_REGEX.findAll(issues).count()
        total = if (singles > 0) singles else 1
    }
    return when {
        total <= 1 -> "1 issue"
        total <= 18 -> "~$total issues"
        total <= 45 -> "~$total-issue run"
        else -> "Long run"
    }
}

fun recommendQuizTrack(exp: String, vibe: String, budget: String): Pair<String, String> {
    val trackId = when {
        vibe == "xmen" -> "xmen"
        vibe == "spidey" -> "spidey"
        vibe == "cosmic" -> "cosmic"
        vibe == "current" -> "current"
        exp == "new" -> "beginner"
        exp == "all" -> "all"
        else -> "mcu"
    }
    val verdictMode = when (budget) {
        "quick" -> "must"
        "core" -> "no-skip"
        else -> "all"
    }
    return trackId to verdictMode
}

private fun parseLinksObj(o: JSONObject?): Map<String, String> {
    if (o == null) return emptyMap()
    return buildMap {
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = o.optString(k).trim()
            if (v.isNotBlank()) put(k, v)
        }
    }
}

private fun parseSingleCatalogSection(root: JSONObject): Catalog {
    val erasJson = root.getJSONArray("eras")
    val eras = List(erasJson.length()) { i ->
        val o = erasJson.getJSONObject(i)
        Era(
            id = o.getString("id"),
            num = o.getString("num"),
            title = o.getString("title"),
            years = o.getString("years"),
            overview = o.getString("overview"),
        )
    }

    val roadJson = root.getJSONArray("roadmap")
    val roadmap = List(roadJson.length()) { i ->
        val o = roadJson.getJSONObject(i)
        Milestone(
            id = o.getString("id"),
            era = o.getString("era"),
            year = o.getString("year"),
            title = o.getString("title"),
            issues = o.getString("issues"),
            cover = if (o.isNull("cover")) null else o.optString("cover").takeIf { it.isNotBlank() },
            issueBadge = if (o.isNull("issueBadge")) null else o.optString("issueBadge").takeIf { it.isNotBlank() },
            wiki = o.getString("wiki"),
            summary = o.getString("summary"),
            verdict = o.getString("verdict"),
            verdictLabel = o.getString("verdictLabel"),
            skipNote = o.getString("skipNote"),
            links = parseLinksObj(o.optJSONObject("links")),
        )
    }

    val tracksJson = root.getJSONArray("tracks")
    val tracks = List(tracksJson.length()) { i ->
        val o = tracksJson.getJSONObject(i)
        val idsArr = o.optJSONArray("ids")
        val ids = idsArr?.let { arr ->
            buildSet {
                for (j in 0 until arr.length()) add(arr.getString(j))
            }
        }
        Track(
            id = o.getString("id"),
            label = o.getString("label"),
            ids = ids,
            note = o.getString("note"),
        )
    }

    val metaJson = root.optJSONObject("searchMeta")
    val searchMeta = if (metaJson != null) {
        buildMap {
            val keys = metaJson.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                put(k, metaJson.optString(k))
            }
        }
    } else {
        roadmap.associate { it.id to "${it.title} ${it.issues} ${it.summary}".lowercase() }
    }

    return Catalog(eras = eras, roadmap = roadmap, tracks = tracks, searchMeta = searchMeta)
}

fun parseCatalogJson(raw: String): Catalog {
    val root = JSONObject(raw)
    val mainCatalog = parseSingleCatalogSection(root)

    val pubs = root.optJSONArray("publishers")?.let { arr ->
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ComicPublisher(
                id = o.getString("id"),
                name = o.getString("name"),
                shortName = o.getString("shortName"),
                tagline = o.getString("tagline"),
                accentHex = o.optLong("accentHex", 0xFFC44545L),
            )
        }
    } ?: emptyList()

    val avatars = root.optJSONArray("avatarPresets")?.let { arr ->
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AvatarPreset(
                id = o.getString("id"),
                label = o.getString("label"),
                bgHex = o.optLong("bgHex", 0xFF282F3CL),
                imageUrl = o.optString("imageUrl", ""),
            )
        }
    } ?: emptyList()

    val featured = root.optJSONArray("featuredRuns")?.let { arr ->
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            FeaturedComicRun(
                id = o.getString("id"),
                publisherId = o.getString("publisherId"),
                title = o.getString("title"),
                year = o.getString("year"),
                creator = o.getString("creator"),
                issues = o.getString("issues"),
                summary = o.getString("summary"),
                wikiQuery = o.getString("wikiQuery"),
                dbSource = o.optString("dbSource", "wiki"),
                coverUrl = if (o.isNull("coverUrl")) null else o.optString("coverUrl").takeIf { it.isNotBlank() },
                links = parseLinksObj(o.optJSONObject("links")),
            )
        }
    } ?: emptyList()

    val guides = root.optJSONArray("guides")?.let { arr ->
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ReadingGuide(
                id = o.getString("id"),
                publisherId = o.getString("publisherId"),
                title = o.getString("title"),
                shortTitle = o.getString("shortTitle"),
                subtitle = o.getString("subtitle"),
                catalog = parseSingleCatalogSection(o),
            )
        }
    } ?: emptyList()

    CatalogRegistry.init(pubs, avatars, featured, guides)
    return mainCatalog
}

fun loadCatalog(context: Context): Catalog {
    val raw = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
    return parseCatalogJson(raw)
}

class ProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("earth616_prefs", Context.MODE_PRIVATE)

    fun loadReadIds(): Set<String> =
        prefs.getStringSet("read_ids", emptySet())?.toSet() ?: emptySet()

    fun saveReadIds(ids: Set<String>) {
        prefs.edit().putStringSet("read_ids", ids.toSet()).apply()
    }

    fun loadBookmarks(): Set<String> =
        prefs.getStringSet("bookmark_ids", emptySet())?.toSet() ?: emptySet()

    fun saveBookmarks(ids: Set<String>) {
        prefs.edit().putStringSet("bookmark_ids", ids.toSet()).apply()
    }

    fun isDarkTheme(): Boolean = prefs.getBoolean("dark_theme", true)

    fun setDarkTheme(dark: Boolean) {
        prefs.edit().putBoolean("dark_theme", dark).apply()
    }

    fun loadThemeMode(): String {
        val saved = prefs.getString("theme_mode", null)
        if (saved != null) return saved
        return if (isDarkTheme()) "dark" else "light"
    }

    fun saveThemeMode(mode: String) {
        prefs.edit().putString("theme_mode", mode).apply()
        if (mode == "dark" || mode == "light") {
            setDarkTheme(mode == "dark")
        }
    }

    fun isAmoledDark(): Boolean = prefs.getBoolean("amoled_dark", false)

    fun setAmoledDark(enabled: Boolean) {
        prefs.edit().putBoolean("amoled_dark", enabled).apply()
    }

    fun isDynamicColor(): Boolean = prefs.getBoolean("dynamic_color", false)

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean("dynamic_color", enabled).apply()
    }

    fun isVolumeKeysEnabled(): Boolean = prefs.getBoolean("volume_keys_enabled", true)

    fun setVolumeKeysEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("volume_keys_enabled", enabled).apply()
    }

    fun loadCachedSuggestions(): Pair<List<String>, Long> {
        val raw = prefs.getString("suggested_queries_v1", null) ?: return emptyList<String>() to 0L
        val ts = prefs.getLong("suggested_queries_ts", 0L)
        val items = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptyList())
        return items to ts
    }

    fun saveCachedSuggestions(items: List<String>, fetchedAtMs: Long = System.currentTimeMillis()) {
        val arr = JSONArray().apply { items.forEach { put(it) } }
        prefs.edit()
            .putString("suggested_queries_v1", arr.toString())
            .putLong("suggested_queries_ts", fetchedAtMs)
            .apply()
    }

    fun clearCachedSuggestions() {
        prefs.edit()
            .remove("suggested_queries_v1")
            .remove("suggested_queries_ts")
            .apply()
    }

    fun loadRecentSearches(): List<String> {
        val raw = prefs.getString("recent_searches_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotBlank()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addRecentSearch(query: String): List<String> {
        val q = query.trim()
        if (q.isBlank()) return loadRecentSearches()
        val updated = (listOf(q) + loadRecentSearches().filterNot { it.equals(q, ignoreCase = true) }).take(8)
        val arr = JSONArray().apply { updated.forEach { put(it) } }
        prefs.edit().putString("recent_searches_v1", arr.toString()).apply()
        return updated
    }

    fun clearRecentSearches() {
        prefs.edit().remove("recent_searches_v1").apply()
    }

    fun loadUserProfile(): UserProfile {
        val name = prefs.getString("profile_name", null)?.takeIf { it.isNotBlank() } ?: "Reader"
        val preset = prefs.getString("profile_avatar_preset", null)?.takeIf { it.isNotBlank() } ?: "spidey"
        val customPath = prefs.getString("profile_custom_avatar_path", null)?.takeIf { it.isNotBlank() }
        val pubs = prefs.getStringSet("profile_fav_publishers", null)?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf("marvel", "dc", "dark_horse", "image")
        val onboarded = prefs.getBoolean("onboarding_completed", false)
        return UserProfile(
            displayName = name,
            avatarPresetId = preset,
            customAvatarPath = customPath,
            favoritePublishers = pubs,
            onboardingCompleted = onboarded,
        )
    }

    fun saveUserProfile(profile: UserProfile) {
        prefs.edit()
            .putString("profile_name", profile.displayName.trim().ifBlank { "Reader" })
            .putString("profile_avatar_preset", profile.avatarPresetId)
            .apply {
                if (profile.customAvatarPath.isNullOrBlank()) remove("profile_custom_avatar_path")
                else putString("profile_custom_avatar_path", profile.customAvatarPath)
            }
            .putStringSet("profile_fav_publishers", profile.favoritePublishers.toSet())
            .putBoolean("onboarding_completed", profile.onboardingCompleted)
            .apply()
    }

    fun loadA11y(): A11ySettings = A11ySettings(
        fontScale = prefs.getFloat("a11y_font_scale", 1.0f),
        highContrast = prefs.getBoolean("a11y_high_contrast", false),
        dyslexiaSpacing = prefs.getBoolean("a11y_dyslexia", false),
    )

    fun saveA11y(settings: A11ySettings) {
        prefs.edit()
            .putFloat("a11y_font_scale", settings.fontScale)
            .putBoolean("a11y_high_contrast", settings.highContrast)
            .putBoolean("a11y_dyslexia", settings.dyslexiaSpacing)
            .apply()
    }

    fun loadAccent(): String = prefs.getString("accent_theme", "crimson") ?: "crimson"

    fun saveAccent(accent: String) {
        prefs.edit().putString("accent_theme", accent).apply()
    }

    fun isGridDefault(): Boolean = prefs.getBoolean("default_grid_view", true)

    fun setGridDefault(isGrid: Boolean) {
        prefs.edit().putBoolean("default_grid_view", isGrid).apply()
    }

    fun loadReaderMode(): String = prefs.getString("reader_default_mode", "LTR") ?: "LTR"
    fun saveReaderMode(mode: String) {
        prefs.edit().putString("reader_default_mode", mode).apply()
    }

    fun loadReaderFit(): String = prefs.getString("reader_default_fit", "FIT_WIDTH") ?: "FIT_WIDTH"
    fun saveReaderFit(fit: String) {
        prefs.edit().putString("reader_default_fit", fit).apply()
    }

    fun loadReaderBg(): String = prefs.getString("reader_default_bg", "BLACK") ?: "BLACK"
    fun saveReaderBg(bg: String) {
        prefs.edit().putString("reader_default_bg", bg).apply()
    }

    fun isTapZonesEnabled(): Boolean = prefs.getBoolean("reader_tap_zones_enabled", true)
    fun setTapZonesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("reader_tap_zones_enabled", enabled).apply()
    }

    fun isDeleteOriginalAfterConvert(): Boolean = prefs.getBoolean("delete_original_after_convert", false)
    fun setDeleteOriginalAfterConvert(enabled: Boolean) {
        prefs.edit().putBoolean("delete_original_after_convert", enabled).apply()
    }

    fun hasAskedNotificationPermission(): Boolean = prefs.getBoolean("asked_notif_perm", false)
    fun setAskedNotificationPermission() {
        prefs.edit().putBoolean("asked_notif_perm", true).apply()
    }

    fun loadReadingDates(): Set<String> =
        prefs.getStringSet("reading_activity_dates_v1", null)?.toSet() ?: emptySet()

    fun recordReadingToday(today: LocalDate = LocalDate.now()): Set<String> {
        val todayStr = today.toString()
        val existing = loadReadingDates()
        if (todayStr in existing) return existing
        val updated = (existing + todayStr).sorted().let { list ->
            if (list.size > 400) list.takeLast(400) else list
        }.toSet()
        prefs.edit().putStringSet("reading_activity_dates_v1", updated).apply()
        return updated
    }

    fun loadSources(): List<ComicSource> {
        val raw = prefs.getString("comic_sources_v1", null)
        val savedById = mutableMapOf<String, ComicSource>()
        val customList = mutableListOf<ComicSource>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val src = ComicSource(
                        id = o.optString("id"),
                        name = o.optString("name"),
                        urlTemplate = o.optString("urlTemplate"),
                        isDirectDownload = o.optBoolean("isDirectDownload", false),
                        enabled = o.optBoolean("enabled", true),
                        builtIn = o.optBoolean("builtIn", false),
                    )
                    if (src.id.isNotBlank() && src.name.isNotBlank() && src.urlTemplate.isNotBlank()) {
                        if (src.builtIn) savedById[src.id] = src
                        else customList.add(src)
                    }
                }
            } catch (_: Exception) {
            }
        }
        val mergedBuiltIns = BUILT_IN_SOURCES.map { def ->
            savedById[def.id]?.let { saved -> def.copy(enabled = saved.enabled) } ?: def
        }
        return mergedBuiltIns + customList
    }

    fun saveSources(sources: List<ComicSource>) {
        val arr = JSONArray()
        for (s in sources) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("urlTemplate", s.urlTemplate)
                    .put("isDirectDownload", s.isDirectDownload)
                    .put("enabled", s.enabled)
                    .put("builtIn", s.builtIn),
            )
        }
        prefs.edit().putString("comic_sources_v1", arr.toString()).apply()
    }

    fun loadDbSources(): List<ComicSource> {
        val raw = prefs.getString("comic_db_sources_v1", null)
        val savedById = mutableMapOf<String, Boolean>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id")
                    if (id.isNotBlank()) savedById[id] = o.optBoolean("enabled", true)
                }
            } catch (_: Exception) {
            }
        }
        return BUILT_IN_DB_SOURCES.map { def ->
            savedById[def.id]?.let { en -> def.copy(enabled = en) } ?: def
        }
    }

    fun saveDbSources(sources: List<ComicSource>) {
        val arr = JSONArray()
        for (s in sources) {
            arr.put(JSONObject().put("id", s.id).put("enabled", s.enabled))
        }
        prefs.edit().putString("comic_db_sources_v1", arr.toString()).apply()
    }

    fun loadLibrary(): List<ComicLibraryEntry> {
        val raw = prefs.getString("comic_library_v1", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val title = o.optString("title")
                    val path = o.optString("filePath")
                    if (id.isNotBlank() && title.isNotBlank() && path.isNotBlank()) {
                        add(
                            ComicLibraryEntry(
                                id = id,
                                title = title,
                                filePath = path,
                                format = o.optString("format", "CBZ"),
                                currentPage = o.optInt("currentPage", 0),
                                totalPages = o.optInt("totalPages", 0),
                                lastOpenedAt = o.optLong("lastOpenedAt", 0L),
                                fromFolder = o.optBoolean("fromFolder", false),
                                folderUri = o.optString("folderUri", "").takeIf { it.isNotBlank() },
                                originalFileName = o.optString("originalFileName", "").takeIf { it.isNotBlank() },
                                coverUrl = o.optString("coverUrl", "").takeIf { it.isNotBlank() },
                                matchedWikiTitle = o.optString("matchedWikiTitle", "").takeIf { it.isNotBlank() },
                                matchedUrl = o.optString("matchedUrl", "").takeIf { it.isNotBlank() },
                                matchedMilestoneId = o.optString("matchedMilestoneId", "").takeIf { it.isNotBlank() },
                                metadataMatched = o.optBoolean("metadataMatched", false),
                                savedZoom = o.optDouble("savedZoom", 1.0).toFloat().coerceIn(1f, 10f),
                                bookmarkedPages = o.optJSONArray("bookmarkedPages")?.let { bmArr ->
                                    buildSet {
                                        for (j in 0 until bmArr.length()) {
                                            val p = bmArr.optInt(j, -1)
                                            if (p >= 0) add(p)
                                        }
                                    }
                                } ?: emptySet(),
                            ),
                        )
                    }
                }
            }.sortedByDescending { it.lastOpenedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLibrary(entries: List<ComicLibraryEntry>) {
        val arr = JSONArray()
        entries.sortedByDescending { it.lastOpenedAt }.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("title", e.title)
                    .put("filePath", e.filePath)
                    .put("format", e.format)
                    .put("currentPage", e.currentPage)
                    .put("totalPages", e.totalPages)
                    .put("lastOpenedAt", e.lastOpenedAt)
                    .put("fromFolder", e.fromFolder)
                    .put("folderUri", e.folderUri ?: "")
                    .put("originalFileName", e.originalFileName ?: "")
                    .put("coverUrl", e.coverUrl ?: "")
                    .put("matchedWikiTitle", e.matchedWikiTitle ?: "")
                    .put("matchedUrl", e.matchedUrl ?: "")
                    .put("matchedMilestoneId", e.matchedMilestoneId ?: "")
                    .put("metadataMatched", e.metadataMatched)
                    .put("savedZoom", e.savedZoom.toDouble())
                    .put("bookmarkedPages", JSONArray().apply { e.bookmarkedPages.sorted().forEach { put(it) } }),
            )
        }
        prefs.edit().putString("comic_library_v1", arr.toString()).apply()
    }

    fun loadComicsFolders(): List<LibraryFolder> {
        val raw = prefs.getString("comics_folders_v1", null)
        if (!raw.isNullOrBlank()) {
            return parseLibraryFoldersJson(raw)
        }
        val legacyUri = prefs.getString("comics_folder_uri", null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        val legacyLabel = prefs.getString("comics_folder_label", null)?.takeIf { it.isNotBlank() } ?: "Comics Folder"
        val migrated = listOf(LibraryFolder(legacyUri, legacyLabel))
        saveComicsFolders(migrated)
        return migrated
    }

    fun saveComicsFolders(folders: List<LibraryFolder>) {
        val arr = libraryFoldersToJsonArray(folders)
        prefs.edit()
            .putString("comics_folders_v1", arr.toString())
            .remove("comics_folder_uri")
            .remove("comics_folder_label")
            .apply()
    }

    fun loadCustomLists(): List<CustomReadingList> {
        val raw = prefs.getString("custom_lists_v1", null) ?: return emptyList()
        return try {
            parseCustomListsJsonArray(JSONArray(raw))
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadDownloadFolder(): LibraryFolder? {
        val uri = prefs.getString("download_folder_uri", null)?.takeIf { it.isNotBlank() } ?: return null
        val label = prefs.getString("download_folder_label", null)?.takeIf { it.isNotBlank() } ?: "Custom Folder"
        return LibraryFolder(uri = uri, label = label)
    }

    fun saveDownloadFolder(folder: LibraryFolder?) {
        prefs.edit().apply {
            if (folder == null || folder.uri.isBlank()) {
                remove("download_folder_uri")
                remove("download_folder_label")
            } else {
                putString("download_folder_uri", folder.uri)
                putString("download_folder_label", folder.label)
            }
        }.apply()
    }

    fun loadSelectedGuideId(): String? = prefs.getString("selected_guide_id", null)?.takeIf { it.isNotBlank() }

    fun saveSelectedGuideId(id: String) {
        prefs.edit().putString("selected_guide_id", id).apply()
    }

    fun loadAutoCheckUpdates(): Boolean = prefs.getBoolean("auto_check_updates", true)

    fun saveAutoCheckUpdates(enabled: Boolean) {
        prefs.edit().putBoolean("auto_check_updates", enabled).apply()
    }

    fun loadIncludePrereleases(): Boolean = prefs.getBoolean("include_prereleases", false)

    fun saveIncludePrereleases(enabled: Boolean) {
        prefs.edit().putBoolean("include_prereleases", enabled).apply()
    }

    fun saveCustomLists(lists: List<CustomReadingList>) {
        prefs.edit().putString("custom_lists_v1", customListsToJsonArray(lists).toString()).apply()
    }

    fun loadFavorites(): Set<String> =
        prefs.getStringSet("comic_favorites_v1", emptySet())
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

    fun saveFavorites(favorites: Set<String>) {
        val normalized = favorites.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        prefs.edit().putStringSet("comic_favorites_v1", normalized).apply()
    }

    fun loadComicTags(): Map<String, List<String>> {
        val raw = prefs.getString("comic_tags_v1", null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    if (k.isBlank()) continue
                    val arr = obj.optJSONArray(k) ?: continue
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val tag = arr.optString(i).trim()
                            if (tag.isNotBlank()) add(tag)
                        }
                    }.distinct()
                    if (list.isNotEmpty()) put(k, list)
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveComicTags(tags: Map<String, List<String>>) {
        val obj = JSONObject()
        tags.forEach { (rawKey, rawList) ->
            val key = rawKey.trim()
            if (key.isBlank()) return@forEach
            val clean = rawList.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            if (clean.isNotEmpty()) {
                obj.put(key, JSONArray().apply { clean.forEach { put(it) } })
            }
        }
        prefs.edit().putString("comic_tags_v1", obj.toString()).apply()
    }

    fun loadSyncedComicProgress(): List<ImportedComicProgress> {
        val raw = prefs.getString("synced_comic_progress_v1", null) ?: return emptyList()
        return try {
            parseComicProgressJsonArray(JSONArray(raw))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSyncedComicProgress(items: List<ImportedComicProgress>) {
        val arr = JSONArray()
        items.forEach { cp -> arr.put(comicProgressToJsonObject(cp)) }
        prefs.edit().putString("synced_comic_progress_v1", arr.toString()).apply()
    }

    fun exportJson(
        readIds: Set<String>,
        bookmarks: Set<String> = emptySet(),
        sources: List<ComicSource> = emptyList(),
        customLists: List<CustomReadingList> = emptyList(),
        library: List<ComicLibraryEntry> = loadLibrary(),
        favorites: Set<String> = loadFavorites(),
        tags: Map<String, List<String>> = loadComicTags(),
    ): String {
        val readArr = JSONArray().apply {
            readIds.map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted().forEach { put(it) }
        }
        val bmArr = JSONArray().apply {
            bookmarks.map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted().forEach { put(it) }
        }
        val customArr = JSONArray()
        sources.filter { !it.builtIn }.forEach { s ->
            customArr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("urlTemplate", s.urlTemplate)
                    .put("isDirectDownload", s.isDirectDownload)
                    .put("enabled", s.enabled)
                    .put("builtIn", false),
            )
        }

        val normalizedFavs = favorites.map { it.trim() }.filter { it.isNotBlank() }.toMutableSet()
        val mergedTags = tags.mapValues { (_, v) -> v.map { it.trim() }.filter { it.isNotBlank() }.distinct() }
            .filterKeys { it.isNotBlank() }
            .toMutableMap()

        val progressArr = JSONArray()
        val coveredKeys = HashSet<String>()
        val coveredFilenames = HashSet<String>()
        val coveredTitles = HashSet<String>()

        library.forEach { e ->
            val parsed = parseSeriesIssueKey(e.title) ?: parseSeriesIssueKey(e.originalFileName)
            val fileKey = e.originalFileName?.takeIf { it.isNotBlank() }
            val entryTags = buildList {
                mergedTags[e.id]?.let { addAll(it) }
                if (fileKey != null) mergedTags[fileKey]?.let { addAll(it) }
            }.distinct()
            val isFav = (e.id in normalizedFavs) || (fileKey != null && fileKey in normalizedFavs)
            val readStatus = when {
                e.totalPages > 0 && e.currentPage >= e.totalPages - 1 -> "read"
                e.currentPage > 0 -> "reading"
                else -> "unread"
            }
            coveredKeys.add(e.id)
            if (fileKey != null) {
                coveredKeys.add(fileKey)
                coveredFilenames.add(fileKey.lowercase())
            }
            coveredTitles.add(e.title.lowercase())

            val obj = JSONObject()
                .put("key", e.id)
                .put("id", e.id)
                .put("title", e.title)
                .put("format", e.format)
                .put("currentPage", e.currentPage)
                .put("totalPages", e.totalPages)
                .put("savedZoom", e.savedZoom.toDouble())
                .put("readStatus", readStatus)
                .put("isFavorite", isFav)
                .put("tags", JSONArray().apply { entryTags.forEach { put(it) } })
                .put("bookmarks", JSONArray().apply { e.bookmarkedPages.sorted().forEach { put(it) } })
                .put("lastOpenedAt", e.lastOpenedAt)
            if (fileKey != null) {
                obj.put("filename", fileKey)
            }
            if (parsed != null) {
                obj.put("series", parsed.first)
                obj.put("issue_num", parsed.second.toString())
            }
            progressArr.put(obj)
        }

        // Preserve any remote comicProgress entries imported from other platforms not yet present locally.
        loadSyncedComicProgress().forEach { cp ->
            val matchedLocal = cp.key in coveredKeys ||
                cp.id in coveredKeys ||
                (!cp.filename.isNullOrBlank() && cp.filename.lowercase() in coveredFilenames) ||
                cp.title.lowercase() in coveredTitles
            if (!matchedLocal) {
                if (cp.isFavorite) normalizedFavs.add(cp.key)
                if (cp.tags.isNotEmpty() && cp.key !in mergedTags) mergedTags[cp.key] = cp.tags
                progressArr.put(comicProgressToJsonObject(cp))
            }
        }

        val favArr = JSONArray().apply { normalizedFavs.sorted().forEach { put(it) } }
        val tagsObj = JSONObject()
        mergedTags.keys.sorted().forEach { k ->
            val list = mergedTags[k].orEmpty()
            if (list.isNotEmpty()) {
                tagsObj.put(k, JSONArray().apply { list.forEach { put(it) } })
            }
        }

        val a11y = loadA11y()
        val settingsObj = JSONObject()
            .put("themeMode", loadThemeMode())
            .put("amoled", isAmoledDark())
            .put("dynamicColor", isDynamicColor())
            .put("accent", loadAccent())
            .put("defaultGridView", isGridDefault())
            .apply {
                loadSelectedGuideId()?.let { put("selectedGuide", it) }
            }
            .put(
                "a11y",
                JSONObject()
                    .put("fontScale", a11y.fontScale.toDouble())
                    .put("highContrast", a11y.highContrast)
                    .put("dyslexiaSpacing", a11y.dyslexiaSpacing)
                    .put("dyslexia", a11y.dyslexiaSpacing),
            )
            .put(
                "readerPrefs",
                JSONObject()
                    .put("mode", loadReaderMode())
                    .put("fit", loadReaderFit())
                    .put("bg", loadReaderBg())
                    .put("tapZonesEnabled", isTapZonesEnabled())
                    .put("volumeKeysEnabled", isVolumeKeysEnabled()),
            )

        val readingDatesArr = JSONArray().apply { loadReadingDates().sorted().forEach { put(it) } }

        return JSONObject()
            .put("version", 2)
            .put("app", "panel")
            .put("exportedAt", Instant.now().toString())
            .put("readIds", readArr)
            .put("bookmarks", bmArr)
            .put("customSources", customArr)
            .put("customLists", customListsToJsonArray(customLists))
            .put("comicProgress", progressArr)
            .put("favorites", favArr)
            .put("tags", tagsObj)
            .put("readingDates", readingDatesArr)
            .put("settings", settingsObj)
            .toString(2)
    }

    data class ImportedComicProgress(
        val key: String,
        val id: String,
        val filename: String? = null,
        val title: String,
        val series: String? = null,
        val issueNum: String? = null,
        val format: String = "CBZ",
        val currentPage: Int = 0,
        val totalPages: Int = 0,
        val savedZoom: Float = 1f,
        val readStatus: String = "unread",
        val isFavorite: Boolean = false,
        val tags: List<String> = emptyList(),
        val bookmarks: Set<Int> = emptySet(),
        val lastOpenedAt: Long = 0L,
    )

    data class ImportedSettings(
        val themeMode: String? = null,
        val amoled: Boolean? = null,
        val dynamicColor: Boolean? = null,
        val accent: String? = null,
        val defaultGridView: Boolean? = null,
        val selectedGuide: String? = null,
        val a11y: A11ySettings? = null,
        val readerMode: String? = null,
        val readerFit: String? = null,
        val readerBg: String? = null,
        val tapZonesEnabled: Boolean? = null,
        val volumeKeysEnabled: Boolean? = null,
    )

    data class ImportResult(
        val readIds: Set<String>,
        val bookmarks: Set<String>?,
        val customSources: List<ComicSource>?,
        val customLists: List<CustomReadingList>?,
        val version: Int = 1,
        val comicProgress: List<ImportedComicProgress>? = null,
        val favorites: Set<String>? = null,
        val tags: Map<String, List<String>>? = null,
        val settings: ImportedSettings? = null,
        val readingDates: Set<String>? = null,
    )

    private fun comicProgressToJsonObject(cp: ImportedComicProgress): JSONObject =
        JSONObject()
            .put("key", cp.key)
            .put("id", cp.id)
            .apply {
                if (!cp.filename.isNullOrBlank()) put("filename", cp.filename)
                if (!cp.series.isNullOrBlank()) put("series", cp.series)
                if (!cp.issueNum.isNullOrBlank()) put("issue_num", cp.issueNum)
            }
            .put("title", cp.title)
            .put("format", cp.format)
            .put("currentPage", cp.currentPage)
            .put("totalPages", cp.totalPages)
            .put("savedZoom", cp.savedZoom.toDouble())
            .put("readStatus", cp.readStatus)
            .put("isFavorite", cp.isFavorite)
            .put("tags", JSONArray().apply { cp.tags.forEach { put(it) } })
            .put("bookmarks", JSONArray().apply { cp.bookmarks.sorted().forEach { put(it) } })
            .put("lastOpenedAt", cp.lastOpenedAt)

    private fun parseComicProgressJsonArray(arr: JSONArray): List<ImportedComicProgress> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val key = o.optString("key").trim()
                .ifBlank { o.optString("id").trim() }
                .ifBlank { o.optString("filename").trim() }
            val filename = o.optString("filename").trim()
                .ifBlank { o.optString("originalFileName").trim() }
                .takeIf { it.isNotBlank() }
            val title = o.optString("title").trim()
                .ifBlank { filename ?: key }
            if (key.isBlank() && title.isBlank()) continue
            val resolvedKey = key.ifBlank { title }
            val id = o.optString("id").trim().ifBlank { resolvedKey }
            val currentPage = (if (o.has("currentPage")) o.optInt("currentPage", 0) else o.optInt("current_page", 0))
                .coerceAtLeast(0)
            val totalPages = (if (o.has("totalPages")) o.optInt("totalPages", 0) else o.optInt("page_count", 0))
                .coerceAtLeast(0)
            val zoomRaw = if (o.has("savedZoom")) o.optDouble("savedZoom", 1.0) else o.optDouble("saved_zoom", 1.0)
            val savedZoom = if (zoomRaw.isFinite() && zoomRaw > 0.0) zoomRaw.toFloat().coerceIn(1f, 10f) else 1f
            val readStatus = o.optString("readStatus").trim()
                .ifBlank { o.optString("read_status").trim() }
                .ifBlank {
                    when {
                        totalPages > 0 && currentPage >= totalPages - 1 -> "read"
                        currentPage > 0 -> "reading"
                        else -> "unread"
                    }
                }
            val isFav = if (o.has("isFavorite")) o.optBoolean("isFavorite", false) else o.optBoolean("is_favorite", false)
            val itemTags = o.optJSONArray("tags")?.let { tArr ->
                buildList {
                    for (j in 0 until tArr.length()) {
                        val t = tArr.optString(j).trim()
                        if (t.isNotBlank()) add(t)
                    }
                }.distinct()
            } ?: emptyList()
            val bmArr = o.optJSONArray("bookmarks") ?: o.optJSONArray("bookmarkedPages")
            val itemBookmarks = bmArr?.let { bArr ->
                buildSet {
                    for (j in 0 until bArr.length()) {
                        val p = bArr.optInt(j, -1)
                        if (p >= 0) add(p)
                    }
                }
            } ?: emptySet()
            val lastOpenedAt = if (o.has("lastOpenedAt")) o.optLong("lastOpenedAt", 0L) else o.optLong("last_opened_at", 0L)
            add(
                ImportedComicProgress(
                    key = resolvedKey,
                    id = id,
                    filename = filename,
                    title = title.ifBlank { resolvedKey },
                    series = o.optString("series").trim().takeIf { it.isNotBlank() },
                    issueNum = o.optString("issue_num").trim()
                        .ifBlank { o.optString("issueNum").trim() }
                        .takeIf { it.isNotBlank() },
                    format = o.optString("format", "CBZ").trim().ifBlank { "CBZ" }.uppercase(),
                    currentPage = currentPage,
                    totalPages = totalPages,
                    savedZoom = savedZoom,
                    readStatus = readStatus,
                    isFavorite = isFav,
                    tags = itemTags,
                    bookmarks = itemBookmarks,
                    lastOpenedAt = lastOpenedAt.coerceAtLeast(0L),
                ),
            )
        }
    }

    private fun parseImportedSettings(obj: JSONObject): ImportedSettings {
        val currentA11y = loadA11y()
        val themeMode = obj.optString("themeMode").trim().takeIf { it in setOf("dark", "light", "system") }
        val amoled = if (obj.has("amoled") && !obj.isNull("amoled")) obj.optBoolean("amoled") else null
        val dynamicColor = if (obj.has("dynamicColor") && !obj.isNull("dynamicColor")) obj.optBoolean("dynamicColor") else null
        val accent = obj.optString("accent").trim().takeIf { it.isNotBlank() }
        val defaultGridView = if (obj.has("defaultGridView") && !obj.isNull("defaultGridView")) obj.optBoolean("defaultGridView") else null
        val selectedGuide = obj.optString("selectedGuide").trim().takeIf { it.isNotBlank() }

        val a11yObj = obj.optJSONObject("a11y")
        val a11y = a11yObj?.let { a ->
            val rawScale = a.opt("fontScale")
            val parsedScale = when (rawScale) {
                is Number -> rawScale.toFloat().coerceIn(0.8f, 1.5f)
                is String -> when (rawScale.trim().lowercase()) {
                    "sm" -> 0.9f
                    "md" -> 1.0f
                    "lg" -> 1.15f
                    "xl" -> 1.3f
                    else -> rawScale.toFloatOrNull()?.coerceIn(0.8f, 1.5f) ?: currentA11y.fontScale
                }
                else -> currentA11y.fontScale
            }
            val highContrast = if (a.has("highContrast") && !a.isNull("highContrast")) a.optBoolean("highContrast") else currentA11y.highContrast
            val dyslexia = when {
                a.has("dyslexiaSpacing") && !a.isNull("dyslexiaSpacing") -> a.optBoolean("dyslexiaSpacing")
                a.has("dyslexia") && !a.isNull("dyslexia") -> a.optBoolean("dyslexia")
                else -> currentA11y.dyslexiaSpacing
            }
            A11ySettings(fontScale = parsedScale, highContrast = highContrast, dyslexiaSpacing = dyslexia)
        }

        val rp = obj.optJSONObject("readerPrefs")
        val readerMode = rp?.optString("mode")?.trim()?.lowercase()?.let {
            when (it) {
                "ltr" -> "LTR"
                "rtl" -> "RTL"
                "vertical" -> "VERTICAL"
                else -> null
            }
        }
        val readerFit = rp?.optString("fit")?.trim()?.lowercase()?.let {
            when (it) {
                "fit-width", "fit_width" -> "FIT_WIDTH"
                "fit-page", "fit_page", "fit-height", "fit_height" -> "FIT_PAGE"
                "original" -> "ORIGINAL"
                else -> null
            }
        }
        val readerBg = rp?.optString("bg")?.trim()?.lowercase()?.let {
            when (it) {
                "black" -> "BLACK"
                "dark" -> "DARK"
                "white" -> "WHITE"
                else -> null
            }
        }
        val tapZones = if (rp != null && rp.has("tapZonesEnabled") && !rp.isNull("tapZonesEnabled")) {
            rp.optBoolean("tapZonesEnabled")
        } else {
            null
        }
        val volumeKeys = if (rp != null && rp.has("volumeKeysEnabled") && !rp.isNull("volumeKeysEnabled")) {
            rp.optBoolean("volumeKeysEnabled")
        } else {
            null
        }

        return ImportedSettings(
            themeMode = themeMode,
            amoled = amoled,
            dynamicColor = dynamicColor,
            accent = accent,
            defaultGridView = defaultGridView,
            selectedGuide = selectedGuide,
            a11y = a11y,
            readerMode = readerMode,
            readerFit = readerFit,
            readerBg = readerBg,
            tapZonesEnabled = tapZones,
            volumeKeysEnabled = volumeKeys,
        )
    }

    private fun mergeImportedComicProgress(imported: List<ImportedComicProgress>) {
        if (imported.isEmpty()) return
        val existingLibrary = loadLibrary()
        var libraryChanged = false
        val updatedLibrary = existingLibrary.map { entry ->
            val match = imported.firstOrNull { cp ->
                entry.id == cp.id ||
                    entry.id == cp.key ||
                    (!cp.filename.isNullOrBlank() && entry.originalFileName != null && entry.originalFileName.equals(cp.filename, ignoreCase = true)) ||
                    entry.title.equals(cp.title, ignoreCase = true)
            } ?: return@map entry

            val nextTotal = maxOf(entry.totalPages, match.totalPages)
            val candidatePage = if (match.lastOpenedAt > entry.lastOpenedAt && match.currentPage > 0) {
                match.currentPage
            } else {
                maxOf(entry.currentPage, match.currentPage)
            }
            val nextPage = if (nextTotal > 0) candidatePage.coerceIn(0, nextTotal - 1) else candidatePage.coerceAtLeast(0)
            val nextZoom = if (match.savedZoom > 1.0f && (match.lastOpenedAt >= entry.lastOpenedAt || entry.savedZoom <= 1.0f)) {
                match.savedZoom.coerceIn(1f, 10f)
            } else {
                entry.savedZoom
            }
            val nextBookmarks = entry.bookmarkedPages + match.bookmarks
            val nextLastOpened = maxOf(entry.lastOpenedAt, match.lastOpenedAt)
            if (nextPage != entry.currentPage ||
                nextTotal != entry.totalPages ||
                nextZoom != entry.savedZoom ||
                nextBookmarks != entry.bookmarkedPages ||
                nextLastOpened != entry.lastOpenedAt
            ) {
                libraryChanged = true
                entry.copy(
                    currentPage = nextPage,
                    totalPages = nextTotal,
                    savedZoom = nextZoom,
                    bookmarkedPages = nextBookmarks,
                    lastOpenedAt = nextLastOpened,
                )
            } else {
                entry
            }
        }
        if (libraryChanged) {
            saveLibrary(updatedLibrary)
        }

        val syncedByKey = loadSyncedComicProgress().associateBy { it.key }.toMutableMap()
        imported.forEach { cp ->
            val prev = syncedByKey[cp.key]
            syncedByKey[cp.key] = if (prev == null) {
                cp
            } else {
                val nextTotal = maxOf(prev.totalPages, cp.totalPages)
                val nextPage = if (cp.lastOpenedAt >= prev.lastOpenedAt) cp.currentPage else maxOf(prev.currentPage, cp.currentPage)
                prev.copy(
                    filename = cp.filename ?: prev.filename,
                    title = cp.title.ifBlank { prev.title },
                    series = cp.series ?: prev.series,
                    issueNum = cp.issueNum ?: prev.issueNum,
                    currentPage = if (nextTotal > 0) nextPage.coerceIn(0, nextTotal - 1) else nextPage.coerceAtLeast(0),
                    totalPages = nextTotal,
                    savedZoom = if (cp.savedZoom > 1.0f && (cp.lastOpenedAt >= prev.lastOpenedAt || prev.savedZoom <= 1.0f)) cp.savedZoom else prev.savedZoom,
                    isFavorite = prev.isFavorite || cp.isFavorite,
                    tags = (prev.tags + cp.tags).distinct(),
                    bookmarks = prev.bookmarks + cp.bookmarks,
                    lastOpenedAt = maxOf(prev.lastOpenedAt, cp.lastOpenedAt),
                )
            }
        }
        saveSyncedComicProgress(syncedByKey.values.toList())
    }

    private fun applyImportedSettings(s: ImportedSettings) {
        s.themeMode?.let { saveThemeMode(it) }
        s.amoled?.let { setAmoledDark(it) }
        s.dynamicColor?.let { setDynamicColor(it) }
        s.accent?.let { saveAccent(it) }
        s.defaultGridView?.let { setGridDefault(it) }
        s.selectedGuide?.let { saveSelectedGuideId(it) }
        s.a11y?.let { saveA11y(it) }
        s.readerMode?.let { saveReaderMode(it) }
        s.readerFit?.let { saveReaderFit(it) }
        s.readerBg?.let { saveReaderBg(it) }
        s.tapZonesEnabled?.let { setTapZonesEnabled(it) }
        s.volumeKeysEnabled?.let { setVolumeKeysEnabled(it) }
    }

    fun importJson(raw: String): ImportResult? {
        return try {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val reads = buildSet {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
                return ImportResult(reads, null, null, null, version = 1)
            }
            val obj = JSONObject(trimmed)
            val version = if (!obj.has("version") || obj.isNull("version")) {
                1
            } else {
                val v = obj.optInt("version", -1)
                if (v !in 1..2) return null
                v
            }

            val hasReadIds = obj.has("readIds") && !obj.isNull("readIds")
            val readArr = obj.optJSONArray("readIds")
            if (version == 1 && readArr == null) return null
            if (hasReadIds && readArr == null) return null

            if (version == 2 && !hasReadIds) {
                val knownV2Keys = listOf(
                    "bookmarks",
                    "customSources",
                    "customLists",
                    "comicProgress",
                    "readerHistory",
                    "favorites",
                    "tags",
                    "settings",
                    "preferences",
                    "readingDates",
                )
                if (knownV2Keys.none { obj.has(it) && !obj.isNull(it) }) return null
            }

            val reads = if (readArr != null) {
                buildSet {
                    for (i in 0 until readArr.length()) {
                        val v = readArr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
            } else {
                loadReadIds()
            }

            val bmArr = obj.optJSONArray("bookmarks")
            val bms = bmArr?.let { arr ->
                buildSet {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
            }
            val srcArr = obj.optJSONArray("customSources")
            val custom = srcArr?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val name = o.optString("name").trim()
                        val tmpl = o.optString("urlTemplate").trim()
                        if (name.isNotBlank() && tmpl.isNotBlank() && !o.optBoolean("builtIn", false)) {
                            add(
                                ComicSource(
                                    id = o.optString("id").ifBlank { "custom_${System.currentTimeMillis()}_$i" },
                                    name = name,
                                    urlTemplate = tmpl,
                                    isDirectDownload = o.optBoolean("isDirectDownload", false),
                                    enabled = o.optBoolean("enabled", true),
                                    builtIn = false,
                                ),
                            )
                        }
                    }
                }
            }
            val listsArr = obj.optJSONArray("customLists")
            val lists = listsArr?.let { parseCustomListsJsonArray(it) }

            val progressArr = obj.optJSONArray("comicProgress") ?: obj.optJSONArray("readerHistory")
            val comicProgress = progressArr?.let { parseComicProgressJsonArray(it) }

            val favArr = obj.optJSONArray("favorites")
            val favs = favArr?.let { arr ->
                buildSet {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
            }

            val tagsObj = obj.optJSONObject("tags")
            val parsedTags = tagsObj?.let { tObj ->
                buildMap {
                    val keys = tObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().trim()
                        if (k.isBlank()) continue
                        val arr = tObj.optJSONArray(k) ?: continue
                        val list = buildList {
                            for (i in 0 until arr.length()) {
                                val t = arr.optString(i).trim()
                                if (t.isNotBlank()) add(t)
                            }
                        }.distinct()
                        if (list.isNotEmpty()) put(k, list)
                    }
                }
            }

            val settingsObj = obj.optJSONObject("settings") ?: obj.optJSONObject("preferences")
            val parsedSettings = settingsObj?.let { parseImportedSettings(it) }

            val datesArr = obj.optJSONArray("readingDates")
            val parsedDates = datesArr?.let { arr ->
                val dateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")
                buildSet {
                    for (i in 0 until arr.length()) {
                        val d = arr.optString(i).trim()
                        if (dateRegex.matches(d)) add(d)
                    }
                }
            }

            // Apply v2 fields non-destructively without deleting existing user data.
            if (comicProgress != null) {
                mergeImportedComicProgress(comicProgress)
            }
            val cpFavs = comicProgress?.filter { it.isFavorite }?.map { it.key }?.toSet().orEmpty()
            if (favs != null || cpFavs.isNotEmpty()) {
                saveFavorites(loadFavorites() + favs.orEmpty() + cpFavs)
            }
            val cpTags = comicProgress
                ?.filter { it.tags.isNotEmpty() }
                ?.associate { it.key to it.tags }
                .orEmpty()
            if (parsedTags != null || cpTags.isNotEmpty()) {
                val mergedTags = loadComicTags().toMutableMap()
                (parsedTags.orEmpty().entries + cpTags.entries).forEach { (k, v) ->
                    mergedTags[k] = (mergedTags[k].orEmpty() + v).distinct()
                }
                saveComicTags(mergedTags)
            }
            if (parsedDates != null && parsedDates.isNotEmpty()) {
                val mergedDates = (loadReadingDates() + parsedDates).sorted().let { list ->
                    if (list.size > 400) list.takeLast(400) else list
                }.toSet()
                prefs.edit().putStringSet("reading_activity_dates_v1", mergedDates).apply()
            }
            if (parsedSettings != null) {
                applyImportedSettings(parsedSettings)
            }

            ImportResult(
                readIds = reads,
                bookmarks = bms,
                customSources = custom,
                customLists = lists,
                version = version,
                comicProgress = comicProgress,
                favorites = favs,
                tags = parsedTags,
                settings = parsedSettings,
                readingDates = parsedDates,
            )
        } catch (_: Exception) {
            null
        }
    }
}

private val coverCache = ConcurrentHashMap<String, ImageBitmap>()

fun decodeBase64Cover(id: String, dataUri: String?): ImageBitmap? {
    if (dataUri.isNullOrBlank()) return null
    coverCache[id]?.let { return it }
    return try {
        val commaIdx = dataUri.indexOf(',')
        val b64 = if (commaIdx >= 0) dataUri.substring(commaIdx + 1) else dataUri
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val img = bmp.asImageBitmap()
        coverCache[id] = img
        img
    } catch (_: Exception) {
        null
    }
}
