package com.mcusite.roadmap

data class ComicPublisher(
    val id: String,
    val name: String,
    val shortName: String,
    val tagline: String,
    val accentHex: Long,
)

data class FeaturedComicRun(
    val id: String,
    val publisherId: String,
    val title: String,
    val year: String,
    val creator: String,
    val issues: String,
    val summary: String,
    val wikiQuery: String,
    val dbSource: String = "wiki",
    val coverUrl: String? = null,
    val links: Map<String, String> = emptyMap(),
)

data class AvatarPreset(
    val id: String,
    val label: String,
    val bgHex: Long,
    val imageUrl: String,
)

data class ReadingGuide(
    val id: String,
    val publisherId: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val catalog: Catalog,
)

object CatalogRegistry {
    @Volatile
    var publishers: List<ComicPublisher> = emptyList()
        private set

    @Volatile
    var avatarPresets: List<AvatarPreset> = emptyList()
        private set

    @Volatile
    var featuredRuns: List<FeaturedComicRun> = emptyList()
        private set

    @Volatile
    var guides: List<ReadingGuide> = emptyList()
        private set

    fun init(
        publishers: List<ComicPublisher>,
        avatarPresets: List<AvatarPreset>,
        featuredRuns: List<FeaturedComicRun>,
        guides: List<ReadingGuide>,
    ) {
        this.publishers = publishers
        this.avatarPresets = avatarPresets
        this.featuredRuns = featuredRuns
        this.guides = guides
    }
}

val COMIC_PUBLISHERS: List<ComicPublisher>
    get() = CatalogRegistry.publishers

val AVATAR_PRESETS: List<AvatarPreset>
    get() = CatalogRegistry.avatarPresets

val FEATURED_COMIC_RUNS: List<FeaturedComicRun>
    get() = CatalogRegistry.featuredRuns

fun buildAllReadingGuides(marvelCatalog: Catalog): List<ReadingGuide> =
    CatalogRegistry.guides.ifEmpty {
        listOf(
            ReadingGuide(
                id = "marvel_616",
                publisherId = "marvel",
                title = "Marvel: Earth-616",
                shortTitle = "Marvel 616",
                subtitle = "Golden Age to Secret Wars & Krakoa",
                catalog = marvelCatalog,
            ),
        )
    }
