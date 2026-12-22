package com.mcusite.roadmap

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CatalogSearchTest {
    private val era7 = Era("era-7", "Era 7", "The Modern Event Architecture", "2004–2015", "Events")
    private val era3 = Era("era-3", "Era 3", "The Bronze Age", "1970–1984", "Bronze")

    private val m25 = Milestone(
        id = "m25",
        era = "era-7",
        year = "2005",
        title = "House of M",
        issues = "House of M #1–8",
        cover = null,
        issueBadge = null,
        wiki = "House of M",
        summary = "Mutant majority world.",
        verdict = "must",
        verdictLabel = "Must Read",
        skipNote = "Essential.",
    )

    private val m11 = Milestone(
        id = "m11",
        era = "era-3",
        year = "1979",
        title = "Iron Man: Demon in a Bottle",
        issues = "Iron Man (1968) #120–128",
        cover = null,
        issueBadge = null,
        wiki = "Demon in a Bottle",
        summary = "Tony Stark faces alcoholism.",
        verdict = "rec",
        verdictLabel = "Recommended",
        skipNote = "9 issues.",
    )

    private val m33 = Milestone(
        id = "m33",
        era = "era-7",
        year = "2015",
        title = "Secret Wars (2015)",
        issues = "Secret Wars (2015) #0–9 (Jonathan Hickman)",
        cover = null,
        issueBadge = null,
        wiki = "Secret Wars (2015 comic book)",
        summary = "Doctor Doom rules Battleworld.",
        verdict = "must",
        verdictLabel = "Absolute Must Read",
        skipNote = "Climax.",
    )

    private val m4 = Milestone(
        id = "m4",
        era = "era-3",
        year = "1962",
        title = "Amazing Fantasy #15 (Spider-Man Debut)",
        issues = "Amazing Fantasy #15",
        cover = null,
        issueBadge = null,
        wiki = "Amazing Fantasy #15",
        summary = "Peter Parker origin.",
        verdict = "must",
        verdictLabel = "Must Read",
        skipNote = "Never skip.",
    )

    @Test
    fun aliasesAndCharactersMatch() {
        assertTrue(matchesMilestone(m4, era3, "Peter Parker Spider-Man", "spiderman"))
        assertTrue(matchesMilestone(m4, era3, "Peter Parker Spider-Man", "spidey"))
        assertTrue(matchesMilestone(m25, era7, "Scarlet Witch Wanda Maximoff Magneto", "wanda"))
        assertTrue(matchesMilestone(m11, era3, "Tony Stark", "ironman"))
        assertTrue(matchesMilestone(m33, era7, "God Emperor Doom Jonathan Hickman", "hickman doom"))
        assertFalse(matchesMilestone(m25, era7, "Scarlet Witch Wanda Maximoff", "deadpool"))
    }

    @Test
    fun scopeAndQuizRecommendationWork() {
        assertEquals("1 issue", estimateScope("Amazing Fantasy #15 (Aug 1962)"))
        assertEquals("~8 issues", estimateScope("House of M #1–8"))
        assertEquals("Long run", estimateScope("Ultimate Spider-Man (2000) #1–160"))
        assertEquals("xmen" to "must", recommendQuizTrack("mcu", "xmen", "quick"))
        assertEquals("beginner" to "no-skip", recommendQuizTrack("new", "events", "core"))
    }

    @Test
    fun parseMilestoneIssuesHandlesRangesAndCompounds() {
        val single = parseMilestoneIssues("Amazing Fantasy #15 (Aug 1962)")
        assertEquals(1, single.size)
        assertEquals("Amazing Fantasy #15", single[0].label)

        val ff = parseMilestoneIssues("Fantastic Four (1961) #1–12, Annual #1–3")
        assertEquals(15, ff.size)
        assertEquals("Fantastic Four #1", ff.first().label)
        assertEquals("1961", ff.first().yearHint)
        assertEquals("Fantastic Four Annual #3", ff.last().label)

        val xmen = parseMilestoneIssues("X-Men (1963) #1 (Skip #2–66)")
        assertEquals(1, xmen.size)
        assertEquals("X-Men #1", xmen[0].label)

        val arrow = parseMilestoneIssues("Marvel Comics #1 → Marvel Mystery Comics #8–9")
        assertEquals(listOf("Marvel Comics #1", "Marvel Mystery Comics #8", "Marvel Mystery Comics #9"), arrow.map { it.label })

        val url = buildSourceUrl("https://library.local/download?q={query}", "Fantastic Four #1")
        assertEquals("https://library.local/download?q=Fantastic%20Four%20%231", url)
    }

    @Test
    fun builtInDownloadSourcesAndPlainUrlsWork() {
        assertEquals(
            listOf("https://getcomics.org/?s={query}", "https://comics.codes/?s={query}"),
            BUILT_IN_SOURCES.map { it.urlTemplate },
        )
        assertEquals(
            listOf("marvel_db", "cmro", "dc_db", "image_db", "dark_horse_db", "idw_db", "locg", "gcd", "openlibrary", "wikipedia"),
            BUILT_IN_DB_SOURCES.map { it.id },
        )
        val dcOnly = filterDbSourcesForPublisher(BUILT_IN_DB_SOURCES, "dc").map { it.id }
        assertTrue("dc_db" in dcOnly)
        assertFalse("marvel_db" in dcOnly)
        assertFalse("cmro" in dcOnly)
        assertEquals(
            "https://getcomics.org/?s=Fantastic%20Four%20%231",
            buildSourceUrl(BUILT_IN_SOURCES[0].urlTemplate, "Fantastic Four #1"),
        )
        assertEquals(
            "https://comics.codes/?s=House%20of%20M%20%231",
            buildSourceUrl(BUILT_IN_SOURCES[1].urlTemplate, "House of M #1"),
        )
    }

    @Test
    fun cleanComicFileNameAndLookupQueryWork() {
        val raw = "Avengers - Time Runs Out Collection (2019) (Digital) (Kileko).cbz"
        assertEquals("Avengers - Time Runs Out Collection", cleanComicFileName(raw))
        assertEquals("Avengers Time Runs Out", buildComicLookupQuery(raw))

        val raw2 = "Spider-Man_Back_in_Black_[GetComics.INFO] (2007) (c2c).pdf"
        assertEquals("Spider-Man Back in Black", cleanComicFileName(raw2))
        assertEquals("Spider-Man Back in Black", buildComicLookupQuery(raw2))
    }

    @Test
    fun comicArchiveFilteringAndNaturalSortWork() {
        assertTrue(isComicImageEntry("001.jpg"))
        assertTrue(isComicImageEntry("issue_01/Page_02.PNG"))
        assertFalse(isComicImageEntry("__MACOSX/._001.jpg"))
        assertFalse(isComicImageEntry("ComicInfo.xml"))
        assertFalse(isComicImageEntry(".DS_Store"))
        assertFalse(isComicImageEntry("folder/"))

        val sorted = listOf("page10.jpg", "page2.jpg", "page1.jpg", "page01.jpg")
            .sortedWith { a, b -> naturalComicCompare(a, b) }
        assertEquals(listOf("page1.jpg", "page01.jpg", "page2.jpg", "page10.jpg"), sorted)
    }

    @Test
    fun customReadingListsAddAndToggleWork() {
        val list1 = CustomReadingList(
            id = "list_1",
            name = "Weekend Spidey",
            note = "Essential ASM",
            items = listOf(
                CustomListItem(type = "milestone", refId = "m4", title = "Amazing Fantasy #15"),
            ),
            createdAt = 123456L,
        )
        val comic = CustomListItem(type = "comic", refId = "content://comic/1", title = "Spider-Man #1")
        val afterAdd = toggleItemInCustomLists(listOf(list1), "list_1", comic)
        assertEquals(2, afterAdd[0].items.size)
        assertEquals("Spider-Man #1", afterAdd[0].items[1].title)

        val afterRemove = toggleItemInCustomLists(afterAdd, "list_1", comic)
        assertEquals(1, afterRemove[0].items.size)
        assertEquals("m4", afterRemove[0].items[0].refId)
    }

    @Test
    fun htmlEntitiesAndChronologyNoiseAreCleaned() {
        val raw = "&#9204; &#160; Aunt May Parker &#160; &#9205; ( See chronology )"
        assertEquals("Aunt May Parker", MarvelApi.stripHtmlTags(raw))
        val hex = "Spider-Man&#x27;s &mdash; Daily Bugle &amp; Co."
        assertEquals("Spider-Man's — Daily Bugle & Co.", MarvelApi.stripHtmlTags(hex))
    }

    @Test
    fun extractSeriesSuggestionsCleansAndDeduplicates() {
        val raw = listOf(
            "One World Under Doom Vol 1 1",
            "One World Under Doom Vol 1 2",
            "Ultimate Spider-Man (2024) #14",
            "Avengers TPB Vol 3",
            "Imperial Vol 1 1 (Variant)",
            "Moon Knight: Fist of Khonshu Vol 1 5",
            "X-Men Annual Vol 1 1",
            "Deadpool #10",
            "A",
            "Wolverine Vol 8 4",
            "Ultimates Vol 3 9",
        )
        val out = MarvelApi.extractSeriesSuggestions(raw, maxCount = 5)
        assertEquals(
            listOf("One World Under Doom", "Ultimate Spider-Man", "Moon Knight: Fist of Khonshu", "Deadpool", "Wolverine"),
            out,
        )
    }

    @Test
    fun rankSeriesSuggestionsOrdersByPopularityNotAlphabetically() {
        val raw = listOf(
            "Alpha Flight Vol 1 1",
            "Spider-Man Vol 1 1",
            "Spider-Man Vol 1 2",
            "Spider-Man Vol 1 3",
            "Batman Vol 3 150",
            "Batman Vol 3 151",
            "Avengers Vol 9 10",
        )
        val ranked = MarvelApi.rankSeriesSuggestions(raw, maxCount = 4)
        assertEquals(listOf("Spider-Man", "Batman", "Alpha Flight", "Avengers"), ranked)
    }

    @Test
    fun seekableZipReaderReadsStoredAndDeflatedCbzEntries() {
        val tmp = File.createTempFile("test_cbz_", ".cbz")
        try {
            val page1 = ByteArray(512) { (it % 251).toByte() }
            val page2 = "PNG_DEFLATE_TEST_DATA_".repeat(30).toByteArray()
            ZipOutputStream(FileOutputStream(tmp)).use { zos ->
                val e1 = ZipEntry("001.jpg").apply {
                    method = ZipEntry.STORED
                    size = page1.size.toLong()
                    compressedSize = page1.size.toLong()
                    val crc = java.util.zip.CRC32().apply { update(page1) }
                    this.crc = crc.value
                }
                zos.putNextEntry(e1)
                zos.write(page1)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("002.png"))
                zos.write(page2)
                zos.closeEntry()
            }

            SeekableZipReader.open(tmp).getOrThrow().use { reader ->
                assertEquals(listOf("001.jpg", "002.png"), reader.entryNames)
                assertArrayEquals(page1, reader.readEntryBytes("001.jpg"))
                assertArrayEquals(page2, reader.readEntryBytes("002.png"))
            }
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun fandomParserExcludesHistoryAndLocationsAndPreservesNestedLists() {
        val html = """
            <div class="mw-parser-output">
              <h2>History</h2>
              <h3>Publication History</h3>
              <p>Alan Moore originally wanted to use MLJ characters before DC acquired Charlton.</p>
              <h2>Plot</h2>
              <p>In an alternate 1985, masked vigilante Rorschach investigates the murder of Edward Blake.</p>
              <h2>Appearing in "At Midnight"</h2>
              <p><b>Featured Characters:</b></p>
              <ul><li>Rorschach (Walter Kovacs)</li></ul>
              <p><b>Supporting Characters:</b></p>
              <ul><li>The Comedian<ul><li>Dies in flashback</li></ul></li></ul>
              <p><b>Races and Species:</b></p>
              <ul><li>Humans</li></ul>
              <p><b>Locations:</b></p>
              <ul><li>New York City</li></ul>
              <h2>Notes</h2>
              <ul><li>Foreshadows issue #6.</li></ul>
              <h2>Trivia</h2>
              <ul><li>Title quote:<ul><li>From Bob Dylan's Desolation Row.</li></ul></li></ul>
              <h2>Links and References</h2>
              <ul><li>Reference 1</li></ul>
            </div>
        """.trimIndent()

        val detail = MarvelApi.parseFandomHtmlDetail("dc.fandom.com", "DC DB", "Watchmen Vol 1 1", html)
        assertTrue(detail.synopsis.contains("Rorschach investigates"))
        assertFalse(detail.synopsis.contains("Alan Moore"))
        assertFalse(detail.synopsis.contains("Publication History"))

        assertEquals(listOf("Rorschach (Walter Kovacs)", "The Comedian — Dies in flashback"), detail.appearances)
        assertEquals(listOf("Foreshadows issue #6."), detail.notes)
        assertEquals(listOf("Title quote: From Bob Dylan's Desolation Row."), detail.trivia)
    }

    @Test
    fun wpCandidateScorerRejectsChecklistsAndMatchesExactIssue() {
        val checklistScore = MarvelApi.scoreWpSearchCandidate(
            "Amazing Fantasy 15",
            "Amazing Fantasy #15 (Spider-Man Debut)",
            "CHECKLIST: March 04, 2026",
            "https://comics.codes/checklist-march-04-2026/",
        )
        val exactScore = MarvelApi.scoreWpSearchCandidate(
            "Amazing Fantasy 15",
            "Amazing Fantasy #15 (Spider-Man Debut)",
            "Amazing Fantasy #15 &#8211; Spider-Man! (2012)",
            "https://getcomics.org/marvel/amazing-fantasy-15-spider-man-2012/",
        )
        val facsimileScore = MarvelApi.scoreWpSearchCandidate(
            "Amazing Fantasy 15",
            "Amazing Fantasy #15 (Spider-Man Debut)",
            "Amazing Fantasy #15: Facsimile Edition (2019)",
            "https://comics.codes/amazing-fantasy-15-facsimile-edition-2019/",
        )
        assertTrue(checklistScore < 0)
        assertTrue(exactScore > facsimileScore)
        assertTrue(facsimileScore > 20)

        // Ensure Avengers Vol 1 2 (1963) rejects Uncanny Avengers Vol. 2 and Avengers Vol. 1-2 TPB (2017)
        val uncannyScore = MarvelApi.scoreWpSearchCandidate(
            "Avengers 2 1963",
            "Avengers Vol 1 2",
            "Uncanny Avengers Vol. 2 #1-5 (2015)",
            "https://getcomics.org/marvel/uncanny-avengers-vol-2-1-5-2015/",
            "September 3, 1963",
        )
        val tpbScore = MarvelApi.scoreWpSearchCandidate(
            "Avengers 2 1963",
            "Avengers Vol 1 2",
            "Avengers Vol. 1-2 (TPB) (2017)",
            "https://getcomics.org/marvel/avengers-vol-1-2-tpb-2017/",
            "September 3, 1963",
        )
        assertTrue("Expected uncannyScore < 35, was $uncannyScore", uncannyScore < 35)
        assertTrue("Expected tpbScore < 35, was $tpbScore", tpbScore < 35)
    }

    @Test
    fun comicDownloadFileValidationAcceptsArchivesAndBlocksExecutables() {
        assertTrue(isAllowedComicFile("https://example.com/Spider-Man_01.cbz"))
        assertTrue(isAllowedComicFile("https://example.com/Batman.cbr?token=abc"))
        assertTrue(isAllowedComicFile("issue.zip"))
        assertTrue(isAllowedComicFile("graphic_novel.pdf"))
        assertTrue(isAllowedComicFile("content://provider/doc/123", "application/vnd.comicbook+zip"))

        assertFalse(isAllowedComicFile("https://evil.com/app.apk"))
        assertFalse(isAllowedComicFile("https://evil.com/setup.exe"))
        assertFalse(isAllowedComicFile("script.sh"))
        assertFalse(isAllowedComicFile("page.html"))
        assertFalse(isAllowedComicFile("https://example.com/unknown_no_ext"))
        assertFalse(isAllowedComicFile("unknown", "application/octet-stream"))
    }

    @Test
    fun comicMetadataMatcherDistinguishesVolumeNumbers() {
        assertEquals(1, extractComicVolumeNumber("Avengers by Jonathan Hickman: The Complete Collection Vol. 1 (2020)"))
        assertEquals(3, extractComicVolumeNumber("Avengers by Jonathan Hickman The Complete Collection Vol 1 3"))
        val vol1 = LookupItem(
            title = "Avengers by Jonathan Hickman: The Complete Collection Vol. 1",
            thumb = "https://img/v1.jpg",
            extract = "",
            url = "https://marvel.fandom.com/v1",
            sourceName = "Marvel DB",
        )
        val vol3 = LookupItem(
            title = "Avengers by Jonathan Hickman: The Complete Collection Vol. 3",
            thumb = "https://img/v3.jpg",
            extract = "",
            url = "https://marvel.fandom.com/v3",
            sourceName = "Marvel DB",
        )
        val orig = "Avengers by Jonathan Hickman - The Complete Collection Vol 1 (2020)"
        assertTrue(scoreComicDbMatch(orig, vol1) > scoreComicDbMatch(orig, vol3))
        assertTrue(scoreComicDbMatch(orig, vol3) < 0)

        // Ensure generic series pages are rejected
        val orig4 = "Avengers by Jonathan Hickman - The Complete Collection Vol 4 (2021)"
        val genericV4 = LookupItem("Avengers Vol 4", "https://img/a4.jpg", "", "https://marvel.fandom.com/a4", "Marvel DB")
        val newAvV3 = LookupItem("New Avengers Vol 3", "https://img/na3.jpg", "", "https://marvel.fandom.com/na3", "Marvel DB")
        assertTrue(scoreComicDbMatch(orig4, genericV4) < 0)
        assertTrue(scoreComicDbMatch(orig4, newAvV3) < 0)
    }

    @Test
    fun findNextLibraryComicPrefersSequelInSameSeries() {
        val c1 = ComicLibraryEntry("1", "Spider-Man #1", "f1", "CBZ", currentPage = 20, totalPages = 21)
        val c2 = ComicLibraryEntry("2", "Spider-Man #2", "f2", "CBZ", currentPage = 20, totalPages = 21)
        val c3 = ComicLibraryEntry("3", "Spider-Man #3", "f3", "CBZ", currentPage = 0, totalPages = 22)
        val other = ComicLibraryEntry("4", "Batman #1", "f4", "CBZ", currentPage = 0, totalPages = 22)
        assertEquals("3", findNextLibraryComic(c1, listOf(other, c1, c2, c3))?.id)

        val v1 = ComicLibraryEntry("v1", "Avengers Vol. 1", "fv1", "CBZ", currentPage = 10, totalPages = 11)
        val v2 = ComicLibraryEntry("v2", "Avengers Vol. 2", "fv2", "CBZ", currentPage = 0, totalPages = 50)
        assertEquals("v2", findNextLibraryComic(v1, listOf(other, v1, v2))?.id)

        val solo = ComicLibraryEntry("s1", "Watchmen", "fs1", "CBZ", currentPage = 5, totalPages = 6)
        assertEquals("4", findNextLibraryComic(solo, listOf(solo, other))?.id)
    }

    @Test
    fun computeReadingStreakHandlesConsecutiveGapsAndMalformedDates() {
        val today = java.time.LocalDate.of(2026, 12, 21)
        assertEquals(0, computeReadingStreak(emptySet(), today))
        assertEquals(1, computeReadingStreak(setOf("2026-12-21"), today))
        assertEquals(1, computeReadingStreak(setOf("2026-12-20"), today))
        assertEquals(
            3,
            computeReadingStreak(setOf("2026-12-21", "2026-12-20", "2026-12-19", "2026-12-17", "bad-date"), today),
        )
        assertEquals(0, computeReadingStreak(setOf("2026-12-19", "2026-12-18"), today))
    }

    @Test
    fun formatComicDisplayTitleCleansFandomVolIssueFormat() {
        assertEquals(
            "Avengers by Jonathan Hickman: The Complete Collection Vol. 3",
            formatComicDisplayTitle("Avengers by Jonathan Hickman: The Complete Collection Vol 1 3"),
        )
        assertEquals(
            "Avengers #2",
            formatComicDisplayTitle("Avengers Vol 1 2"),
        )
        assertEquals(
            "Amazing Spider-Man (Vol. 6) #12",
            formatComicDisplayTitle("Amazing Spider-Man Vol 6 12"),
        )
        assertEquals(
            "Watchmen",
            formatComicDisplayTitle("Watchmen"),
        )
    }

    @Test
    fun extractGetComicsDirectDownloadUrlPicksDirectDlsAndMatchesVolume() {
        val singleHtml = """
            <div class="post-contents">
              <a class="aio-red" href="https://getcomics.org/dls/pix123:abc==" title="">PIXELDRAIN</a>
              <a class="aio-blue" href="https://getcomics.org/dls/mega123:abc==" title="Mega Link">Mega Link</a>
              <a class="aio-red" href="https://getcomics.org/dls/cpx04CzfpdkVpTOynEf+hOtR286qHl+K/U/T8jC3Gig==:C3c6a52==" title="Download Now">Download Now</a>
              <a class="aio-orange" href="https://getcomics.org/dls/mir123:abc==" title="Mirror Download">Mirror Download</a>
            </div>
        """.trimIndent()
        assertEquals(
            "https://getcomics.org/dls/cpx04CzfpdkVpTOynEf+hOtR286qHl+K/U/T8jC3Gig==:C3c6a52==",
            MarvelApi.extractGetComicsDirectDownloadUrl(singleHtml, "Avengers: Time Runs Out Collection (2019)"),
        )

        val multiVolHtml = """
            <p>Avengers by Jonathan Hickman – The Complete Collection Vol. 1 (2020) (401 MB) :<br/>
            <a href="https://getcomics.org/dls/vol1main:aaa==">Main Server</a> |
            <a href="https://getcomics.org/dls/vol1mega:aaa==">Mega</a></p>
            <p>Avengers by Jonathan Hickman – The Complete Collection Vol. 3 (2021) (633 MB) :<br/>
            <a href="https://getcomics.org/dls/vol3main:ccc==">Main Server</a> |
            <a href="https://getcomics.org/dls/vol3mega:ccc==">Mega</a></p>
        """.trimIndent()
        assertEquals(
            "https://getcomics.org/dls/vol3main:ccc==",
            MarvelApi.extractGetComicsDirectDownloadUrl(multiVolHtml, "Avengers by Jonathan Hickman: The Complete Collection Vol. 3"),
        )

        val onlyMirrorsHtml = """
            <a href="https://getcomics.org/dls/megaOnly:111==">Mega Link</a>
            <a href="https://getcomics.org/dls/mediafireOnly:222==">Mediafire Link</a>
        """.trimIndent()
        assertEquals(null, MarvelApi.extractGetComicsDirectDownloadUrl(onlyMirrorsHtml, "Some Comic"))
    }

    @Test
    fun extendedComicExtensionsAndCleanFileNameWork() {
        assertTrue(isAllowedComicFile("https://example.com/Saga_01.cbs"))
        assertTrue(isAllowedComicFile("https://example.com/Hellboy.cbt"))
        assertTrue(isAllowedComicFile("https://example.com/Invincible.cb7"))
        assertTrue(isAllowedComicFile("https://example.com/Sandman.epub"))
        assertTrue(isAllowedComicFile("https://example.com/Issue.cba"))
        assertTrue(isAllowedComicFile("archive.tar"))
        assertTrue(isAllowedComicFile("archive.7z"))
        assertTrue(isAllowedComicFile("archive.rar"))
        assertTrue(isAllowedComicFile("https://example.com/Spider-Man_01.cbz"))
        assertTrue(isAllowedComicFile("https://example.com/Batman.cbr?token=abc"))
        assertTrue(isAllowedComicFile("issue.zip"))
        assertTrue(isAllowedComicFile("graphic_novel.pdf"))

        assertFalse(isAllowedComicFile("https://evil.com/app.apk"))
        assertFalse(isAllowedComicFile("https://evil.com/setup.exe"))
        assertFalse(isAllowedComicFile("page.html"))

        assertEquals("Saga 01", cleanComicFileName("Saga_01.cbs"))
        assertEquals("Hellboy", cleanComicFileName("Hellboy (2019).cbt"))
        assertEquals("Invincible", cleanComicFileName("Invincible_[Digital].cb7"))
        assertEquals("Sandman", cleanComicFileName("Sandman.epub"))
    }

    @Test
    fun scrapedDirectDownloadUrlDetectionWorks() {
        assertTrue(DownloadTracker.isScrapedDirectDownloadUrl("https://getcomics.org/dls/cpx04CzfpdkVpTOynEf+hOtR286qHl+K:C3c6a52=="))
        assertTrue(DownloadTracker.isScrapedDirectDownloadUrl("https://cdn.example.com/comics/Batman_001.cbs"))
        assertTrue(DownloadTracker.isScrapedDirectDownloadUrl("https://cdn.example.com/comics/Batman_001.cbz"))

        assertFalse(DownloadTracker.isScrapedDirectDownloadUrl("https://getcomics.org/?s=Batman"))
        assertFalse(DownloadTracker.isScrapedDirectDownloadUrl("https://getcomics.org/dc/batman-1-2024/"))
        assertFalse(DownloadTracker.isScrapedDirectDownloadUrl("https://evil.com/payload.apk"))
    }

    @Test
    fun wikipediaComicFilterAcceptsComicsAndRejectsUnrelatedEntries() {
        assertTrue(
            MarvelApi.isComicWikipediaEntry(
                "Civil War (comics)",
                "Civil War is a 2006-2007 Marvel Comics crossover storyline.",
            ),
        )
        assertTrue(
            MarvelApi.isComicWikipediaEntry(
                "Watchmen",
                "Watchmen is a comic book limited series by Alan Moore and Dave Gibbons.",
            ),
        )
        assertTrue(
            MarvelApi.isComicWikipediaEntry(
                "Chainsaw Man",
                "Chainsaw Man is a Japanese manga series written and illustrated by Tatsuki Fujimoto.",
            ),
        )

        assertFalse(
            MarvelApi.isComicWikipediaEntry(
                "American Civil War",
                "The American Civil War was a civil war in the United States between the Union and the Confederacy.",
            ),
        )
        assertFalse(
            MarvelApi.isComicWikipediaEntry(
                "Batman, Turkey",
                "Batman is a city in the Southeastern Anatolia Region of Turkey.",
            ),
        )
        assertFalse(
            MarvelApi.isComicWikipediaEntry(
                "Adobe Flash",
                "Adobe Flash is a deprecated multimedia software platform used for production of animations.",
            ),
        )
    }

    @Test
    fun convertFileToCbzConvertsZipAndSkipsNonImageEntries() {
        val srcZip = File.createTempFile("test_src_", ".zip")
        val outCbz = File.createTempFile("test_out_", ".cbz")
        try {
            val img1 = byteArrayOf(1, 2, 3, 4)
            val img2 = byteArrayOf(5, 6, 7, 8)
            ZipOutputStream(FileOutputStream(srcZip)).use { zos ->
                zos.putNextEntry(ZipEntry("ComicInfo.xml"))
                zos.write("<ComicInfo/>".toByteArray())
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("002.png"))
                zos.write(img2)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("001.jpg"))
                zos.write(img1)
                zos.closeEntry()
            }

            val pageCount = convertFileToCbz(srcZip, outCbz).getOrThrow()
            assertEquals(2, pageCount)

            SeekableZipReader.open(outCbz).getOrThrow().use { reader ->
                assertEquals(listOf("001.jpg", "002.png"), reader.entryNames)
                assertArrayEquals(img1, reader.readEntryBytes("001.jpg"))
                assertArrayEquals(img2, reader.readEntryBytes("002.png"))
            }
        } finally {
            srcZip.delete()
            outCbz.delete()
        }
    }

    @Test
    fun comicMetadataMatcherPrefersExactIssueOverSequelAndOverview() {
        val orig = "Deadpool Kills the Marvel Universe 01 of 04 2012 Digital G85-Empire"
        val exactIssue = LookupItem(
            title = "Deadpool Kills the Marvel Universe Vol 1 1",
            thumb = "https://img/d1.jpg",
            extract = "August 2012",
            url = "https://marvel.fandom.com/wiki/Deadpool_Kills_the_Marvel_Universe_Vol_1_1",
            sourceName = "Marvel DB",
        )
        val sequelIssue = LookupItem(
            title = "Deadpool Kills the Marvel Universe Again Vol 1 1",
            thumb = "https://img/d_again.jpg",
            extract = "July 2017",
            url = "https://marvel.fandom.com/wiki/Deadpool_Kills_the_Marvel_Universe_Again_Vol_1_1",
            sourceName = "Marvel DB",
        )
        val overviewPage = LookupItem(
            title = "Deadpool Kills the Marvel Universe Vol 1",
            thumb = "https://img/overview.jpg",
            extract = "Series overview",
            url = "https://marvel.fandom.com/wiki/Deadpool_Kills_the_Marvel_Universe_Vol_1",
            sourceName = "Marvel DB",
        )

        val exactScore = scoreComicDbMatch(orig, exactIssue)
        val sequelScore = scoreComicDbMatch(orig, sequelIssue)
        val overviewScore = scoreComicDbMatch(orig, overviewPage)
        assertTrue("Expected exactScore ($exactScore) > sequelScore ($sequelScore)", exactScore > sequelScore)
        assertTrue("Expected exactScore ($exactScore) > overviewScore ($overviewScore)", exactScore > overviewScore)
    }

    @Test
    fun coverFingerprintAndConversionHelpersWork() {
        val p1 = IntArray(256) { i -> (i shl 16) or ((255 - i) shl 8) or 128 }
        val p2 = IntArray(256) { i -> ((255 - i) shl 16) or (i shl 8) or 10 }
        val fp1 = computeCoverFingerprint(p1)
        val fp2 = computeCoverFingerprint(p2)
        assertEquals(1.0f, coverSimilarity(fp1, fp1), 0.001f)
        assertTrue(coverSimilarity(fp1, fp2) < 0.9f)

        assertTrue(isNeedsConversionFormat("CBR"))
        assertTrue(isNeedsConversionFormat("cb7"))
        assertFalse(isNeedsConversionFormat("CBZ"))
        assertFalse(isNeedsConversionFormat("PDF"))
    }
}
