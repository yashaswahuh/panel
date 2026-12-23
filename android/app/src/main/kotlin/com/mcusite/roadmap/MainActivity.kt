package com.mcusite.roadmap

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import coil.Coil
import coil.ImageLoader
import com.mcusite.roadmap.ui.AddToListDialog
import com.mcusite.roadmap.ui.ExportDialog
import com.mcusite.roadmap.ui.ExpressiveComicBackdrop
import com.mcusite.roadmap.ui.ExpressiveFloatingNavBar
import com.mcusite.roadmap.ui.HomeScreen
import com.mcusite.roadmap.ui.IssueDetailContent
import com.mcusite.roadmap.ui.IssueTarget
import com.mcusite.roadmap.ui.LibraryScreen
import com.mcusite.roadmap.ui.LookupScreen
import com.mcusite.roadmap.ui.MilestoneDetailContent
import com.mcusite.roadmap.ui.NavTabSpec
import com.mcusite.roadmap.ui.OnboardingScreen
import com.mcusite.roadmap.ui.PanelProgressBar
import com.mcusite.roadmap.ui.ReleasesScreen
import com.mcusite.roadmap.ui.RoadmapScreen
import com.mcusite.roadmap.ui.SettingsScreen
import com.mcusite.roadmap.ui.StartQuizSheet
import com.mcusite.roadmap.ui.UserAvatar
import com.mcusite.roadmap.ui.theme.Earth616RoadmapTheme
import com.mcusite.roadmap.ui.theme.MonoFontFamily
import com.mcusite.roadmap.ui.theme.PanelMotion
import com.mcusite.roadmap.ui.theme.PanelShapes
import com.mcusite.roadmap.ui.theme.PanelSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.net.URLEncoder

private enum class AppTab(val label: String) {
    Home("Home"),
    Releases("Releases"),
    Lookup("Search"),
    Roadmap("Guide"),
    Reader("Library"),
}

class MainActivity : ComponentActivity() {
    private val volumePageEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    private var readerInterceptsVolume = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (readerInterceptsVolume) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) volumePageEvents.tryEmit(1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) volumePageEvents.tryEmit(-1)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadTracker.ensureNotificationChannel(this)
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient {
                    OkHttpClient.Builder()
                        .addInterceptor { chain ->
                            val req = chain.request().newBuilder()
                                .removeHeader("Referer")
                                .header("User-Agent", "PanelComicApp/0.4 (Android)")
                                .header("Accept", "image/webp,image/png,image/jpeg,*/*")
                                .build()
                            chain.proceed(req)
                        }
                        .build()
                }
                .crossfade(true)
                .build(),
        )
        enableEdgeToEdge()
        val catalog = loadCatalog(this)
        val store = ProgressStore(this)
        val initialComicUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null

        setContent {
            var themeMode by remember { mutableStateOf(store.loadThemeMode()) }
            var amoledDark by remember { mutableStateOf(store.isAmoledDark()) }
            var dynamicColor by remember { mutableStateOf(store.isDynamicColor()) }
            var accent by remember { mutableStateOf(store.loadAccent()) }
            var a11y by remember { mutableStateOf(store.loadA11y()) }
            var userProfile by remember { mutableStateOf(store.loadUserProfile()) }
            var comicsFolders by remember { mutableStateOf(store.loadComicsFolders()) }
            val isDark = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDark
                    controller.isAppearanceLightNavigationBars = !isDark
                }
            }

            Earth616RoadmapTheme(
                darkTheme = isDark,
                accent = accent,
                dynamicColor = dynamicColor,
                amoledDark = amoledDark,
                highContrast = a11y.highContrast,
                fontScale = a11y.fontScale,
                dyslexiaSpacing = a11y.dyslexiaSpacing,
            ) {
                if (!userProfile.onboardingCompleted) {
                    OnboardingScreen(
                        initialProfile = userProfile,
                        themeMode = themeMode,
                        accent = accent,
                        onSelectThemeMode = { next ->
                            themeMode = next
                            store.saveThemeMode(next)
                        },
                        onSelectAccent = { next ->
                            accent = next
                            store.saveAccent(next)
                        },
                        onAddFolder = { uri ->
                            persistReadWriteTreePermission(this@MainActivity, uri)
                            val uriStr = uri.toString()
                            val label = formatFolderLabel(uri)
                            val updated = comicsFolders.filterNot { it.uri == uriStr } + LibraryFolder(uriStr, label)
                            comicsFolders = updated
                            store.saveComicsFolders(updated)
                        },
                        onFinish = { completed ->
                            val saved = completed.copy(onboardingCompleted = true)
                            userProfile = saved
                            store.saveUserProfile(saved)
                        },
                    )
                } else {
                    Earth616App(
                        catalog = catalog,
                        store = store,
                        userProfile = userProfile,
                        themeMode = themeMode,
                        darkTheme = isDark,
                        amoledDark = amoledDark,
                        dynamicColor = dynamicColor,
                        accent = accent,
                        a11y = a11y,
                        initialComicUri = initialComicUri,
                        volumePageEvents = volumePageEvents,
                        onReaderActiveChanged = { readerInterceptsVolume = it },
                        onUpdateProfile = { updated ->
                            userProfile = updated
                            store.saveUserProfile(updated)
                        },
                        onReplayOnboarding = {
                            val reset = userProfile.copy(onboardingCompleted = false)
                            userProfile = reset
                            store.saveUserProfile(reset)
                        },
                        onSelectThemeMode = { next ->
                            themeMode = next
                            store.saveThemeMode(next)
                        },
                        onToggleAmoledDark = { next ->
                            amoledDark = next
                            store.setAmoledDark(next)
                        },
                        onToggleDynamicColor = { next ->
                            dynamicColor = next
                            store.setDynamicColor(next)
                        },
                        onUpdateAccent = { next ->
                            accent = next
                            store.saveAccent(next)
                        },
                        onUpdateA11y = { updated ->
                            a11y = updated
                            store.saveA11y(updated)
                        },
                        onApplyImportedSettings = { s ->
                            s.themeMode?.let { themeMode = it }
                            s.amoled?.let { amoledDark = it }
                            s.dynamicColor?.let { dynamicColor = it }
                            s.accent?.let { accent = it }
                            s.a11y?.let { a11y = it }
                        },
                    )
                }
            }
        }
    }
}

internal fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

internal fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")

internal fun downloadComicFile(
    context: Context,
    url: String,
    title: String,
    allowExtensionless: Boolean = false,
): Boolean {
    if (isBlockedExtension(url) || (!allowExtensionless && !isAllowedComicFile(url))) return false
    val customFolderUri = ProgressStore(context).loadDownloadFolder()?.uri
    val res = DownloadTracker.enqueue(
        context = context,
        url = url,
        title = title,
        allowExtensionless = allowExtensionless,
        customFolderUri = customFolderUri,
    )
    return res.isSuccess
}

