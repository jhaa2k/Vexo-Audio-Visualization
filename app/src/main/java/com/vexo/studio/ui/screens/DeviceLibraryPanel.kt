package com.vexo.studio.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.vexo.studio.playback.LibraryTrack
import com.vexo.studio.playback.MediaLibrary
import com.vexo.studio.playback.PlaylistStore
import com.vexo.studio.ui.StudioViewModel
import com.vexo.studio.ui.components.StudioIconButton
import com.vexo.studio.ui.components.StudioIcons
import com.vexo.studio.ui.components.StudioChipSelector
import com.vexo.studio.ui.theme.LocalVexoPalette
import com.vexo.studio.ui.theme.StudioText as Text
import kotlinx.coroutines.CancellationException

private enum class LibraryMode(val label: String) {
    TRACKS("Tracks"), ALBUM("Album"), ARTIST("Artist"), FOLDER("Folder"),
    GENRE("Genre"), PLAYLIST("Playlist");

    fun groupName(track: LibraryTrack): String = when (this) {
        ALBUM -> track.album
        ARTIST -> track.artist
        FOLDER -> track.folder
        GENRE -> track.genre
        else -> track.title
    }.ifBlank { "Unknown" }
}

@UnstableApi
@Composable
fun DeviceLibraryPanel(vm: StudioViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalVexoPalette.current
    val permission = if (Build.VERSION.SDK_INT >= 33) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var granted by remember(permission) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val library = remember(context) { MediaLibrary(context) }
    val store = remember(context) { PlaylistStore(context) }
    var tracks by remember { mutableStateOf<List<LibraryTrack>>(emptyList()) }
    var playlists by remember(store) { mutableStateOf(store.read()) }
    var loading by remember { mutableStateOf(true) }
    var scanFailed by remember { mutableStateOf(false) }
    var scanAttempt by remember { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(LibraryMode.TRACKS) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var browseQuery by rememberSaveable { mutableStateOf("") }
    var groupQuery by rememberSaveable { mutableStateOf("") }
    var nameDialog by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var playlistName by rememberSaveable { mutableStateOf("") }
    var nameConflict by rememberSaveable { mutableStateOf(false) }
    var deleteDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(granted, scanAttempt) {
        if (granted) {
            loading = true
            scanFailed = false
            try {
                tracks = library.tracks()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                scanFailed = true
            } finally {
                loading = false
            }
        }
    }

    val goBack = {
        if (group == null) {
            onBack()
        } else {
            group = null
            groupQuery = ""
        }
    }
    BackHandler(onBack = goBack)

    val currentGroup = group
    val query = if (currentGroup == null) browseQuery else groupQuery
    val search = query.trim()
    val playlistOverview = mode == LibraryMode.PLAYLIST && currentGroup == null
    val groupOverview = mode != LibraryMode.TRACKS && mode != LibraryMode.PLAYLIST && currentGroup == null
    val tracksByUri = remember(tracks) { tracks.associateBy { it.uri } }
    val shownTracks = remember(tracks, tracksByUri, playlists, mode, currentGroup, search) {
        val candidates = when {
            playlistOverview -> emptyList()
            mode == LibraryMode.PLAYLIST -> playlists[currentGroup.orEmpty()].orEmpty().mapNotNull(tracksByUri::get)
            currentGroup != null -> tracks.filter { mode.groupName(it) == currentGroup }
            else -> tracks
        }
        if (search.isEmpty()) candidates else candidates.filter { track ->
            track.title.contains(search, ignoreCase = true) ||
                track.artist.contains(search, ignoreCase = true) ||
                track.album.contains(search, ignoreCase = true) ||
                (groupOverview && mode.groupName(track).contains(search, ignoreCase = true))
        }
    }
    val shownGroups = remember(shownTracks, mode, groupOverview) {
        if (groupOverview) shownTracks.groupingBy(mode::groupName).eachCount()
            .toSortedMap(compareBy<String> { it.lowercase() }.thenBy { it }) else emptyMap()
    }
    val shownPlaylists = remember(playlists, search) {
        playlists.keys.filter { it.contains(search, ignoreCase = true) }.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    fun play(items: List<LibraryTrack>) {
        vm.importAudioTracks(items.map { Uri.parse(it.uri) })
        onBack()
    }

    val canPlay = granted && !loading && !scanFailed && !playlistOverview && shownTracks.isNotEmpty()

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StudioIconButton(StudioIcons.Back, "Back", goBack)
            Text("Device music", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (canPlay) StudioIconButton(StudioIcons.Play, "Play all shown tracks", { play(shownTracks) }, tint = palette.accent)
        }
        if (!granted) {
            Text("Allow audio access to browse local tracks. File import works without this permission.")
            Button(onClick = { launcher.launch(permission) }) { Text("Allow audio access") }
            return@Column
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Scanning device music…")
            return@Column
        }
        if (scanFailed) {
            Text("Couldn’t load device music.", color = palette.danger)
            Button(onClick = { scanAttempt++ }) { Text("Retry") }
            return@Column
        }

        StudioChipSelector("Browse", LibraryMode.entries, mode, { it.label }) {
            mode = it
            group = null
            groupQuery = ""
        }
        OutlinedTextField(
            value = query,
            onValueChange = { if (currentGroup == null) browseQuery = it else groupQuery = it },
            label = { Text(if (playlistOverview) "Search playlists" else "Search music") },
            trailingIcon = if (query.isNotEmpty()) {
                { StudioIconButton(StudioIcons.Close, "Clear search", { if (currentGroup == null) browseQuery = "" else groupQuery = "" }) }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        currentGroup?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        if (canPlay) {
            TextButton(onClick = {
                renaming = false
                playlistName = ""
                nameConflict = false
                nameDialog = true
            }) { Text("Save shown tracks as playlist") }
        }
        if (mode == LibraryMode.PLAYLIST && currentGroup != null) {
            Row {
                TextButton(onClick = {
                    renaming = true
                    playlistName = currentGroup
                    nameConflict = false
                    nameDialog = true
                }) { Text("Rename") }
                TextButton(onClick = { deleteDialog = true }) { Text("Delete playlist") }
            }
        }

        val listState = key(mode, currentGroup) { rememberLazyListState() }
        LaunchedEffect(search, mode, currentGroup) {
            if (search.isNotEmpty()) listState.scrollToItem(0)
        }
        val emptyMessage = when {
            playlistOverview && shownPlaylists.isEmpty() && search.isEmpty() -> "No saved playlists. Browse tracks to create one."
            playlistOverview && shownPlaylists.isEmpty() -> "No playlists match your search."
            !playlistOverview && shownTracks.isEmpty() && search.isNotEmpty() -> "No tracks match your search."
            mode == LibraryMode.PLAYLIST && shownTracks.isEmpty() -> "No tracks in this playlist are available on this device."
            !playlistOverview && shownTracks.isEmpty() -> "No music found on this device."
            else -> null
        }
        if (emptyMessage != null) {
            Text(emptyMessage, modifier = Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.weight(1f), state = listState) {
                if (playlistOverview) {
                    items(shownPlaylists, key = { it }) { name ->
                        LibraryRow(name, "${playlists.getValue(name).size} tracks") { group = name }
                    }
                } else if (groupOverview) {
                    items(shownGroups.entries.toList(), key = { it.key }) { entry ->
                        LibraryRow(entry.key, "${entry.value} tracks") { group = entry.key }
                    }
                } else {
                    items(shownTracks, key = { it.uri }) { track ->
                        LibraryRow(
                            track.title.ifBlank { "Untitled track" },
                            "${track.artist.ifBlank { "Unknown artist" }} · ${formatDuration(track.durationMs)}"
                        ) { play(listOf(track)) }
                    }
                }
            }
        }
    }

    if (nameDialog && granted && !loading && !scanFailed) {
        AlertDialog(
            onDismissRequest = { nameDialog = false },
            title = { Text(if (renaming) "Rename playlist" else "Save playlist") },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = {
                        playlistName = it.take(PlaylistStore.MAX_NAME_LENGTH)
                        nameConflict = false
                    },
                    label = { Text("Playlist name") },
                    supportingText = if (nameConflict) {
                        { Text("That playlist name is already in use.") }
                    } else null,
                    isError = nameConflict,
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(enabled = playlistName.isNotBlank() && (renaming || canPlay), onClick = {
                    val name = playlistName.trim()
                    val saved = if (renaming && currentGroup != null) {
                        store.rename(currentGroup, name)
                    } else {
                        store.save(name, shownTracks.map { it.uri })
                    }
                    if (saved) {
                        if (renaming) group = name
                        playlists = store.read()
                        nameDialog = false
                    } else {
                        nameConflict = true
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { nameDialog = false }) { Text("Cancel") } }
        )
    }
    if (deleteDialog && currentGroup != null && granted && !loading && !scanFailed) {
        AlertDialog(
            onDismissRequest = { deleteDialog = false },
            title = { Text("Delete playlist?") },
            text = { Text("Audio files remain on your device.") },
            confirmButton = {
                TextButton(onClick = {
                    store.delete(currentGroup)
                    playlists = store.read()
                    group = null
                    groupQuery = ""
                    deleteDialog = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun LibraryRow(title: String, details: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}
