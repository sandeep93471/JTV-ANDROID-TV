package com.fenyx.jtv.ui.ott

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.fenyx.jtv.R
import com.fenyx.jtv.data.JioApiClient
import com.fenyx.jtv.data.OttRepository
import com.fenyx.jtv.data.SettingsManager
import com.fenyx.jtv.theme.FormFactor
import com.fenyx.jtv.theme.Jtv
import com.fenyx.jtv.ui.components.JText
import com.fenyx.jtv.ui.components.JtvClickable
import com.fenyx.jtv.ui.components.JtvClock
import com.fenyx.jtv.ui.components.textStyle
import com.fenyx.jtv.ui.main.PhoneTab
import com.fenyx.jtv.ui.main.TvTabs
import kotlinx.coroutines.launch

/** Shared layout numbers so the three OTT screens line up with Guide/Main. */
private val ottGutterTv = 48.dp
private val ottGutterTouch = 16.dp

@Composable
private fun ottGutter() = if (Jtv.isTv) ottGutterTv else ottGutterTouch

/** Screen header in the app's language: big title · grey subtitle · TV tabs · clock. */
@Composable
private fun OttHeader(
    title: String,
    subtitle: String,
    onTab: ((PhoneTab) -> Unit)?,
) {
    val c = Jtv.colors
    val isTv = Jtv.isTv
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            JText(title, if (isTv) 28.sp else 24.sp, weight = FontWeight.Bold)
            if (subtitle.isNotEmpty()) JText(subtitle, if (isTv) 16.sp else 14.sp, color = c.t2)
        }
        if (isTv && onTab != null) TvTabs(PhoneTab.Ott, onTab, Modifier.padding(end = 20.dp, top = 2.dp))
        if (Jtv.form != FormFactor.Phone) {
            JtvClock(com.fenyx.jtv.data.JioClock.nowMs(), size = if (isTv) 22.sp else 20.sp)
        }
    }
}

@Composable
private fun OttStatusBox(text: String, modifier: Modifier = Modifier, sub: String? = null) {
    val c = Jtv.colors
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            JText(text, 18.sp, color = c.t2)
            if (sub != null) JText(sub, 14.sp, color = c.t3)
        }
    }
}

// ─────────────────────────── Provider home ───────────────────────────

/**
 * "On Demand" landing: the OTT providers bundled with the user's Jio plan as a logo grid.
 * Provider → its catalog; Back leaves the screen (nav stack handles it).
 */
@Composable
fun OttHomeScreen(
    onOpenProvider: (OttRepository.Provider) -> Unit,
    onTab: ((PhoneTab) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = Jtv.colors
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    val authData by settingsManager.authDataFlow.collectAsState(initial = null)

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var providers by remember { mutableStateOf<List<OttRepository.Provider>>(emptyList()) }

    LaunchedEffect(authData) {
        val auth = authData ?: return@LaunchedEffect
        loading = true; error = false
        OttRepository.providers(auth)
            .onSuccess { providers = it; loading = false }
            .onFailure { error = true; loading = false }
    }

    Column(
        modifier.fillMaxSize().background(c.bg)
            .padding(horizontal = ottGutter(), vertical = if (Jtv.isTv) 27.dp else 12.dp),
    ) {
        OttHeader(
            title = stringResource(R.string.ott_title),
            subtitle = stringResource(R.string.ott_subtitle, providers.size.takeIf { it > 0 } ?: ""),
            onTab = onTab,
        )
        Spacer(Modifier.height(if (Jtv.isTv) 20.dp else 14.dp))
        when {
            loading -> OttStatusBox(stringResource(R.string.ott_loading))
            error -> OttStatusBox(stringResource(R.string.ott_error_providers))
            providers.isEmpty() -> OttStatusBox(stringResource(R.string.ott_no_providers))
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (Jtv.isTv) 220.dp else 150.dp),
                verticalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 20.dp else 14.dp),
                horizontalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 20.dp else 14.dp),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                items(providers, key = { it.id }) { p ->
                    ProviderCard(p) { onOpenProvider(p) }
                }
            }
        }
    }
}

