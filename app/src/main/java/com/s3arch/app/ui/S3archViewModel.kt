package com.s3arch.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.s3arch.app.BuildConfig
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.s3arch.app.data.AppSettings
import com.s3arch.app.data.ArchiveClient
import com.s3arch.app.data.BottomBarStyle
import com.s3arch.app.data.ConfigExport
import com.s3arch.app.data.Episode
import com.s3arch.app.data.PositionStore
import com.s3arch.app.data.FreeboxApi
import com.s3arch.app.data.FreeboxEntry
import com.s3arch.app.data.FreeboxException
import com.s3arch.app.data.GeoIp
import com.s3arch.app.data.KeyImport
import com.s3arch.app.data.LibrarySort
import com.s3arch.app.data.PlaybackKeepAlive
import com.s3arch.app.data.RawgClient
import com.s3arch.app.data.FreeboxTask
import com.s3arch.app.data.ItunesClient
import com.s3arch.app.data.MediaType
import com.s3arch.app.data.MetadataSource
import com.s3arch.app.data.MediaTitle
import com.s3arch.app.data.SearchFilters
import com.s3arch.app.data.SettingsRepository
import com.s3arch.app.data.SortMode
import com.s3arch.app.data.ThemeMode
import com.s3arch.app.data.TmdbClient
import com.s3arch.app.data.TmdbInfo
import com.s3arch.app.data.TvmazeClient
import com.s3arch.app.data.TorrentDetailsState
import com.s3arch.app.data.TorrentPeerInfo
import com.s3arch.app.data.TorrentResult
import com.s3arch.app.data.TorrentTrackerInfo
import com.s3arch.app.data.TorznabClient
import com.s3arch.app.data.redactTrackerUrl
import com.s3arch.app.data.Tracker
import com.s3arch.app.data.TrackerException
import com.s3arch.app.data.TrackerSource
import com.s3arch.app.data.TrackedDownload
import com.s3arch.app.data.withoutDuplicates
import com.s3arch.app.data.UpdateException
import com.s3arch.app.data.UpdateRepository
import com.s3arch.app.data.VlcProxyServer
import com.s3arch.app.data.freeboxPath
import com.s3arch.app.data.playableMedia
import com.s3arch.app.data.vpn.VpnTunnel
import com.s3arch.app.data.TARGET_FREEBOX
import com.s3arch.app.data.TARGET_PHONE
import com.s3arch.app.torrent.PhoneDownload
import com.s3arch.app.torrent.PhoneDownloadsService
import com.s3arch.app.torrent.PhoneEngine
import com.s3arch.app.torrent.PhoneSource
import com.s3arch.app.torrent.PhoneStorageFactory
import com.s3arch.app.torrent.TorrentMeta
import com.s3arch.app.torrent.TorrentRuntime
import com.s3arch.app.torrent.parseSourceLines
import com.s3arch.app.torrent.phoneSourceOf
import com.s3arch.app.torrent.requiresSizeConfirmation
import com.s3arch.app.torrent.spaceProblem
import com.s3arch.app.util.ApkInstaller
import com.s3arch.app.util.AppLog
import com.s3arch.app.util.DownloadUrls
import com.s3arch.app.util.DownloadNotifier
import com.s3arch.app.ui.player.PlayerActivity
import com.s3arch.app.util.VlcLauncher
import com.s3arch.app.util.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

enum class FreeboxStatus { Idle, Connecting, WaitingApproval, Connected, Error }

data class SetupState(
    val status: FreeboxStatus = FreeboxStatus.Idle,
    val detail: String = "",
)

/** Une demande de telechargement avant qu'une destination soit choisie. */
data class DownloadRequest(
    val title: String,
    val magnet: String? = null,
    val url: String? = null,
    val sizeBytes: Long = 0L,
    val tracker: String = "",
)

data class UiState(
    val loaded: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val query: String = "",
    val searching: Boolean = false,
    /** Nombre de trackers ayant repondu, rapporte au total interroge (barre de chargement). */
    val searchProgress: Float = 0f,
    val searchTotal: Int = 0,
    val searched: Boolean = false,
    val results: List<TorrentResult> = emptyList(),
    val trackerErrors: Map<String, String> = emptyMap(),
    val pendingDownloads: Set<String> = emptySet(),
    val tracked: List<TrackedDownload> = emptyList(),
    val tasks: Map<String, FreeboxTask> = emptyMap(),
    val freeboxError: String? = null,
    val playingId: String? = null,
    /** Transferts en cours d'annulation / suppression (boutons desactives). */
    val actionIds: Set<String> = emptySet(),
    val setup: SetupState = SetupState(),
    val message: String? = null,
    /** Autorisation Android du VPN a presenter (null si deja accordee). */
    val vpnConsentIntent: Intent? = null,
    val vpnBusy: Boolean = false,
    /** Tunnel actuellement monte (hors du reseau local). */
    val vpnActive: Boolean = false,
    /**
     * Droits accordes par la Freebox (null tant qu'aucune session n'a ete ouverte).
     * Le droit `settings` conditionne l'acces a `/vpn/`.
     */
    val freeboxRights: Set<String>? = null,
    /** Release GitHub plus recente que l'application installee. */
    val update: com.s3arch.app.data.AppUpdate? = null,
    /** Le detail de la mise a jour (changelog + bouton) est ouvert. */
    val updateDialogOpen: Boolean = false,
    val updateBusy: Boolean = false,
    val updateProgress: Float = 0f,
    /** Telechargements lances directement sur ce telephone. */
    val phoneDownloads: List<PhoneDownload> = emptyList(),
    /** Pairs connectes et trackers des torrents du telephone, mis a jour en direct. */
    val phoneRuntime: Map<String, TorrentRuntime> = emptyMap(),
    /** Panneau « Pairs et trackers » ouvert, ou null s'il est ferme. */
    val torrentDetails: TorrentDetailsState? = null,
    val phoneFreeBytes: Long = 0L,
    val phoneStorageLabel: String = "",
    /** Destination a choisir : telephone et Freebox sont tous deux configures. */
    val targetPrompt: DownloadRequest? = null,
    /** Confirmation demandee avant un telechargement de plus de 10 Go. */
    val sizeWarning: DownloadRequest? = null,
    /**
     * Trackers qui ont repondu au ping de demarrage (`true`) ou non (`false`).
     * Un tracker absent de la table n'a pas encore ete teste : il reste interroge.
     */
    val sourceHealth: Map<String, Boolean> = emptyMap(),
    /** Liens recus depuis une autre application, a confirmer dans la bibliotheque. */
    val sharedSources: String? = null,
    /** Onglet a ouvrir a la demande (notification, partage). */
    val requestedTab: Int? = null,
    /** Fiches TMDB deja recuperees, indexees par « tracker:id ». */
    val tmdb: Map<String, TmdbInfo> = emptyMap(),
    /** Fiches de la bibliotheque, indexees par titre normalise. */
    val libraryTmdb: Map<String, TmdbInfo> = emptyMap(),
) {
    /** Vrai quand la box a explicitement refuse le droit utile au VPN. */
    val needsSettingsRight: Boolean get() = freeboxRights?.contains("settings") == false

    /** Octets deja ecrits sur le telephone (bibliotheque locale). */
    val libraryBytes: Long get() = phoneDownloads.sumOf { it.doneBytes }
}

