package com.s3arch.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.s3arch.app.data.KeyImport

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.s3arch.app.BuildConfig
import com.s3arch.app.data.ArchiveClient
import com.s3arch.app.data.ConfigExport
import com.s3arch.app.data.BottomBarStyle
import com.s3arch.app.data.MetadataSource
import com.s3arch.app.data.ThemeMode
import com.s3arch.app.data.MediaType
import com.s3arch.app.data.Tracker
import com.s3arch.app.data.TrackerSource
import com.s3arch.app.data.UpdateChannel
import com.s3arch.app.data.UpdateRepository
import com.s3arch.app.ui.FreeboxStatus
import com.s3arch.app.ui.S3archViewModel
import com.s3arch.app.ui.UiState
import com.s3arch.app.ui.components.AddTrackerDialog
import com.s3arch.app.ui.components.CustomTrackerRow
import com.s3arch.app.ui.components.FiltersSummaryText
import com.s3arch.app.ui.components.FreeboxRightsCard
import com.s3arch.app.ui.components.LogoMark
import com.s3arch.app.ui.components.PhoneSetupCard
import com.s3arch.app.ui.components.ScreenHeader
import com.s3arch.app.ui.components.SearchFiltersDialog
import com.s3arch.app.ui.components.SectionCard
import com.s3arch.app.ui.components.StatusDot
import com.s3arch.app.ui.components.ThemeChoiceRow
import com.s3arch.app.ui.components.TrackerKeyEditor
import com.s3arch.app.ui.components.VpnSettingsContent
import com.s3arch.app.ui.components.openFreeboxOs
import com.s3arch.app.ui.theme.AccentPalette
import com.s3arch.app.ui.theme.AccentPalettes
import com.s3arch.app.util.AppLog
import com.s3arch.app.util.formatBytes
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: UiState,
    vm: S3archViewModel,
    /** Page demandee depuis une autre page (recherche → « Ajouter plus de trackers »). */
    requestedPage: String? = null,
) {
    var c411Key by rememberSaveable { mutableStateOf(state.settings.c411Key) }
    var c411Url by rememberSaveable { mutableStateOf(state.settings.c411Url) }
    var tr4kerKey by rememberSaveable { mutableStateOf(state.settings.tr4kerKey) }
    var tr4kerUrl by rememberSaveable { mutableStateOf(state.settings.tr4kerUrl) }
    var v3xKey by rememberSaveable { mutableStateOf(state.settings.v3xKey) }
    var v3xUrl by rememberSaveable { mutableStateOf(state.settings.v3xUrl) }
    var astraKey by rememberSaveable { mutableStateOf(state.settings.astraTorrentKey) }
    var astraUrl by rememberSaveable { mutableStateOf(state.settings.astraTorrentUrl) }
    var yggKey by rememberSaveable { mutableStateOf(state.settings.yggRebornKey) }
    var yggUrl by rememberSaveable { mutableStateOf(state.settings.yggRebornUrl) }
    var zxxKey by rememberSaveable { mutableStateOf(state.settings.zxxClubKey) }
    var zxxUrl by rememberSaveable { mutableStateOf(state.settings.zxxClubUrl) }
    var host by rememberSaveable { mutableStateOf(state.settings.freeboxHost) }
    var folder by rememberSaveable { mutableStateOf(state.settings.freeboxDownloadDir) }
    var showAddTracker by remember { mutableStateOf(false) }
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    // La configuration Freebox n'apparait qu'a la demande explicite.
    var showFreeboxSetup by rememberSaveable { mutableStateOf(false) }
    // Page affichee : « general » par defaut, comme demande.
    var page by rememberSaveable { mutableStateOf("general") }
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    var tmdbKey by rememberSaveable { mutableStateOf(state.settings.tmdbKey) }
    var rawgKey by rememberSaveable { mutableStateOf(state.settings.rawgKey) }
    var openSubtitlesKey by rememberSaveable { mutableStateOf(state.settings.openSubtitlesKey) }
    var subtitleLanguages by rememberSaveable { mutableStateOf(state.settings.subtitleLanguages) }
    // Verrouillage de l'application : dialogue de definition, puis confirmation de retrait.
    var pinDialogOpen by remember { mutableStateOf(false) }
    var removeLockOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(requestedPage) {
        if (requestedPage != null) {
            page = requestedPage
            settingsQuery = ""
        }
    }

    fun keyOf(tracker: Tracker): String = when (tracker) {
        Tracker.C411 -> c411Key
        Tracker.TR4KER -> tr4kerKey
        Tracker.V3X -> v3xKey
        Tracker.ASTRATORRENT -> astraKey
        Tracker.YGG_REBORN -> yggKey
        Tracker.ZXX_CLUB -> zxxKey
    }

    fun urlOf(tracker: Tracker): String = when (tracker) {
        Tracker.C411 -> c411Url
        Tracker.TR4KER -> tr4kerUrl
        Tracker.V3X -> v3xUrl
        Tracker.ASTRATORRENT -> astraUrl
        Tracker.YGG_REBORN -> yggUrl
        Tracker.ZXX_CLUB -> zxxUrl
    }

    fun setKey(tracker: Tracker, value: String) {
        when (tracker) {
            Tracker.C411 -> c411Key = value
            Tracker.TR4KER -> tr4kerKey = value
            Tracker.V3X -> v3xKey = value
            Tracker.ASTRATORRENT -> astraKey = value
            Tracker.YGG_REBORN -> yggKey = value
            Tracker.ZXX_CLUB -> zxxKey = value
        }
    }

    fun setUrl(tracker: Tracker, value: String) {
        when (tracker) {
            Tracker.C411 -> c411Url = value
            Tracker.TR4KER -> tr4kerUrl = value
            Tracker.V3X -> v3xUrl = value
            Tracker.ASTRATORRENT -> astraUrl = value
            Tracker.YGG_REBORN -> yggUrl = value
            Tracker.ZXX_CLUB -> zxxUrl = value
        }
    }

    if (showAddTracker) {
        AddTrackerDialog(
            onDismiss = { showAddTracker = false },
            onConfirm = { label, url, key ->
                vm.addCustomTracker(label, url, key)
                showAddTracker = false
            },
        )
    }

    if (filtersOpen) {
        SearchFiltersDialog(
            filters = state.settings.filters,
            onDismiss = { filtersOpen = false },
            onApply = { filters ->
                vm.saveFilters(filters)
                filtersOpen = false
            },
        )
    }

    // Verrouillage : les dialogues vivent hors de la liste, comme les autres.
    if (pinDialogOpen) {
        PinDialog(
            onDismiss = { pinDialogOpen = false },
            onConfirm = { code ->
                vm.setAppLock(code)
                pinDialogOpen = false
            },
        )
    }

    if (removeLockOpen) {
        AlertDialog(
            onDismissRequest = { removeLockOpen = false },
            title = { Text("Retirer le verrouillage ?") },
            text = { Text("L'application s'ouvrira de nouveau sans code.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.removeAppLock()
                        removeLockOpen = false
                    },
                ) { Text("Retirer") }
            },
            dismissButton = {
                TextButton(onClick = { removeLockOpen = false }) { Text("Annuler") }
            },
        )
    }

    // Export / import de toute la configuration dans un fichier JSON.
    val exporterConfig = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            val payload = vm.exportConfig()
            val written = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(payload.toByteArray(Charsets.UTF_8))
                } ?: error("flux indisponible")
            }
            if (written.isSuccess) vm.message("Configuration exportée") else vm.message("Export impossible")
        }
    }
    val importerConfig = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                vm.message("Fichier illisible")
            } else {
                val config = ConfigExport.decode(text)
                if (config == null) {
                    vm.message("Fichier de configuration illisible")
                } else {
                    // Les champs affiches reprennent les valeurs importees sans redemarrage.
                    c411Key = config.trackerKeys[Tracker.C411.id].orEmpty()
                    tr4kerKey = config.trackerKeys[Tracker.TR4KER.id].orEmpty()
                    v3xKey = config.trackerKeys[Tracker.V3X.id].orEmpty()
                    astraKey = config.trackerKeys[Tracker.ASTRATORRENT.id].orEmpty()
                    yggKey = config.trackerKeys[Tracker.YGG_REBORN.id].orEmpty()
                    zxxKey = config.trackerKeys[Tracker.ZXX_CLUB.id].orEmpty()
                    tmdbKey = config.tmdbKey
                    vm.importConfig(text)
                }
            }
        }
    }

    /**
     * Un reglage reste affiche si le filtre est vide, s'il est contenu dans ses libelles,
     * ou si tous les mots saisis y figurent (recherche « couleur accent » par exemple).
     */
    fun show(haystack: String, tab: String = "general"): Boolean {
        val needle = settingsQuery.trim().lowercase()
        // Recherche vide : seuls les reglages de la page courante sont affiches.
        if (needle.isEmpty()) return page == tab
        if (haystack.contains(needle)) return true
        val words = needle.split(' ').filter { it.length >= 2 }
        return words.isNotEmpty() && words.all { haystack.contains(it) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(MaterialTheme.colorScheme.background),
        // Marge sous la barre d'etat : la recherche ne colle plus a l'heure et aux icones.
        contentPadding = PaddingValues(top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            OutlinedTextField(
                value = settingsQuery,
                onValueChange = { settingsQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text("Rechercher un réglage…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (settingsQuery.isNotEmpty()) {
                        IconButton(onClick = { settingsQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Effacer")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            )
        }

        item {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "general" to "Général",
                    "sources" to "Sources",
                    "theme" to "Thème",
                    "freebox" to "Freebox",
                    "phone" to "Téléphone",
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = page == id && settingsQuery.isBlank(),
                        onClick = {
                            page = id
                            settingsQuery = ""
                        },
                        label = { Text(label) },
                    )
                }
            }
        }

        if (show("réglages reglages parametres preferences", page)) {
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) {
                    Text("Réglages", style = MaterialTheme.typography.displaySmall)
                    Text(
                        when (page) {
                            "freebox" -> "Freebox : autorisation, dossier, VPN"
                            "phone" -> "Téléphone : dossier, batterie, partage"
                            "theme" -> "Thème : barre, couleur d'accent et fond"
                            "sources" -> "Sources : trackers et fiches (affiches, résumés)"
                            else -> "Clés API, filtres et configuration"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Acces direct aux trackers et aux sources de fiches, visible sur General sans
        // devoir utiliser la recherche de reglages.
        if (show("trackers sources archive metadonnees metadata api affiches resumes", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Trackers et sources",
                    subtitle = "Trackers interrogés et fiches affichées (affiches, résumés, notes).",
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { vm.toggleArchive() }
                            .padding(vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Archive.org", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Torrents publics, sans clé API",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.settings.archiveEnabled,
                            onCheckedChange = { vm.toggleArchive() },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            page = "sources"
                            settingsQuery = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text("Gérer les trackers et les sources")
                    }
                }
            }
        }

        // Telechargement direct sur l'appareil : dossier, batterie, notifications.
        if (show(
                "téléchargement téléphone telephone dossier stockage espace batterie notifications " +
                    "destination optimisation partage seed",
                "phone",
            )
        ) {
            item {
                PhoneSetupCard(
                    state = state,
                    vm = vm,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        // Stockage du telephone : espace libre, place prise par la bibliotheque.
        if (show(
                "stockage espace place libre téléphone telephone dossier fichier bibliotheque",
                "general",
            )
        ) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Stockage",
                    subtitle = "Place occupée par les fichiers téléchargés et espace restant sur ce téléphone.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Espace libre",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    formatBytes(state.phoneFreeBytes),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Bibliothèque",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    formatBytes(state.libraryBytes),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Text(
                            "Dossier : " + state.phoneStorageLabel.ifBlank { "Aucun dossier choisi" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.phoneStorageLabel.isBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            "${state.phoneDownloads.size} fichier(s) téléchargé(s) sur cet appareil",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { vm.refreshPhoneStorage() },
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Actualiser")
                        }
                    }
                }
            }
        }

        // Rien sur la Freebox tant qu'elle n'a pas ete ajoutee : un seul bouton.
        if (!state.settings.freeboxConfigured && !showFreeboxSetup &&
            show("freebox ajouter une freebox box connexion distante", "freebox")
        ) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Ajouter une Freebox",
                    subtitle = "Facultatif : la box télécharge et conserve les fichiers, même application fermée.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Sans Freebox, S3ARCH télécharge directement sur ce téléphone. En ajoutant " +
                                "une Freebox, vous pourrez envoyer chaque téléchargement sur son disque, " +
                                "et lire les fichiers depuis l'application.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { showFreeboxSetup = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(50),
                        ) { Text("Configurer ma Freebox") }
                    }
                }
            }
        }

        if (show("trackers torznab sources ajouter", "general")) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Trackers Torznab",
                subtitle = "S3ARCH ne fournit aucun tracker : vous ajoutez les vôtres.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "L'application n'embarque aucun tracker torrent prédéfini. Archive.org reste " +
                            "disponible sans clé. Pour les autres sources, ajoutez votre propre endpoint " +
                            "Torznab et sa clé.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val kept = state.settings.configuredTrackers
                    if (kept.isNotEmpty()) {
                        Text(
                            "Trackers déjà configurés sur cet appareil (conservés) :",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        kept.forEach { tracker ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tracker.label, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Clé enregistrée : le tracker reste utilisable",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = tracker.id in state.settings.enabledTrackers,
                                    onCheckedChange = { vm.toggleEnabledTracker(tracker.id) },
                                )
                            }
                        }
                    }
                    Text(
                        when {
                            state.settings.enabledSources().isNotEmpty() ->
                                "${state.settings.enabledSources().size} tracker(s) actif(s)."
                            state.settings.archiveEnabled ->
                                "Aucun tracker actif : seules les archives publiques sont interrogées."
                            else ->
                                "Aucun tracker actif : la recherche ne renverra aucun résultat."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { showAddTracker = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                    ) {
                        Text("Ajouter mon tracker Torznab")
                    }
                }
            }
        }
        }

        if (state.settings.enabledTrackers.isNotEmpty()) {
            if (show("clés api cles api c411 tr4ker v3x astratorrent ygg zxx club", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Clés API",
                    subtitle = "Uniquement pour les trackers actifs. Les clés restent sur cet appareil.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Tracker.entries
                            .filter { it.id in state.settings.enabledTrackers }
                            .forEach { tracker ->
                                TrackerKeyEditor(
                                    tracker = tracker,
                                    keyValue = keyOf(tracker),
                                    urlValue = urlOf(tracker),
                                    onKeyChange = { value -> setKey(tracker, value) },
                                    onUrlChange = { value -> setUrl(tracker, value) },
                                    onTest = {
                                        vm.testTracker(
                                            TrackerSource(
                                                tracker.id,
                                                tracker.label,
                                                urlOf(tracker),
                                                keyOf(tracker),
                                                tracker,
                                            ),
                                        )
                                    },
                                    testEnabled = !state.searching,
                                )
                            }
                        Button(
                            onClick = {
                                vm.saveApiKeys(
                                    mapOf(
                                        Tracker.C411 to c411Key,
                                        Tracker.TR4KER to tr4kerKey,
                                        Tracker.V3X to v3xKey,
                                        Tracker.ASTRATORRENT to astraKey,
                                        Tracker.YGG_REBORN to yggKey,
                                        Tracker.ZXX_CLUB to zxxKey,
                                    ),
                                    mapOf(
                                        Tracker.C411 to c411Url,
                                        Tracker.TR4KER to tr4kerUrl,
                                        Tracker.V3X to v3xUrl,
                                        Tracker.ASTRATORRENT to astraUrl,
                                        Tracker.YGG_REBORN to yggUrl,
                                        Tracker.ZXX_CLUB to zxxUrl,
                                    ),
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = RoundedCornerShape(50),
                        ) {
                            Text("Enregistrer les clés", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            }
        }

        if (show("importer des clés importer import fichier texte cles api txt", "general")) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Importer des clés",
                subtitle = "Un fichier texte évite de ressaisir chaque clé API.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Format attendu : une ligne par tracker, « NOM = clé ». Noms reconnus : " +
                            "C411, TR4KER, V3X, ASTRATORRENT, YGG_REBORN, ZXX_CLUB. " +
                            "Le séparateur « : » fonctionne aussi et les lignes commençant par " +
                            "« # » sont ignorées.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "V3X = ma-cle\nC411 = ma-cle\nYGG_REBORN = ma-passkey",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            ),
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    val importer = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument(),
                    ) { uri ->
                        if (uri != null) {
                            val text = runCatching {
                                context.contentResolver.openInputStream(uri)
                                    ?.bufferedReader()
                                    ?.use { it.readText() }
                            }.getOrNull()
                            val parsed = runCatching { KeyImport.parse(text.orEmpty()) }
                                .getOrDefault(emptyList())
                            if (parsed.isEmpty()) {
                                vm.message("Aucune clé reconnue dans ce fichier")
                            } else {
                                parsed.forEach { entry -> setKey(entry.tracker, entry.key) }
                                vm.saveApiKeys(
                                    Tracker.entries.associateWith { keyOf(it) },
                                    Tracker.entries.associateWith { urlOf(it) },
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { importer.launch(arrayOf("text/plain", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                    ) {
                        Icon(
                            Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Choisir un fichier .txt")
                    }
                }
            }
        }
        }

        if (show("trackers tiers tracker tiers torznab personnalise endpoint", "general")) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Trackers tiers",
                subtitle = "Tout endpoint compatible Torznab. Compatibilité non garantie.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (state.settings.customTrackers.isEmpty()) {
                        Text(
                            "Aucun tracker tiers ajouté.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.settings.customTrackers.forEach { custom ->
                            CustomTrackerRow(
                                tracker = custom,
                                onTest = {
                                    vm.testTracker(
                                        TrackerSource(custom.id, custom.label, custom.url, custom.key),
                                    )
                                },
                                onRemove = { vm.removeCustomTracker(custom.id) },
                            )
                        }
                    }
                    TextButton(onClick = { showAddTracker = true }) {
                        Text(
                            "Ajouter un tracker Torznab tiers",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        )
                    }
                }
            }
        }
        }

        if (show("types de contenus types contenus films series musique ebooks applications jeux xxx autres filtre", "general")) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Types de contenus",
                subtitle = "Filtrage facultatif : seuls les types cochés apparaissent dans la recherche.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MediaType.entries.forEach { type ->
                            FilterChip(
                                selected = type.id in state.settings.enabledTypes,
                                onClick = { vm.toggleType(type) },
                                label = { Text(type.label) },
                            )
                        }
                    }
                    Text(
                        if (state.settings.enabledTypes.isEmpty()) {
                            "Aucun filtre : tous les types sont affichés."
                        } else {
                            "Filtre actif : ${state.settings.enabledTypes.size} type(s) affiché(s)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.settings.enabledTypes.isNotEmpty()) {
                        TextButton(onClick = { vm.clearTypeFilter() }) {
                            Text("Désactiver le filtre")
                        }
                    }
                }
            }
        }
        }

        if (show("résultats resultats seeder torrents filtre masquer filtres avances langue qualite audio taille annee", "general")) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Résultats",
                subtitle = "Filtres appliqués à la liste de recherche.",
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { vm.setHideZeroSeeders(!state.settings.hideZeroSeeders) }
                        .padding(vertical = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Masquer les torrents à 0 seeder", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (state.settings.hideZeroSeeders) {
                                "Les résultats sans source sont masqués ; le nombre caché est indiqué sous la barre de recherche."
                            } else {
                                "Tous les résultats sont affichés, même sans source."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Switch(
                        checked = state.settings.hideZeroSeeders,
                        onCheckedChange = { vm.setHideZeroSeeders(it) },
                    )
                }
            }
        }
        }

        if ((state.settings.freeboxConfigured || showFreeboxSetup) &&
            show("freebox freebox adresse dossier telechargement session autoriser connecter", "freebox")
        ) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Freebox",
                subtitle = "API officielle Freebox OS, dossier de destination et session.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Adresse de la Freebox") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text("Dossier de téléchargement") },
                        singleLine = true,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val color = when (state.setup.status) {
                            FreeboxStatus.Connected -> MaterialTheme.colorScheme.primary
                            FreeboxStatus.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        StatusDot(color = color)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = when {
                                state.setup.detail.isNotBlank() -> state.setup.detail
                                state.settings.freeboxConfigured -> "Freebox autorisée (session à rouvrir si besoin)"
                                else -> "Freebox non connectée"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.setup.status == FreeboxStatus.Error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { vm.reconnectFreebox() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                        ) { Text("Session") }
                        Button(
                            onClick = {
                                vm.saveDownloadFolder(folder)
                                vm.connectFreebox(host, folder)
                            },
                            modifier = Modifier.weight(1.4f),
                            shape = RoundedCornerShape(50),
                        ) { Text("Réautoriser") }
                    }
                    Text(
                        "La réautorisation demande d'appuyer sur la flèche → de la Freebox pour confirmer S3ARCH.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!state.settings.freeboxConfigured) {
                        TextButton(onClick = { showFreeboxSetup = false }) {
                            Text("Masquer la configuration Freebox")
                        }
                    }
                }
            }
        }
        }

        if ((state.settings.freeboxConfigured || showFreeboxSetup) && state.needsSettingsRight) {
            if (show("droits freebox autorisation settings parametres", "freebox")) {
            item {
                FreeboxRightsCard(
                    state = state,
                    onOpenBox = { openFreeboxOs(context, state.settings.freeboxHost) },
                    onRetry = { vm.retryAfterFreeboxRights(context) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            }
        }

        // Parcours du disque de la box : facultatif, un bouton apparait dans la bibliotheque.
        if (state.settings.freeboxConfigured &&
            show("parcourir dossiers freebox disque fichiers explorateur bibliotheque", "freebox")
        ) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Parcourir le disque",
                    subtitle = "Facultatif : lire un fichier déjà présent sur la Freebox.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    vm.setFreeboxBrowseEnabled(!state.settings.freeboxBrowseEnabled)
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Parcourir les dossiers de la Freebox",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "Sans retélécharger un fichier déjà présent sur le disque",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.freeboxBrowseEnabled,
                                onCheckedChange = { vm.setFreeboxBrowseEnabled(it) },
                            )
                        }
                        Text(
                            "Facultatif : ajoute un bouton de parcours dans la bibliothèque.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if ((state.settings.freeboxConfigured || showFreeboxSetup) &&
            show("accès hors du réseau local vpn wireguard hors reseau local distance tunnel", "freebox")
        ) {
        item {
            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Accès hors du réseau local",
                subtitle = "VPN WireGuard créé automatiquement sur votre Freebox.",
            ) {
                VpnSettingsContent(
                    state = state,
                    onEnable = { vm.enableVpn(context) },
                    onDisable = { vm.disableVpn(context) },
                )
            }
        }
        }

        // Choix des trackers et des sources de metadonnees (affiches et resumes).
        if (show(
                "trackers sources données metadonnees metadata api archive tvmaze itunes rawg tmdb " +
                    "sous-titres sous titres opensubtitles subtitle langues " +
                    "affiches resumes cles ajouter",
                "sources",
            )
        ) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Trackers",
                    subtitle = "Décochez un tracker pour le retirer de la recherche. Les clés se règlent dans Général.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.settings.sources().forEach { source ->
                            val usable = source.isConfigured
                            val active = usable && source.id in state.settings.enabledTrackers
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(enabled = usable) { vm.toggleTracker(source) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        StatusDot(
                                            color = when (state.sourceHealth[source.id]) {
                                                true -> MaterialTheme.colorScheme.primary
                                                false -> MaterialTheme.colorScheme.error
                                                null -> MaterialTheme.colorScheme.outline
                                            },
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Text(source.label, style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        buildString {
                                            if (usable) {
                                                append("Clé enregistrée")
                                            } else {
                                                append("Aucune clé : à ajouter dans Général")
                                            }
                                            append(" · ")
                                            append(
                                                when (state.sourceHealth[source.id]) {
                                                    true -> "répond"
                                                    false -> "ne répond pas"
                                                    null -> "non testée"
                                                },
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = active,
                                    onCheckedChange = { vm.toggleTracker(source) },
                                    enabled = usable,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { vm.toggleArchive() }
                                .padding(vertical = 6.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StatusDot(
                                        color = when (state.sourceHealth[ArchiveClient.ARCHIVE_ID]) {
                                            true -> MaterialTheme.colorScheme.primary
                                            false -> MaterialTheme.colorScheme.error
                                            null -> MaterialTheme.colorScheme.outline
                                        },
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    Text("Archive.org", style = MaterialTheme.typography.titleMedium)
                                }
                                Text(
                                    "Torrents publics d'archive.org, sans clé API",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.archiveEnabled,
                                onCheckedChange = { vm.toggleArchive() },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        OutlinedButton(
                            onClick = { vm.pingSourcesNow() },
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Retester tous les trackers")
                        }
                        Text(
                            "Un tracker qui ne répond pas est ignoré pendant la recherche, au lieu d'être attendu.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Sources des données",
                    subtitle = "Affiches, résumés et notes. 50 fiches demandées à la fois, la suite au défilement.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetadataSource.entries.forEach { source ->
                            val keyReady = when (source) {
                                MetadataSource.TMDB -> state.settings.tmdbKey.isNotBlank()
                                MetadataSource.RAWG -> state.settings.rawgKey.isNotBlank()
                                else -> true
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(source.label, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (!source.requiresKey || keyReady) {
                                            source.description
                                        } else {
                                            "${source.description} — clé requise"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = source.id in state.settings.enabledMetadata && keyReady,
                                    onCheckedChange = { vm.toggleMetadata(source) },
                                    enabled = keyReady,
                                )
                            }
                        }

                        OutlinedTextField(
                            value = rawgKey,
                            onValueChange = { rawgKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Clé API RAWG.io") },
                            placeholder = { Text("Jeux vidéo : jaquettes et notes") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                        )
                        Button(
                            onClick = { vm.setRawgKey(rawgKey) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(50),
                        ) { Text("Enregistrer la clé RAWG.io") }

                        OutlinedTextField(
                            value = tmdbKey,
                            onValueChange = { tmdbKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Clé API TMDB") },
                            placeholder = { Text("Films et séries : affiches et résumés") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                        )
                        Button(
                            onClick = { vm.setTmdbKey(tmdbKey) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(50),
                        ) { Text("Enregistrer la clé TMDB") }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                        Text(
                            "Sous-titres",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Le lecteur propose déjà les sous-titres livrés avec le fichier et " +
                                "ceux présents dans le dossier. Une clé OpenSubtitles ajoute la " +
                                "recherche en ligne (gratuite sur opensubtitles.com).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = openSubtitlesKey,
                            onValueChange = { openSubtitlesKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Clé API OpenSubtitles") },
                            placeholder = { Text("Facultative : recherche de sous-titres") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                        )
                        OutlinedTextField(
                            value = subtitleLanguages,
                            onValueChange = { subtitleLanguages = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Langues des sous-titres") },
                            placeholder = { Text("fr,en") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                        )
                        Button(
                            onClick = {
                                vm.setOpenSubtitlesKey(openSubtitlesKey)
                                vm.setSubtitleLanguages(subtitleLanguages)
                                vm.message("Paramètres de sous-titres enregistrés")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(50),
                        ) { Text("Enregistrer les sous-titres") }
                    }
                }
            }
        }

        if (show(
                "apparence couleurs dynamiques material you accent palette theme thème fond sombre clair " +
                    "amoled noir barre navigation pastille flottante classique",
                "theme",
            )
        ) {
        item {
            val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val dynamicActive = dynamicSupported && state.settings.dynamicColor

            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Apparence",
                subtitle = if (dynamicActive) {
                    "Les couleurs suivent votre fond d'écran."
                } else {
                    "Choisissez la couleur d'accent de l'application."
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ThemeChoiceRow(
                        title = "Barre de navigation",
                        options = BottomBarStyle.entries.map { it.id to it.label },
                        selectedId = state.settings.bottomBarStyle.id,
                        onSelect = { vm.setBottomBarStyle(BottomBarStyle.fromId(it)) },
                    )
                    ThemeChoiceRow(
                        title = "Fond",
                        options = ThemeMode.entries.map { it.id to it.label },
                        selectedId = state.settings.themeMode.id,
                        onSelect = { vm.setThemeMode(ThemeMode.fromId(it)) },
                    )
                    // Toute la ligne réagit au clic : un appui sur le libellé ou l'icône
                    // bascule le mode, au lieu de viser l'interrupteur seul.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(enabled = dynamicSupported) {
                                vm.setDynamicColor(!state.settings.dynamicColor)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Couleurs dynamiques", style = MaterialTheme.typography.titleMedium)
                            Text(
                                when {
                                    !dynamicSupported -> "Nécessite Android 12 ou plus"
                                    state.settings.dynamicColor -> "Palette Material You de l'appareil"
                                    else -> "Palette d'accent personnalisée"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = dynamicActive,
                            onCheckedChange = { vm.setDynamicColor(it) },
                            enabled = dynamicSupported,
                        )
                    }

                    if (!dynamicActive) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Couleur d'accent",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AccentPalettes.forEach { palette ->
                                    AccentSwatch(
                                        palette = palette,
                                        selected = state.settings.accentColor == palette.id,
                                        onClick = { vm.setAccentColor(palette.id) },
                                    )
                                }
                            }
                            Text(
                                "La palette s'applique immédiatement à toute l'application.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        }

        if (show("journaux journaux logs journal copier effacer diagnostic rapport envoyer partage", "general")) {
        item {
            val logs by AppLog.entries.collectAsState()
            val clipboard = LocalClipboardManager.current
            val logScroll = rememberScrollState()
            LaunchedEffect(logs.size) {
                if (logs.isNotEmpty()) logScroll.animateScrollTo(logScroll.maxValue)
            }

            SectionCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                title = "Journaux",
                subtitle = "Dernières opérations trackers et Freebox. Clés API, passkeys et jetons sont masqués.",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 280.dp)
                                .verticalScroll(logScroll)
                                .padding(12.dp),
                        ) {
                            if (logs.isEmpty()) {
                                Text(
                                    "Aucun evenement pour l'instant. Lancez une recherche ou un telechargement.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Text(
                                    text = logs.takeLast(200).joinToString("\n") { it.format() },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Text(
                        "Journal de la session en cours (${logs.size}/500 entrees). " +
                            "Copiez-le pour diagnostiquer un refus de la Freebox ou d'un tracker.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(AppLog.asText())) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            enabled = logs.isNotEmpty(),
                        ) { Text("Copier") }
                        OutlinedButton(
                            onClick = { AppLog.clear() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            enabled = logs.isNotEmpty(),
                        ) { Text("Effacer") }
                    }
                    OutlinedButton(
                        onClick = { vm.shareLogs(context) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                    ) {
                        Icon(
                            Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Envoyer le journal")
                    }
                    Text(
                        "Ouvre le partage Android avec le journal et la configuration, sans les clés API.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }

        if (show("filtres avances filtres langue qualite audio taille annee seeders", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Filtres avancés",
                    subtitle = "Langue, qualité, audio, taille, année et sources : appliqués aux résultats.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FiltersSummaryText(state.settings.filters)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { filtersOpen = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(
                                    Icons.Rounded.FilterList,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("Configurer")
                            }
                            if (state.settings.filters.isActive) {
                                OutlinedButton(
                                    onClick = { vm.resetFilters() },
                                    shape = RoundedCornerShape(50),
                                ) { Text("Tout effacer") }
                            }
                        }
                        Text(
                            "Les mêmes filtres sont accessibles pendant la recherche, sans revenir ici.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (show("tmdb affiches images descriptions fiches films cle tmdb", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "TMDB (facultatif)",
                    subtitle = "Affiches et résumés des films dans la recherche.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = tmdbKey,
                            onValueChange = { tmdbKey = it },
                            label = { Text("Clé API TMDB") },
                            singleLine = true,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { vm.setTmdbKey(tmdbKey) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                            ) { Text("Enregistrer") }
                            OutlinedButton(
                                onClick = {
                                    tmdbKey = ""
                                    vm.setTmdbKey("")
                                },
                                shape = RoundedCornerShape(50),
                            ) { Text("Retirer") }
                        }
                        Text(
                            "Sans clé, tout fonctionne : les fiches affichent simplement un logo neutre. " +
                                "Avec une clé, 20 affiches sont demandées à la fois au fil du défilement. " +
                                "Clé gratuite sur themoviedb.org → Paramètres du compte → API.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (show("sauvegarde configuration export import json fichier s3arch_config", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Sauvegarde de la configuration",
                    subtitle = "Un fichier JSON avec vos clés API et tous vos réglages.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "L'export produit « S3ARCH_config.JSON » : clés API des trackers, trackers tiers, " +
                                "filtres, apparence et configuration Freebox. Conservez-le hors de portée : " +
                                "il contient vos clés.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { exporterConfig.launch("S3ARCH_config.JSON") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(
                                    Icons.Rounded.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("Exporter")
                            }
                            OutlinedButton(
                                onClick = {
                                    importerConfig.launch(arrayOf("application/json", "text/plain", "*/*"))
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(50),
                            ) { Text("Importer") }
                        }
                        Text(
                            "L'import remplace les réglages présents dans le fichier et ne supprime jamais un " +
                                "jeton Freebox ou une autorisation absents du fichier.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Canal de mise a jour : stable seulement, ou beta comprise.
        if (show("mises à jour mises a jour mise a jour update canal stable beta version", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Mises à jour",
                    subtitle = "S3ARCH vérifie les releases GitHub au lancement.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ThemeChoiceRow(
                            title = "Canal",
                            options = UpdateChannel.entries.map { it.id to it.label },
                            selectedId = state.settings.updateChannel.id,
                            onSelect = { vm.setUpdateChannel(UpdateChannel.fromId(it)) },
                        )
                        Text(
                            "Beta : versions de test publiées avant la stable.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = { vm.checkForUpdates() },
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("Vérifier maintenant")
                        }
                        val available = state.update
                        if (available != null) {
                            Text(
                                "Version ${available.version} disponible.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // Verrouillage facultatif de l'application.
        if (show("sécurité securite verrouillage code protection application confidentiel", "general")) {
            item {
                SectionCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    title = "Sécurité",
                    subtitle = "Facultatif : demander un code à l'ouverture de l'application.",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.size(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Verrouillage de l'application",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    if (state.settings.appLockPin.isBlank()) {
                                        "Aucun code : l'application s'ouvre directement."
                                    } else {
                                        "Verrouillage actif : un code est demandé au démarrage."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (state.settings.appLockPin.isBlank()) {
                            Button(
                                onClick = { pinDialogOpen = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                            ) { Text("Définir un code") }
                        } else {
                            OutlinedButton(
                                onClick = { removeLockOpen = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(50),
                            ) { Text("Retirer le code") }
                        }
                        Text(
                            "Le code est enregistré sous forme d'empreinte, jamais en clair.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (show("a propos about version github logo application avertissement", "general")) {
        item {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        RoundedCornerShape(30.dp),
                    ),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        "S3ARCH",
                        style = MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                    )
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LogoMark(104)

                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Application utilisant les APIs officielles ou non officielles de " +
                                "différents trackers, ainsi que l'API Freebox OS pour lancer " +
                                "directement les téléchargements.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp),
                        )
                    }

                    OutlinedButton(
                        onClick = { openPage(context, UpdateRepository.GITHUB_URL) },
                        shape = RoundedCornerShape(50),
                    ) {
                        Icon(
                            Icons.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "github.com/${UpdateRepository.REPO}",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    Text(
                        "Cette application est un outil de téléchargement de fichiers pair-à-pair. " +
                            "Elle n'incite ni ne cautionne le piratage. Vous êtes seul responsable de " +
                            "l'usage que vous en faites et du contenu que vous téléchargez ou partagez. " +
                            "Il vous appartient de vérifier que vous détenez les droits nécessaires sur " +
                            "les œuvres concernées et que votre utilisation respecte la législation en " +
                            "vigueur dans votre pays.",
                        style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        }
    }
}

/** Dialogue de definition du code de verrouillage : 4 chiffres minimum, saisis deux fois. */
@Composable
private fun PinDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    fun digitsOnly(value: String) = value.filter { it.isDigit() }.take(8)
    val valid = code.length >= 4 && code == confirmation

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Code de verrouillage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = digitsOnly(it) },
                    label = { Text("Code (4 chiffres minimum)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmation,
                    onValueChange = { confirmation = digitsOnly(it) },
                    label = { Text("Confirmer le code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirmation.isNotEmpty() && !valid) {
                    Text(
                        "Le code doit contenir au moins 4 chiffres et être identique dans les deux champs.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(code) }, enabled = valid) { Text("Enregistrer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        },
    )
}

/** Petit nuancier rond : un appui applique la palette. */
@Composable
private fun AccentSwatch(
    palette: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = palette.lightPrimary,
            border = if (selected) {
                BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface)
            } else {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            },
            modifier = Modifier.size(46.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Palette sélectionnée",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            palette.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Ouvre un lien externe sans faire planter l'application si aucun navigateur n'existe. */
private fun openPage(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { AppLog.warn("UI", "Ouverture du lien impossible : ${it.message}") }
}