/** Provider tile: its logo on the dark plate + name — the same language as a channel plate. */
@Composable
private fun ProviderCard(p: OttRepository.Provider, onClick: () -> Unit) {
    val c = Jtv.colors
    val ctx = LocalContext.current
    JtvClickable(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        container = c.s1,
        focusedScale = 1.04f,
        modifier = Modifier.fillMaxWidth(),
    ) { focused ->
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp)).background(c.plate),
                contentAlignment = Alignment.Center,
            ) {
                if (p.logoUrl.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(p.logoUrl).crossfade(true).build(),
                        contentDescription = p.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(0.82f).fillMaxSize(0.8f),
                    )
                } else {
                    JText(p.name, 18.sp, weight = FontWeight.Bold, color = c.t2)
                }
            }
            Spacer(Modifier.height(10.dp))
            JText(
                p.name, if (Jtv.isTv) 17.sp else 15.sp,
                color = if (focused) c.invTx else c.tx,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

// ─────────────────────────── Provider catalog ───────────────────────────

/**
 * A provider's browsable catalog as a poster grid. Pages more items in as the user nears the end;
 * items open the title detail.
 */
@Composable
fun OttCatalogScreen(
    providerId: String,
    providerName: String,
    onOpenItem: (OttRepository.CatalogItem) -> Unit,
    onTab: ((PhoneTab) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = Jtv.colors
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    val authData by settingsManager.authDataFlow.collectAsState(initial = null)

    var items by remember { mutableStateOf<List<OttRepository.CatalogItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var endReached by remember { mutableStateOf(false) }
    var filterGroups by remember { mutableStateOf<List<OttRepository.Filter>>(emptyList()) }
    // Chosen filters: filterName -> key. One value per group; tapping the picked value clears it.
    var selectedFilters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    fun loadPage(p: Int, auth: JioApiClient.AuthData) {
        scope.launch {
            if (p == 0) loading = true else loadingMore = true
            OttRepository.catalog(providerId, p, auth, selectedFilters)
                .onSuccess {
                    if (it.isEmpty()) endReached = true
                    items = items + it
                    loading = false; loadingMore = false
                }
                .onFailure {
                    if (p == 0) error = true
                    loading = false; loadingMore = false; endReached = true
                }
        }
    }

    // The provider's own server-side filters (language, genre, type) — whatever Jio exposes.
    LaunchedEffect(authData) {
        val auth = authData ?: return@LaunchedEffect
        OttRepository.filters(providerId, auth).onSuccess { filterGroups = it }
    }

    LaunchedEffect(authData, selectedFilters) {
        val auth = authData ?: return@LaunchedEffect
        page = 0; endReached = false; items = emptyList()
        loadPage(0, auth)
    }

    // Page-in on scroll: when the last visible row is within ~2 rows of the end, fetch the next page.
    LaunchedEffect(gridState, authData, endReached) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                val auth = authData ?: return@collect
                if (!endReached && !loading && !loadingMore && items.isNotEmpty() && last >= items.size - 12) {
                    page += 1
                    loadPage(page, auth)
                }
            }
    }

    Column(
        modifier.fillMaxSize().background(c.bg)
            .padding(horizontal = ottGutter(), vertical = if (Jtv.isTv) 27.dp else 12.dp),
    ) {
        OttHeader(
            title = providerName,
            subtitle = stringResource(R.string.ott_catalog_subtitle),
            onTab = onTab,
        )
        // The provider's own filters — language, genre, type — as chip rows (server-side filtered).
        filterGroups.forEach { group ->
            Spacer(Modifier.height(if (Jtv.isTv) 14.dp else 10.dp))
            JText(ottFilterLabel(group.name), if (Jtv.isTv) 15.sp else 13.sp,
                color = c.t2, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(group.values, key = { group.name + ":" + it.key }) { v ->
                    FilterChip(
                        v.label, selectedFilters[group.name] == v.key,
                    ) {
                        selectedFilters = if (selectedFilters[group.name] == v.key)
                            selectedFilters - group.name else selectedFilters + (group.name to v.key)
                    }
                }
            }
        }
        Spacer(Modifier.height(if (Jtv.isTv) 20.dp else 14.dp))
        when {
            loading -> OttStatusBox(stringResource(R.string.ott_loading))
            error -> OttStatusBox(stringResource(R.string.ott_error_catalog))
            items.isEmpty() -> OttStatusBox(stringResource(R.string.ott_empty_catalog))
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = if (Jtv.isTv) 150.dp else 110.dp),
                verticalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 18.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 18.dp else 12.dp),
                contentPadding = PaddingValues(bottom = 40.dp),
            ) {
                items(items, key = { it.streamType + ":" + it.id }) { item ->
                    CatalogCard(item) { onOpenItem(item) }
                }
            }
        }
    }
}

