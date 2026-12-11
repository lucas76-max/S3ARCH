package com.s3arch.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.s3arch.app.torrent.PhoneDownload
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "s3arch")

/** Persistance des cles API, des reglages et de la liste des telechargements suivis. */
class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            c411Key = prefs[KEY_C411] ?: "",
            c411Url = prefs[URL_C411] ?: Tracker.C411.defaultUrl,
            tr4kerKey = prefs[KEY_TR4KER] ?: "",
            tr4kerUrl = prefs[URL_TR4KER] ?: Tracker.TR4KER.defaultUrl,
            v3xKey = prefs[KEY_V3X] ?: "",
            v3xUrl = prefs[URL_V3X] ?: Tracker.V3X.defaultUrl,
            astraTorrentKey = prefs[KEY_ASTRA] ?: "",
            astraTorrentUrl = prefs[URL_ASTRA] ?: Tracker.ASTRATORRENT.defaultUrl,
            yggRebornKey = prefs[KEY_YGG] ?: "",
            yggRebornUrl = prefs[URL_YGG] ?: Tracker.YGG_REBORN.defaultUrl,
            zxxClubKey = prefs[KEY_ZXX] ?: "",
            zxxClubUrl = prefs[URL_ZXX] ?: Tracker.ZXX_CLUB.defaultUrl,
            enabledTrackers = prefs[ENABLED] ?: Tracker.entries.map { it.id }.toSet(),
            customTrackers = decodeCustom(prefs[CUSTOM]),
            freeboxHost = prefs[FB_HOST] ?: "mafreebox.freebox.fr",
            freeboxApiBase = prefs[FB_BASE] ?: "/api/v8",
            freeboxApiVersion = prefs[FB_VERSION] ?: "8",
            freeboxAppToken = prefs[FB_TOKEN] ?: "",
            // Migration : l'ancien chemin (« /Disque dur/S3ARCH ») ne correspondait pas
            // au dossier affiche. On le remplace par le dossier standard de la Freebox.
            freeboxDownloadDir = prefs[FB_DIR]
                ?.trim()
                ?.takeUnless { it.trimEnd('/') == FreeboxPaths.LEGACY_DEFAULT_DIR }
                ?: FreeboxPaths.DEFAULT_DIR,
            onboardingDone = prefs[ONBOARDING] ?: false,
            dynamicColor = prefs[DYNAMIC_COLOR] ?: true,
            accentColor = prefs[ACCENT_COLOR] ?: "azure",
            ignoredUpdateVersion = prefs[IGNORED_UPDATE] ?: "",
            sortMode = SortMode.fromId(prefs[SORT_MODE]),
            enabledTypes = prefs[TYPES] ?: emptySet(),
            hideZeroSeeders = prefs[HIDE_ZERO_SEEDERS] ?: true,
            vpnEnabled = prefs[VPN_ENABLED] ?: false,
            vpnPromptAnswered = prefs[VPN_ANSWERED] ?: false,
            vpnConfig = prefs[VPN_CONFIG] ?: "",
            vpnLogin = prefs[VPN_LOGIN] ?: "s3arch",
            freeboxLanIp = prefs[FB_LAN_IP] ?: "",
            downloadTargets = prefs[TARGETS_DOWNLOAD]
                ?.filter { it == TARGET_PHONE || it == TARGET_FREEBOX }
                ?.toSet()
                ?.takeIf { it.isNotEmpty() }
                ?: setOf(TARGET_PHONE),
            phoneTreeUri = prefs[PHONE_TREE] ?: "",
            seedAfterDownload = prefs[SEED_AFTER] ?: false,
            // Cles ajoutees apres coup : une installation existante les lit a leur
            // valeur par defaut, rien n'est efface.
            tmdbKey = prefs[TMDB_KEY] ?: "",
            filters = SearchFilterCodec.decode(prefs[FILTERS]),
            themeMode = ThemeMode.fromId(prefs[THEME_MODE]),
            bottomBarStyle = BottomBarStyle.fromId(prefs[BOTTOM_BAR]),
            rawgKey = prefs[RAWG_KEY] ?: "",
            enabledMetadata = prefs[ENABLED_METADATA] ?: MetadataSource.defaultEnabled,
            archiveEnabled = prefs[ARCHIVE_ENABLED] ?: true,
            openSubtitlesKey = prefs[OPENSUBTITLES_KEY] ?: "",
            subtitleLanguages = prefs[SUBTITLE_LANGUAGES] ?: "fr,en",
            wifiOnlyDownloads = prefs[WIFI_ONLY] ?: false,
            librarySort = LibrarySort.fromId(prefs[LIBRARY_SORT]),
            updateChannel = UpdateChannel.fromId(prefs[UPDATE_CHANNEL]),
            nightOnlyDownloads = prefs[NIGHT_ONLY] ?: false,
            batteryLimit = prefs[BATTERY_LIMIT] ?: 0,
            resumeOnWifi = prefs[RESUME_WIFI] ?: true,
            appLockPin = prefs[APP_LOCK] ?: "",
            freeboxBrowseEnabled = prefs[FB_BROWSE] ?: false,
            searchHistory = decodeHistory(prefs[SEARCH_HISTORY]),
            playerSpeed = prefs[PLAYER_SPEED] ?: 1f,
            playerSeekSeconds = prefs[PLAYER_SEEK] ?: 10,
            playerFontScale = prefs[PLAYER_FONT] ?: 1f,
            playerAudioLang = prefs[PLAYER_AUDIO] ?: "",
            playerSubtitleLang = prefs[PLAYER_SUB] ?: "",
        )
    }

    /** Cle rawg.io (jeux video). */
    suspend fun setRawgKey(value: String) {
        context.dataStore.edit { it[RAWG_KEY] = value.trim() }
    }

    /** Active ou coupe une source de metadonnees. */
    suspend fun toggleMetadata(source: MetadataSource) {
        context.dataStore.edit { prefs ->
            val current = prefs[ENABLED_METADATA] ?: MetadataSource.defaultEnabled
            prefs[ENABLED_METADATA] = if (source.id in current) current - source.id else current + source.id
        }
    }

    /** Cle OpenSubtitles.com (recherche de sous-titres). */
    suspend fun setOpenSubtitlesKey(value: String) {
        context.dataStore.edit { it[OPENSUBTITLES_KEY] = value.trim() }
    }

    /** Canal de mise a jour : stable seulement, ou beta comprise. */
    suspend fun setUpdateChannel(channel: UpdateChannel) {
        context.dataStore.edit { it[UPDATE_CHANNEL] = channel.id }
    }

    /** Transferts du telephone limites a la nuit (23 h - 7 h). */
    suspend fun setNightOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[NIGHT_ONLY] = enabled }
    }

    /** Seuil de batterie sous lequel aucun transfert ne demarre (0 = aucune limite). */
    suspend fun setBatteryLimit(percent: Int) {
        context.dataStore.edit { it[BATTERY_LIMIT] = percent.coerceIn(0, 100) }
    }

    /** Reprise automatique des transferts quand le Wi-Fi revient. */
    suspend fun setResumeOnWifi(enabled: Boolean) {
        context.dataStore.edit { it[RESUME_WIFI] = enabled }
    }

    /** Code de verrouillage (empreinte SHA-256, jamais le code en clair). */
    suspend fun setAppLockPin(hash: String) {
        context.dataStore.edit { it[APP_LOCK] = hash.trim() }
    }

    /** Parcourir les dossiers de la Freebox (facultatif). */
    suspend fun setFreeboxBrowseEnabled(enabled: Boolean) {
        context.dataStore.edit { it[FB_BROWSE] = enabled }
    }

    /** Ajoute un terme a l'historique de recherche (max 8, sans doublon). */
    suspend fun pushSearchQuery(query: String) {
        val term = query.trim()
        if (term.length < 2) return
        context.dataStore.edit { prefs ->
            val current = decodeHistory(prefs[SEARCH_HISTORY])
            val updated = (listOf(term) + current.filterNot { it.equals(term, ignoreCase = true) }).take(8)
            prefs[SEARCH_HISTORY] = updated.joinToString("\n")
        }
    }

    suspend fun clearSearchHistory() {
        context.dataStore.edit { it[SEARCH_HISTORY] = "" }
    }

    /** Reglages du lecteur : vitesse, saut, taille du texte et pistes retenues. */
    suspend fun setPlayerSpeed(speed: Float) {
        context.dataStore.edit { it[PLAYER_SPEED] = speed.coerceIn(0.25f, 3f) }
    }

    suspend fun setPlayerSeekSeconds(seconds: Int) {
        context.dataStore.edit { it[PLAYER_SEEK] = seconds.coerceIn(5, 60) }
    }

    suspend fun setPlayerFontScale(scale: Float) {
        context.dataStore.edit { it[PLAYER_FONT] = scale.coerceIn(0.8f, 1.6f) }
    }

    suspend fun setPlayerAudioLang(lang: String) {
        context.dataStore.edit { it[PLAYER_AUDIO] = lang.trim() }
    }

    suspend fun setPlayerSubtitleLang(lang: String) {
        context.dataStore.edit { it[PLAYER_SUB] = lang.trim() }
    }

    private fun decodeHistory(raw: String?): List<String> =
        raw.orEmpty().split('\n').map { it.trim() }.filter { it.isNotBlank() }.take(8)

    /** Telechargement sur le telephone uniquement sur un reseau non facture. */
    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.dataStore.edit { it[WIFI_ONLY] = enabled }
    }

    /** Ordre d'affichage de la bibliotheque. */
    suspend fun setLibrarySort(mode: LibrarySort) {
        context.dataStore.edit { it[LIBRARY_SORT] = mode.id }
    }

    /** Langues de sous-titres demandees (`fr,en` par defaut). */
    suspend fun setSubtitleLanguages(value: String) {
        context.dataStore.edit { it[SUBTITLE_LANGUAGES] = value.trim().ifBlank { "fr,en" } }
    }

    /** Active ou coupe le tracker Archive.org (sans cle API). */
    suspend fun setArchiveEnabled(enabled: Boolean) {
        context.dataStore.edit { it[ARCHIVE_ENABLED] = enabled }
    }

    /** Fond choisi dans la page Theme. */
    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[THEME_MODE] = mode.id }
    }

    /** Barre de navigation : pastille flottante ou barre classique. */
    suspend fun setBottomBarStyle(style: BottomBarStyle) {
        context.dataStore.edit { it[BOTTOM_BAR] = style.id }
    }

    /** Cle TMDB facultative (affiches et descriptions). */
    suspend fun setTmdbKey(value: String) {
        context.dataStore.edit { it[TMDB_KEY] = value.trim() }
    }

    suspend fun saveFilters(filters: SearchFilters) {
        context.dataStore.edit { it[FILTERS] = SearchFilterCodec.encode(filters) }
    }

    /**
     * Applique une configuration importee.
     *
     * Seules les valeurs non vides ecrasent l'existant pour les textes sensibles
     * (jeton Freebox, VPN, dossier du telephone) : un fichier partiel ne peut pas
     * effacer une autorisation deja obtenue.
     */
    suspend fun applyConfig(config: S3archConfig) {
        context.dataStore.edit { prefs ->
            config.trackerKeys.forEach { (id, value) ->
                Tracker.fromId(id)?.let { prefs[keyPreference(it)] = value.trim() }
            }
            config.trackerUrls.forEach { (id, value) ->
                if (value.isNotBlank()) Tracker.fromId(id)?.let { prefs[urlPreference(it)] = value.trim() }
            }
            prefs[CUSTOM] = encodeCustom(config.customTrackers)
            val enabled = config.enabledTrackers.filter { id ->
                Tracker.fromId(id) != null || config.customTrackers.any { it.id == id }
            }.toSet()
            prefs[ENABLED] = enabled.ifEmpty { Tracker.entries.map { it.id }.toSet() }
            prefs[TMDB_KEY] = config.tmdbKey.trim()
            prefs[FILTERS] = SearchFilterCodec.encode(config.filters)
            prefs[SORT_MODE] = SortMode.fromId(config.sortMode).id
            prefs[TYPES] = config.enabledTypes
            prefs[HIDE_ZERO_SEEDERS] = config.hideZeroSeeders
            prefs[DYNAMIC_COLOR] = config.dynamicColor
            prefs[ACCENT_COLOR] = config.accentColor
            prefs[THEME_MODE] = ThemeMode.fromId(config.themeMode).id
            prefs[BOTTOM_BAR] = BottomBarStyle.fromId(config.bottomBarStyle).id
            prefs[RAWG_KEY] = config.rawgKey.trim()
            prefs[ENABLED_METADATA] = config.enabledMetadata
                .filter { MetadataSource.fromId(it) != null }
                .toSet()
                .ifEmpty { MetadataSource.defaultEnabled }
            prefs[ARCHIVE_ENABLED] = config.archiveEnabled
            if (config.openSubtitlesKey.isNotBlank()) prefs[OPENSUBTITLES_KEY] = config.openSubtitlesKey.trim()
            prefs[SUBTITLE_LANGUAGES] = config.subtitleLanguages.ifBlank { "fr,en" }
            prefs[WIFI_ONLY] = config.wifiOnlyDownloads
            prefs[LIBRARY_SORT] = LibrarySort.fromId(config.librarySort).id
            prefs[UPDATE_CHANNEL] = UpdateChannel.fromId(config.updateChannel).id
            prefs[NIGHT_ONLY] = config.nightOnlyDownloads
            prefs[BATTERY_LIMIT] = config.batteryLimit.coerceIn(0, 100)
            prefs[RESUME_WIFI] = config.resumeOnWifi
            prefs[FB_BROWSE] = config.freeboxBrowseEnabled
            val targets = config.downloadTargets
                .filter { it == TARGET_PHONE || it == TARGET_FREEBOX }
                .toSet()
            prefs[TARGETS_DOWNLOAD] = targets.ifEmpty { setOf(TARGET_PHONE) }
            prefs[SEED_AFTER] = config.seedAfterDownload
            if (config.phoneTreeUri.isNotBlank()) prefs[PHONE_TREE] = config.phoneTreeUri.trim()
            if (config.freeboxHost.isNotBlank()) prefs[FB_HOST] = config.freeboxHost.trim()
            if (config.freeboxApiBase.isNotBlank()) prefs[FB_BASE] = config.freeboxApiBase.trim()
            if (config.freeboxApiVersion.isNotBlank()) prefs[FB_VERSION] = config.freeboxApiVersion.trim()
            if (config.freeboxAppToken.isNotBlank()) prefs[FB_TOKEN] = config.freeboxAppToken.trim()
            if (config.freeboxDownloadDir.isNotBlank()) prefs[FB_DIR] = config.freeboxDownloadDir.trim()
            if (config.freeboxLanIp.isNotBlank()) prefs[FB_LAN_IP] = config.freeboxLanIp.trim()
            if (config.vpnConfig.isNotBlank()) {
                prefs[VPN_CONFIG] = config.vpnConfig
                prefs[VPN_LOGIN] = config.vpnLogin.ifBlank { "s3arch" }
                prefs[VPN_ANSWERED] = true
            }
        }
    }

    suspend fun setSeedAfterDownload(enabled: Boolean) {
        context.dataStore.edit { it[SEED_AFTER] = enabled }
    }

    suspend fun setDownloadTargets(targets: Set<String>) {
        val clean = targets.filter { it == TARGET_PHONE || it == TARGET_FREEBOX }.toSet()
        context.dataStore.edit { it[TARGETS_DOWNLOAD] = clean.ifEmpty { setOf(TARGET_PHONE) } }
    }

    suspend fun setPhoneTreeUri(uri: String) {
        context.dataStore.edit { it[PHONE_TREE] = uri.trim() }
    }

    suspend fun saveApiKeys(keys: Map<Tracker, String>, urls: Map<Tracker, String>) {
        context.dataStore.edit { prefs ->
            keys.forEach { (tracker, value) -> prefs[keyPreference(tracker)] = value.trim() }
            urls.forEach { (tracker, value) -> prefs[urlPreference(tracker)] = value.trim() }
        }
    }

    private fun keyPreference(tracker: Tracker) = when (tracker) {
        Tracker.C411 -> KEY_C411
        Tracker.TR4KER -> KEY_TR4KER
        Tracker.V3X -> KEY_V3X
        Tracker.ASTRATORRENT -> KEY_ASTRA
        Tracker.YGG_REBORN -> KEY_YGG
        Tracker.ZXX_CLUB -> KEY_ZXX
    }

    private fun urlPreference(tracker: Tracker) = when (tracker) {
        Tracker.C411 -> URL_C411
        Tracker.TR4KER -> URL_TR4KER
        Tracker.V3X -> URL_V3X
        Tracker.ASTRATORRENT -> URL_ASTRA
        Tracker.YGG_REBORN -> URL_YGG
        Tracker.ZXX_CLUB -> URL_ZXX
    }

    suspend fun setEnabledTrackers(ids: Set<String>) {
        context.dataStore.edit { it[ENABLED] = ids }
    }

    suspend fun addCustomTracker(label: String, url: String, key: String) {
        context.dataStore.edit { prefs ->
            val current = decodeCustom(prefs[CUSTOM])
            val tracker = CustomTracker(
                id = "custom-" + UUID.randomUUID().toString().take(8),
                label = label.trim(),
                url = url.trim(),
                key = key.trim(),
            )
            prefs[CUSTOM] = encodeCustom(current + tracker)
            prefs[ENABLED] = (prefs[ENABLED] ?: Tracker.entries.map { it.id }.toSet()) + tracker.id
        }
    }

    suspend fun removeCustomTracker(id: String) {
        context.dataStore.edit { prefs ->
            val current = decodeCustom(prefs[CUSTOM])
            prefs[CUSTOM] = encodeCustom(current.filterNot { it.id == id })
            prefs[ENABLED] = (prefs[ENABLED] ?: emptySet()) - id
        }
    }

    suspend fun saveFreebox(host: String, apiBase: String, apiVersion: String, appToken: String, downloadDir: String) {
        context.dataStore.edit { prefs ->
            prefs[FB_HOST] = host.trim()
            prefs[FB_BASE] = apiBase.trim()
            prefs[FB_VERSION] = apiVersion.trim()
            if (appToken.isNotBlank()) prefs[FB_TOKEN] = appToken.trim()
            prefs[FB_DIR] = downloadDir.trim()
        }
    }

    suspend fun setDownloadDir(dir: String) {
        context.dataStore.edit { it[FB_DIR] = dir.trim() }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAccentColor(id: String) {
        context.dataStore.edit { it[ACCENT_COLOR] = id }
    }

    /** Mise a jour ignoree : le bandeau ne revient plus pour cette version. */
    suspend fun setIgnoredUpdateVersion(version: String) {
        context.dataStore.edit { it[IGNORED_UPDATE] = version.trim() }
    }

    /** Masque les torrents sans seeder dans la liste de resultats. */
    suspend fun setHideZeroSeeders(hide: Boolean) {
        context.dataStore.edit { it[HIDE_ZERO_SEEDERS] = hide }
    }

    suspend fun setSortMode(mode: SortMode) {
        context.dataStore.edit { it[SORT_MODE] = mode.id }
    }

    suspend fun setEnabledTypes(types: Set<String>) {
        context.dataStore.edit { it[TYPES] = types }
    }

    suspend fun completeOnboarding() {
        context.dataStore.edit { it[ONBOARDING] = true }
    }

    /** Enregistre la configuration VPN et marque la proposition comme traitee. */
    suspend fun saveVpnConfig(config: String, login: String) {
        context.dataStore.edit { prefs ->
            prefs[VPN_CONFIG] = config
            prefs[VPN_LOGIN] = login
            prefs[VPN_ANSWERED] = true
        }
    }

    suspend fun setVpnEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[VPN_ENABLED] = enabled
            prefs[VPN_ANSWERED] = true
        }
    }

    /** L'utilisateur refuse la proposition : on ne la represente plus. */
    suspend fun dismissVpnPrompt() {
        context.dataStore.edit { it[VPN_ANSWERED] = true }
    }

    suspend fun saveLanIp(ip: String) {
        if (ip.isBlank()) return
        context.dataStore.edit { it[FB_LAN_IP] = ip.trim() }
    }

    private val trackedKey = stringPreferencesKey("tracked_downloads")

    val downloads: Flow<List<TrackedDownload>> = context.dataStore.data.map { prefs ->
        val raw = prefs[trackedKey] ?: return@map emptyList()
        runCatching {
            json.decodeFromString(ListSerializer(TrackedDownload.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    suspend fun addDownload(download: TrackedDownload) {
        context.dataStore.edit { prefs ->
            val current = runCatching {
                json.decodeFromString(ListSerializer(TrackedDownload.serializer()), prefs[trackedKey] ?: "[]")
            }.getOrDefault(emptyList())
            val updated = (listOf(download) + current.filterNot { it.taskId == download.taskId }).take(60)
            prefs[trackedKey] = json.encodeToString(ListSerializer(TrackedDownload.serializer()), updated)
        }
    }

    suspend fun removeDownload(taskId: String) {
        context.dataStore.edit { prefs ->
            val current = runCatching {
                json.decodeFromString(ListSerializer(TrackedDownload.serializer()), prefs[trackedKey] ?: "[]")
            }.getOrDefault(emptyList())
            prefs[trackedKey] = json.encodeToString(
                ListSerializer(TrackedDownload.serializer()),
                current.filterNot { it.taskId == taskId },
            )
        }
    }

    private val phoneDownloadsKey = stringPreferencesKey("phone_downloads")

    val phoneDownloads: Flow<List<PhoneDownload>> = context.dataStore.data.map { prefs ->
        val raw = prefs[phoneDownloadsKey] ?: return@map emptyList()
        runCatching {
            json.decodeFromString(ListSerializer(PhoneDownload.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    suspend fun savePhoneDownloads(items: List<PhoneDownload>) {
        val payload = json.encodeToString(
            ListSerializer(PhoneDownload.serializer()),
            items.take(80),
        )
        context.dataStore.edit { it[phoneDownloadsKey] = payload }
    }

    private fun decodeCustom(raw: String?): List<CustomTracker> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(CustomTracker.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun encodeCustom(trackers: List<CustomTracker>): String =
        json.encodeToString(ListSerializer(CustomTracker.serializer()), trackers)

    private companion object {
        val KEY_C411 = stringPreferencesKey("c411_key")
        val KEY_TR4KER = stringPreferencesKey("tr4ker_key")
        val KEY_V3X = stringPreferencesKey("v3x_key")
        val KEY_ASTRA = stringPreferencesKey("astratorrent_key")
        val KEY_YGG = stringPreferencesKey("yggreborn_key")
        val KEY_ZXX = stringPreferencesKey("zxxclub_key")
        val URL_C411 = stringPreferencesKey("c411_url")
        val URL_TR4KER = stringPreferencesKey("tr4ker_url")
        val URL_V3X = stringPreferencesKey("v3x_url")
        val URL_ASTRA = stringPreferencesKey("astratorrent_url")
        val URL_YGG = stringPreferencesKey("yggreborn_url")
        val URL_ZXX = stringPreferencesKey("zxxclub_url")
        val ENABLED = stringSetPreferencesKey("enabled_trackers")
        val CUSTOM = stringPreferencesKey("custom_trackers")
        val FB_HOST = stringPreferencesKey("freebox_host")
        val FB_BASE = stringPreferencesKey("freebox_api_base")
        val FB_VERSION = stringPreferencesKey("freebox_version")
        val FB_TOKEN = stringPreferencesKey("freebox_app_token")
        val FB_DIR = stringPreferencesKey("freebox_download_dir")
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val IGNORED_UPDATE = stringPreferencesKey("ignored_update_version")
        val SORT_MODE = stringPreferencesKey("sort_mode")
        val TYPES = stringSetPreferencesKey("enabled_types")
        val HIDE_ZERO_SEEDERS = booleanPreferencesKey("hide_zero_seeders")
        val VPN_ENABLED = booleanPreferencesKey("vpn_enabled")
        val VPN_ANSWERED = booleanPreferencesKey("vpn_prompt_answered")
        val VPN_CONFIG = stringPreferencesKey("vpn_config")
        val VPN_LOGIN = stringPreferencesKey("vpn_login")
        val FB_LAN_IP = stringPreferencesKey("freebox_lan_ip")
        val TARGETS_DOWNLOAD = stringSetPreferencesKey("download_targets")
        val PHONE_TREE = stringPreferencesKey("phone_tree_uri")
        val SEED_AFTER = booleanPreferencesKey("seed_after_download")
        val TMDB_KEY = stringPreferencesKey("tmdb_key")
        val FILTERS = stringPreferencesKey("search_filters")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val BOTTOM_BAR = stringPreferencesKey("bottom_bar_style")
        val RAWG_KEY = stringPreferencesKey("rawg_key")
        val ENABLED_METADATA = stringSetPreferencesKey("enabled_metadata")
        val ARCHIVE_ENABLED = booleanPreferencesKey("archive_enabled")
        val OPENSUBTITLES_KEY = stringPreferencesKey("opensubtitles_key")
        val SUBTITLE_LANGUAGES = stringPreferencesKey("subtitle_languages")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val LIBRARY_SORT = stringPreferencesKey("library_sort")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val NIGHT_ONLY = booleanPreferencesKey("night_only_downloads")
        val BATTERY_LIMIT = intPreferencesKey("battery_limit")
        val RESUME_WIFI = booleanPreferencesKey("resume_on_wifi")
        val APP_LOCK = stringPreferencesKey("app_lock_pin")
        val FB_BROWSE = booleanPreferencesKey("freebox_browse_enabled")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val PLAYER_SPEED = floatPreferencesKey("player_speed")
        val PLAYER_SEEK = intPreferencesKey("player_seek_seconds")
        val PLAYER_FONT = floatPreferencesKey("player_font_scale")
        val PLAYER_AUDIO = stringPreferencesKey("player_audio_lang")
        val PLAYER_SUB = stringPreferencesKey("player_subtitle_lang")
    }
}
