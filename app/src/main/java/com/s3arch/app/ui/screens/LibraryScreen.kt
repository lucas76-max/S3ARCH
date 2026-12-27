package com.s3arch.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.s3arch.app.data.Episode
import com.s3arch.app.data.FreeboxTask
import com.s3arch.app.data.LibrarySort
import com.s3arch.app.data.PositionStore
import com.s3arch.app.data.TARGET_FREEBOX
import com.s3arch.app.data.TARGET_PHONE
import com.s3arch.app.data.TmdbInfo
import com.s3arch.app.data.TrackedDownload
import com.s3arch.app.util.statusLabel
import com.s3arch.app.torrent.PhoneDownload
import com.s3arch.app.ui.S3archViewModel
import com.s3arch.app.ui.UiState
import com.s3arch.app.ui.components.AddSourcesDialog
import com.s3arch.app.ui.components.EmptyState
import com.s3arch.app.ui.components.Pill
import com.s3arch.app.ui.components.ScreenHeader
import com.s3arch.app.ui.components.TorrentDetailsDialog
import com.s3arch.app.ui.components.WaveProgress
import com.s3arch.app.ui.components.scaleOnPress
import com.s3arch.app.util.formatBytes
import com.s3arch.app.util.formatEta
import com.s3arch.app.util.formatMbps
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Bibliotheque : les telechargements deja lances, presentes comme des films.
 *
 * La carte ne montre que l'affiche, le titre lisible et un bouton « Lire » ; tout le
 * reste (pause, annulation, suppression, partage) vit en bas de la fiche detaillee,
 * ouverte en appuyant sur le titre ou l'affiche. Le comportement des actions est
 * inchange par rapport a l'ancienne page « Transferts ».
 */