/** A poster card: 2:3 artwork, title below — the streaming-app look inside the app's design. */
@Composable
private fun CatalogCard(item: OttRepository.CatalogItem, onClick: () -> Unit) {
    val c = Jtv.colors
    val ctx = LocalContext.current
    JtvClickable(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        container = c.s1,
        focusedScale = 1.06f,
        modifier = Modifier.fillMaxWidth(),
    ) { focused ->
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(c.plate),
            ) {
                if (item.posterUrl.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(item.posterUrl).crossfade(true).build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        JText(item.title, 14.sp, color = c.t2, weight = FontWeight.SemiBold, maxLines = 3)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
                JText(
                    item.title, if (Jtv.isTv) 15.sp else 13.sp,
                    color = if (focused) c.invTx else c.tx,
                    weight = FontWeight.SemiBold, maxLines = 2,
                )
                if (item.subtitle.isNotEmpty()) {
                    JText(item.subtitle, 12.sp, color = if (focused) c.invTx else c.t3)
                }
            }
        }
    }
}

// ─────────────────────────── Title detail ───────────────────────────

/**
 * Title detail: backdrop + poster + meta chips + synopsis. Shows/series get season pills and an
 * episode grid; movies and clips get a single Play button.
 */
@Composable
fun OttItemScreen(
    providerId: String,
    contentId: String,
    fallbackTitle: String,
    onPlay: (JioApiClient.VodParams, String) -> Unit,
    onTab: ((PhoneTab) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = Jtv.colors
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    val authData by settingsManager.authDataFlow.collectAsState(initial = null)

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<OttRepository.VodDetail?>(null) }
    var seasonIx by remember { mutableIntStateOf(0) }

    LaunchedEffect(authData, contentId) {
        val auth = authData ?: return@LaunchedEffect
        loading = true; error = false
        OttRepository.detail(contentId, auth)
            .onSuccess { detail = it; loading = false }
            .onFailure { error = true; loading = false }
    }

    Column(
        modifier.fillMaxSize().background(c.bg)
            .padding(horizontal = ottGutter(), vertical = if (Jtv.isTv) 27.dp else 12.dp),
    ) {
        OttHeader(
            title = detail?.title ?: fallbackTitle,
            subtitle = detail?.subtitle ?: "",
            onTab = onTab,
        )
        Spacer(Modifier.height(if (Jtv.isTv) 18.dp else 12.dp))
        when {
            loading -> OttStatusBox(stringResource(R.string.ott_loading))
            error -> OttStatusBox(stringResource(R.string.ott_error_detail))
            else -> {
                val d = detail ?: return@Column
                // Backdrop + poster + meta block
                Row(Modifier.fillMaxWidth()) {
                    val ctx = LocalContext.current
                    Box(
                        Modifier.width(if (Jtv.isTv) 190.dp else 120.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp)).background(c.plate),
                    ) {
                        if (d.posterUrl.isNotEmpty()) {
                            AsyncImage(
                                model = ImageRequest.Builder(ctx).data(d.posterUrl).crossfade(true).build(),
                                contentDescription = d.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = if (Jtv.isTv) 24.dp else 14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(d.contentType, d.language, d.maturity).filter { it.isNotEmpty() }.forEach {
                                Box(Modifier.clip(RoundedCornerShape(4.dp)).background(c.s2).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                    JText(it, 12.sp, color = c.tx)
                                }
                            }
                        }
                        if (d.description.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            JText(d.description, if (Jtv.isTv) 16.sp else 13.sp, color = c.t2, maxLines = 5)
                        }
                        if (d.selfPlayable) {
                            Spacer(Modifier.height(14.dp))
                            JtvClickable(
                                onClick = { onPlay(OttRepository.vodParamsForEpisode(d.contentId, providerId), d.title) },
                                shape = RoundedCornerShape(6.dp),
                                container = c.acc,
                                focusedScale = 1.05f,
                            ) { _ ->
                                JText(
                                    "▶ " + stringResource(R.string.ott_play),
                                    if (Jtv.isTv) 18.sp else 15.sp,
                                    color = c.accTx, weight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }

                if (!d.selfPlayable) {
                    Spacer(Modifier.height(if (Jtv.isTv) 18.dp else 12.dp))
                    // Season pills
                    if (d.seasons.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(d.seasons.indices.toList()) { i ->
                                val sel = i == seasonIx
                                JtvClickable(
                                    onClick = { seasonIx = i },
                                    shape = RoundedCornerShape(6.dp),
                                    container = if (sel) c.acc else c.s1,
                                ) { focused ->
                                    JText(
                                        stringResource(R.string.ott_season, d.seasons[i].number),
                                        if (Jtv.isTv) 15.sp else 13.sp,
                                        color = if (focused) c.invTx else if (sel) c.accTx else c.tx,
                                        weight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    val season = d.seasons.getOrNull(seasonIx) ?: d.seasons.firstOrNull()
                    if (season == null || season.episodes.isEmpty()) {
                        OttStatusBox(stringResource(R.string.ott_no_episodes))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = if (Jtv.isTv) 300.dp else 240.dp),
                            verticalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 16.dp else 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (Jtv.isTv) 16.dp else 10.dp),
                            contentPadding = PaddingValues(bottom = 40.dp),
                        ) {
                            items(season.episodes, key = { it.contentId }) { ep ->
                                EpisodeCard(providerId, ep) { vod, title -> onPlay(vod, title) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Episode row-card: 16:9 thumbnail with E# + duration chips, then title/description. */
@Composable
private fun EpisodeCard(
    providerId: String,
    ep: OttRepository.Episode,
    onPlay: (JioApiClient.VodParams, String) -> Unit,
) {
    val c = Jtv.colors
    val ctx = LocalContext.current
    JtvClickable(
        onClick = { onPlay(OttRepository.vodParamsForEpisode(ep.contentId, providerId), ep.title) },
        shape = RoundedCornerShape(8.dp),
        container = c.s1,
        focusedScale = 1.03f,
        modifier = Modifier.fillMaxWidth(),
    ) { focused ->
        Row(Modifier.fillMaxWidth()) {
            Box(
                Modifier.width(if (Jtv.isTv) 190.dp else 140.dp).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)).background(c.plate),
            ) {
                if (ep.thumbnail.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(ctx).data(ep.thumbnail).crossfade(true).build(),
                        contentDescription = ep.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // E# + duration chips over the thumbnail's bottom edge
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (ep.episodeNo > 0) {
                        Box(Modifier.clip(RoundedCornerShape(3.dp)).background(c.acc).padding(horizontal = 5.dp, vertical = 1.dp)) {
                            JText("E${ep.episodeNo}", 10.sp, color = c.accTx, weight = FontWeight.Bold)
                        }
                    }
                    if (ep.durationSec > 0) {
                        JText("${ep.durationSec / 60}m", 10.sp, color = Color.White)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                JText(
                    ep.title, if (Jtv.isTv) 15.sp else 13.sp,
                    color = if (focused) c.invTx else c.tx,
                    weight = FontWeight.SemiBold, maxLines = 2,
                )
                if (ep.description.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    JText(ep.description, 12.sp, color = if (focused) c.invTx else c.t3, maxLines = 2)
                }
            }
        }
    }
}

/** A filter value chip: amber when picked, quiet when not — the same JtvClickable feel as cards. */
@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Jtv.colors
    JtvClickable(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        container = if (selected) c.acc else c.s1,
        focusedScale = 1.04f,
    ) { focused ->
        JText(
            label, if (Jtv.isTv) 14.sp else 13.sp,
            color = if (selected || focused) c.invTx else c.t2,
            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** Section label for a provider filter group (language / genre / contenttype / anything Jio adds). */
@Composable
private fun ottFilterLabel(name: String): String = when (name.lowercase()) {
    "language", "languages" -> stringResource(R.string.home_languages)
    "genre", "genres" -> stringResource(R.string.ott_filter_genres)
    "contenttype", "type" -> stringResource(R.string.ott_filter_type)
    else -> name.replaceFirstChar { it.uppercase() }
}