class S3archViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)
    private val torznab = TorznabClient()
    private val freebox = FreeboxApi()
    private val proxy = VlcProxyServer()
    private val updates = UpdateRepository(app)
    private val engine = PhoneEngine.get(app)
    private val tmdb = TmdbClient()
    private val tvmaze = TvmazeClient()
    /** Positions de lecture, pour reprendre un media la ou il a ete quitte. */
    val positions by lazy { PositionStore(app) }
    private val itunes = ItunesClient()
    private val rawg = RawgClient()
    private val archive = ArchiveClient()

    /** Resultats deja interroges sur TMDB : evite les requetes en double. */
    /** Fiches deja demandees, tous fournisseurs confondus (« tracker:id »). */
    private val metadataAsked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Horodatage de la derniere sauvegarde des telechargements telephone. */
    private var lastPhoneSave = 0L

    @Volatile private var updateChecked = false

    /** APK deja telecharge pour la mise a jour proposee. */
    @Volatile private var downloadedUpdate: File? = null

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile private var refreshing = false

    /** Horodatage du dernier ping des trackers. */
    @Volatile private var lastHealthProbe = 0L

    /** Ecoute du reseau, pour reprendre les transferts au retour du Wi-Fi. */
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        viewModelScope.launch {
            repo.settings.collect { settings ->
                _state.update { it.copy(settings = settings, loaded = true) }
                engine.setSeeding(settings.seedAfterDownload)
            }
        }
        viewModelScope.launch {
            repo.downloads.collect { list ->
                _state.update { it.copy(tracked = list) }
            }
        }
        // Le moteur telephone vit au niveau de l'application : il faut lui redonner
        // la liste sauvegardee et son dossier avant le premier affichage.
        viewModelScope.launch {
            // Le dossier doit etre installe **avant** la reprise : sinon la verification
            // des fichiers termines regarderait dans le dossier par defaut et les
            // signalerait a tort comme introuvables.
            val settings = repo.settings.first()
            engine.updateStorage(settings.phoneTreeUri.takeIf { it.isNotBlank() })
            engine.restore(repo.phoneDownloads.first())
            refreshPhoneStorage()
            // Une reprise en cours a besoin du service de premier plan, sinon Android
            // gelee le processus des que l'ecran se verrouille.
            if (engine.downloads.value.any { it.isActive }) PhoneDownloadsService.start(app)
            _state.update {
                it.copy(
                    phoneDownloads = engine.downloads.value,
                    phoneRuntime = engine.runtime.value,
                )
            }
            // Ping des trackers au demarrage : une source muette n'est plus attendue
            // pendant les recherches.
            probeSources(settings.enabledSources(), settings.archiveEnabled)
            watchNetwork()
        }
        viewModelScope.launch {
            engine.runtime.collect { runtime ->
                _state.update { it.copy(phoneRuntime = runtime) }
            }
        }
        viewModelScope.launch {
            engine.downloads.collect { items ->
                val before = _state.value.phoneDownloads
                _state.update { it.copy(phoneDownloads = items) }
                // Notification de fin, une seule fois par fichier : le bouton « Lire »
                // ouvre directement le fichier telecharge.
                items.forEach { item ->
                    val was = before.firstOrNull { it.id == item.id }
                    if (was != null && !was.isDone && item.isDone) {
                        DownloadNotifier.notifyDone(getApplication(), item)
                    }
                }
                // Une ecriture DataStore toutes les 800 ms userait la flash : on
                // sauvegarde a la fin des transferts et au maximum toutes les 4 s.
                val now = System.currentTimeMillis()
                if (items.none { it.isActive } || now - lastPhoneSave > 4_000) {
                    lastPhoneSave = now
                    repo.savePhoneDownloads(items)
                }
            }
        }
    }

    // ------------------------------------------------------------------ recherche

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
    }

    fun toggleTracker(source: TrackerSource) {
        val enabled = _state.value.settings.enabledTrackers
        val updated = if (source.id in enabled) enabled - source.id else enabled + source.id
        viewModelScope.launch { repo.setEnabledTrackers(updated) }
    }

    /** Active ou desactive un tracker integre depuis les reglages. */
    fun toggleEnabledTracker(id: String) {
        val enabled = _state.value.settings.enabledTrackers
        val updated = if (id in enabled) enabled - id else enabled + id
        viewModelScope.launch { repo.setEnabledTrackers(updated) }
    }

    fun addCustomTracker(label: String, url: String, key: String) {
        if (label.isBlank() || url.isBlank()) {
            message("Nom et URL Torznab obligatoires")
            return
        }
        viewModelScope.launch {
            repo.addCustomTracker(label, url, key)
            message("Tracker « $label » ajouté")
        }
    }

    fun removeCustomTracker(id: String) {
        viewModelScope.launch { repo.removeCustomTracker(id) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repo.setDynamicColor(enabled) }
    }

    fun setAccentColor(id: String) {
        viewModelScope.launch { repo.setAccentColor(id) }
    }

    /** Fond de l'application (systeme, clair, sombre, AMOLED). */
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repo.setThemeMode(mode) }
    }

    /** Barre du bas : pastille flottante ou barre classique. */
    fun setBottomBarStyle(style: BottomBarStyle) {
        viewModelScope.launch { repo.setBottomBarStyle(style) }
    }

    /** Cle rawg.io (jeux video). */
    fun setRawgKey(value: String) {
        viewModelScope.launch {
            repo.setRawgKey(value)
            message(if (value.isBlank()) "Clé RAWG.io retirée" else "Clé RAWG.io enregistrée")
        }
    }

    /** Active ou coupe une source de metadonnees. */
    fun toggleMetadata(source: MetadataSource) {
        viewModelScope.launch { repo.toggleMetadata(source) }
    }

    /** Active ou coupe le tracker Archive.org (sans cle API). */
    fun toggleArchive() {
        val enabled = !_state.value.settings.archiveEnabled
        viewModelScope.launch {
            repo.setArchiveEnabled(enabled)
            message(if (enabled) "Archive.org activé" else "Archive.org masqué")
        }
    }

    fun setEnabledTrackers(ids: Set<String>) {
        viewModelScope.launch { repo.setEnabledTrackers(ids) }
    }

    fun setSortMode(mode: SortMode) {
        viewModelScope.launch { repo.setSortMode(mode) }
    }

    /** Masque ou reaffiche les torrents sans seeder. */
    fun setHideZeroSeeders(hide: Boolean) {
        viewModelScope.launch { repo.setHideZeroSeeders(hide) }
    }

    /** Filtre facultatif par type de contenu ; un ensemble vide affiche tout. */
    fun toggleType(type: MediaType) {
        val current = _state.value.settings.enabledTypes
        val updated = if (type.id in current) current - type.id else current + type.id
        viewModelScope.launch { repo.setEnabledTypes(updated) }
    }

    fun clearTypeFilter() {
        viewModelScope.launch { repo.setEnabledTypes(emptySet()) }
    }

    // ------------------------------------------------------------------ filtres avances

    fun saveFilters(filters: SearchFilters) {
        viewModelScope.launch { repo.saveFilters(filters) }
    }

    fun resetFilters() {
        viewModelScope.launch { repo.saveFilters(SearchFilters()) }
    }

    /** Cle TMDB facultative : vide, aucune requete n'est envoyee. */
    fun setTmdbKey(value: String) {
        viewModelScope.launch { repo.setTmdbKey(value) }
    }

    // ------------------------------------------------------------------ configuration

    fun exportConfig(): String = ConfigExport.encode(
        settings = _state.value.settings,
        positions = runCatching { positions.all() }.getOrDefault(emptyMap()),
        tracked = _state.value.tracked,
    )

    /** Import d'un fichier `S3ARCH_config.json` : seules les sections presentes s'appliquent. */
    fun importConfig(text: String) {
        val config = ConfigExport.decode(text)
        if (config == null) {
            message("Fichier de configuration illisible")
            return
        }
        viewModelScope.launch {
            repo.applyConfig(config)
            // Positions de lecture et bibliotheque Freebox : meme fichier, memes regles.
            runCatching { positions.importAll(config.positions) }
            config.trackedDownloads.forEach { tracked -> repo.addDownload(tracked) }
            engine.setSeeding(_state.value.settings.seedAfterDownload)
            updateChecked = false
            checkForUpdates()
            message("Configuration importée")
        }
    }

    // ------------------------------------------------------------------ TMDB

    private fun tmdbKeyOf(result: TorrentResult): String = "${result.trackerId}:${result.id}"

    /** Fiche TMDB deja chargee pour ce resultat, s'il y en a une. */
    fun tmdbInfoFor(result: TorrentResult): TmdbInfo? = _state.value.tmdb[tmdbKeyOf(result)]

    /** Titre lisible d'un nom de fichier (`Super.Mario.Bros…` devient `Super Mario Bros`). */
    fun prettyTitle(raw: String): String = MediaTitle.normalize(raw)

    /**
     * Choisit la source la mieux adaptee au type de contenu et aux sources actives :
     * TMDB pour les films et series, TVMaze pour les emissions, RAWG pour les jeux,
     * iTunes en couverture generale. Renvoie `null` si aucune source ne repond.
     */
    private suspend fun metadataFor(title: String, type: MediaType, year: Int?): TmdbInfo? {
        val settings = _state.value.settings
        val enabled = settings.enabledMetadata
        val clean = MediaTitle.normalize(title).ifBlank { title.trim() }
        if (clean.isBlank()) return null
        val tmdbOn = MetadataSource.TMDB.id in enabled && settings.tmdbKey.isNotBlank()

        // Un episode a sa propre fiche : affiche et resume de l'episode valent mieux
        // que ceux de la serie (SxxEyy reconnu dans le nom du fichier).
        val episode = Episode.parse(clean)
        if (episode != null && MetadataSource.TVMAZE.id in enabled) {
            tvmaze.episode(episode.show, episode.season, episode.number)?.let { return it }
        }

        if (tmdbOn && (type == MediaType.MOVIE || type == MediaType.SERIES)) {
            tmdb.lookup(settings.tmdbKey, clean, year)?.let { return it.copy(provider = "TMDB") }
        }
        if (MetadataSource.TVMAZE.id in enabled && type == MediaType.SERIES) {
            tvmaze.lookup(clean)?.let { return it }
        }
        if (MetadataSource.RAWG.id in enabled && settings.rawgKey.isNotBlank() && type == MediaType.GAME) {
            rawg.lookup(settings.rawgKey, clean)?.let { return it }
        }
        // L'API iTunes ne reference plus les films et series : on ne l'interroge que
        // pour ce qu'elle couvre encore (musique, applications, livres, podcasts).
        if (MetadataSource.ITUNES.id in enabled &&
            type != MediaType.MOVIE && type != MediaType.SERIES
        ) {
            itunes.lookup(clean, type)?.let { return it }
        }
        // Dernier recours : TMDB couvre aussi les fiches sans categorie claire.
        if (tmdbOn && type != MediaType.GAME) {
            tmdb.lookup(settings.tmdbKey, clean, year)?.let { return it.copy(provider = "TMDB") }
        }
        return null
    }

    /**
     * Affiches de la bibliotheque : les telechargements gardent le nom brut du torrent,
     * on interroge donc les sources par titre normalise, 20 au maximum par appel.
     */
    fun requestLibraryTmdb(titles: List<String>) {
        val pending = titles
            .map { MediaTitle.normalize(it) }
            .filter { it.isNotBlank() && "lib:$it" !in metadataAsked }
            .distinct()
            .take(20)
        if (pending.isEmpty()) return
        pending.forEach { metadataAsked += "lib:$it" }
        viewModelScope.launch {
            pending.forEach { title ->
                try {
                    val type = if (Episode.parse(title) != null) MediaType.SERIES else MediaType.MOVIE
                    val info = metadataFor(title, type, MediaTitle.yearOf(title))
                    if (info != null) {
                        _state.update { it.copy(libraryTmdb = it.libraryTmdb + (title to info)) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("Métadonnées", "Affiche ignorée : ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    /**
     * Fiches des resultats visibles : **50 au maximum par appel**, et seulement pour les
     * types couverts par une source active. L'ecran elargit la fenetre de 50 resultats
     * des que le defilement depasse les 40 premiers.
     */
    fun requestMetadata(results: List<TorrentResult>) {
        val pending = results.filter { tmdbKeyOf(it) !in metadataAsked }.take(50)
        if (pending.isEmpty()) return
        pending.forEach { metadataAsked += tmdbKeyOf(it) }
        viewModelScope.launch {
            // Aucune erreur de fournisseur ne doit remonter : une affiche manquante
            // n'est pas une raison d'interrompre la liste de resultats.
            pending.forEach { result ->
                try {
                    val info = metadataFor(
                        result.title,
                        result.mediaType,
                        MediaTitle.yearOf(result.title),
                    )
                    if (info != null) {
                        _state.update { it.copy(tmdb = it.tmdb + (tmdbKeyOf(result) to info)) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("Métadonnées", "Fiche ignorée : ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    /**
     * Ping de chaque source active, en parallele.
     *
     * Le resultat sert a la recherche suivante : une source qui ne repond pas est
     * ecartee, au lieu d'etre attendue jusqu'au delai reseau.
     */
    private fun probeSources(sources: List<TrackerSource>, withArchive: Boolean) {
        if (sources.isEmpty() && !withArchive) return
        lastHealthProbe = System.currentTimeMillis()
        viewModelScope.launch {
            val outcomes = coroutineScope {
                val jobs = sources
                    .map { source -> async { source.id to torznab.probe(source) } }
                    .toMutableList()
                if (withArchive) {
                    jobs += async { ArchiveClient.ARCHIVE_ID to archive.probe() }
                }
                jobs.awaitAll()
            }
            val health = outcomes.toMap()
            _state.update { it.copy(sourceHealth = it.sourceHealth + health) }
            val down = outcomes.filter { !it.second }.map { it.first }
            if (down.isEmpty()) {
                AppLog.info("Tracker", "Toutes les sources répondent")
            } else {
                AppLog.warn("Tracker", "Sans réponse, ignorées : ${down.joinToString(", ")}")
            }
        }
    }

    /** Re-ping apres un retour au premier plan (au plus une fois par minute). */
    fun refreshSourceHealth() {
        if (System.currentTimeMillis() - lastHealthProbe < 60_000) return
        val settings = _state.value.settings
        if (!settings.onboardingDone) return
        probeSources(settings.enabledSources(), settings.archiveEnabled)
    }

    fun search(query: String = _state.value.query) {
        val term = query.trim()
        if (term.isBlank()) {
            message("Saisissez un titre à rechercher")
            return
        }
        val settings = _state.value.settings
        // Une source muette au demarrage n'est pas attendue : elle est ecartee.
        val health = _state.value.sourceHealth
        val configured = settings.enabledSources()
        val sources = configured.filter { health[it.id] != false }
        val skipped = configured.filter { health[it.id] == false }
        // Archive.org ne demande aucune cle : il participe des qu'il est actif.
        val useArchive = settings.archiveEnabled && health[ArchiveClient.ARCHIVE_ID] != false
        if (sources.isEmpty() && !useArchive) {
            message(
                if (skipped.isNotEmpty() || (settings.archiveEnabled && !useArchive)) {
                    "Aucun tracker ne répond : vérifiez le réseau, puis relancez la recherche"
                } else {
                    "Activez un tracker ou ajoutez une clé API dans les réglages"
                },
            )
            return
        }
        val totalSources = sources.size + if (useArchive) 1 else 0

        viewModelScope.launch {
            // Nouvelle recherche : les fiches precedentes ne correspondent plus.
            metadataAsked.clear()
            repo.pushSearchQuery(term)
            _state.update {
                it.copy(
                    searching = true,
                    query = term,
                    trackerErrors = emptyMap(),
                    searchProgress = 0f,
                    searchTotal = totalSources,
                    tmdb = emptyMap(),
                )
            }
            // Chaque tracker qui repond fait avancer la barre, meme s'il ne renvoie
            // aucun resultat : la progression reflete les flux réellement clotures.
            val finished = AtomicInteger(0)
            val outcomes = coroutineScope {
                val jobs = sources.map { source ->
                    async {
                        val outcome = runCatching { torznab.search(source, term) }
                        val done = finished.incrementAndGet()
                        _state.update { it.copy(searchProgress = done.toFloat() / totalSources) }
                        source to outcome
                    }
                }.toMutableList()
                if (useArchive) {
                    jobs += async {
                        val outcome = runCatching { archive.search(term, limit = 20) }
                        val done = finished.incrementAndGet()
                        _state.update { it.copy(searchProgress = done.toFloat() / totalSources) }
                        TrackerSource(
                            id = ArchiveClient.ARCHIVE_ID,
                            label = ArchiveClient.ARCHIVE_LABEL,
                            url = "https://archive.org",
                            apiKey = "public",
                        ) to outcome
                    }
                }
                jobs.awaitAll()
            }

            val deduped = outcomes.flatMap { (_, result) -> result.getOrDefault(emptyList()) }
                .withoutDuplicates()
            // Meilleure version par titre : le plus d'essaim, puis la plus grosse taille.
            val bestKeys = deduped
                .groupBy { MediaTitle.normalize(it.title).lowercase() }
                .values
                .mapNotNull { group ->
                    group.maxByOrNull { it.seeders * 1_000_000_000L + it.sizeBytes }
                        ?.let { "${it.trackerId}:${it.id}" }
                }
                .toSet()
            val results = deduped
                .map { it.copy(bestPick = "${it.trackerId}:${it.id}" in bestKeys) }
                .sortedWith(
                    compareBy(
                        { if (it.sizeBytes > 0) 0 else 1 },
                        { it.sizeBytes },
                        { it.title.lowercase() },
                    ),
                )
            val errors = outcomes.mapNotNull { (tracker, result) ->
                result.exceptionOrNull()?.let { tracker.label to (it.message ?: "Erreur inconnue") }
            }.toMap() + skipped.associate { source ->
                source.label to "Pas de réponse : ignoré pour cette recherche"
            }

            _state.update {
                it.copy(
                    searching = false,
                    searched = true,
                    results = results,
                    trackerErrors = errors,
                    message = if (results.isEmpty() && errors.isEmpty()) "Aucun résultat pour « $term »" else it.message,
                )
            }
        }
    }

    // ------------------------------------------------------------------ telechargement

    fun download(result: TorrentResult) {
        val targets = _state.value.settings.downloadTargets
        if (TARGET_PHONE in targets) {
            val request = DownloadRequest(
                title = result.title,
                magnet = result.magnet,
                url = result.downloadUrl,
                sizeBytes = result.sizeBytes,
                tracker = result.trackerLabel,
            )
            if (TARGET_FREEBOX in targets) {
                // Les deux destinations existent : on demande laquelle utiliser.
                _state.update { it.copy(targetPrompt = request) }
            } else {
                dispatchPhone(request)
            }
            return
        }
        downloadToFreebox(
            DownloadRequest(
                title = result.title,
                magnet = result.magnet,
                url = result.downloadUrl,
                sizeBytes = result.sizeBytes,
                tracker = result.trackerLabel,
            ),
        )
    }

    private fun downloadToFreebox(request: DownloadRequest) {
        downloadToFreeboxLegacy(
            TorrentResult(
                id = "manual-${System.currentTimeMillis()}",
                title = request.title,
                sizeBytes = request.sizeBytes,
                seeders = 0,
                leechers = 0,
                trackerId = "manual",
                trackerLabel = request.tracker.ifBlank { "Lien manuel" },
                downloadUrl = request.url.orEmpty(),
                magnet = request.magnet,
            ),
        )
    }

    private fun downloadToFreeboxLegacy(result: TorrentResult) {
        val key = "${result.trackerId}:${result.id}"
        if (key in _state.value.pendingDownloads) return
        _state.update { it.copy(pendingDownloads = it.pendingDownloads + key) }

        viewModelScope.launch {
            try {
                val settings = _state.value.settings
                val requested = settings.freeboxDownloadDir
                ensureFreebox(settings)
                val folder = try {
                    freebox.ensureFolder(requested)
                } catch (e: Exception) {
                    throw FreeboxException("Dossier « $requested » : ${e.message}")
                }
                if (folder.trimEnd('/') != requested.trim().trimEnd('/')) {
                    AppLog.warn("Download", "Dossier demandé indisponible, repli sur $folder")
                }

                // La box publie l'espace libre de la partition : on refuse avant
                // d'envoyer un torrent qui ne tiendrait pas.
                val freeSpace = runCatching { freebox.storageFreeBytes(folder) }.getOrNull()
                if (freeSpace != null) {
                    spaceProblem("sur la Freebox", result.sizeBytes, freeSpace)?.let {
                        message(it)
                        return@launch
                    }
                }

                AppLog.info("Download", "« ${result.title} » (${result.trackerLabel})")
                val taskId = launchDownload(result, folder)
                repo.addDownload(
                    TrackedDownload(
                        taskId = taskId,
                        title = result.title,
                        tracker = result.trackerLabel,
                        folder = folder,
                        addedAt = System.currentTimeMillis(),
                        sizeBytes = result.sizeBytes,
                        seeders = result.seeders,
                    ),
                )
                _state.update { it.copy(message = "Téléchargement lancé sur la Freebox") }
                refreshDownloads()
            } catch (e: Exception) {
                AppLog.error("Download", "Echec : ${e.message}")
                _state.update { it.copy(message = e.message ?: "Impossible de lancer le téléchargement") }
            } finally {
                _state.update { it.copy(pendingDownloads = it.pendingDownloads - key) }
            }
        }
    }

    /**
     * Lance une vraie tache BitTorrent sur la Freebox :
     *  1. le telephone recupere le .torrent et l'envoie en fichier (la box le transforme en torrent) ;
     *  2. sinon, le lien magnet (la box cree directement une tache `bt`).
     *
     * L'URL du .torrent (`?t=get&id=…` chez C411/TR4KER) n'est JAMAIS transmise a la box :
     * elle la traite comme un simple fichier et enregistre le .torrent dans le dossier sans
     * lancer le telechargement.
     */
    private suspend fun launchDownload(result: TorrentResult, folder: String): String {
        val torrentUrl = result.downloadUrl.takeIf { DownloadUrls.isHttp(it) }
        val magnet = result.magnet?.takeIf { DownloadUrls.isMagnet(it) }
        var lastError: Throwable? = null

        if (torrentUrl != null) {
            val outcome = runCatching {
                val torrent = torznab.fetchTorrent(torrentUrl)
                freebox.addTorrentFile(torrent, folder, torrentFileName(result.title))
            }
            outcome.getOrNull()?.let { return it }
            lastError = outcome.exceptionOrNull()
            AppLog.warn("Download", "Envoi du fichier .torrent impossible : ${lastError?.message}")
        }

        if (magnet != null) {
            val outcome = runCatching { freebox.addDownload(magnet, folder) }
            outcome.getOrNull()?.let { return it }
            lastError = outcome.exceptionOrNull() ?: lastError
            AppLog.warn("Download", "Ajout par magnet refuse : ${lastError?.message}")
        }

        throw lastError ?: FreeboxException(
            "Aucun moyen de lancer le torrent : fichier .torrent indisponible et pas de lien magnet",
        )
    }

    private fun torrentFileName(title: String): String {
        val base = title.replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_', '.')
            .take(60)
            .ifBlank { "s3arch" }
        return "$base.torrent"
    }

    fun refreshDownloads() {
        val tracked = _state.value.tracked
        if (tracked.isEmpty()) {
            if (_state.value.tasks.isNotEmpty()) _state.update { it.copy(tasks = emptyMap()) }
            return
        }
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            try {
                ensureFreebox()
                val all = freebox.listTasks().associateBy { it.id }
                _state.update {
                    it.copy(
                        tasks = tracked.mapNotNull { download -> all[download.taskId] }
                            .associateBy { task -> task.id },
                        freeboxError = null,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(freeboxError = e.message) }
            } finally {
                refreshing = false
            }
        }
    }

    /**
     * Annule un transfert : `DELETE /downloads/{id}` arrete la tache et la retire de la
     * file Freebox **sans** effacer ce qui a deja ete telecharge.
     */
    fun cancelDownload(download: TrackedDownload) {
        removeTask(download, eraseFiles = false, success = "Téléchargement annulé")
    }

    /** Supprime le transfert **et** les fichiers du disque de la Freebox (`/erase`). */
    fun deleteFromDisk(download: TrackedDownload) {
        removeTask(download, eraseFiles = true, success = "Fichiers supprimés du disque")
    }

    /**
     * Masque un transfert de la liste suivie par l'app.
     *
     * Aucun appel a la Freebox : la tache continue son cours et les fichiers restent
     * sur le disque. Seule l'entree locale disparait, ce qui permet de nettoyer la
     * liste sans rien perdre. Retrouvable dans Freebox Files, ou en relancant un
     * telechargement du meme contenu.
     */
    fun hideDownload(download: TrackedDownload) {
        val id = download.taskId
        _state.update {
            it.copy(
                tracked = it.tracked.filterNot { tracked -> tracked.taskId == id },
                tasks = it.tasks - id,
                message = "Transfert masqué — le fichier reste sur la Freebox",
            )
        }
        viewModelScope.launch {
            runCatching { repo.removeDownload(id) }
                .onFailure { AppLog.error("Download", "Masquage de $id impossible : ${it.message}") }
        }
    }

    private fun removeTask(download: TrackedDownload, eraseFiles: Boolean, success: String) {
        val id = download.taskId
        if (id in _state.value.actionIds) return
        _state.update { it.copy(actionIds = it.actionIds + id) }
        viewModelScope.launch {
            try {
                ensureFreebox()
                freebox.deleteTask(id, erase = eraseFiles)
                repo.removeDownload(id)
                _state.update {
                    it.copy(tasks = it.tasks - id, message = success)
                }
            } catch (e: Exception) {
                AppLog.error("Download", "Suppression de $id impossible : ${e.message}")
                _state.update { it.copy(message = e.message ?: "Opération impossible") }
            } finally {
                _state.update { it.copy(actionIds = it.actionIds - id) }
            }
        }
    }

    // ------------------------------------------------------------------ lecture VLC

    /**
     * Lit le media dans le lecteur integre (Media3).
     *
     * VLC et le lecteur integre consomment la meme source : une URL **HTTP locale**
     * servie par le proxy, alimentee en LAN par `GET /api/vX/dl/{base64}`. Le lecteur
     * integre affiche en plus le code d'erreur exact quand le flux est refuse.
     */
    fun playInApp(context: Context, download: TrackedDownload) = launchPlayback(download) { target ->
        val settings = _state.value.settings
        PlayerActivity.start(
            context = context,
            url = target.url,
            title = target.title,
            // La position est memorisee par tache Freebox : elle survit a la fermeture.
            playId = "fb:${download.taskId}",
            query = prettyTitle(download.title),
            openSubtitlesKey = settings.openSubtitlesKey,
            subtitleLanguages = settings.subtitleLanguages,
        )
    }

    /**
     * Parcours des dossiers de la Freebox (fonction facultative).
     *
     * Renvoie le contenu d'un dossier du disque de la box : dossiers en premier,
     * fichiers medias seulement. Aucune ecriture, uniquement des lectures.
     */
    suspend fun freeboxDir(path: String): Result<List<FreeboxEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureFreebox()
            freebox.listDir(path)
        }
    }

    /** Lit un fichier present sur la Freebox, via le proxy local. */
    fun playFreeboxFile(context: Context, entry: FreeboxEntry) {
        viewModelScope.launch {
            try {
                ensureFreebox()
                val target = withContext(Dispatchers.IO) {
                    val encoded = Base64.encodeToString(
                        entry.path.toByteArray(Charsets.UTF_8),
                        Base64.NO_WRAP,
                    )
                    val source = VlcProxyServer.StreamSource(
                        encodedPath = encoded,
                        name = entry.name,
                        size = entry.size,
                        shareUrl = null,
                    )
                    val port = proxy.start { stream, range -> freebox.openMediaBlocking(stream, range) }
                    val localPath = proxy.publish(source)
                    runCatching { proxy.probe(port, localPath) }.onFailure { error ->
                        AppLog.warn("Lecture", "Proxy local en échec : ${error.message}")
                    }
                    PlayTarget(proxy.urlFor(port, localPath), entry.name, shared = false)
                }
                val settings = _state.value.settings
                PlayerActivity.start(
                    context = context,
                    url = target.url,
                    title = target.title,
                    playId = "fbp:${entry.path}",
                    query = prettyTitle(entry.name),
                    openSubtitlesKey = settings.openSubtitlesKey,
                    subtitleLanguages = settings.subtitleLanguages,
                )
            } catch (e: Exception) {
                AppLog.throwable("Lecture", "Fichier Freebox illisible", e)
                message(e.message?.takeIf { it.isNotBlank() } ?: "Lecture impossible")
            }
        }
    }

    /** Lit le media dans VLC (le lecteur integre est le choix par defaut). */
    fun playWithVlc(context: Context, download: TrackedDownload) = launchPlayback(download) { target ->
        // VLC passe au premier plan : sans service de premier plan, Android peut geler
        // le processus et le proxy local cesse d'envoyer des octets (VLC tourne alors
        // indefiniment).
        PlaybackKeepAlive.start(context)
        if (!VlcLauncher.play(context, target.url, target.title)) {
            message("VLC n'est pas installé : utilisez « Lire dans S3ARCH »")
        }
    }

    /** Importe des cles API depuis un fichier texte au format « NOM = cle ». */
    fun importApiKeys(text: String) {
        val keys = KeyImport.asMap(text)
        if (keys.isEmpty()) {
            message("Aucune clé reconnue dans ce fichier")
            return
        }
        viewModelScope.launch {
            val settings = _state.value.settings
            repo.saveApiKeys(keys, keys.keys.associateWith { settings.urlFor(it) })
            message("${keys.size} clé(s) importée(s)")
        }
    }

    private fun launchPlayback(download: TrackedDownload, open: (PlayTarget) -> Unit) {
        if (_state.value.playingId != null) return
        _state.update { it.copy(playingId = download.taskId) }
        viewModelScope.launch {
            try {
                ensureFreebox()
                // Tout le travail reseau (liste des fichiers, test du lien, proxy local)
                // se fait hors du thread principal : un appel bloquant sur le main thread
                // leve NetworkOnMainThreadException, qui n'a aucun message — d'ou
                // l'ancien « Lecture impossible » sans la moindre piste.
                val target = withContext(Dispatchers.IO) { resolvePlayback(download) }
                AppLog.info(
                    "Lecture",
                    if (target.shared) "« ${target.title} » via le lien de partage Freebox"
                    else "« ${target.title} » via le proxy local (HTTP ${target.code})",
                )
                AppLog.info("Lecture", target.url)
                open(target)
            } catch (e: Exception) {
                AppLog.throwable("Lecture", "Lecture impossible", e)
                message(e.message?.takeIf { it.isNotBlank() } ?: "Lecture impossible : ${e.javaClass.simpleName}")
            } finally {
                _state.update { it.copy(playingId = null) }
            }
        }
    }

    /**
     * Prepare la source de lecture.
     *
     * Une tache BitTorrent porte presque toujours un **dossier** (`name`) : on demande
     * donc la liste reelle des fichiers (`/downloads/{id}/files`) et on garde le plus
     * gros media, puis on publie son flux dans le proxy local.
     */
    private suspend fun resolvePlayback(download: TrackedDownload): PlayTarget {
        val task = _state.value.tasks[download.taskId] ?: freebox.task(download.taskId)
        val folder = task?.downloadDir?.takeIf { it.isNotBlank() } ?: download.folder
        val files = freebox.taskFiles(download.taskId)
        AppLog.info("Lecture", "Tache ${download.taskId} : ${files.size} fichier(s)")
        val media = files.playableMedia()
        val title = media?.name ?: task?.name?.takeIf { it.isNotBlank() } ?: download.title

        // Un chemin relatif doit etre rattache au dossier de la tache, sinon
        // `/dl/` ne trouve rien et l'on retombait sur l'acces distant.
        val path = freeboxPath(
            folder = folder,
            name = task?.name?.takeIf { it.isNotBlank() } ?: download.title,
            declared = media?.path,
        )
        val size = media?.size ?: 0L
        AppLog.info("Lecture", "Fichier : $path (${formatBytes(size)})")

        // 1. Proxy local : lecteur integre et VLC recoivent du HTTP simple en 127.0.0.1,
        //    alimente par l'API fichiers de la box sur le reseau local.
        val encodedPath = Base64.encodeToString(path.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val source = VlcProxyServer.StreamSource(
            encodedPath = encodedPath,
            name = title,
            size = size,
            shareUrl = media?.previewUrl,
        )
        val port = proxy.start { stream, range -> freebox.openMediaBlocking(stream, range) }
        val localPath = proxy.publish(source)
        val localProbe = runCatching { proxy.probe(port, localPath) }
        localProbe.exceptionOrNull()?.let { error ->
            AppLog.warn("Lecture", "Proxy local en echec : ${error.message}")
        }
        if (localProbe.isSuccess) {
            return PlayTarget(
                proxy.urlFor(port, localPath),
                title,
                shared = false,
                code = localProbe.getOrDefault(200),
            )
        }

        // 2. Repli : lien de partage tel quel (acces distant HTTPS).
        val share = media?.previewUrl
        if (!share.isNullOrBlank()) {
            val probe = freebox.probeStream(share)
            AppLog.info("Lecture", "Lien de partage : ${probe.detail} — $share")
            if (probe.ok) return PlayTarget(share, title, shared = true)
        }
        throw FreeboxException(
            "La Freebox n'a pas fourni de flux lisible : " +
                (localProbe.exceptionOrNull()?.message ?: "proxy local indisponible"),
        )
    }

    /** Cible de lecture retenue : lien de partage Freebox ou proxy local. */
    private data class PlayTarget(
        val url: String,
        val title: String,
        val shared: Boolean,
        val code: Int = 0,
    )

    // ------------------------------------------------------------------ Freebox

    fun connectFreebox(host: String, downloadDir: String) {
        if (_state.value.setup.status == FreeboxStatus.Connecting ||
            _state.value.setup.status == FreeboxStatus.WaitingApproval
        ) {
            return
        }
        viewModelScope.launch {
            _state.update {
                it.copy(setup = SetupState(FreeboxStatus.Connecting, "Recherche de la Freebox…"))
            }
            try {
                val box = freebox.discover(host)
                _state.update {
                    it.copy(
                        setup = SetupState(
                            FreeboxStatus.Connecting,
                            "${box.deviceName} détectée (API ${box.apiVersion}). Demande d'autorisation…",
                        ),
                    )
                }
                val (token, trackId) = freebox.requestAuthorization(box.host, box.apiBase)
                _state.update {
                    it.copy(
                        setup = SetupState(
                            FreeboxStatus.WaitingApproval,
                            "Appuyez sur la flèche → de la Freebox pour autoriser S3ARCH (2 min)",
                        ),
                    )
                }
                freebox.awaitAuthorization(box.host, box.apiBase, trackId)
                _state.update {
                    it.copy(
                        setup = SetupState(FreeboxStatus.Connecting, "Autorisation accordée. Ouverture de la session…"),
                    )
                }
                freebox.connect(box.host, box.apiBase, token)
                syncRights()
                runCatching { freebox.ensureFolder(downloadDir) }

                repo.saveFreebox(box.host, box.apiBase, box.apiVersion, token, downloadDir)
                rememberLanIp(box.host)
                _state.update {
                    it.copy(
                        setup = SetupState(
                            FreeboxStatus.Connected,
                            "Connecté à ${box.deviceName} — API ${box.apiVersion}",
                        ),
                    )
                }
                message("Freebox connectée ✓")
            } catch (e: Exception) {
                _state.update {
                    it.copy(setup = SetupState(FreeboxStatus.Error, e.message ?: "Connexion impossible"))
                }
            }
        }
    }

    fun reconnectFreebox() {
        viewModelScope.launch {
            try {
                ensureFreebox()
                runCatching { freebox.ensureFolder(_state.value.settings.freeboxDownloadDir) }
                    .onFailure { throw FreeboxException("Dossier : ${it.message}") }
                syncRights()
                _state.update {
                    it.copy(setup = SetupState(FreeboxStatus.Connected, "Session Freebox active"))
                }
                message("Freebox connectée ✓")
            } catch (e: Exception) {
                _state.update {
                    it.copy(setup = SetupState(FreeboxStatus.Error, e.message ?: "Connexion impossible"))
                }
            }
        }
    }

    private suspend fun ensureFreebox(settings: AppSettings = _state.value.settings) {
        if (freebox.isConnected) return
        if (!settings.freeboxConfigured) {
            throw FreeboxException("Connectez votre Freebox dans les réglages")
        }
        // Hors du reseau local, l'adresse mDNS de la box ne resout pas : on monte le
        // tunnel et on joint la box par son IP locale, qui passe par le VPN.
        val host = withContext(Dispatchers.IO) {
            val vpnReady = settings.vpnEnabled && settings.vpnConfig.isNotBlank()
            if (vpnReady && settings.freeboxLanIp.isNotBlank() && !probeLan(settings.freeboxHost)) {
                val app = getApplication<Application>()
                if (!VpnTunnel.isUp(app)) VpnTunnel.up(app, settings.vpnConfig)
                settings.freeboxLanIp
            } else {
                settings.freeboxHost
            }
        }
        freebox.connect(host, settings.freeboxApiBase, settings.freeboxAppToken)
        syncRights()
    }

    /** Recopie les droits accordes par la box dans l'etat affiche. */
    private fun syncRights() {
        val rights = if (freebox.permissionsKnown) freebox.grantedPermissions else null
        _state.update { it.copy(freeboxRights = rights) }
    }

    // ------------------------------------------------------------------ VPN

    /**
     * Cree la configuration VPN sur la Freebox puis demande l'autorisation Android.
     *
     * Cote box : activation du serveur WireGuard, creation d'un utilisateur dedie
     * (`s3arch`) et telechargement de sa configuration wg-quick. Cote telephone :
     * Android exige un accord explicite avant qu'une application puisse ouvrir un VPN,
     * d'ou l'Intent renvoye a l'ecran.
     */
    fun enableVpn(context: Context) {
        if (_state.value.vpnBusy) return
        _state.update { it.copy(vpnBusy = true) }
        viewModelScope.launch {
            try {
                ensureFreebox()
                val settings = _state.value.settings
                val config = withContext(Dispatchers.IO) { createVpnConfig(settings) }
                repo.saveVpnConfig(config, settings.vpnLogin)
                rememberLanIp(settings.freeboxHost)

                val consent = VpnTunnel.consentIntent(context)
                if (consent != null) {
                    AppLog.info("VPN", "Autorisation Android demandée")
                    _state.update { it.copy(vpnConsentIntent = consent, vpnBusy = false) }
                } else {
                    startTunnel(context, config)
                }
            } catch (e: Exception) {
                AppLog.throwable("VPN", "Creation du VPN impossible", e)
                _state.update { it.copy(vpnBusy = false) }
                val refused = (e as? FreeboxException)?.code == "insufficient_rights"
                if (refused) {
                    _state.update { it.copy(freeboxRights = (it.freeboxRights ?: emptySet()) - "settings") }
                }
                message(
                    when {
                        refused ->
                            "La Freebox exige le droit « Paramètres » : ouvrez Freebox OS → " +
                                "Paramètres de la Freebox → mode avancé → Gestion des accès → " +
                                "Applications → S3ARCH, cochez « Modification des réglages de la " +
                                "Freebox », puis revenez appuyer sur « Créer le VPN »."
                        else -> e.message?.takeIf { it.isNotBlank() } ?: "Création du VPN impossible"
                    },
                )
            }
        }
    }

    /**
     * Apres avoir coche le droit « Paramètres » sur la box : on rouvre la session pour
     * recuperer les nouveaux droits, puis on relance la creation du VPN si besoin.
     */
    fun retryAfterFreeboxRights(context: Context) {
        if (_state.value.vpnBusy) return
        _state.update { it.copy(vpnBusy = true) }
        viewModelScope.launch {
            try {
                val settings = _state.value.settings
                // Session fermee puis rouverte : le jeu de droits est renvoye a ce moment-la.
                freebox.reset()
                _state.update { it.copy(freeboxRights = null) }
                ensureFreebox(settings)
                syncRights()
                if (!freebox.hasSettingsRight) {
                    _state.update { it.copy(vpnBusy = false) }
                    message("Droit « Paramètres » toujours absent : Enregistrez bien la modification sur la Freebox")
                    return@launch
                }
                _state.update { it.copy(vpnBusy = false) }
                message("Droit « Paramètres » accordé ✓")
                if (settings.vpnConfig.isBlank()) enableVpn(context)
            } catch (e: Exception) {
                AppLog.throwable("Freebox", "Rafraichissement des droits impossible", e)
                _state.update { it.copy(vpnBusy = false) }
                message(e.message?.takeIf { it.isNotBlank() } ?: "Freebox injoignable")
            }
        }
    }

    /** Reponse a la demande d'autorisation Android (« autoriser une connexion VPN »). */
    fun onVpnConsentResult(context: Context, granted: Boolean) {
        _state.update { it.copy(vpnConsentIntent = null) }
        if (!granted) {
            AppLog.warn("VPN", "Autorisation Android refusée")
            message("VPN non activé : Android a refusé la connexion")
            return
        }
        viewModelScope.launch {
            startTunnel(context, _state.value.settings.vpnConfig)
        }
    }

    /** Desactive le VPN (le tunnel est coupe, la configuration reste enregistree). */
    fun disableVpn(context: Context) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { VpnTunnel.down(context) }
            repo.setVpnEnabled(false)
            _state.update { it.copy(vpnActive = false) }
            message("VPN désactivé")
        }
    }

    fun dismissVpnPrompt() {
        viewModelScope.launch { repo.dismissVpnPrompt() }
    }

    /**
     * Au lancement et au retour au premier plan : on garde le reseau local s'il repond,
     * sinon on monte le tunnel et on adresse les appels a l'IP LAN de la box.
     */
    fun applyNetworkMode() {
        val settings = _state.value.settings
        if (!settings.vpnEnabled || settings.vpnConfig.isBlank() || _state.value.vpnBusy) return
        viewModelScope.launch { withContext(Dispatchers.IO) { syncNetworkMode(settings) } }
    }

    /** L'application passe en arriere-plan : on rend le trafic du telephone normal. */
    fun onAppBackground() {
        val settings = _state.value.settings
        if (!settings.vpnEnabled) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { VpnTunnel.down(getApplication()) }
            _state.update { it.copy(vpnActive = false) }
        }
    }

    /**
     * Cree la configuration VPN cote box, etape par etape.
     *
     * Chaque etape est journalisee avec son nom : en cas d'`internal_error` (reponse
     * generique de la Freebox), le journal indique precisement si le refus vient de
     * l'activation du serveur, de la creation de l'utilisateur ou de la configuration.
     */
    private suspend fun createVpnConfig(settings: AppSettings): String {
        AppLog.info("VPN", "Étape 1/3 : recherche du serveur WireGuard")
        val servers = freebox.vpnServers()
        val server = servers.firstOrNull { it.type == "wireguard" }
            ?: throw FreeboxException("Cette Freebox n'expose pas de serveur WireGuard")
        AppLog.info("VPN", "Serveur « ${server.id} » (état : ${server.state})")

        if (server.state != "started") {
            AppLog.info("VPN", "Étape 2/3 : activation du serveur WireGuard")
            freebox.enableWireGuardServer(server.id)
            // Le serveur demarre de facon asynchrone : le creer trop tot donne un
            // `internal_error` generique cote box.
            if (!freebox.awaitVpnServerStarted(server.id)) {
                AppLog.warn("VPN", "Serveur WireGuard pas encore démarré : nouvel essai de création")
            }
        }

        AppLog.info("VPN", "Étape 3/3 : utilisateur et configuration")
        val login = freebox.ensureWireGuardUser(settings.vpnLogin)
        return freebox.wireGuardConfig(server.id, login)
    }

    private suspend fun startTunnel(context: Context, config: String) {
        val settings = _state.value.settings
        // Sur le reseau local, monter un tunnel vers la box serait inutile (et parfois
        // impossible, le NAT local ne revenant pas toujours). On garde l'accord et le
        // tunnel se montera automatiquement hors du reseau.
        if (probeLan(settings.freeboxHost)) {
            repo.setVpnEnabled(true)
            _state.update { it.copy(vpnBusy = false, vpnActive = false) }
            message("VPN activé : il se connectera automatiquement hors du réseau local")
            return
        }
        val error = withContext(Dispatchers.IO) { VpnTunnel.up(context, config) }
        if (error != null) {
            _state.update { it.copy(vpnBusy = false) }
            message("VPN inactif : $error")
            return
        }
        repo.setVpnEnabled(true)
        if (settings.freeboxLanIp.isNotBlank()) freebox.useHost(settings.freeboxLanIp)
        _state.update { it.copy(vpnBusy = false, vpnActive = true) }
        message("VPN activé : S3ARCH reste joignable hors du réseau local")
    }

    private fun syncNetworkMode(settings: AppSettings) {
        val context = getApplication<Application>()
        if (probeLan(settings.freeboxHost)) {
            if (VpnTunnel.isUp(context)) VpnTunnel.down(context)
            freebox.useHost(settings.freeboxHost)
            AppLog.info("VPN", "Réseau local joignable : VPN inactif")
        } else {
            if (!VpnTunnel.isUp(context)) {
                val error = VpnTunnel.up(context, settings.vpnConfig)
                if (error != null) {
                    AppLog.warn("VPN", "Hors réseau local, tunnel indisponible : $error")
                    return
                }
            }
            freebox.useHost(settings.freeboxLanIp.ifBlank { settings.freeboxHost })
            AppLog.info("VPN", "Hors du réseau local : tunnel actif (box ${settings.freeboxLanIp})")
        }
        _state.update { it.copy(vpnActive = VpnTunnel.isUp(context)) }
    }

    /** Le portail de la box repond-il sur le reseau local ? */
    private fun probeLan(host: String): Boolean = runCatching {
        val clean = host.removePrefix("http://").removePrefix("https://").substringBefore('/')
        Socket().use { socket -> socket.connect(InetSocketAddress(clean, 80), 1_500) }
    }.isSuccess

    /** Memorise l'IP locale de la box : c'est elle qu'on joint a travers le tunnel. */
    private suspend fun rememberLanIp(host: String) = withContext(Dispatchers.IO) {
        val clean = host.removePrefix("http://").removePrefix("https://").substringBefore('/')
        val ip = runCatching { InetAddress.getByName(clean).hostAddress }.getOrNull()
        if (!ip.isNullOrBlank()) repo.saveLanIp(ip)
    }

    // ------------------------------------------------------------------ reglages

    fun saveApiKeys(keys: Map<Tracker, String>, urls: Map<Tracker, String>) {
        viewModelScope.launch {
            repo.saveApiKeys(keys, urls)
            message("Clés API enregistrées")
        }
    }

    fun saveDownloadFolder(dir: String) {
        viewModelScope.launch {
            repo.setDownloadDir(dir)
            message("Dossier de téléchargement enregistré")
        }
    }

    fun testTracker(source: TrackerSource) {
        viewModelScope.launch {
            _state.update { it.copy(searching = true) }
            val outcome = runCatching { torznab.testConnection(source) }
            // Un test reussi remet la source dans les recherches suivantes.
            _state.update {
                it.copy(
                    searching = false,
                    sourceHealth = it.sourceHealth + (source.id to outcome.isSuccess),
                )
            }
            message(
                outcome.getOrElse { e ->
                    (e as? TrackerException)?.message ?: "Échec du test : ${e.message}"
                },
            )
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch { repo.completeOnboarding() }
    }

    // ------------------------------------------------------------------ mises a jour

    /**
     * Interroge GitHub Releases une seule fois par lancement.
     *
     * Aucune erreur n'est remontee a l'utilisateur : hors ligne, l'application doit
     * demarrer normalement. Une version ignoree n'est plus proposee.
     */
    fun checkForUpdates() {
        if (updateChecked) return
        updateChecked = true
        viewModelScope.launch {
            val includeBeta = _state.value.settings.updateChannel == com.s3arch.app.data.UpdateChannel.BETA
            val found = updates.latest(BuildConfig.VERSION_NAME, includeBeta = includeBeta) ?: return@launch
            if (found.version == _state.value.settings.ignoredUpdateVersion) {
                AppLog.info("Update", "Version ${found.version} ignorée par l'utilisateur")
                return@launch
            }
            _state.update { it.copy(update = found) }
        }
    }

    fun openUpdateDetails() {
        if (_state.value.update == null) return
        _state.update { it.copy(updateDialogOpen = true) }
    }

    fun closeUpdateDetails() {
        _state.update { it.copy(updateDialogOpen = false) }
    }

    /** « Ignorer » : le bandeau ne revient plus pour cette version. */
    fun ignoreUpdate() {
        val update = _state.value.update ?: return
        downloadedUpdate = null
        _state.update { it.copy(update = null, updateDialogOpen = false) }
        viewModelScope.launch { repo.setIgnoredUpdateVersion(update.version) }
        message("Mise à jour ${update.version} ignorée")
    }

    /**
     * Telecharge l'APK de la release puis lance l'installateur Android.
     *
     * Le fichier reste dans le dossier prive de l'application (`updates/`) et n'est
     * partage qu'avec l'installateur via le FileProvider declare dans le manifeste.
     */
    fun installUpdate(context: Context) {
        if (_state.value.updateBusy) return
        val update = _state.value.update ?: return
        viewModelScope.launch {
            _state.update { it.copy(updateBusy = true, updateProgress = 0f) }
            try {
                val file = downloadedUpdate ?: withContext(Dispatchers.IO) {
                    updates.download(update) { progress ->
                        _state.update { it.copy(updateProgress = progress) }
                    }
                }.also { downloadedUpdate = it }

                _state.update { it.copy(updateBusy = false, updateProgress = 1f) }
                val problem = withContext(Dispatchers.IO) { ApkInstaller.install(context, file) }
                if (problem != null) {
                    message(problem)
                } else {
                    _state.update { it.copy(updateDialogOpen = false) }
                    message("Installation de S3ARCH ${update.version}…")
                }
            } catch (e: Exception) {
                AppLog.throwable("Update", "Mise a jour impossible", e)
                _state.update { it.copy(updateBusy = false, updateProgress = 0f) }
                message(
                    when (e) {
                        is UpdateException -> e.message ?: "Mise à jour impossible"
                        else -> e.message?.takeIf { it.isNotBlank() } ?: "Mise à jour impossible"
                    },
                )
            }
        }
    }

    // ------------------------------------------------------------------ telephone

    fun setDownloadTargets(targets: Set<String>) {
        viewModelScope.launch { repo.setDownloadTargets(targets) }
    }

    /** Partage des torrents termines : actif en arriere-plan, au prix de la batterie. */
    fun setSeedAfterDownload(enabled: Boolean) {
        viewModelScope.launch { repo.setSeedAfterDownload(enabled) }
        engine.setSeeding(enabled)
    }

    /** Relit l'espace libre et le dossier reellement utilise sur le telephone. */
    fun refreshPhoneStorage() {
        _state.update {
            it.copy(
                phoneFreeBytes = engine.freeBytes(),
                phoneStorageLabel = engine.storageLabel,
            )
        }
    }

    /** Sans dossier choisi, aucun fichier ne part dans un emplacement que l'on ne retrouve pas. */
    private fun ensurePhoneFolder(): Boolean {
        if (_state.value.settings.phoneTreeUri.isBlank()) {
            message("Choisissez d'abord un dossier de téléchargement dans les réglages")
            return false
        }
        return true
    }

    fun setPhoneFolder(context: Context, uri: Uri) {
        viewModelScope.launch {
            PhoneStorageFactory.persistPermission(context, uri)
            repo.setPhoneTreeUri(uri.toString())
            engine.updateStorage(uri.toString())
            refreshPhoneStorage()
            message("Dossier de téléchargement : ${engine.storageLabel}")
        }
    }

    /** Reponse au choix « téléphone / Freebox » quand les deux sont configurés. */
    fun chooseDownloadTarget(target: String) {
        val request = _state.value.targetPrompt ?: return
        _state.update { it.copy(targetPrompt = null) }
        if (target == TARGET_PHONE) dispatchPhone(request) else downloadToFreebox(request)
    }

    fun dismissTargetPrompt() {
        _state.update { it.copy(targetPrompt = null) }
    }

    private fun dispatchPhone(request: DownloadRequest) {
        if (requiresSizeConfirmation(request.sizeBytes)) {
            _state.update { it.copy(sizeWarning = request) }
            return
        }
        startPhone(request)
    }

    fun confirmLargeDownload() {
        val request = _state.value.sizeWarning ?: return
        _state.update { it.copy(sizeWarning = null) }
        startPhone(request)
    }

    fun dismissLargeDownload() {
        _state.update { it.copy(sizeWarning = null) }
    }

    private fun startPhone(request: DownloadRequest) {
        if (!ensurePhoneFolder()) return
        if (!networkAllowsDownload()) return
        val sources = buildList {
            request.magnet?.let { phoneSourceOf(it) }?.let { add(it) }
            if (isEmpty()) request.url?.let { phoneSourceOf(it) }?.let { add(it) }
        }
        if (sources.isEmpty()) {
            message("Aucun lien exploitable pour le téléphone")
            return
        }
        spaceProblem("sur le téléphone", request.sizeBytes, engine.freeBytes())?.let {
            message(it)
            return
        }
        sources.forEach { engine.enqueue(it, request.title, request.tracker) }
        PhoneDownloadsService.start(getApplication())
        refreshPhoneStorage()
        message("Téléchargement sur le téléphone")
    }

    /** Ajout manuel : plusieurs magnets, liens directs ou .torrent d'un seul coup. */
    fun addManualSources(text: String, target: String, context: Context) {
        val lines = parseSourceLines(text)
        if (lines.isEmpty()) {
            message("Collez au moins un lien magnet ou une adresse .torrent")
            return
        }
        if (target == TARGET_PHONE) {
            if (!ensurePhoneFolder()) return
            if (!networkAllowsDownload()) return
            var added = 0
            lines.forEach { line ->
                val source = phoneSourceOf(line)
                if (source != null) {
                    engine.enqueue(source, null, "Lien manuel")
                    added++
                }
            }
            if (added == 0) {
                message("Aucun lien reconnu")
                return
            }
            PhoneDownloadsService.start(context)
            refreshPhoneStorage()
            message(if (added == 1) "Téléchargement ajouté" else "$added téléchargements ajoutés")
            return
        }
        lines.forEach { line ->
            val isMagnet = phoneSourceOf(line) is PhoneSource.Magnet
            val request = DownloadRequest(
                title = line.substringBefore('?').substringAfterLast('/').ifBlank { "Lien manuel" },
                magnet = if (isMagnet) line else null,
                url = if (isMagnet) null else line,
                sizeBytes = 0L,
                tracker = "Lien manuel",
            )
            downloadToFreebox(request)
        }
    }

    /** Importe un ou plusieurs fichiers `.torrent` choisis dans le selecteur Android. */
    fun importTorrentFiles(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (!ensurePhoneFolder()) return
        if (!networkAllowsDownload()) return
        viewModelScope.launch {
            var added = 0
            uris.forEach { uri ->
                val bytes = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }.getOrNull()
                } ?: return@forEach
                val meta = runCatching { TorrentMeta.parse(bytes) }.getOrNull()
                engine.enqueue(
                    PhoneSource.TorrentFile(bytes, meta?.name ?: "torrent-${added + 1}"),
                    meta?.name,
                    "Fichier .torrent",
                )
                added++
            }
            if (added == 0) {
                message("Fichiers .torrent illisibles")
                return@launch
            }
            PhoneDownloadsService.start(context)
            refreshPhoneStorage()
            message(if (added == 1) "Torrent ajouté" else "$added torrents ajoutés")
        }
    }

    fun pausePhoneDownload(id: String) = engine.pause(id)

    fun resumePhoneDownload(id: String) {
        if (!networkAllowsDownload()) return
        engine.resume(id)
        PhoneDownloadsService.start(getApplication())
    }

    fun removePhoneDownload(id: String, deleteFiles: Boolean) {
        engine.remove(id, deleteFiles)
        refreshPhoneStorage()
    }

    fun playPhoneDownload(context: Context, download: PhoneDownload) {
        val uri = engine.mediaUri(download.id)
        if (uri == null) {
            message("Fichier introuvable : il a peut-être été déplacé ou supprimé")
            return
        }
        val settings = _state.value.settings
        PlayerActivity.start(
            context = context,
            url = uri,
            title = download.name,
            playId = "ph:${download.id}",
            query = prettyTitle(download.name),
            // Les .srt livres avec le torrent sont proposes directement.
            subtitles = engine.subtitleFiles(download.id),
            openSubtitlesKey = settings.openSubtitlesKey,
            subtitleLanguages = settings.subtitleLanguages,
        )
    }

    /** Position memorisee d'un media, pour la carte de la bibliotheque. */
    fun positionOf(mediaKey: String): PositionStore.Position? =
        runCatching { positions.get(mediaKey) }.getOrNull()

    /** Ouvre le panneau « Pairs et trackers » d'un torrent telecharge sur le telephone. */
    fun openPhoneTorrentDetails(download: PhoneDownload) {
        val runtime = engine.runtime.value[download.id] ?: TorrentRuntime()
        val peers = runtime.connected.map { address ->
            TorrentPeerInfo(host = address.host, port = address.port, state = "connecté")
        }
        val trackers = runtime.trackers.map { url -> TorrentTrackerInfo(announce = redactTrackerUrl(url)) }
        val title = prettyTitle(download.name)
        _state.update {
            it.copy(
                torrentDetails = TorrentDetailsState(
                    title = title,
                    source = "Téléphone",
                    loading = false,
                    peers = peers,
                    trackers = trackers,
                    note = if (peers.isEmpty()) "Aucun pair connecté pour l'instant." else null,
                ),
            )
        }
        if (peers.isEmpty()) return
        // Le protocole BitTorrent ne transmet pas le pays d'un pair : il est demande a
        // un service de geolocalisation IP, par petits groupes. Un echec laisse
        // simplement « Pays inconnu ».
        viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                peers.chunked(4).flatMap { chunk ->
                    chunk.map { peer -> async { peer.host to GeoIp.lookup(peer.host) } }.awaitAll()
                }
            }.toMap()
            _state.update { state ->
                val current = state.torrentDetails
                if (current == null || current.source != "Téléphone" || current.title != title) state
                else state.copy(
                    torrentDetails = current.copy(
                        peers = current.peers.map { peer ->
                            if (peer.countryCode == null) peer.copy(countryCode = resolved[peer.host]) else peer
                        },
                    ),
                )
            }
        }
    }

    /** Ouvre le panneau « Pairs et trackers » d'un torrent telecharge sur la Freebox. */
    fun openFreeboxTorrentDetails(download: TrackedDownload) {
        val title = prettyTitle(download.title)
        val task = _state.value.tasks[download.taskId]
        if (task != null && task.type.isNotBlank() && task.type != "bt") {
            _state.update {
                it.copy(
                    torrentDetails = TorrentDetailsState(
                        title = title,
                        source = "Freebox",
                        loading = false,
                        note = "Ce téléchargement n'est pas un torrent : aucun pair ni tracker à afficher.",
                    ),
                )
            }
            return
        }
        _state.update {
            it.copy(torrentDetails = TorrentDetailsState(title = title, source = "Freebox", loading = true))
        }
        viewModelScope.launch {
            val detail = runCatching {
                ensureFreebox()
                val peers = freebox.taskPeers(download.taskId)
                val trackers = freebox.taskTrackers(download.taskId)
                TorrentDetailsState(
                    title = title,
                    source = "Freebox",
                    loading = false,
                    peers = peers,
                    trackers = trackers,
                    note = when {
                        peers.isEmpty() && trackers.isEmpty() ->
                            "La Freebox n'a renvoyé ni pair ni tracker (API indisponible sur ce modèle)."
                        peers.isEmpty() -> "Aucun pair connecté pour l'instant."
                        else -> null
                    },
                )
            }.getOrElse { error ->
                TorrentDetailsState(
                    title = title,
                    source = "Freebox",
                    loading = false,
                    note = "Détails indisponibles : ${error.message ?: "erreur inconnue"}",
                )
            }
            _state.update { state ->
                val current = state.torrentDetails
                if (current == null || current.source != "Freebox" || current.title != title) state
                else state.copy(torrentDetails = detail)
            }
        }
    }

    /** Ferme le panneau « Pairs et trackers ». */
    fun closeTorrentDetails() {
        _state.update { it.copy(torrentDetails = null) }
    }

    /** Suppression groupee : Freebox (fichiers effaces) puis telephone. */
    fun deleteSelection(
        freebox: List<TrackedDownload>,
        phone: List<PhoneDownload>,
    ) {
        freebox.forEach { download -> deleteFromDisk(download) }
        phone.forEach { item -> removePhoneDownload(item.id, deleteFiles = true) }
        message(
            when (val total = freebox.size + phone.size) {
                0 -> "Aucune sélection"
                1 -> "1 téléchargement supprimé"
                else -> "$total téléchargements supprimés"
            },
        )
    }

    fun setOpenSubtitlesKey(value: String) {
        viewModelScope.launch { repo.setOpenSubtitlesKey(value) }
    }

    fun setSubtitleLanguages(value: String) {
        viewModelScope.launch { repo.setSubtitleLanguages(value) }
    }

    // ------------------------------------------------------------------ reseau et confort

    /** Telechargement sur le telephone seulement sur un reseau non facture. */
    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            repo.setWifiOnlyDownloads(enabled)
            message(
                if (enabled) "Téléchargement sur le téléphone : Wi-Fi uniquement"
                else "Téléchargement sur le téléphone : tous les réseaux",
            )
        }
    }

    /** Ordre d'affichage de la bibliotheque. */
    fun setLibrarySort(mode: LibrarySort) {
        viewModelScope.launch { repo.setLibrarySort(mode) }
    }

    /**
     * Verifie les regles de prudence avant un transfert du telephone.
     *
     * Trois regles facultatives : la nuit seulement, un seuil de batterie, et le
     * Wi-Fi uniquement. Un reseau inconnu n'est jamais bloque : hors ligne, l'utilisateur
     * doit garder la possibilite de lancer un transfert qui demarrera plus tard.
     */
    private fun networkAllowsDownload(): Boolean {
        val settings = _state.value.settings
        if (settings.nightOnlyDownloads) {
            val hour = java.time.LocalTime.now().hour
            if (hour < 7 || hour >= 23) {
                // Heure autorisee.
            } else {
                message("Téléchargements limités à la nuit (23 h – 7 h)")
                return false
            }
        }
        if (settings.batteryLimit > 0) {
            val battery = getApplication<Application>()
                .getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (battery in 0 until settings.batteryLimit) {
                message("Batterie à $battery % : sous la limite de ${settings.batteryLimit} %")
                return false
            }
        }
        if (!settings.wifiOnlyDownloads) return true
        val manager = getApplication<Application>()
            .getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return true
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        if (metered) {
            message("Wi-Fi uniquement : connectez-vous à un Wi-Fi ou changez le réglage")
            return false
        }
        return true
    }

    /** Canal de mise a jour : stable seulement, ou beta comprise. */
    fun setUpdateChannel(channel: com.s3arch.app.data.UpdateChannel) {
        viewModelScope.launch {
            repo.setUpdateChannel(channel)
            updateChecked = false
            _state.update { it.copy(update = null, updateDialogOpen = false) }
            checkForUpdates()
            message("Mises à jour : ${channel.label}")
        }
    }

    /** Transferts du telephone limites a la nuit. */
    fun setNightOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch { repo.setNightOnlyDownloads(enabled) }
    }

    /** Seuil de batterie sous lequel aucun transfert ne demarre (0 = aucune limite). */
    fun setBatteryLimit(percent: Int) {
        viewModelScope.launch { repo.setBatteryLimit(percent) }
    }

    /** Reprise automatique quand le Wi-Fi revient. */
    fun setResumeOnWifi(enabled: Boolean) {
        viewModelScope.launch { repo.setResumeOnWifi(enabled) }
    }

    /** Verrouillage de l'application : le code n'est stocke que sous forme d'empreinte. */
    fun setAppLock(pin: String) {
        val clean = pin.filter { it.isDigit() }
        if (clean.length < 4) {
            message("Le code doit contenir au moins 4 chiffres")
            return
        }
        viewModelScope.launch {
            repo.setAppLockPin(hashPin(clean))
            message("Verrouillage activé")
        }
    }

    fun removeAppLock() {
        viewModelScope.launch {
            repo.setAppLockPin("")
            message("Verrouillage retiré")
        }
    }

    /** Empreinte SHA-256 du code : le code en clair n'est jamais ecrit sur le disque. */
    private fun hashPin(pin: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return digest.digest(pin.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** Parcourir les dossiers de la Freebox (fonction facultative). */
    fun setFreeboxBrowseEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repo.setFreeboxBrowseEnabled(enabled)
            message(if (enabled) "Parcours des dossiers Freebox activé" else "Parcours des dossiers Freebox masqué")
        }
    }

    fun pushSearchHistory(query: String) {
        viewModelScope.launch { repo.pushSearchQuery(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { repo.clearSearchHistory() }
    }

    /** Relance le ping de toutes les sources, a la demande. */
    fun pingSourcesNow() {
        lastHealthProbe = 0L
        val settings = _state.value.settings
        probeSources(settings.enabledSources(), settings.archiveEnabled)
        message("Test des trackers lancé")
    }

    /** Met en pause tous les transferts du telephone. */
    fun pauseAllPhoneDownloads() {
        val active = engine.downloads.value.filter { it.isActive }
        if (active.isEmpty()) {
            message("Aucun téléchargement en cours")
            return
        }
        active.forEach { engine.pause(it.id) }
        message("${active.size} téléchargement(s) en pause")
    }

    /** Reprend tous les transferts du telephone en pause. */
    fun resumeAllPhoneDownloads() {
        if (!networkAllowsDownload()) return
        val paused = engine.downloads.value.filter {
            !it.isDone && it.state == PhoneDownload.STATE_PAUSED
        }
        if (paused.isEmpty()) {
            message("Aucun téléchargement en pause")
            return
        }
        paused.forEach { engine.resume(it.id) }
        PhoneDownloadsService.start(getApplication())
        message("${paused.size} téléchargement(s) repris")
    }

    /**
     * Lien recu depuis une autre application (partage, magnet, fichier .torrent).
     *
     * Avec deux destinations possibles, la bibliotheque demande laquelle utiliser :
     * le texte est transmis au dialogue d'ajout, deja rempli.
     */
    fun importSharedText(text: String) {
        val lines = parseSourceLines(text)
        if (lines.isEmpty()) {
            message("Lien non reconnu : magnet ou adresse .torrent attendu")
            return
        }
        val targets = _state.value.settings.downloadTargets
        when {
            TARGET_FREEBOX in targets && TARGET_PHONE in targets -> {
                _state.update { it.copy(sharedSources = lines.joinToString("\n"), requestedTab = 1) }
            }
            TARGET_FREEBOX in targets -> addManualSources(text, TARGET_FREEBOX, getApplication())
            else -> addManualSources(text, TARGET_PHONE, getApplication())
        }
    }

    fun consumeSharedSources() {
        _state.update { it.copy(sharedSources = null) }
    }

    fun consumeRequestedTab() {
        _state.update { it.copy(requestedTab = null) }
    }

    /** Traite un intent entrant : partage d'un lien, magnet, ou lecture depuis une notification. */
    fun handleIncomingIntent(context: Context, intent: Intent?) {
        if (intent == null) return
        val playId = intent.getStringExtra(DownloadNotifier.EXTRA_PLAY_PHONE)
        if (!playId.isNullOrBlank()) {
            val download = _state.value.phoneDownloads.firstOrNull { it.id == playId }
            if (download != null) {
                playPhoneDownload(context, download)
            } else {
                message("Fichier introuvable : il a peut-être été supprimé")
                _state.update { it.copy(requestedTab = 1) }
            }
            return
        }
        intent.getIntExtra(DownloadNotifier.EXTRA_TAB, -1).takeIf { it >= 0 }?.let { requested ->
            _state.update { it.copy(requestedTab = requested) }
        }
        val text = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        if (!text.isNullOrBlank()) importSharedText(text)
    }

    /** Journal + configuration sans secret, pret a etre partage pour un rapport de bug. */
    fun shareLogs(context: Context) {
        val settings = _state.value.settings
        val text = buildString {
            appendLine("S3ARCH ${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})")
            appendLine(
                "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) — " +
                    "${Build.MANUFACTURER} ${Build.MODEL}",
            )
            appendLine("Trackers actifs : " + settings.enabledSources().joinToString(", ") { it.label })
            appendLine("Freebox : " + if (settings.freeboxConfigured) "configurée" else "non configurée")
            appendLine("Dossier téléphone : " + engine.storageLabel.ifBlank { "aucun" })
            appendLine("Espace libre : " + formatBytes(engine.freeBytes()))
            appendLine("Téléchargements téléphone : ${_state.value.phoneDownloads.size}")
            appendLine("Transferts Freebox : ${_state.value.tracked.size}")
            appendLine("----------------------------------------")
            append(AppLog.asText().takeLast(30_000))
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Journal S3ARCH ${BuildConfig.VERSION_NAME}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(send, "Envoyer le journal").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { message("Aucune application pour envoyer le journal") }
    }

    /**
     * Surveille le reseau : au retour du Wi-Fi, les transferts en pause repartent.
     *
     * Sans cela, un transfert bloque en 4G (reglage « Wi-Fi uniquement ») attendait
     * une action manuelle alors que le Wi-Fi etait revenu.
     */
    private fun watchNetwork() {
        if (networkCallback != null) return
        val manager = getApplication<Application>()
            .getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val settings = _state.value.settings
                if (!settings.wifiOnlyDownloads || !settings.resumeOnWifi) return
                val caps = manager.getNetworkCapabilities(network) ?: return
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return
                val paused = engine.downloads.value.filter {
                    !it.isDone && it.state == PhoneDownload.STATE_PAUSED
                }
                if (paused.isEmpty()) return
                AppLog.info("Téléphone", "Wi-Fi revenu : reprise de ${paused.size} téléchargement(s)")
                paused.forEach { engine.resume(it.id) }
                PhoneDownloadsService.start(getApplication())
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
        networkCallback = callback
    }

    override fun onCleared() {
        networkCallback?.let { callback ->
            runCatching {
                getApplication<Application>()
                    .getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(callback)
            }
        }
        networkCallback = null
        super.onCleared()
    }

    fun message(text: String) {
        _state.update { it.copy(message = text) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun reportError(text: String) = message(text)
}