@Composable
fun LibraryScreen(state: UiState, vm: S3archViewModel) {
    val context = LocalContext.current

    // Rafraichissement temps reel tant que l'ecran est affiche.
    LaunchedEffect(Unit) {
        while (isActive) {
            vm.refreshDownloads()
            delay(1200)
        }
    }

    // Affiches TMDB : 20 titres a la fois, comme dans la recherche.
    LaunchedEffect(state.tracked.size, state.phoneDownloads.size, state.settings.tmdbKey) {
        val titles = state.tracked.map { it.title } + state.phoneDownloads.map { it.name }
        if (titles.isNotEmpty()) vm.requestLibraryTmdb(titles)
    }

    val active = state.tasks.values.count { !it.isDone && !it.isError }
    val totalRate = state.tasks.values.sumOf { it.rxRate }
    val finished = state.tracked.count { state.tasks[it.taskId]?.isDone == true }
    val phoneActive = state.phoneDownloads.count { it.isActive }
    val globalRate = totalRate + state.phoneDownloads.sumOf { it.rateBps }
    val anyTransfer = state.tracked.isNotEmpty() || state.phoneDownloads.isNotEmpty()
    // Ordre choisi par l'utilisateur, applique avant le regroupement par saison.
    val phoneOrdered = state.phoneDownloads.orderedPhoneBy(state.settings.librarySort)
    val freeboxOrdered = state.tracked.orderedFreeboxBy(state.settings.librarySort)
    var confirmDelete by remember { mutableStateOf<TrackedDownload?>(null) }
    var confirmHide by remember { mutableStateOf<TrackedDownload?>(null) }
    var confirmPhone by remember { mutableStateOf<PhoneDownload?>(null) }
    var showAddSources by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var phoneDetail by remember { mutableStateOf<PhoneDownload?>(null) }
    var freeboxDetail by remember { mutableStateOf<TrackedDownload?>(null) }
    var browseOpen by remember { mutableStateOf(false) }
    // Selection multiple : un appui long sur une carte entre en selection, puis un
    // appui simple ajoute ou retire. Le bouton de la barre supprime d'un coup.
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var confirmBulk by remember { mutableStateOf(false) }
    val selectionMode = selection.isNotEmpty()
    fun toggle(key: String) {
        selection = if (key in selection) selection - key else selection + key
    }
    // Medias commences et non termines, du plus recemment lu au plus ancien.
    // La boutique de positions ne renvoie deja que les positions utiles.
    val resumeItems = buildList {
        state.phoneDownloads.forEach { download ->
            val position = vm.positionOf("ph:" + download.id) ?: return@forEach
            add(
                ResumeItem(
                    key = "ph:" + download.id,
                    title = download.name,
                    positionMs = position.positionMs,
                    fraction = position.fraction,
                    updatedAt = position.updatedAt,
                ),
            )
        }
        state.tracked.forEach { download ->
            val position = vm.positionOf("fb:" + download.taskId) ?: return@forEach
            add(
                ResumeItem(
                    key = "fb:" + download.taskId,
                    title = download.title,
                    positionMs = position.positionMs,
                    fraction = position.fraction,
                    updatedAt = position.updatedAt,
                ),
            )
        }
    }.sortedByDescending { it.updatedAt }.take(6)

    val torrentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) vm.importTorrentFiles(context, uris)
        showAddSources = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        ScreenHeader(
            title = "Bibliothèque",
            subtitle = when {
                !anyTransfer -> "Aucun téléchargement"
                globalRate > 0 -> "${active + phoneActive} en cours · ${formatMbps(globalRate)}"
                else -> "${finished} terminé${if (finished > 1) "s" else ""} · " +
                    "${state.tracked.size + state.phoneDownloads.size} au total"
            },
            icon = Icons.Rounded.VideoLibrary,
            trailing = {
                if (selectionMode) {
                    Text(
                        "${selection.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    IconButton(onClick = { confirmBulk = true }) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Supprimer la sélection",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    IconButton(onClick = { selection = emptySet() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Annuler la sélection")
                    }
                } else {
                    if (state.settings.freeboxBrowseEnabled) {
                        IconButton(onClick = { browseOpen = true }) {
                            Icon(
                                Icons.Rounded.Folder,
                                contentDescription = "Parcourir les dossiers de la Freebox",
                            )
                        }
                    }
                    val phoneRunning = state.phoneDownloads.any { it.isActive }
                    val phonePaused = state.phoneDownloads.any { it.state == PhoneDownload.STATE_PAUSED }
                    if (phoneRunning) {
                        IconButton(onClick = { vm.pauseAllPhoneDownloads() }) {
                            Icon(
                                Icons.Rounded.Pause,
                                contentDescription = "Mettre tout en pause",
                            )
                        }
                    }
                    if (phonePaused) {
                        IconButton(onClick = { vm.resumeAllPhoneDownloads() }) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = "Tout reprendre",
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(
                                Icons.Rounded.Sort,
                                contentDescription = "Trier la bibliothèque",
                            )
                        }
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            LibrarySort.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    leadingIcon = {
                                        if (mode == state.settings.librarySort) {
                                            Icon(Icons.Rounded.Check, contentDescription = null)
                                        } else {
                                            Spacer(Modifier.size(24.dp))
                                        }
                                    },
                                    onClick = {
                                        vm.setLibrarySort(mode)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showAddSources = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Ajouter un téléchargement")
                    }
                }
            },
        )

        if (state.freeboxError != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .background(
                        MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        RoundedCornerShape(18.dp),
                    )
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    state.freeboxError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (!anyTransfer) {
            EmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = "Bibliothèque vide",
                subtitle = "Lancez un téléchargement depuis la recherche, ou ajoutez un magnet, un lien " +
                    ".torrent ou un fichier avec le bouton +.",
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (resumeItems.isNotEmpty() && !selectionMode) {
                    item(key = "resume-row") {
                        ResumeSection(
                            items = resumeItems,
                            onPlay = { item ->
                                if (item.key.startsWith("ph:")) {
                                    state.phoneDownloads
                                        .firstOrNull { "ph:" + it.id == item.key }
                                        ?.let { vm.playPhoneDownload(context, it) }
                                } else {
                                    state.tracked
                                        .firstOrNull { "fb:" + it.taskId == item.key }
                                        ?.let { vm.playInApp(context, it) }
                                }
                            },
                        )
                    }
                }
                if (state.phoneDownloads.isNotEmpty()) {
                    item(key = "phone-header") {
                        SectionLabel(
                            "Sur le téléphone",
                            state.phoneStorageLabel.ifBlank { "Aucun dossier choisi" },
                        )
                    }
                    groupBySeason(phoneOrdered) { it.name }.forEach { group ->
                        group.title?.let { label ->
                            item(key = "ph-season-" + group.key) {
                                SeasonLabel(label, group.items.size)
                            }
                        }
                        items(items = group.items, key = { "phone-" + it.id }) { download ->
                            val key = "ph:" + download.id
                            PhoneLibraryCard(
                                download = download,
                                info = state.libraryTmdb[vm.prettyTitle(download.name)],
                                position = vm.positionOf(key),
                                selected = key in selection,
                                selectionMode = selectionMode,
                                onToggleSelect = { toggle(key) },
                                onOpen = { phoneDetail = download },
                                onPlay = { vm.playPhoneDownload(context, download) },
                            )
                        }
                    }
                }
                if (state.tracked.isNotEmpty()) {
                    item(key = "freebox-header") {
                        SectionLabel("Sur la Freebox", state.settings.freeboxDownloadDir)
                    }
                    groupBySeason(freeboxOrdered) { it.title }.forEach { group ->
                        group.title?.let { label ->
                            item(key = "fb-season-" + group.key) {
                                SeasonLabel(label, group.items.size)
                            }
                        }
                        items(items = group.items, key = { it.taskId }) { download ->
                            val key = "fb:" + download.taskId
                            FreeboxLibraryCard(
                                download = download,
                                task = state.tasks[download.taskId],
                                info = state.libraryTmdb[vm.prettyTitle(download.title)],
                                position = vm.positionOf(key),
                                playing = state.playingId == download.taskId,
                                selected = key in selection,
                                selectionMode = selectionMode,
                                onToggleSelect = { toggle(key) },
                                onOpen = { freeboxDetail = download },
                                onPlay = { vm.playInApp(context, download) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (browseOpen) {
        FreeboxBrowseScreen(
            state = state,
            vm = vm,
            onClose = { browseOpen = false },
        )
    }

    // ---------------------------------------------------------------- fiches detail

    phoneDetail?.let { download ->
        PhoneDetailDialog(
            download = download,
            info = state.libraryTmdb[vm.prettyTitle(download.name)],
            onPlay = {
                vm.playPhoneDownload(context, download)
                phoneDetail = null
            },
            onPause = { vm.pausePhoneDownload(download.id) },
            onResume = { vm.resumePhoneDownload(download.id) },
            onShowDetails = { vm.openPhoneTorrentDetails(download) },
            onDelete = {
                phoneDetail = null
                confirmPhone = download
            },
            onDismiss = { phoneDetail = null },
        )
    }

    freeboxDetail?.let { download ->
        FreeboxDetailDialog(
            download = download,
            task = state.tasks[download.taskId],
            info = state.libraryTmdb[vm.prettyTitle(download.title)],
            playing = state.playingId == download.taskId,
            busy = download.taskId in state.actionIds,
            onPlay = {
                vm.playInApp(context, download)
                freeboxDetail = null
            },
            onPlayVlc = {
                vm.playWithVlc(context, download)
                freeboxDetail = null
            },
            onCancel = { vm.cancelDownload(download) },
            onDelete = {
                freeboxDetail = null
                confirmDelete = download
            },
            onHide = {
                freeboxDetail = null
                confirmHide = download
            },
            onShowDetails = { vm.openFreeboxTorrentDetails(download) },
            onDismiss = { freeboxDetail = null },
        )
    }

    // Panneau « Details » : pairs (IP, pays) et trackers du torrent.
    state.torrentDetails?.let { details ->
        TorrentDetailsDialog(details = details, onDismiss = { vm.closeTorrentDetails() })
    }

    // ---------------------------------------------------------------- confirmations

    val target = confirmDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text("Supprimer du disque ?") },
            text = {
                Text(
                    "« ${vm.prettyTitle(target.title)} » sera retiré de la Freebox et ses fichiers " +
                        "effacés définitivement du disque.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteFromDisk(target)
                        confirmDelete = null
                    },
                ) {
                    Text("Supprimer", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Garder") }
            },
        )
    }

    val hidden = confirmHide
    if (hidden != null) {
        AlertDialog(
            onDismissRequest = { confirmHide = null },
            icon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
            title = { Text("Masquer ce téléchargement ?") },
            text = {
                Text(
                    "« ${vm.prettyTitle(hidden.title)} » disparaîtra de cette bibliothèque. Le " +
                        "téléchargement continue et les fichiers restent sur la Freebox : rien n'est " +
                        "supprimé du disque.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.hideDownload(hidden)
                        confirmHide = null
                    },
                ) { Text("Masquer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmHide = null }) { Text("Annuler") }
            },
        )
    }

    // Liens recus d'une autre application (partage, magnet) : confirmation avant ajout.
    val sharedSources = state.sharedSources
    if (sharedSources != null) {
        SharedSourcesDialog(
            text = sharedSources,
            phoneAvailable = state.settings.hasPhoneTarget,
            freeboxAvailable = state.settings.freeboxConfigured,
            onConfirm = { target ->
                vm.addManualSources(sharedSources, target, context)
                vm.consumeSharedSources()
            },
            onDismiss = { vm.consumeSharedSources() },
        )
    }

    if (showAddSources) {
        AddSourcesDialog(
            phoneAvailable = true,
            freeboxAvailable = state.settings.freeboxConfigured,
            onDismiss = { showAddSources = false },
            onPickTorrents = {
                torrentPicker.launch(arrayOf("application/x-bittorrent", "application/octet-stream", "*/*"))
            },
            onSubmit = { text, target ->
                vm.addManualSources(text, target, context)
                showAddSources = false
            },
        )
    }

    val phoneTarget = confirmPhone
    if (phoneTarget != null) {
        AlertDialog(
            onDismissRequest = { confirmPhone = null },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null) },
            title = { Text("Retirer ce téléchargement ?") },
            text = {
                Text(
                    "« ${vm.prettyTitle(phoneTarget.name)} » sera retiré de la bibliothèque. " +
                        "Choisissez si les fichiers déjà téléchargés doivent aussi être effacés du téléphone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.removePhoneDownload(phoneTarget.id, true)
                        confirmPhone = null
                    },
                ) { Text("Supprimer + fichiers", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            vm.removePhoneDownload(phoneTarget.id, false)
                            confirmPhone = null
                        },
                    ) { Text("Garder les fichiers") }
                    TextButton(onClick = { confirmPhone = null }) { Text("Annuler") }
                }
            },
        )
    }
    if (confirmBulk) {
        val phoneIds = selection.filter { it.startsWith("ph:") }.map { it.removePrefix("ph:") }.toSet()
        val taskIds = selection.filter { it.startsWith("fb:") }.map { it.removePrefix("fb:") }.toSet()
        val phoneItems = state.phoneDownloads.filter { it.id in phoneIds }
        val freeboxItems = state.tracked.filter { it.taskId in taskIds }
        AlertDialog(
            onDismissRequest = { confirmBulk = false },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null) },
            title = { Text("Supprimer ${selection.size} téléchargement(s) ?") },
            text = {
                Text(
                    "Les fichiers seront effacés du téléphone et, pour les transferts Freebox, " +
                        "du disque de la box. La suppression est définitive.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteSelection(freeboxItems, phoneItems)
                        selection = emptySet()
                        confirmBulk = false
                    },
                ) {
                    Text("Supprimer", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBulk = false }) { Text("Annuler") }
            },
        )
    }
}

