package com.sarim.sfxvault.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sarim.sfxvault.data.model.DownloadState
import com.sarim.sfxvault.data.model.DownloadedSfx
import com.sarim.sfxvault.data.model.DurationFilter
import com.sarim.sfxvault.data.model.SfxItem
import com.sarim.sfxvault.data.model.SfxSource
import com.sarim.sfxvault.player.PlaybackUiState
import com.sarim.sfxvault.ui.theme.StudioBorder
import com.sarim.sfxvault.ui.theme.StudioCoral
import com.sarim.sfxvault.ui.theme.StudioEmerald
import com.sarim.sfxvault.ui.theme.StudioObsidian
import com.sarim.sfxvault.ui.theme.StudioSurface
import com.sarim.sfxvault.ui.theme.StudioSurfaceHigh
import com.sarim.sfxvault.ui.theme.StudioTextMuted
import com.sarim.sfxvault.ui.theme.StudioTextPrimary
import java.util.Locale

private val QUICK_TAGS = listOf(
    "Whoosh", "Impact", "Riser", "UI Click", "Glitch", "Horror", "Thunder", "Foley", "Boom", "Chime"
)

private val FOLDER_PRESETS = listOf(
    "General", "Whooshes", "Impacts", "Risers", "UI", "Ambience", "Horror", "Foley"
)

private val FREE_SFX_DIRECTORY = listOf(
    "Mixkit SFX (Free, No Signup)" to "https://mixkit.co/free-sound-effects/",
    "Pixabay Sound Effects (Free)" to "https://pixabay.com/sound-effects/",
    "Kenney Audio Packs (CC0)" to "https://kenney.nl/assets/category:Audio",
    "ZapSplat (160k+ Free SFX)" to "https://www.zapsplat.com/",
    "OpenGameArt Audio (CC0/CC)" to "https://opengameart.org/art-search-advanced?field_art_type_tid%5B%5D=13"
)