internal fun openOrDownloadSourceUrl(
    context: Context,
    source: ComicSource,
    query: String,
    resolvedUrl: String,
    onFeedback: (String) -> Unit,
) {
    if (source.isDirectDownload || DownloadTracker.isScrapedDirectDownloadUrl(resolvedUrl)) {
        if (isBlockedExtension(resolvedUrl)) {
            onFeedback(UNSUPPORTED_FILE_MESSAGE)
            return
        }
        val allowExtensionless = MarvelApi.isGetComicsDirectDownloadUrl(resolvedUrl)
        val queued = downloadComicFile(context, resolvedUrl, query, allowExtensionless = allowExtensionless)
        if (queued) {
            onFeedback("Downloading from ${source.name}…")
        } else if (!source.isDirectDownload) {
            openUrl(context, resolvedUrl)
        } else {
            onFeedback("Could not start download")
        }
    } else {
        openUrl(context, resolvedUrl)
    }
}

internal fun triggerComicSource(
    context: Context,
    source: ComicSource,
    query: String,
    onFeedback: (String) -> Unit,
) {
    openOrDownloadSourceUrl(context, source, query, buildSourceUrl(source.urlTemplate, query), onFeedback)
}

@Composable
private fun rememberIsOffline(): Boolean {
    val context = LocalContext.current
    fun checkNow(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(net) ?: return true
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    var offline by remember { mutableStateOf(checkNow()) }
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { offline = false }
            override fun onLost(network: Network) { offline = checkNow() }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                offline = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(cb) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(cb) } }
    }
    return offline
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Earth616App(
    catalog: Catalog,
    store: ProgressStore,
    userProfile: UserProfile,
    themeMode: String,
    darkTheme: Boolean,
    amoledDark: Boolean,
    dynamicColor: Boolean,
    accent: String,
    a11y: A11ySettings,
    initialComicUri: Uri? = null,
    volumePageEvents: SharedFlow<Int>,
    onReaderActiveChanged: (Boolean) -> Unit,
    onUpdateProfile: (UserProfile) -> Unit,
    onReplayOnboarding: () -> Unit,
    onSelectThemeMode: (String) -> Unit,
    onToggleAmoledDark: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onUpdateAccent: (String) -> Unit,
    onUpdateA11y: (A11ySettings) -> Unit,
    onApplyImportedSettings: (ProgressStore.ImportedSettings) -> Unit = {},
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val reduceMotion = PanelMotion.rememberReduceMotion()
    val isOffline = rememberIsOffline()

    val downloads by DownloadTracker.downloads.collectAsState()
    val activeDownloadCount = remember(downloads) {
        downloads.count {
            it.status == DownloadItemStatus.Queued ||
                it.status == DownloadItemStatus.Running ||
                it.status == DownloadItemStatus.Paused ||
                it.status == DownloadItemStatus.Failed
        }
    }
    var showDownloadsSheet by remember { mutableStateOf(false) }
    var showNotifRationale by remember { mutableStateOf(false) }
    var pendingFeedbackAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        store.setAskedNotificationPermission()
        pendingFeedbackAction?.invoke()
        pendingFeedbackAction = null
    }

    fun requestNotifPermissionThen(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !store.hasAskedNotificationPermission() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingFeedbackAction = action
            showNotifRationale = true
        } else {
            action()
        }
    }

    var readingDates by remember { mutableStateOf(store.loadReadingDates()) }
    val readingStreak = remember(readingDates) { computeReadingStreak(readingDates) }
    var activeTab by remember { mutableStateOf(AppTab.Home) }
    var showSettings by remember { mutableStateOf(false) }
    var topBarVisible by remember { mutableStateOf(true) }
    var readIds by remember { mutableStateOf(store.loadReadIds()) }
    var savedIds by remember { mutableStateOf(store.loadBookmarks()) }
    var sources by remember { mutableStateOf(store.loadSources()) }
    var dbSources by remember { mutableStateOf(store.loadDbSources()) }
    var library by remember { mutableStateOf(store.loadLibrary()) }
    var comicsFolders by remember { mutableStateOf(store.loadComicsFolders()) }
    var downloadFolder by remember { mutableStateOf(store.loadDownloadFolder()) }
    var deleteOriginalAfterConvert by remember { mutableStateOf(store.isDeleteOriginalAfterConvert()) }
    var convertingLabel by remember { mutableStateOf<String?>(null) }
    var scanningFolder by remember { mutableStateOf(false) }
    var recognizingMetadata by remember { mutableStateOf(false) }
    var customLists by remember { mutableStateOf(store.loadCustomLists()) }
    var openReaderEntry by remember { mutableStateOf<ComicLibraryEntry?>(null) }
    var volumeKeysEnabled by remember { mutableStateOf(store.isVolumeKeysEnabled()) }
    var tapZonesEnabled by remember { mutableStateOf(store.isTapZonesEnabled()) }
    var defaultReaderMode by remember { mutableStateOf(store.loadReaderMode()) }
    var defaultReaderFit by remember { mutableStateOf(store.loadReaderFit()) }
    var defaultReaderBg by remember { mutableStateOf(store.loadReaderBg()) }
    var defaultGridView by remember { mutableStateOf(store.isGridDefault()) }
    val allGuides = remember(catalog) { buildAllReadingGuides(catalog) }
    var selectedGuideId by remember {
        val saved = store.loadSelectedGuideId()
        val defaultGuide = allGuides.firstOrNull { it.publisherId in userProfile.favoritePublishers }?.id ?: "marvel_616"
        mutableStateOf(saved?.takeIf { id -> allGuides.any { it.id == id } } ?: defaultGuide)
    }
    val activeGuide = remember(allGuides, selectedGuideId) {
        allGuides.find { it.id == selectedGuideId } ?: allGuides.first()
    }
    val activeCatalog = activeGuide.catalog

    val fallbackSuggestions = remember(userProfile.favoritePublishers) {
        MarvelApi.dynamicFallbackSuggestions(userProfile.favoritePublishers, 8)
    }
    var suggestedQueries by remember {
        val (cached, _) = store.loadCachedSuggestions()
        mutableStateOf(cached.ifEmpty { fallbackSuggestions })
    }

    LaunchedEffect(userProfile.favoritePublishers) {
        val fresh = MarvelApi.fetchSuggestedQueries(maxCount = 8, favoritePublishers = userProfile.favoritePublishers)
        if (fresh.isNotEmpty()) {
            suggestedQueries = fresh
            store.saveCachedSuggestions(fresh)
        } else {
            suggestedQueries = fallbackSuggestions
        }
    }

    LaunchedEffect(openReaderEntry, volumeKeysEnabled) {
        onReaderActiveChanged(openReaderEntry != null && volumeKeysEnabled)
    }

    // Hide-on-scroll nested scroll connection for the top bar
    val topBarScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!showSettings) {
                    if (available.y < -12f) topBarVisible = false
                    else if (available.y > 12f) topBarVisible = true
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(activeTab, showSettings) {
        topBarVisible = true
    }

    var addMilestoneToListTarget by remember { mutableStateOf<Milestone?>(null) }
    var addPullListTarget by remember { mutableStateOf<CustomListItem?>(null) }
    var detailTarget by remember { mutableStateOf<Milestone?>(null) }
    var issueDetailTarget by remember { mutableStateOf<IssueTarget?>(null) }

    fun enrichEntriesMetadata(targets: List<ComicLibraryEntry>, forceRematch: Boolean = false) {
        val sanitized = targets.map { entry ->
            val orig = entry.originalFileName
            if (orig.isNullOrBlank()) return@map entry
            val cleanOrig = cleanComicFileName(orig)
            val badDataUri = entry.coverUrl?.startsWith("data:", ignoreCase = true) == true
            val origVol = extractComicVolumeNumber(orig)
            val matchVol = extractComicVolumeNumber(entry.matchedWikiTitle ?: entry.title)
            val volMismatch = origVol != null && matchVol != null && origVol != matchVol
            val lowCoverage = entry.metadataMatched && comicTokenOverlapCoverage(orig, entry.title) < 0.6f
            if (badDataUri || volMismatch || lowCoverage) {
                entry.copy(
                    title = cleanOrig,
                    coverUrl = if (badDataUri || volMismatch || lowCoverage) null else entry.coverUrl,
                    matchedWikiTitle = if (volMismatch || lowCoverage) null else entry.matchedWikiTitle,
                    matchedUrl = if (volMismatch || lowCoverage) null else entry.matchedUrl,
                    metadataMatched = false,
                )
            } else {
                val formatted = formatComicDisplayTitle(entry.title)
                if (formatted != entry.title) entry.copy(title = formatted) else entry
            }
        }
        if (sanitized != targets) {
            val byId = sanitized.associateBy { it.id }
            val fixedLibrary = library.map { byId[it.id] ?: it }
            library = fixedLibrary
            store.saveLibrary(fixedLibrary)
        }
        val pending = if (forceRematch) sanitized else sanitized.filter { !it.metadataMatched }
        if (pending.isEmpty()) return
        scope.launch {
            recognizingMetadata = true
            try {
                for (item in pending) {
                    val enriched = runCatching { recognizeComicMetadata(item, catalog, context) }.getOrNull() ?: continue
                    val updatedList = library.map { existing ->
                        if (existing.id == enriched.id) {
                            enriched.copy(
                                currentPage = existing.currentPage,
                                totalPages = maxOf(existing.totalPages, enriched.totalPages),
                                lastOpenedAt = existing.lastOpenedAt,
                                savedZoom = existing.savedZoom,
                                bookmarkedPages = existing.bookmarkedPages,
                            )
                        } else existing
                    }
                    library = updatedList
                    store.saveLibrary(updatedList)
                    if (openReaderEntry?.id == enriched.id) {
                        openReaderEntry = openReaderEntry?.copy(title = enriched.title)
                    }
                }
            } finally {
                recognizingMetadata = false
            }
        }
    }

    fun refreshAllFolders(folders: List<LibraryFolder> = comicsFolders, showFeedback: Boolean = false) {
        if (folders.isEmpty()) return
        scope.launch {
            scanningFolder = true
            try {
                val updated = scanComicsFolders(context, folders, library)
                library = updated
                store.saveLibrary(updated)
                if (showFeedback) {
                    val folderCount = updated.count { it.fromFolder }
                    snackbar.showSnackbar("Found $folderCount comic(s) across ${folders.size} folder(s)")
                }
                enrichEntriesMetadata(updated)
            } finally {
                scanningFolder = false
            }
        }
    }

    fun addComicsFolder(uri: Uri) {
        persistReadWriteTreePermission(context, uri)
        val uriStr = uri.toString()
        val label = formatFolderLabel(uri)
        val updatedFolders = comicsFolders.filterNot { it.uri == uriStr } + LibraryFolder(uriStr, label)
        comicsFolders = updatedFolders
        store.saveComicsFolders(updatedFolders)
        refreshAllFolders(updatedFolders, showFeedback = true)
    }

    fun removeComicsFolder(uriStr: String) {
        runCatching { releaseTreePermission(context, Uri.parse(uriStr)) }
        val updatedFolders = comicsFolders.filterNot { it.uri == uriStr }
        comicsFolders = updatedFolders
        store.saveComicsFolders(updatedFolders)
        val remaining = if (updatedFolders.isEmpty()) {
            library.filterNot { it.fromFolder }
        } else {
            library.filterNot { it.fromFolder && (it.folderUri == uriStr || it.folderUri == null) }
        }
        library = remaining
        store.saveLibrary(remaining)
        if (updatedFolders.isNotEmpty()) refreshAllFolders(updatedFolders, showFeedback = false)
        scope.launch { snackbar.showSnackbar("Folder removed") }
    }

    fun openUriInReader(uri: Uri) {
        scope.launch {
            val res = importComicUri(context, uri)
            val entry = res.getOrNull()
            if (entry != null) {
                val existing = library.find { it.id == entry.id }
                val merged = existing?.copy(lastOpenedAt = System.currentTimeMillis()) ?: entry
                val nextList = listOf(merged) + library.filterNot { it.id == merged.id }
                library = nextList
                store.saveLibrary(nextList)
                openReaderEntry = merged
                if (!merged.metadataMatched) enrichEntriesMetadata(listOf(merged))
            } else {
                snackbar.showSnackbar(res.exceptionOrNull()?.message ?: "Could not open file")
            }
        }
    }

    fun convertLibraryEntry(entry: ComicLibraryEntry) {
        scope.launch {
            convertingLabel = entry.title
            try {
                val res = convertComicToCbz(
                    context = context,
                    sourcePathOrUri = entry.filePath,
                    outputFolderUri = downloadFolder?.uri,
                    deleteOriginal = deleteOriginalAfterConvert,
                    sourceFolderUri = entry.folderUri,
                )
                val converted = res.getOrNull()
                if (converted != null) {
                    if (deleteOriginalAfterConvert) {
                        val cleaned = library.filterNot { it.id == entry.id }
                        library = cleaned
                        store.saveLibrary(cleaned)
                    }
                    issueDetailTarget = null
                    if (comicsFolders.isNotEmpty()) {
                        refreshAllFolders(comicsFolders, showFeedback = false)
                    }
                    val openUri = if (converted.uri.startsWith("content://")) {
                        Uri.parse(converted.uri)
                    } else {
                        Uri.fromFile(File(converted.uri))
                    }
                    openUriInReader(openUri)
                } else {
                    snackbar.showSnackbar(res.exceptionOrNull()?.message ?: "Conversion failed")
                }
            } finally {
                convertingLabel = null
            }
        }
    }

    // Poll active downloads
    LaunchedEffect(downloads) {
        val hasActive = downloads.any {
            it.status == DownloadItemStatus.Queued ||
                it.status == DownloadItemStatus.Running ||
                it.status == DownloadItemStatus.Paused
        }
        if (hasActive) {
            while (true) {
                val toAutoOpen = DownloadTracker.poll(context)
                toAutoOpen.forEach { done ->
                    done.localUri?.let { openUriInReader(Uri.parse(it)) }
                }
                delay(1000)
                if (DownloadTracker.downloads.value.none {
                        it.status == DownloadItemStatus.Queued ||
                            it.status == DownloadItemStatus.Running ||
                            it.status == DownloadItemStatus.Paused
                    }
                ) break
            }
        }
    }

    var autoCheckUpdates by remember { mutableStateOf(store.loadAutoCheckUpdates()) }
    var includePrereleases by remember { mutableStateOf(store.loadIncludePrereleases()) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val availableAppUpdate by AppUpdater.availableUpdate.collectAsState()
    val appUpdateDlState by AppUpdater.downloadState.collectAsState()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val referencedPaths = library.map { it.filePath }.toSet()
            File(context.filesDir, "comics").listFiles()?.forEach { f ->
                if (f.absolutePath !in referencedPaths) runCatching { f.deleteRecursively() }
            }
            File(context.cacheDir, "reader_tmp").listFiles()?.forEach { f ->
                runCatching { f.deleteRecursively() }
            }
        }
        if (comicsFolders.isNotEmpty()) refreshAllFolders(comicsFolders, showFeedback = false)
        else enrichEntriesMetadata(library)
        if (autoCheckUpdates) {
            val currentVer = AppUpdater.getCurrentVersionName(context)
            val res = AppUpdater.checkForUpdates(currentVer, includePrereleases)
            if (res.getOrNull() != null) {
                showUpdateDialog = true
            }
        }
    }

    LaunchedEffect(initialComicUri) {
        if (initialComicUri != null) {
            activeTab = AppTab.Reader
            openUriInReader(initialComicUri)
        }
    }

    var selectedTrackId by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var verdictMode by remember { mutableStateOf("all") }
    var statusFilter by remember { mutableStateOf("all") }
    var isGridView by remember { mutableStateOf(defaultGridView) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showQuizSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }

    var lookupQuery by remember { mutableStateOf("") }
    var lookupSource by remember { mutableStateOf("fandom") }
    var lookupResults by remember { mutableStateOf<List<LookupItem>>(emptyList()) }
    var lookupLoading by remember { mutableStateOf(false) }
    var lookupError by remember { mutableStateOf<String?>(null) }
    var recentSearches by remember { mutableStateOf(store.loadRecentSearches()) }

    fun triggerLookup(query: String, source: String = lookupSource) {
        val q = query.trim()
        if (q.isEmpty()) return
        lookupQuery = q
        lookupSource = source
        showSettings = false
        activeTab = AppTab.Lookup
        recentSearches = store.addRecentSearch(q)
        scope.launch {
            lookupLoading = true
            lookupError = null
            try {
                lookupResults = when (source) {
                    "fandom" -> MarvelApi.searchMarvelDb(q)
                    "dc" -> MarvelApi.searchDcDb(q)
                    "image" -> MarvelApi.searchImageDb(q)
                    "dark_horse" -> MarvelApi.searchDarkHorseDb(q)
                    else -> MarvelApi.searchWikipedia(q)
                }
            } catch (e: Exception) {
                lookupError = e.message ?: "Network error"
                lookupResults = emptyList()
            } finally {
                lookupLoading = false
            }
        }
    }

    fun openLocalComicDetails(entry: ComicLibraryEntry) {
        issueDetailTarget = IssueTarget(
            titleOrUrl = entry.matchedWikiTitle ?: entry.title,
            thumbHint = entry.coverUrl,
            fallbackUrl = entry.matchedUrl,
            parentMilestone = null,
            localEntry = entry,
        )
    }

    val navTabs = remember {
        listOf(
            NavTabSpec(AppTab.Home, AppTab.Home.label, Icons.Filled.Home, Icons.Outlined.Home),
            NavTabSpec(AppTab.Releases, AppTab.Releases.label, Icons.Filled.NewReleases, Icons.Outlined.NewReleases),
            NavTabSpec(AppTab.Lookup, AppTab.Lookup.label, Icons.Filled.Search, Icons.Outlined.Search),
            NavTabSpec(AppTab.Roadmap, AppTab.Roadmap.label, Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Outlined.MenuBook),
            NavTabSpec(AppTab.Reader, AppTab.Reader.label, Icons.Filled.AutoStories, Icons.Outlined.AutoStories),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        ExpressiveComicBackdrop(darkTheme = darkTheme)

        Scaffold(
            modifier = Modifier.nestedScroll(topBarScrollConnection),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.padding(bottom = 76.dp),
                )
            },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                        .statusBarsPadding(),
                ) {
                    AnimatedVisibility(
                        visible = topBarVisible || showSettings,
                        enter = expandVertically(PanelMotion.easeOutFast(reduceMotion)) + fadeIn(PanelMotion.easeOutFast(reduceMotion)),
                        exit = shrinkVertically(PanelMotion.easeOutFast(reduceMotion)) + fadeOut(PanelMotion.easeOutFast(reduceMotion)),
                    ) {
                        Column {
                            ExpressiveTopHeader(
                                profile = userProfile,
                                isSettingsOpen = showSettings,
                                activeDownloadCount = activeDownloadCount,
                                onOpenDownloads = { showDownloadsSheet = true },
                                onToggleSettings = { showSettings = !showSettings },
                            )
                            val activeDownloads = downloads.filter {
                                it.status == DownloadItemStatus.Queued || it.status == DownloadItemStatus.Running
                            }
                            AnimatedVisibility(visible = activeDownloads.isNotEmpty()) {
                                val lead = activeDownloads.firstOrNull()
                                if (lead != null) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showDownloadsSheet = true }
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f))
                                            .padding(horizontal = PanelSpacing.screenPadding, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            val label = if (lead.status == DownloadItemStatus.Queued) {
                                                "Starting download: ${lead.title}…"
                                            } else if (lead.progress > 0) {
                                                "Downloading ${lead.title} · ${lead.progress}%"
                                            } else {
                                                "Downloading ${lead.title}…"
                                            }
                                            val extra = if (activeDownloads.size > 1) " (+${activeDownloads.size - 1})" else ""
                                            Text(
                                                text = label + extra,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = "View",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        if (lead.progress > 0) {
                                            LinearProgressIndicator(
                                                progress = { (lead.progress / 100f).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                            )
                                        } else {
                                            LinearProgressIndicator(
                                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            AnimatedVisibility(visible = isOffline) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .padding(horizontal = PanelSpacing.screenPadding, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                                ) {
                                    Icon(
                                        Icons.Filled.CloudOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Offline — showing cached content",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                ExpressiveFloatingNavBar(
                    tabs = navTabs,
                    selectedTab = activeTab,
                    onSelect = {
                        showSettings = false
                        activeTab = it
                    },
                    darkTheme = darkTheme,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showSettings) {
                    SettingsScreen(
                        profile = userProfile,
                        themeMode = themeMode,
                        isDarkEffective = darkTheme,
                        amoledDark = amoledDark,
                        dynamicColor = dynamicColor,
                        accent = accent,
                        defaultGridView = defaultGridView,
                        volumeKeysEnabled = volumeKeysEnabled,
                        defaultReaderMode = defaultReaderMode,
                        tapZonesEnabled = tapZonesEnabled,
                        a11y = a11y,
                        sources = sources,
                        dbSources = dbSources,
                        folders = comicsFolders,
                        downloadFolder = downloadFolder,
                        deleteOriginalAfterConvert = deleteOriginalAfterConvert,
                        onUpdateProfile = onUpdateProfile,
                        onReplayOnboarding = {
                            showSettings = false
                            onReplayOnboarding()
                        },
                        onAddFolder = { uri -> addComicsFolder(uri) },
                        onRemoveFolder = { uriStr -> removeComicsFolder(uriStr) },
                        onRescanFolders = { refreshAllFolders(comicsFolders, showFeedback = true) },
                        onSetDownloadFolder = { uri ->
                            persistReadWriteTreePermission(context, uri)
                            val updated = LibraryFolder(uri.toString(), formatFolderLabel(uri))
                            downloadFolder = updated
                            store.saveDownloadFolder(updated)
                            scope.launch { snackbar.showSnackbar("Downloads will save to ${updated.label}") }
                        },
                        onClearDownloadFolder = {
                            downloadFolder = null
                            store.saveDownloadFolder(null)
                            scope.launch { snackbar.showSnackbar("Download folder reset to Downloads/PanelComics") }
                        },
                        onConvertComicToCbz = { uri ->
                            scope.launch {
                                convertingLabel = queryDisplayName(context, uri)
                                try {
                                    val res = convertComicToCbz(
                                        context,
                                        uri.toString(),
                                        downloadFolder?.uri,
                                        deleteOriginal = deleteOriginalAfterConvert,
                                    )
                                    val converted = res.getOrNull()
                                    if (converted != null) {
                                        showSettings = false
                                        if (comicsFolders.isNotEmpty()) {
                                            refreshAllFolders(comicsFolders, showFeedback = false)
                                        }
                                        val openUri = if (converted.uri.startsWith("content://")) {
                                            Uri.parse(converted.uri)
                                        } else {
                                            Uri.fromFile(File(converted.uri))
                                        }
                                        openUriInReader(openUri)
                                    } else {
                                        snackbar.showSnackbar(res.exceptionOrNull()?.message ?: "Conversion failed")
                                    }
                                } finally {
                                    convertingLabel = null
                                }
                            }
                        },
                        onToggleDeleteOriginalAfterConvert = { enabled ->
                            deleteOriginalAfterConvert = enabled
                            store.setDeleteOriginalAfterConvert(enabled)
                        },
                        onSelectThemeMode = onSelectThemeMode,
                        onToggleAmoledDark = onToggleAmoledDark,
                        onToggleDynamicColor = onToggleDynamicColor,
                        onSelectAccent = onUpdateAccent,
                        onToggleDefaultView = { nextGrid ->
                            defaultGridView = nextGrid
                            isGridView = nextGrid
                            store.setGridDefault(nextGrid)
                        },
                        onToggleVolumeKeys = { next ->
                            volumeKeysEnabled = next
                            store.setVolumeKeysEnabled(next)
                        },
                        onSelectReaderMode = { next ->
                            defaultReaderMode = next
                            store.saveReaderMode(next)
                        },
                        onToggleTapZones = { next ->
                            tapZonesEnabled = next
                            store.setTapZonesEnabled(next)
                        },
                        onUpdateA11y = onUpdateA11y,
                        onUpdateSources = { nextSources ->
                            sources = nextSources
                            store.saveSources(nextSources)
                        },
                        onUpdateDbSources = { nextDb ->
                            dbSources = nextDb
                            store.saveDbSources(nextDb)
                        },
                        onOpenSync = { showExportDialog = true },
                        onClearCache = {
                            MarvelApi.clearCache()
                            store.clearCachedSuggestions()
                            runCatching { context.cacheDir.deleteRecursively(); context.cacheDir.mkdirs() }
                            suggestedQueries = fallbackSuggestions
                            scope.launch { snackbar.showSnackbar("Cache cleared") }
                        },
                        onResetProgress = {
                            readIds = emptySet()
                            savedIds = emptySet()
                            store.saveReadIds(emptySet())
                            store.saveBookmarks(emptySet())
                            scope.launch { snackbar.showSnackbar("All checkmarks & bookmarks cleared") }
                        },
                        autoCheckUpdates = autoCheckUpdates,
                        includePrereleases = includePrereleases,
                        onToggleAutoCheckUpdates = { enabled ->
                            autoCheckUpdates = enabled
                            store.saveAutoCheckUpdates(enabled)
                        },
                        onToggleIncludePrereleases = { enabled ->
                            includePrereleases = enabled
                            store.saveIncludePrereleases(enabled)
                        },
                        onCloseSettings = { showSettings = false },
                    )
                } else {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val slideIn = slideInHorizontally(PanelMotion.easeOutDefault(reduceMotion)) { w -> if (forward) w / 12 else -w / 12 }
                            val slideOut = slideOutHorizontally(PanelMotion.easeOutFast(reduceMotion)) { w -> if (forward) -w / 12 else w / 12 }
                            (fadeIn(PanelMotion.easeOutFast(reduceMotion)) + slideIn) togetherWith
                                (fadeOut(PanelMotion.easeOutFast(reduceMotion)) + slideOut)
                        },
                        label = "tabTransition",
                    ) { tab ->
                        when (tab) {
                            AppTab.Home -> HomeScreen(
                                profile = userProfile,
                                catalog = activeCatalog,
                                readIds = readIds,
                                library = library,
                                onOpenFeaturedRun = { run ->
                                    issueDetailTarget = IssueTarget(
                                        titleOrUrl = run.wikiQuery,
                                        thumbHint = run.coverUrl,
                                        fallbackUrl = null,
                                        parentMilestone = null,
                                        publisherId = run.publisherId,
                                        preResolvedLinks = run.links,
                                    )
                                },
                                onOpenMilestone = { detailTarget = it },
                                onReadLocalComic = { openReaderEntry = it },
                                onNavigateGuide = { activeTab = AppTab.Roadmap },
                                onNavigateReleases = { activeTab = AppTab.Releases },
                                onNavigateLibrary = { activeTab = AppTab.Reader },
                                onOpenReleaseDetail = { rel ->
                                    issueDetailTarget = IssueTarget(
                                        titleOrUrl = rel.title,
                                        thumbHint = rel.thumb,
                                        fallbackUrl = rel.url,
                                        parentMilestone = null,
                                        publisherId = rel.publisherId,
                                    )
                                },
                                readingStreak = readingStreak,
                            )

                            AppTab.Roadmap -> RoadmapScreen(
                                catalog = activeCatalog,
                                guides = allGuides,
                                selectedGuideId = selectedGuideId,
                                onSelectGuide = { newId ->
                                    selectedGuideId = newId
                                    store.saveSelectedGuideId(newId)
                                    selectedTrackId = "all"
                                },
                                readIds = readIds,
                                savedIds = savedIds,
                                selectedTrackId = selectedTrackId,
                                searchQuery = searchQuery,
                                verdictMode = verdictMode,
                                statusFilter = statusFilter,
                                isGridView = isGridView,
                                showFilterSheet = showFilterSheet,
                                onDismissFilterSheet = { showFilterSheet = false },
                                onOpenFilterSheet = { showFilterSheet = true },
                                onOpenQuiz = { showQuizSheet = true },
                                onSelectTrack = { selectedTrackId = it },
                                onSearchChange = { searchQuery = it },
                                onVerdictChange = { verdictMode = it },
                                onStatusChange = { statusFilter = it },
                                onToggleGridView = { isGridView = !isGridView },
                                onResetFilters = {
                                    selectedTrackId = "all"
                                    searchQuery = ""
                                    verdictMode = "all"
                                    statusFilter = "all"
                                },
                                onOpenDetail = { detailTarget = it },
                                onQuickToggleRead = { m ->
                                    val wasDone = readIds.contains(m.id)
                                    val next = if (wasDone) readIds - m.id else readIds + m.id
                                    readIds = next
                                    store.saveReadIds(next)
                                    if (!wasDone) readingDates = store.recordReadingToday()
                                },
                                onQuickToggleSave = { m ->
                                    val next = if (savedIds.contains(m.id)) savedIds - m.id else savedIds + m.id
                                    savedIds = next
                                    store.saveBookmarks(next)
                                },
                                onEraCompleted = { era ->
                                    scope.launch { snackbar.showSnackbar("Completed era: ${era.title}!") }
                                },
                                onSearchLiveDb = { triggerLookup(it) },
                            )

                            AppTab.Releases -> ReleasesScreen(
                                sources = sources,
                                favoritePublishers = userProfile.favoritePublishers,
                                readIds = readIds,
                                onOpenIssueDetail = { rel ->
                                    issueDetailTarget = IssueTarget(
                                        titleOrUrl = rel.title,
                                        thumbHint = rel.thumb,
                                        fallbackUrl = rel.url,
                                        parentMilestone = null,
                                        publisherId = rel.publisherId,
                                    )
                                },
                                onAddToPullList = { rel ->
                                    addPullListTarget = CustomListItem(type = "comic", refId = "rel:${rel.publisherId}:${rel.title}", title = rel.title)
                                },
                                onToggleMarkRead = { rel ->
                                    val key = "rel:${rel.publisherId}:${rel.title}"
                                    val next = if (key in readIds) readIds - key else readIds + key
                                    readIds = next
                                    store.saveReadIds(next)
                                },
                                onFeedback = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                            )

                            AppTab.Reader -> LibraryScreen(
                                catalog = activeCatalog,
                                readIds = readIds,
                                library = library,
                                folders = comicsFolders,
                                scanningFolder = scanningFolder,
                                recognizingMetadata = recognizingMetadata,
                                customLists = customLists,
                                onAddFolder = { uri -> addComicsFolder(uri) },
                                onRemoveFolder = { uriStr -> removeComicsFolder(uriStr) },
                                onRefreshFolders = { refreshAllFolders(comicsFolders, showFeedback = true) },
                                onImportAndOpen = { uri -> openUriInReader(uri) },
                                onOpenEntryDetails = { entry -> openLocalComicDetails(entry) },
                                onReadNow = { entry -> openReaderEntry = entry },
                                onConvertEntry = { entry -> convertLibraryEntry(entry) },
                                onRemoveEntry = { entry ->
                                    val nextList = library.filterNot { it.id == entry.id }
                                    library = nextList
                                    store.saveLibrary(nextList)
                                },
                                onRemoveEntries = { ids ->
                                    val nextList = library.filterNot { it.id in ids }
                                    library = nextList
                                    store.saveLibrary(nextList)
                                },
                                onMarkEntriesFinished = { ids, finished ->
                                    val nextList = library.map { e ->
                                        if (e.id !in ids) e
                                        else if (finished && e.totalPages > 0) e.copy(currentPage = e.totalPages - 1)
                                        else e.copy(currentPage = 0)
                                    }
                                    library = nextList
                                    store.saveLibrary(nextList)
                                },
                                onUpdateCustomLists = { nextLists ->
                                    customLists = nextLists
                                    store.saveCustomLists(nextLists)
                                },
                                onOpenMilestone = { milestone -> detailTarget = milestone },
                                onSelectTrackInGuide = { trackId ->
                                    selectedGuideId = "marvel_616"
                                    store.saveSelectedGuideId("marvel_616")
                                    selectedTrackId = trackId
                                    activeTab = AppTab.Roadmap
                                },
                            )

                            AppTab.Lookup -> LookupScreen(
                                catalog = activeCatalog,
                                favoritePublishers = userProfile.favoritePublishers,
                                query = lookupQuery,
                                source = lookupSource,
                                results = lookupResults,
                                loading = lookupLoading,
                                error = lookupError,
                                suggestedQueries = suggestedQueries,
                                recentSearches = recentSearches,
                                onQueryChange = { lookupQuery = it },
                                onSourceChange = { newSrc ->
                                    lookupSource = newSrc
                                    if (lookupQuery.isNotBlank()) triggerLookup(lookupQuery, newSrc)
                                },
                                onSearch = { triggerLookup(it, lookupSource) },
                                onClearRecentSearches = {
                                    store.clearRecentSearches()
                                    recentSearches = emptyList()
                                },
                                onOpenMilestone = { detailTarget = it },
                                onOpenFeaturedRun = { run ->
                                    issueDetailTarget = IssueTarget(
                                        titleOrUrl = run.wikiQuery,
                                        thumbHint = run.coverUrl,
                                        fallbackUrl = null,
                                        parentMilestone = null,
                                        publisherId = run.publisherId,
                                        preResolvedLinks = run.links,
                                    )
                                },
                                onOpenIssueDetail = { item ->
                                    issueDetailTarget = IssueTarget(
                                        titleOrUrl = item.title,
                                        thumbHint = item.thumb,
                                        fallbackUrl = item.url,
                                        parentMilestone = null,
                                        publisherId = item.publisherId.takeIf { it.isNotBlank() },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    openReaderEntry?.let { activeEntry ->
        val nextLibraryComic = findNextLibraryComic(activeEntry, library)
        val initMode = runCatching { ReaderMode.valueOf(defaultReaderMode) }.getOrDefault(ReaderMode.LTR)
        val initFit = runCatching { ReaderFit.valueOf(defaultReaderFit) }.getOrDefault(ReaderFit.FIT_WIDTH)
        val initBg = runCatching { ReaderBg.valueOf(defaultReaderBg) }.getOrDefault(ReaderBg.BLACK)

        ComicReaderScreen(
            entry = activeEntry,
            volumePageEvents = volumePageEvents,
            volumeKeysEnabled = volumeKeysEnabled,
            tapZonesEnabled = tapZonesEnabled,
            initialMode = initMode,
            initialFit = initFit,
            initialBg = initBg,
            nextItemLabel = nextLibraryComic?.title,
            onOpenNextItem = nextLibraryComic?.let { next -> { openReaderEntry = next } },
            onToggleVolumeKeys = {
                volumeKeysEnabled = it
                store.setVolumeKeysEnabled(it)
            },
            onToggleTapZones = {
                tapZonesEnabled = it
                store.setTapZonesEnabled(it)
            },
            onReaderPrefsChanged = { m, f, b ->
                defaultReaderMode = m.name
                defaultReaderFit = f.name
                defaultReaderBg = b.name
                store.saveReaderMode(m.name)
                store.saveReaderFit(f.name)
                store.saveReaderBg(b.name)
            },
            onProgressUpdate = { page, total ->
                val pageMoved = page != activeEntry.currentPage
                val updated = activeEntry.copy(
                    currentPage = page,
                    totalPages = total,
                    lastOpenedAt = System.currentTimeMillis(),
                )
                openReaderEntry = updated
                val nextList = listOf(updated) + library.filterNot { it.id == updated.id }
                library = nextList
                store.saveLibrary(nextList)
                if (pageMoved) readingDates = store.recordReadingToday()
            },
            onZoomPersist = { zoom ->
                val updated = activeEntry.copy(savedZoom = zoom)
                val nextList = library.map { if (it.id == updated.id) it.copy(savedZoom = zoom) else it }
                library = nextList
                store.saveLibrary(nextList)
            },
            onTogglePageBookmark = { page ->
                val nextSet = if (page in activeEntry.bookmarkedPages) {
                    activeEntry.bookmarkedPages - page
                } else {
                    activeEntry.bookmarkedPages + page
                }
                val updated = activeEntry.copy(bookmarkedPages = nextSet)
                openReaderEntry = updated
                val nextList = library.map { if (it.id == updated.id) it.copy(bookmarkedPages = nextSet) else it }
                library = nextList
                store.saveLibrary(nextList)
            },
            onMarkFinished = {
                if (activeEntry.totalPages > 0) {
                    val finished = activeEntry.copy(currentPage = activeEntry.totalPages - 1)
                    val nextList = library.map { if (it.id == finished.id) finished else it }
                    library = nextList
                    store.saveLibrary(nextList)
                }
            },
            onConvertedUri = { uri -> openUriInReader(uri) },
            onClose = { openReaderEntry = null },
        )
    }

    val currentIssue = issueDetailTarget
    val currentMilestone = detailTarget
    if (currentIssue != null || currentMilestone != null) {
        ModalBottomSheet(
            onDismissRequest = {
                issueDetailTarget = null
                detailTarget = null
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = PanelShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            if (currentIssue != null) {
                val relKey = "rel:${currentIssue.publisherId.orEmpty()}:${currentIssue.titleOrUrl}"
                IssueDetailContent(
                    target = currentIssue,
                    sources = sources,
                    dbSources = dbSources,
                    onNavigateIssue = { nextTitle ->
                        issueDetailTarget = IssueTarget(
                            titleOrUrl = nextTitle,
                            thumbHint = null,
                            fallbackUrl = null,
                            parentMilestone = currentIssue.parentMilestone,
                            publisherId = currentIssue.publisherId,
                        )
                    },
                    onBackToMilestone = { issueDetailTarget = null },
                    onOpenSettings = {
                        issueDetailTarget = null
                        detailTarget = null
                        showSettings = true
                    },
                    onFeedback = { msg ->
                        requestNotifPermissionThen {
                            scope.launch { snackbar.showSnackbar(msg) }
                        }
                    },
                    onReadLocalComic = { localEntry ->
                        issueDetailTarget = null
                        openReaderEntry = localEntry
                    },
                    onRematchLocalComic = { localEntry ->
                        scope.launch { snackbar.showSnackbar("Matching against Marvel DB…") }
                        enrichEntriesMetadata(listOf(localEntry.copy(metadataMatched = false)), forceRematch = true)
                    },
                    onSelectManualMatch = { localEntry, item ->
                        val updated = localEntry.copy(
                            title = formatComicDisplayTitle(item.title),
                            coverUrl = item.thumb ?: localEntry.coverUrl,
                            matchedWikiTitle = item.title,
                            matchedUrl = item.url,
                            metadataMatched = true,
                        )
                        val nextList = library.map { if (it.id == updated.id) updated else it }
                        library = nextList
                        store.saveLibrary(nextList)
                        issueDetailTarget = IssueTarget(
                            titleOrUrl = updated.matchedWikiTitle ?: updated.title,
                            thumbHint = updated.coverUrl,
                            fallbackUrl = updated.matchedUrl,
                            parentMilestone = null,
                            publisherId = item.publisherId.takeIf { it.isNotBlank() },
                            localEntry = updated,
                        )
                        scope.launch { snackbar.showSnackbar("Matched: ${updated.title}") }
                    },
                    onConvertLocalComic = { localEntry -> convertLibraryEntry(localEntry) },
                    isMarkedRead = relKey in readIds,
                    onToggleMarkRead = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val next = if (relKey in readIds) readIds - relKey else readIds + relKey
                        readIds = next
                        store.saveReadIds(next)
                    },
                    onAddToPullList = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        addPullListTarget = CustomListItem(type = "comic", refId = relKey, title = currentIssue.titleOrUrl)
                    },
                )
            } else if (currentMilestone != null) {
                val milestoneGuide = allGuides.find { g -> g.catalog.roadmap.any { it.id == currentMilestone.id } } ?: activeGuide
                val localMatch = library.firstOrNull { it.matchedMilestoneId == currentMilestone.id }
                MilestoneDetailContent(
                    item = currentMilestone,
                    era = milestoneGuide.catalog.eras.find { it.id == currentMilestone.era },
                    publisherId = milestoneGuide.publisherId,
                    isDone = readIds.contains(currentMilestone.id),
                    isSaved = savedIds.contains(currentMilestone.id),
                    sources = sources,
                    dbSources = dbSources,
                    onToggleRead = {
                        val wasDone = readIds.contains(currentMilestone.id)
                        val next = if (wasDone) readIds - currentMilestone.id else readIds + currentMilestone.id
                        readIds = next
                        store.saveReadIds(next)
                        if (!wasDone) readingDates = store.recordReadingToday()
                    },
                    onToggleSave = {
                        val next = if (savedIds.contains(currentMilestone.id)) savedIds - currentMilestone.id else savedIds + currentMilestone.id
                        savedIds = next
                        store.saveBookmarks(next)
                    },
                    onAddToList = { addMilestoneToListTarget = currentMilestone },
                    onOpenIssue = { resolved ->
                        issueDetailTarget = IssueTarget(
                            titleOrUrl = resolved.wikiTitle,
                            thumbHint = resolved.thumb,
                            fallbackUrl = resolved.url,
                            parentMilestone = currentMilestone,
                            publisherId = milestoneGuide.publisherId,
                        )
                    },
                    onOpenSettings = {
                        detailTarget = null
                        showSettings = true
                    },
                    onFeedback = { msg ->
                        requestNotifPermissionThen {
                            scope.launch { snackbar.showSnackbar(msg) }
                        }
                    },
                    localMatch = localMatch,
                    onReadLocalComic = { matched ->
                        detailTarget = null
                        openReaderEntry = matched
                    },
                )
            }
        }
    }

    if (showDownloadsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDownloadsSheet = false },
            shape = PanelShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PanelSpacing.screenPadding)
                    .padding(bottom = PanelSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(PanelSpacing.md),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Downloads", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Saving to: ${downloadFolder?.label ?: "Downloads/PanelComics"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (downloads.any { it.status == DownloadItemStatus.Completed }) {
                        TextButton(onClick = { DownloadTracker.clearCompleted() }) {
                            Text("Clear done")
                        }
                    }
                }
                if (downloads.isEmpty()) {
                    Text(
                        "No downloads yet. Direct comic links download in-app (.cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, .epub).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    downloads.forEach { dl ->
                        Surface(
                            shape = PanelShapes.card,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(PanelSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(dl.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            dl.error ?: "${dl.status.name} · ${dl.progress}%",
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    when (dl.status) {
                                        DownloadItemStatus.Failed -> {
                                            IconButton(onClick = { DownloadTracker.retry(context, dl) }) {
                                                Icon(Icons.Filled.Refresh, contentDescription = "Retry")
                                            }
                                        }
                                        DownloadItemStatus.Completed -> {
                                            IconButton(onClick = {
                                                dl.localUri?.let {
                                                    showDownloadsSheet = false
                                                    openUriInReader(Uri.parse(it))
                                                }
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open comic")
                                            }
                                        }
                                        else -> {}
                                    }
                                    IconButton(onClick = { DownloadTracker.cancel(context, dl.id) }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Cancel")
                                    }
                                }
                                if (dl.status != DownloadItemStatus.Completed && dl.status != DownloadItemStatus.Failed) {
                                    PanelProgressBar(progress = dl.progress / 100f, height = 3.dp)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Open when done", style = MaterialTheme.typography.bodySmall)
                                        Switch(checked = dl.openWhenDone, onCheckedChange = { DownloadTracker.toggleOpenWhenDone(dl.id) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    convertingLabel?.let { activeTitle ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Converting to CBZ", style = MaterialTheme.typography.titleLarge) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PanelSpacing.md),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text(
                        "Converting $activeTitle…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            },
            confirmButton = {},
        )
    }

    if (showUpdateDialog && availableAppUpdate != null) {
        val upd = availableAppUpdate!!
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Update Available · ${upd.tagName}",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    if (upd.isPrerelease) {
                        Surface(
                            shape = PanelShapes.chip,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                "Beta",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(PanelSpacing.sm)) {
                    Text(
                        "v${upd.currentVersion} -> v${upd.latestVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        upd.changelog,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                    when (val dl = appUpdateDlState) {
                        is UpdateDownloadState.Downloading -> {
                            LinearProgressIndicator(
                                progress = { (dl.progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                "Downloading... ${dl.progress}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is UpdateDownloadState.Error -> {
                            Text(
                                "Download failed: ${dl.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        is UpdateDownloadState.Ready -> {
                            Text(
                                "Downloaded! Opening installer...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        UpdateDownloadState.Idle -> {}
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val dl = appUpdateDlState
                        if (dl is UpdateDownloadState.Ready && dl.file.exists()) {
                            AppUpdater.installApk(context, dl.file)
                        } else {
                            AppUpdater.downloadAndInstall(context, upd)
                        }
                    },
                    enabled = appUpdateDlState !is UpdateDownloadState.Downloading,
                    shape = PanelShapes.chip,
                ) {
                    Text(
                        when (val dl = appUpdateDlState) {
                            is UpdateDownloadState.Downloading -> "Downloading (${dl.progress}%)..."
                            is UpdateDownloadState.Ready -> "Install"
                            else -> "Download"
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateDialog = false }) {
                    Text("Later")
                }
            },
        )
    }

    if (showNotifRationale) {
        AlertDialog(
            onDismissRequest = {
                showNotifRationale = false
                store.setAskedNotificationPermission()
                pendingFeedbackAction?.invoke()
                pendingFeedbackAction = null
            },
            title = { Text("Enable download notifications?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Allow notifications so Panel can show comic download progress in your status bar.") },
            confirmButton = {
                Button(
                    onClick = {
                        showNotifRationale = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    shape = PanelShapes.chip,
                ) { Text("Allow") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showNotifRationale = false
                        store.setAskedNotificationPermission()
                        pendingFeedbackAction?.invoke()
                        pendingFeedbackAction = null
                    },
                ) { Text("Not now") }
            },
        )
    }

    addMilestoneToListTarget?.let { targetMilestone ->
        AddToListDialog(
            item = CustomListItem(type = "milestone", refId = targetMilestone.id, title = targetMilestone.title),
            lists = customLists,
            onUpdateLists = { nextLists ->
                customLists = nextLists
                store.saveCustomLists(nextLists)
            },
            onDismiss = { addMilestoneToListTarget = null },
        )
    }

    addPullListTarget?.let { targetItem ->
        AddToListDialog(
            item = targetItem,
            lists = customLists,
            onUpdateLists = { nextLists ->
                customLists = nextLists
                store.saveCustomLists(nextLists)
            },
            onDismiss = { addPullListTarget = null },
        )
    }

    if (showQuizSheet) {
        StartQuizSheet(
            catalog = activeCatalog,
            onDismiss = { showQuizSheet = false },
            onApply = { trackId, newVerdict, firstItem ->
                selectedTrackId = trackId
                verdictMode = newVerdict
                statusFilter = "all"
                showQuizSheet = false
                detailTarget = firstItem
            },
        )
    }

    if (showExportDialog) {
        ExportDialog(
            initialJson = store.exportJson(readIds, savedIds, sources, customLists),
            onDismiss = { showExportDialog = false },
            onCopy = { json ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Panel Progress", json))
                scope.launch { snackbar.showSnackbar("Progress JSON copied") }
            },
            onImport = { json ->
                val parsed = store.importJson(json)
                if (parsed != null) {
                    readIds = parsed.readIds
                    store.saveReadIds(parsed.readIds)
                    parsed.bookmarks?.let { bms ->
                        savedIds = bms
                        store.saveBookmarks(bms)
                    }
                    parsed.customSources?.let { custom ->
                        val builtIns = sources.filter { it.builtIn }
                        val merged = builtIns + custom
                        sources = merged
                        store.saveSources(merged)
                    }
                    parsed.customLists?.let { lists ->
                        customLists = lists
                        store.saveCustomLists(lists)
                    }
                    if (parsed.comicProgress != null) {
                        library = store.loadLibrary()
                    }
                    if (parsed.readingDates != null) {
                        readingDates = store.loadReadingDates()
                    }
                    parsed.settings?.let { s ->
                        s.defaultGridView?.let {
                            defaultGridView = it
                            isGridView = it
                        }
                        s.selectedGuide?.let { id ->
                            if (allGuides.any { it.id == id }) {
                                selectedGuideId = id
                            }
                        }
                        s.readerMode?.let { defaultReaderMode = it }
                        s.readerFit?.let { defaultReaderFit = it }
                        s.readerBg?.let { defaultReaderBg = it }
                        s.tapZonesEnabled?.let { tapZonesEnabled = it }
                        s.volumeKeysEnabled?.let { volumeKeysEnabled = it }
                        onApplyImportedSettings(s)
                    }
                    showExportDialog = false
                    val comicMsg = parsed.comicProgress?.let { ", ${it.size} comics" }.orEmpty()
                    scope.launch { snackbar.showSnackbar("Imported ${readIds.size} read, ${savedIds.size} saved$comicMsg") }
                } else {
                    scope.launch { snackbar.showSnackbar("Invalid JSON format") }
                }
            },
            onReset = {
                readIds = emptySet()
                savedIds = emptySet()
                store.saveReadIds(emptySet())
                store.saveBookmarks(emptySet())
                showExportDialog = false
                scope.launch { snackbar.showSnackbar("All checkmarks & bookmarks cleared") }
            },
        )
    }
}

@Composable
private fun ExpressiveTopHeader(
    profile: UserProfile,
    isSettingsOpen: Boolean,
    activeDownloadCount: Int,
    onOpenDownloads: () -> Unit,
    onToggleSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PanelSpacing.screenPadding, end = PanelSpacing.sm, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_art),
                    contentDescription = "Panel icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.55f
                            scaleY = 1.55f
                        },
                )
            }
            Text(
                text = "Panel",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenDownloads,
                modifier = Modifier.size(PanelSpacing.touchTarget),
            ) {
                if (activeDownloadCount > 0) {
                    BadgedBox(
                        badge = {
                            Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                Text("$activeDownloadCount", fontSize = 10.sp)
                            }
                        },
                    ) {
                        Icon(
                            Icons.Filled.Download,
                            contentDescription = "Downloads",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = "Downloads",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(PanelSpacing.touchTarget)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleSettings),
                contentAlignment = Alignment.Center,
            ) {
                UserAvatar(
                    profile = profile,
                    size = 34.dp,
                    showRing = isSettingsOpen,
                )
            }
        }
    }
}