/** Groupe d'une liste : une saison de serie, ou un media isole. */
private class SeasonGroup<T>(val key: String, val title: String?, val items: List<T>)

/** Ordre d'affichage des telechargements du telephone (la liste arrive du plus recent). */
internal fun List<PhoneDownload>.orderedPhoneBy(mode: LibrarySort): List<PhoneDownload> = when (mode) {
    LibrarySort.RECENT -> this
    LibrarySort.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    LibrarySort.SIZE_DESC -> sortedWith(
        compareByDescending<PhoneDownload> { if (it.totalBytes > 0L) it.totalBytes else it.doneBytes },
    )
    LibrarySort.SIZE_ASC -> sortedWith(
        compareBy<PhoneDownload> { if (it.totalBytes > 0L) it.totalBytes else it.doneBytes },
    )
}

/** Ordre d'affichage des transferts Freebox (la liste arrive du plus recent). */
internal fun List<TrackedDownload>.orderedFreeboxBy(mode: LibrarySort): List<TrackedDownload> = when (mode) {
    LibrarySort.RECENT -> this
    LibrarySort.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
    LibrarySort.SIZE_DESC -> sortedWith(compareByDescending<TrackedDownload> { it.sizeBytes })
    LibrarySort.SIZE_ASC -> sortedWith(compareBy<TrackedDownload> { it.sizeBytes })
}