@Composable
fun SfxVaultApp(vm: SfxViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsState()
    val playback by vm.playbackState.collectAsState()
    val freesoundKey by vm.freesoundApiKey.collectAsState()
    val sfxMintKey by vm.sfxMintApiKey.collectAsState()
    val defaultCategory by vm.defaultCategory.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        uiState.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    Scaffold(
        containerColor = StudioObsidian,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                if (playback.activeId != null) {
                    MiniPlayerBar(
                        state = playback,
                        onTogglePlay = vm::toggleMiniPlayerPause,
                        onSeek = vm::seekPlayer,
                        onClose = vm::stopPlayer
                    )
                }
                NavigationBar(
                    containerColor = StudioSurface,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Search, contentDescription = "Explore") },
                        label = { Text("Explore") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StudioEmerald,
                            selectedTextColor = StudioEmerald,
                            indicatorColor = StudioEmerald.copy(alpha = 0.14f),
                            unselectedIconColor = StudioTextMuted,
                            unselectedTextColor = StudioTextMuted
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = "Library") },
                        label = { Text("Library (${uiState.library.size})") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StudioEmerald,
                            selectedTextColor = StudioEmerald,
                            indicatorColor = StudioEmerald.copy(alpha = 0.14f),
                            unselectedIconColor = StudioTextMuted,
                            unselectedTextColor = StudioTextMuted
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.Tune, contentDescription = "URL & Setup") },
                        label = { Text("URL & Setup") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StudioEmerald,
                            selectedTextColor = StudioEmerald,
                            indicatorColor = StudioEmerald.copy(alpha = 0.14f),
                            unselectedIconColor = StudioTextMuted,
                            unselectedTextColor = StudioTextMuted
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> ExploreScreen(
                    uiState = uiState,
                    playback = playback,
                    onQueryChange = vm::updateQuery,
                    onSearch = vm::runSearch,
                    onQuickTag = vm::quickSearch,
                    onSourceSelect = vm::selectSource,
                    onDurationSelect = vm::selectDuration,
                    onToggleCc0 = vm::toggleCc0Only,
                    onPlay = vm::togglePlayRemote,
                    onDownload = { vm.downloadItem(it) }
                )
                1 -> LibraryScreen(
                    items = uiState.library,
                    playback = playback,
                    onPlay = vm::togglePlayLocal,
                    onDelete = vm::removeFromLibrary,
                    onShare = { ctx, item ->
                        ctx.startActivity(Intent.createChooser(vm.buildShareIntent(item), "Share SFX"))
                    }
                )
                2 -> SetupAndUrlScreen(
                    currentFreesoundKey = freesoundKey,
                    currentSfxMintKey = sfxMintKey,
                    currentCategory = defaultCategory,
                    onSaveFreesoundKey = vm::saveFreesoundApiKey,
                    onSaveSfxMintKey = vm::saveSfxMintApiKey,
                    onSaveCategory = vm::saveDefaultCategory,
                    onDirectDownload = vm::downloadDirectUrl
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreScreen(
    uiState: SfxUiState,
    playback: PlaybackUiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onQuickTag: (String) -> Unit,
    onSourceSelect: (SfxSource) -> Unit,
    onDurationSelect: (DurationFilter) -> Unit,
    onToggleCc0: () -> Unit,
    onPlay: (SfxItem) -> Unit,
    onDownload: (SfxItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = StudioEmerald,
                modifier = Modifier.size(30.dp)
            )
            Column {
                Text(
                    text = "SfxVault",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextPrimary
                )
                Text(
                    text = "By Sarim Siddiqui",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = StudioEmerald
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = uiState.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search whoosh, cinematic hit, thunder...", color = StudioTextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = StudioSurface,
                unfocusedContainerColor = StudioSurface,
                focusedBorderColor = StudioEmerald,
                unfocusedBorderColor = StudioBorder,
                focusedTextColor = StudioTextPrimary,
                unfocusedTextColor = StudioTextPrimary
            ),
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = StudioEmerald)
            },
            trailingIcon = {
                if (uiState.query.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = StudioTextMuted)
                        }
                        IconButton(onClick = onSearch) {
                            Icon(Icons.Rounded.Search, contentDescription = "Run search", tint = StudioEmerald)
                        }
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() })
        )

        Spacer(Modifier.height(10.dp))

        // Source + CC0 Filter Row
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val sources = listOf(
                SfxSource.ALL,
                SfxSource.OPENVERSE,
                SfxSource.SFXMINT,
                SfxSource.WIKIMEDIA,
                SfxSource.ARCHIVE,
                SfxSource.FREESOUND
            )
            items(sources) { src ->
                FilterChip(
                    selected = uiState.selectedSource == src,
                    onClick = { onSourceSelect(src) },
                    label = { Text(src.displayName, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioEmerald.copy(alpha = 0.18f),
                        selectedLabelColor = StudioEmerald,
                        containerColor = StudioSurface,
                        labelColor = StudioTextMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.selectedSource == src,
                        borderColor = StudioBorder,
                        selectedBorderColor = StudioEmerald
                    )
                )
            }
            item {
                FilterChip(
                    selected = uiState.cc0Only,
                    onClick = onToggleCc0,
                    label = { Text("CC0 Only", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioCoral.copy(alpha = 0.2f),
                        selectedLabelColor = StudioCoral,
                        containerColor = StudioSurface,
                        labelColor = StudioTextMuted
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = uiState.cc0Only,
                        borderColor = StudioBorder,
                        selectedBorderColor = StudioCoral
                    )
                )
            }
        }

        // Duration Filter Row
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DurationFilter.entries) { dur ->
                FilterChip(
                    selected = uiState.durationFilter == dur,
                    onClick = { onDurationSelect(dur) },
                    label = { Text(dur.label, fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = StudioSurfaceHigh,
                        selectedLabelColor = StudioTextPrimary,
                        containerColor = StudioObsidian,
                        labelColor = StudioTextMuted
                    )
                )
            }
        }

        // Subtle live loading bar while remaining sources trickle in
        if (uiState.isSearching && uiState.results.isNotEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .padding(bottom = 4.dp),
                color = StudioEmerald,
                trackColor = StudioSurface
            )
        } else {
            Spacer(Modifier.height(6.dp))
        }

        if (uiState.notices.isNotEmpty()) {
            uiState.notices.forEach { note ->
                Surface(
                    color = StudioCoral.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StudioCoral.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Text(
                        text = note,
                        color = StudioTextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        if (uiState.isSearching && uiState.results.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = StudioEmerald)
            }
        } else if (uiState.results.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (uiState.query.isBlank()) "Quick Sound Categories" else "No matching SFX found",
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap a tag to stream-search Openverse, SFXMint, Wikimedia & Archive.org.",
                    color = StudioTextMuted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    items(QUICK_TAGS) { tag ->
                        Surface(
                            color = StudioSurface,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.clickable { onQuickTag(tag) }
                        ) {
                            Text(
                                text = tag,
                                color = StudioEmerald,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(uiState.results, key = { it.id }) { item ->
                    val isThisActive = playback.activeId == item.id
                    val dlState = uiState.downloadStates[item.id] ?: DownloadState.Idle
                    SfxResultCard(
                        item = item,
                        isPlaying = isThisActive && playback.isPlaying,
                        isBuffering = isThisActive && playback.isBuffering,
                        downloadState = dlState,
                        onPlay = { onPlay(item) },
                        onDownload = { onDownload(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SfxResultCard(
    item: SfxItem,
    isPlaying: Boolean,
    isBuffering: Boolean,
    downloadState: DownloadState,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = StudioSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isPlaying) StudioEmerald else StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (isPlaying) StudioEmerald else StudioSurfaceHigh)
                    .clickable { onPlay() },
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = StudioEmerald
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Preview",
                        tint = if (isPlaying) StudioObsidian else StudioEmerald
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = StudioTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgePill(item.source, StudioEmerald.copy(alpha = 0.14f), StudioEmerald)
                    BadgePill(
                        item.license,
                        if (item.isCc0) StudioCoral.copy(alpha = 0.18f) else StudioSurfaceHigh,
                        if (item.isCc0) StudioCoral else StudioTextMuted
                    )
                    if (item.durationSec > 0.0) {
                        Text(
                            text = formatSeconds(item.durationSec),
                            color = StudioTextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "by ${item.author} • .${item.fileExtension}",
                    color = StudioTextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            when (downloadState) {
                is DownloadState.Downloading -> {
                    CircularProgressIndicator(
                        progress = { downloadState.progress },
                        modifier = Modifier.size(32.dp),
                        color = StudioEmerald,
                        strokeWidth = 3.dp
                    )
                }
                is DownloadState.Done -> {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = StudioEmerald,
                        modifier = Modifier.size(30.dp)
                    )
                }
                else -> {
                    IconButton(
                        onClick = onDownload,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(StudioEmerald.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download SFX",
                            tint = StudioEmerald
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryScreen(
    items: List<DownloadedSfx>,
    playback: PlaybackUiState,
    onPlay: (DownloadedSfx) -> Unit,
    onDelete: (DownloadedSfx) -> Unit,
    onShare: (Context, DownloadedSfx) -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text("Offline SFX Vault", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = StudioTextPrimary)
        Text("Saved in Downloads/SFX/ for instant use in any editor", fontSize = 12.sp, color = StudioTextMuted)
        Spacer(Modifier.height(14.dp))

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No downloaded sound effects yet.", color = StudioTextMuted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(items, key = { it.id }) { item ->
                    val isPlaying = playback.activeId == item.id && playback.isPlaying
                    Card(
                        colors = CardDefaults.cardColors(containerColor = StudioSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (isPlaying) StudioEmerald else StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlaying) StudioEmerald else StudioSurfaceHigh)
                                    .clickable { onPlay(item) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = "Play",
                                    tint = if (isPlaying) StudioObsidian else StudioEmerald
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.title, color = StudioTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.displayPath, color = StudioEmerald, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.source} • ${item.license}", color = StudioTextMuted, fontSize = 11.sp)
                            }
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("SFX Attribution", item.attributionText))
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy credit", tint = StudioTextMuted)
                            }
                            IconButton(onClick = { onShare(context, item) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share", tint = StudioEmerald)
                            }
                            IconButton(onClick = { onDelete(item) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = StudioCoral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupAndUrlScreen(
    currentFreesoundKey: String,
    currentSfxMintKey: String,
    currentCategory: String,
    onSaveFreesoundKey: (String) -> Unit,
    onSaveSfxMintKey: (String) -> Unit,
    onSaveCategory: (String) -> Unit,
    onDirectDownload: (url: String, name: String, category: String) -> Unit
) {
    val context = LocalContext.current
    var freesoundInput by remember(currentFreesoundKey) { mutableStateOf(currentFreesoundKey) }
    var sfxMintInput by remember(currentSfxMintKey) { mutableStateOf(currentSfxMintKey) }
    var directUrl by remember { mutableStateOf("") }
    var directName by remember { mutableStateOf("") }
    var selectedFolder by remember(currentCategory) { mutableStateOf(currentCategory) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(vertical = 16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = StudioEmerald)
                        Text("Direct Audio URL Downloader", color = StudioTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Paste any direct .mp3, .wav, .ogg, or .m4a link to save straight into Downloads/SFX/$selectedFolder.",
                        color = StudioTextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = directUrl,
                        onValueChange = { directUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Direct audio URL") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = directName,
                        onValueChange = { directName = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Custom file name (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            onDirectDownload(directUrl, directName, selectedFolder)
                            directUrl = ""
                            directName = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald, contentColor = StudioObsidian),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Download to SFX Vault", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Default Save Subfolder", color = StudioTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Downloads/SFX/$selectedFolder", color = StudioEmerald, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(FOLDER_PRESETS) { folder ->
                            FilterChip(
                                selected = selectedFolder == folder,
                                onClick = {
                                    selectedFolder = folder
                                    onSaveCategory(folder)
                                },
                                label = { Text(folder, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Optional Free API Keys", color = StudioTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Openverse, Wikimedia, Archive.org & SFXMint search work without keys. Add free keys below to unlock direct Freesound search (600k+ SFX) and SFXMint downloads.",
                        color = StudioTextMuted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = freesoundInput,
                        onValueChange = { freesoundInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Freesound API Token (freesound.org/apiv2/apply)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onSaveFreesoundKey(freesoundInput) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceHigh, contentColor = StudioEmerald),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Freesound Key", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = sfxMintInput,
                        onValueChange = { sfxMintInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("SFXMint API Key (optional, sfxmint.com)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onSaveSfxMintKey(sfxMintInput) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceHigh, contentColor = StudioEmerald),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save SFXMint Key", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = StudioSurface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("More Free SFX Libraries (Web)", color = StudioTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Open these royalty-free sites in your browser for extra curated packs:",
                        color = StudioTextMuted,
                        fontSize = 12.sp
                    )
                    FREE_SFX_DIRECTORY.forEach { (label, url) ->
                        Surface(
                            color = StudioSurfaceHigh,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, color = StudioTextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open", tint = StudioEmerald, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    state: PlaybackUiState,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = StudioSurfaceHigh,
        border = BorderStroke(1.dp, if (state.errorMessage != null) StudioCoral else StudioEmerald.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onTogglePlay, modifier = Modifier.size(36.dp)) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = StudioEmerald
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = StudioEmerald
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.title,
                        color = StudioTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.errorMessage ?: state.subtitle,
                        color = if (state.errorMessage != null) StudioCoral else StudioTextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.errorMessage == null) {
                    Text(
                        text = "${formatMs(state.positionMs)} / ${formatMs(state.durationMs)}",
                        color = StudioTextMuted,
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close player", tint = StudioTextMuted)
                }
            }
            val fraction = if (state.durationMs > 0L) {
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Slider(
                value = fraction,
                onValueChange = onSeek,
                modifier = Modifier.height(24.dp),
                colors = SliderDefaults.colors(
                    thumbColor = StudioEmerald,
                    activeTrackColor = StudioEmerald,
                    inactiveTrackColor = StudioBorder
                )
            )
        }
    }
}

@Composable
private fun BadgePill(text: String, bg: Color, fg: Color) {
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = text,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun formatSeconds(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return if (m > 0) "${m}m ${s}s" else "${String.format(Locale.US, "%.1f", sec)}s"
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}