/**
 * Liens recus depuis une autre application.
 *
 * L'editeur complet vit dans `AddSourcesDialog` ; ici on confirme seulement la
 * destination, car les liens sont deja remplis par l'application d'origine.
 */
@Composable
private fun SharedSourcesDialog(
    text: String,
    phoneAvailable: Boolean,
    freeboxAvailable: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var target by rememberSaveable {
        mutableStateOf(if (phoneAvailable) TARGET_PHONE else TARGET_FREEBOX)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
        title = { Text("Ajouter ce lien ?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text.trim().lines().first().take(200),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (phoneAvailable && freeboxAvailable) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = target == TARGET_PHONE,
                            onClick = { target = TARGET_PHONE },
                            label = { Text("Téléphone") },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = target == TARGET_FREEBOX,
                            onClick = { target = TARGET_FREEBOX },
                            label = { Text("Freebox") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(target) }) { Text("Ajouter") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}

/**
 * Regroupe les medias par serie et par saison quand le nom contient `SxxEyy`.
 * L'ordre d'apparition est conserve, seuls les episodes d'une saison sont tries.
 */
private fun <T> groupBySeason(items: List<T>, titleOf: (T) -> String): List<SeasonGroup<T>> {
    val buckets = LinkedHashMap<String, MutableList<T>>()
    items.forEach { item ->
        val title = titleOf(item)
        val episode = Episode.parse(title)
        val key = episode?.let { "s:${it.show.lowercase()}|${it.season}" } ?: "i:$title"
        buckets.getOrPut(key) { mutableListOf() } += item
    }
    return buckets.map { (key, list) ->
        val episodes = list.mapNotNull { Episode.parse(titleOf(it)) }
        val ordered = if (episodes.size == list.size) {
            list.sortedBy { Episode.parse(titleOf(it))?.number ?: 0 }
        } else {
            list
        }
        val first = episodes.firstOrNull()
        SeasonGroup(
            key = key,
            title = if (first != null && episodes.size > 1) {
                "${first.show} · ${first.seasonLabel}"
            } else {
                null
            },
            items = ordered,
        )
    }
}

@Composable
private fun SeasonLabel(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count épisode${if (count > 1) "s" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Media commence, affiche dans la rangee « Continuer a regarder ». */
private data class ResumeItem(
    val key: String,
    val title: String,
    val positionMs: Long,
    val fraction: Float,
    val updatedAt: Long,
)

/** Rangee horizontale des lectures en cours : un appui reprend au bon endroit. */
@Composable
private fun ResumeSection(items: List<ResumeItem>, onPlay: (ResumeItem) -> Unit) {
    Column {
        SectionLabel("Continuer à regarder", "Reprendre là où vous vous êtes arrêté")
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items = items, key = { it.key }) { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .width(210.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onPlay(item) },
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.PlayCircleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Reprendre à ${formatClock(item.positionMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { item.fraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50)),
                        )
                    }
                }
            }
        }
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

@Composable
private fun SectionLabel(title: String, subtitle: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Affiche du film, ou vignette neutre quand TMDB ne connait pas le titre. */
@Composable
private fun LibraryPoster(info: TmdbInfo?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val url = info?.posterUrl
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = info?.displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
    }
}

/** Barre de progression + pourcentage, reutilisee par les deux types de cartes. */
@Composable
private fun ProgressBlock(
    progress: Float?,
    error: Boolean,
    rateLine: String?,
    detailLine: String?,
) {
    WaveProgress(
        progress = progress,
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp),
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
    if (progress != null) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${(progress * 100).toInt()} %",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            if (detailLine != null) {
                Text(
                    detailLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (rateLine != null) {
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Speed,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(5.dp))
            Text(
                rateLine,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Carte d'un téléchargement sur le téléphone : affiche, titre lisible, bouton « Lire ». */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhoneLibraryCard(
    download: PhoneDownload,
    info: TmdbInfo?,
    position: PositionStore.Position?,
    selected: Boolean,
    selectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val done = download.isDone || download.isSeeding
    val error = download.isError
    val title = info?.displayTitle?.takeIf { it.isNotBlank() } ?: download.name
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                RoundedCornerShape(28.dp),
            ),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (selectionMode) onToggleSelect() else onOpen() },
                        onLongClick = onToggleSelect,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                LibraryPoster(
                    info = info,
                    modifier = Modifier
                        .width(62.dp)
                        .aspectRatio(2f / 3f),
                )
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        Pill(
                            text = "Téléphone",
                            tint = MaterialTheme.colorScheme.tertiary,
                            icon = Icons.Rounded.PhoneAndroid,
                        )
                        Pill(
                            text = when {
                                download.isSeeding -> "Partage"
                                done -> "Terminé"
                                error -> "Erreur"
                                download.isPaused -> "En pause"
                                download.state == PhoneDownload.STATE_METADATA -> "Métadonnées"
                                download.state == PhoneDownload.STATE_CHECKING -> "Vérification"
                                else -> "Téléchargement"
                            },
                            tint = when {
                                done -> MaterialTheme.colorScheme.primary
                                error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.secondary
                            },
                        )
                    }
                    if (done && position != null) {
                        Spacer(Modifier.height(10.dp))
                        WaveProgress(
                            progress = position.fraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Reprendre à ${formatClock(position.positionMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (!done) {
                        Spacer(Modifier.height(10.dp))
                        ProgressBlock(
                            progress = download.progress,
                            error = error,
                            rateLine = if (download.rateBps > 0) formatMbps(download.rateBps) else null,
                            detailLine = "${formatBytes(download.doneBytes)} / ${formatBytes(download.totalBytes)}",
                        )
                    }
                    if (download.error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            download.error,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onPlay,
                enabled = done,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(50),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text("Lire", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Carte d'un téléchargement Freebox : même présentation, mêmes actions dans la fiche. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FreeboxLibraryCard(
    download: TrackedDownload,
    task: FreeboxTask?,
    info: TmdbInfo?,
    position: PositionStore.Position?,
    playing: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
) {
    val progress = task?.progress
    val done = task?.isDone == true
    val error = task?.isError == true
    val interaction = remember { MutableInteractionSource() }
    val title = info?.displayTitle?.takeIf { it.isNotBlank() } ?: download.title
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                RoundedCornerShape(28.dp),
            ),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (selectionMode) onToggleSelect() else onOpen() },
                        onLongClick = onToggleSelect,
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                LibraryPoster(
                    info = info,
                    modifier = Modifier
                        .width(62.dp)
                        .aspectRatio(2f / 3f),
                )
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        Pill(download.tracker, tint = MaterialTheme.colorScheme.secondary)
                        Pill(
                            text = when {
                                task == null -> "Synchronisation"
                                done -> "Terminé"
                                error -> "Erreur"
                                else -> statusLabel(task.status)
                            },
                            tint = when {
                                done -> MaterialTheme.colorScheme.primary
                                error -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.tertiary
                            },
                        )
                    }
                    if (done && position != null) {
                        Spacer(Modifier.height(10.dp))
                        WaveProgress(
                            progress = position.fraction,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Reprendre à ${formatClock(position.positionMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (!done) {
                        Spacer(Modifier.height(10.dp))
                        ProgressBlock(
                            progress = progress,
                            error = error,
                            rateLine = if (task != null && task.rxRate > 0) formatMbps(task.rxRate) else null,
                            detailLine = task?.let { "${formatBytes(it.rxBytes)} / ${formatBytes(it.totalBytes)}" },
                        )
                    }
                    if (task?.error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            task.error,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onPlay,
                enabled = done && !playing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .scaleOnPress(interaction),
                shape = RoundedCornerShape(50),
                interactionSource = interaction,
            ) {
                if (playing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.size(8.dp))
                Text("Lire", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Fiche détaillée d'un téléchargement sur le téléphone. */
@Composable
private fun PhoneDetailDialog(
    download: PhoneDownload,
    info: TmdbInfo?,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onShowDetails: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val done = download.isDone || download.isSeeding
    val title = info?.displayTitle?.takeIf { it.isNotBlank() } ?: download.name
    DetailShell(
        info = info,
        title = title,
        rawName = download.name,
        onDismiss = onDismiss,
        details = {
            DetailRow("Destination", "Téléphone")
            DetailRow(
                "État",
                when {
                    download.isSeeding -> "Partage en cours"
                    done -> "Terminé"
                    download.isPaused -> "En pause"
                    download.isError -> "Erreur"
                    else -> "Téléchargement"
                },
            )
            DetailRow(
                "Taille",
                "${formatBytes(download.doneBytes)} / ${formatBytes(download.totalBytes)}",
            )
            if (download.peers > 0) DetailRow("Pairs", "${download.peers}")
            if (download.uploadedBytes > 0) {
                DetailRow("Envoyé", formatBytes(download.uploadedBytes))
            }
            if (!done && download.rateBps > 0) {
                DetailRow("Débit", formatMbps(download.rateBps))
                DetailRow(
                    "Restant",
                    formatEta(download.totalBytes - download.doneBytes, download.rateBps),
                )
            }
            download.savePath.takeIf { it.isNotBlank() }?.let { DetailRow("Fichier", it) }
        },
        actions = {
            Button(
                onClick = onPlay,
                enabled = done,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text("Lire", style = MaterialTheme.typography.labelLarge)
            }
            when {
                download.isSeeding -> OutlinedButton(
                    onClick = onPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Arrêter le partage", style = MaterialTheme.typography.labelLarge)
                }

                download.isError || download.isPaused -> Button(
                    onClick = onResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Reprendre", style = MaterialTheme.typography.labelLarge)
                }

                else -> OutlinedButton(
                    onClick = onPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Mettre en pause", style = MaterialTheme.typography.labelLarge)
                }
            }
            OutlinedButton(
                onClick = onShowDetails,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
            ) {
                Icon(
                    Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Pairs et trackers", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Retirer de la bibliothèque",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
    )
}

/** Fiche détaillée d'un téléchargement Freebox : toutes les actions sont ici. */
@Composable
private fun FreeboxDetailDialog(
    download: TrackedDownload,
    task: FreeboxTask?,
    info: TmdbInfo?,
    playing: Boolean,
    busy: Boolean,
    onPlay: () -> Unit,
    onPlayVlc: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onHide: () -> Unit,
    onShowDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val done = task?.isDone == true
    val error = task?.isError == true
    val title = info?.displayTitle?.takeIf { it.isNotBlank() } ?: download.title
    DetailShell(
        info = info,
        title = title,
        rawName = download.title,
        onDismiss = onDismiss,
        details = {
            DetailRow("Destination", "Freebox")
            DetailRow("Tracker", download.tracker)
            DetailRow(
                "État",
                when {
                    task == null -> "Synchronisation"
                    done -> "Terminé"
                    error -> "Erreur"
                    else -> statusLabel(task.status)
                },
            )
            if (task != null) {
                DetailRow("Taille", "${formatBytes(task.rxBytes)} / ${formatBytes(task.totalBytes)}")
                if (!done && task.rxRate > 0) {
                    DetailRow("Débit", formatMbps(task.rxRate))
                    DetailRow("Restant", formatEta(task.totalBytes - task.rxBytes, task.rxRate))
                }
            }
            DetailRow("Dossier", download.folder)
            if (download.seeders > 0) DetailRow("Sources", "${download.seeders}")
            task?.error?.let { DetailRow("Erreur", it) }
        },
        actions = {
            Button(
                onClick = onPlay,
                enabled = done && !playing && !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(50),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text("Lire", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onPlayVlc, enabled = done && !playing && !busy) {
                Icon(
                    Icons.Rounded.PlayCircleOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Lire avec VLC", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(onClick = onShowDetails, enabled = !busy) {
                Icon(
                    Icons.Rounded.Public,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("Pairs et trackers", style = MaterialTheme.typography.labelLarge)
            }
            if (!done) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(50),
                ) {
                    Icon(
                        Icons.Rounded.StopCircle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (error) "Retirer de la file" else "Annuler le téléchargement",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(Modifier.height(2.dp))
            TextButton(onClick = onDelete, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Supprimer du disque",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            TextButton(onClick = onHide, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(
                    Icons.Rounded.VisibilityOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Masquer de la bibliothèque",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/** Structure commune aux deux fiches : affiche, titre, details, puis actions en bas. */
@Composable
private fun DetailShell(
    info: TmdbInfo?,
    title: String,
    rawName: String,
    onDismiss: () -> Unit,
    details: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Row(verticalAlignment = Alignment.Top) {
                            LibraryPoster(
                                info = info,
                                modifier = Modifier
                                    .width(96.dp)
                                    .aspectRatio(2f / 3f),
                            )
                            Spacer(Modifier.size(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (info?.year?.isNotBlank() == true) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Pill(info.year, tint = MaterialTheme.colorScheme.primary)
                                        if (info.rating > 0.0) {
                                            Pill(
                                                "%.1f/10".format(java.util.Locale.FRANCE, info.rating),
                                                tint = MaterialTheme.colorScheme.tertiary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (info != null && info.displayOverview.isNotBlank()) {
                        item {
                            Text(
                                info.displayOverview,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (rawName.isNotBlank() && rawName != title) {
                        item {
                            Text(
                                rawName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            details()
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        actions()
                        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                            Text("Fermer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
