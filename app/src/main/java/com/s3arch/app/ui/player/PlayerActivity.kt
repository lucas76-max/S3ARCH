package com.s3arch.app.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.s3arch.app.data.PositionStore
import com.s3arch.app.data.SettingsRepository
import com.s3arch.app.data.SubtitleClient
import com.s3arch.app.data.SubtitleFiles
import com.s3arch.app.ui.theme.S3ARCHTheme
import com.s3arch.app.util.AppLog
import com.s3arch.app.util.VlcLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lecteur video integre (Media3 / ExoPlayer).
 *
 * Il lit le flux HTTP local publie par le proxy de l'application, exactement comme VLC :
 * le proxy ajoute l'authentification Freebox et sert le fichier en 127.0.0.1. L'interet
 * est de ne plus dependre du comportement opaque de VLC : chaque echec devient un code
 * lisible dans l'application et dans les journaux.
 *
 * Options de lecture : choix de la piste audio, sous-titres (internes au fichier,
 * fichiers voisins du telechargement, fichier choisi sur l'appareil ou OpenSubtitles),
 * chapitres du MKV, image dans l'image, et reprise a la position quittee.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_URL = "s3arch.url"
        private const val EXTRA_TITLE = "s3arch.title"
        private const val EXTRA_PLAY_ID = "s3arch.playId"
        private const val EXTRA_QUERY = "s3arch.query"
        private const val EXTRA_SUBS = "s3arch.subs"
        private const val EXTRA_SUB_LABELS = "s3arch.subLabels"
        private const val EXTRA_OS_KEY = "s3arch.osKey"
        private const val EXTRA_LANGS = "s3arch.langs"

        fun start(
            context: Context,
            url: String,
            title: String,
            playId: String = "",
            query: String = title,
            subtitles: List<Pair<String, String>> = emptyList(),
            openSubtitlesKey: String = "",
            subtitleLanguages: String = "fr,en",
        ) {
            context.startActivity(
                Intent(context, PlayerActivity::class.java).apply {
                    putExtra(EXTRA_URL, url)
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_PLAY_ID, playId)
                    putExtra(EXTRA_QUERY, query)
                    putExtra(EXTRA_OS_KEY, openSubtitlesKey)
                    putExtra(EXTRA_LANGS, subtitleLanguages)
                    putStringArrayListExtra(EXTRA_SUBS, ArrayList(subtitles.map { it.second }))
                    putStringArrayListExtra(
                        EXTRA_SUB_LABELS,
                        ArrayList(subtitles.map { it.first }),
                    )
                },
            )
        }
    }

    /** Vrai pendant l'image dans l'image : l'interface du lecteur doit disparaitre. */
    private var pip by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val playId = intent.getStringExtra(EXTRA_PLAY_ID).orEmpty()
        val query = intent.getStringExtra(EXTRA_QUERY).orEmpty().ifBlank { title }
        val osKey = intent.getStringExtra(EXTRA_OS_KEY).orEmpty()
        val languages = intent.getStringExtra(EXTRA_LANGS).orEmpty().ifBlank { "fr,en" }
        val uris = intent.getStringArrayListExtra(EXTRA_SUBS).orEmpty()
        val labels = intent.getStringArrayListExtra(EXTRA_SUB_LABELS).orEmpty()
        val sidecars = uris.mapIndexed { index, uri -> labels.getOrElse(index) { "Sous-titre" } to uri }
        AppLog.info("Lecture", "Lecteur integre : $title")

        setContent {
            S3ARCHTheme(dynamicColor = true) {
                PlayerScreen(
                    url = url,
                    title = title,
                    playId = playId,
                    query = query,
                    sidecars = sidecars,
                    openSubtitlesKey = osKey,
                    languages = languages,
                    pip = pip,
                    onPip = ::enterPip,
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
    }

    private fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build()
        runCatching { enterPictureInPictureMode(params) }
            .onFailure { AppLog.warn("Lecture", "Image dans l'image indisponible : ${it.message}") }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreen(
    url: String,
    title: String,
    playId: String,
    query: String,
    sidecars: List<Pair<String, String>>,
    openSubtitlesKey: String,
    languages: String,
    pip: Boolean,
    onPip: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Ouverture du flux…") }
    // Plein ecran : les barres systeme disparaissent, la barre de titre aussi.
    var fullscreen by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var tracksVersion by remember { mutableIntStateOf(0) }
    var externalSubtitle by remember { mutableStateOf<Pair<String, String>?>(null) }
    var subtitleDisabled by remember { mutableStateOf(false) }

    // Reglages de lecture memorises (vitesse, saut, taille du texte).
    val settingsRepo = remember { SettingsRepository(context) }
    var playerSpeed by remember { mutableFloatStateOf(1f) }
    var seekSeconds by remember { mutableIntStateOf(10) }
    var fontScale by remember { mutableFloatStateOf(1f) }
    var savedAudioLang by remember { mutableStateOf("") }
    var savedSubtitleLang by remember { mutableStateOf("") }
    var restoredTracks by remember { mutableStateOf(false) }
    // Les reglages arrivent apres le premier `onTracksChanged` : on attend leur lecture.
    var settingsLoaded by remember { mutableStateOf(false) }
    var seekMenu by remember { mutableStateOf(false) }
    // Ecran verrouille : la barre disparait, seuls les appuis sur le cadenas comptent.
    var locked by remember { mutableStateOf(false) }

    val positionStore = remember { PositionStore(context) }
    val startPosition = remember(playId) { positionStore.get(playId)?.positionMs ?: 0L }

    val exoPlayer = remember(attempt) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(buildItem(url, null))
            seekTo(startPosition)
            prepare()
            playWhenReady = true
        }
    }

    LaunchedEffect(Unit) {
        val saved = runCatching { settingsRepo.settings.first() }.getOrNull() ?: return@LaunchedEffect
        playerSpeed = saved.playerSpeed
        seekSeconds = saved.playerSeekSeconds
        fontScale = saved.playerFontScale
        savedAudioLang = saved.playerAudioLang
        savedSubtitleLang = saved.playerSubtitleLang
        settingsLoaded = true
        exoPlayer.setPlaybackSpeed(playerSpeed)
    }

    // Une nouvelle instance du lecteur (apres « Réessayer ») reprend la meme vitesse.
    LaunchedEffect(exoPlayer) {
        runCatching { exoPlayer.setPlaybackSpeed(playerSpeed) }
    }

    /** Applique la piste audio et le sous-titre choisis la derniere fois. */
    fun restoreRememberedTracks(tracks: Tracks) {
        if (restoredTracks || !settingsLoaded) return
        if (tracks.groups.isEmpty()) return
        var changed = false
        if (savedAudioLang.isNotBlank()) {
            val group = tracks.groups.firstOrNull { group ->
                group.type == C.TRACK_TYPE_AUDIO &&
                    group.mediaTrackGroup.length > 0 &&
                    group.mediaTrackGroup.getFormat(0).language.equals(savedAudioLang, ignoreCase = true)
            }
            if (group != null) {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
                changed = true
            }
        }
        if (savedSubtitleLang.isNotBlank()) {
            val group = tracks.groups.firstOrNull { group ->
                group.type == C.TRACK_TYPE_TEXT &&
                    group.mediaTrackGroup.length > 0 &&
                    group.mediaTrackGroup.getFormat(0).language.equals(savedSubtitleLang, ignoreCase = true)
            }
            if (group != null) {
                subtitleDisabled = false
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .build()
                changed = true
            }
        }
        if (changed) {
            tracksVersion++
            AppLog.info("Lecture", "Pistes mémorisées appliquées (audio=$savedAudioLang, sous-titres=$savedSubtitleLang)")
        }
        restoredTracks = true
    }

    // Les pistes sont souvent connues avant la lecture des reglages : on reessaie ensuite.
    LaunchedEffect(settingsLoaded) {
        if (settingsLoaded) runCatching { restoreRememberedTracks(exoPlayer.currentTracks) }
    }

    fun savePosition() {
        if (playId.isBlank()) return
        runCatching {
            positionStore.save(playId, exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
        }
    }

    /** Recharge le media avec (ou sans) un sous-titre externe, sans perdre la position. */
    fun attachSubtitle(uri: String?, label: String?) {
        val position = exoPlayer.currentPosition
        val wasPlaying = exoPlayer.playWhenReady
        externalSubtitle = uri?.let { (label ?: "Sous-titre") to it }
        subtitleDisabled = false
        exoPlayer.setMediaItem(buildItem(url, uri, label), position)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = wasPlaying
        tracksVersion++
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                status = when (playbackState) {
                    Player.STATE_BUFFERING -> "Mise en tampon…"
                    Player.STATE_READY -> "Lecture"
                    Player.STATE_ENDED -> "Fin du média"
                    else -> "Ouverture du flux…"
                }
                if (playbackState == Player.STATE_READY) errorMessage = null
                if (playbackState == Player.STATE_ENDED && playId.isNotBlank()) {
                    positionStore.clear(playId)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val message = describe(error)
                errorMessage = message
                AppLog.error("Lecture", "Lecteur intégré : $message")
            }

            override fun onTracksChanged(tracks: Tracks) {
                tracksVersion++
                restoreRememberedTracks(tracks)
            }
        }
        exoPlayer.addListener(listener)
        // Position enregistree toutes les 4 s : une coupure brutale ne perd que ca.
        val ticker = scope.launch {
            while (isActive) {
                savePosition()
                delay(4_000)
            }
        }
        onDispose {
            ticker.cancel()
            savePosition()
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Un film ne doit pas s'eteindre au bout de 30 s.
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Immersion totale : un glissement depuis le bord fait reapparaitre les barres.
    val activity = context as? android.app.Activity
    DisposableEffect(fullscreen) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (fullscreen) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            // En quittant le lecteur, les barres du telephone reviennent toujours.
            if (fullscreen && window != null) {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler {
        when {
            locked -> locked = false
            sheetOpen -> sheetOpen = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view ->
                view.player = exoPlayer
                // Ecran verrouille : la barre de controles ne recoit plus les appuis.
                view.useController = !locked
            },
        )

        // En image dans l'image, seules les images systeme comptent : pas de barre.
        if (!pip) {
            if (locked) {
                // Ecran verrouille : un seul bouton reste actif, pour deverrouiller.
                IconButton(
                    onClick = { locked = false },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50))
                        .padding(4.dp),
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Déverrouiller l'écran",
                        tint = Color.White,
                    )
                }
            } else if (!fullscreen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent),
                            ),
                        )
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            status,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    SpeedControl(speed = playerSpeed) { value ->
                        playerSpeed = value
                        exoPlayer.setPlaybackSpeed(value)
                        scope.launch { settingsRepo.setPlayerSpeed(value) }
                    }
                    IconButton(onClick = { sheetOpen = true }) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = "Sous-titres et pistes",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = onPip) {
                        Icon(
                            Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Image dans l'image",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = { fullscreen = true }) {
                        Icon(
                            Icons.Rounded.Fullscreen,
                            contentDescription = "Lire en plein écran",
                            tint = Color.White,
                        )
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fermer", tint = Color.White)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(8.dp),
                ) {
                    SpeedControl(speed = playerSpeed) { value ->
                        playerSpeed = value
                        exoPlayer.setPlaybackSpeed(value)
                        scope.launch { settingsRepo.setPlayerSpeed(value) }
                    }
                    IconButton(onClick = { sheetOpen = true }) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Sous-titres et pistes",
                            tint = Color.White.copy(alpha = 0.8f),
                        )
                    }
                    IconButton(onClick = { fullscreen = false }) {
                        Icon(
                            Icons.Rounded.FullscreenExit,
                            contentDescription = "Quitter le plein écran",
                            tint = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }

        val error = errorMessage
        if (error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Lecture impossible",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    errorMessage = null
                                    attempt++
                                },
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text("Réessayer")
                            }
                            TextButton(
                                onClick = {
                                    AppLog.info("Lecture", "Repli sur VLC depuis le lecteur intégré")
                                    VlcLauncher.play(context, url, title)
                                },
                            ) {
                                Icon(
                                    Icons.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(8.dp))
                                Text("Lire avec VLC")
                            }
                        }
                    }
                }
            }
        }
    }

    if (sheetOpen) {
        val chapters = remember(url) {
            val path = if (url.startsWith("file://")) runCatching { Uri.parse(url).path }.getOrNull() else null
            MkvChapters.read(path)
        }
        // tracksVersion force la relecture des pistes quand le media change.
        val audioGroups = remember(tracksVersion) {
            exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        }
        val textGroups = remember(tracksVersion) {
            exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val subtitleClient = remember {
            SubtitleClient(File(context.cacheDir, "subtitles"), { openSubtitlesKey })
        }
        var onlineResults by remember { mutableStateOf<List<SubtitleClient.Subtitle>?>(null) }
        var onlineBusy by remember { mutableStateOf(false) }
        var onlineError by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState,
        ) {
            CompositionLocalProvider(LocalPlayerFontScale provides fontScale) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    "Pistes et sous-titres",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                // ---- reglages de lecture (saut, vitesse, taille du texte, verrou)
                Spacer(Modifier.height(10.dp))
                SectionTitle("Lecture")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = {
                        exoPlayer.seekTo((exoPlayer.currentPosition - seekSeconds * 1000L).coerceAtLeast(0L))
                    }) {
                        Icon(
                            Icons.Rounded.FastRewind,
                            contentDescription = "Reculer de $seekSeconds secondes",
                        )
                    }
                    Text("−${seekSeconds} s", style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = {
                        exoPlayer.seekTo(exoPlayer.currentPosition + seekSeconds * 1000L)
                    }) {
                        Icon(
                            Icons.Rounded.FastForward,
                            contentDescription = "Avancer de $seekSeconds secondes",
                        )
                    }
                    Box {
                        TextButton(onClick = { seekMenu = true }) {
                            Text("Pas : ${seekSeconds} s")
                        }
                        DropdownMenu(expanded = seekMenu, onDismissRequest = { seekMenu = false }) {
                            listOf(5, 10, 15, 30, 60).forEach { value ->
                                DropdownMenuItem(
                                    text = { Text("$value s") },
                                    onClick = {
                                        seekMenu = false
                                        seekSeconds = value
                                        scope.launch { settingsRepo.setPlayerSeekSeconds(value) }
                                    },
                                )
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Taille du texte", style = MaterialTheme.typography.labelMedium)
                    TextButton(
                        enabled = fontScale > 0.81f,
                        onClick = {
                            fontScale = (fontScale - 0.1f).coerceAtLeast(0.8f)
                            scope.launch { settingsRepo.setPlayerFontScale(fontScale) }
                        },
                    ) {
                        Text("A−", fontSize = (20 * fontScale).sp)
                    }
                    TextButton(
                        enabled = fontScale < 1.59f,
                        onClick = {
                            fontScale = (fontScale + 0.1f).coerceAtMost(1.6f)
                            scope.launch { settingsRepo.setPlayerFontScale(fontScale) }
                        },
                    ) {
                        Text("A+", fontSize = (20 * fontScale).sp)
                    }
                    TextButton(onClick = {
                        locked = true
                        sheetOpen = false
                    }) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Verrouiller")
                    }
                }

                // ---- piste audio
                if (audioGroups.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    SectionTitle("Piste audio")
                    audioGroups.forEachIndexed { index, group ->
                        val format = group.mediaTrackGroup.getFormat(0)
                        val label = format.label
                            ?: format.language?.uppercase()
                            ?: "Piste ${index + 1}"
                        ChoiceRow(
                            label = label,
                            detail = listOfNotNull(format.language, format.codecs).joinToString(" · ")
                                .ifBlank { null },
                            selected = group.isTrackSelected(0),
                            onClick = {
                                exoPlayer.trackSelectionParameters = exoPlayer
                                    .trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(group.mediaTrackGroup, 0),
                                    )
                                    .build()
                                // La piste audio choisie est retenue pour la prochaine lecture.
                                format.language?.let { lang ->
                                    scope.launch { settingsRepo.setPlayerAudioLang(lang) }
                                }
                                tracksVersion++
                            },
                        )
                    }
                }

                // ---- sous-titres
                Spacer(Modifier.height(14.dp))
                SectionTitle("Sous-titres")
                ChoiceRow(
                    label = "Aucun",
                    detail = null,
                    selected = subtitleDisabled && externalSubtitle == null,
                    onClick = {
                        subtitleDisabled = true
                        exoPlayer.trackSelectionParameters = exoPlayer
                            .trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                        if (externalSubtitle != null) attachSubtitle(null, null)
                        // « Aucun » est retenu aussi : plus de sous-titre impose au prochain lancement.
                        scope.launch { settingsRepo.setPlayerSubtitleLang("") }
                        sheetOpen = false
                    },
                )
                textGroups.forEachIndexed { index, group ->
                    val format = group.mediaTrackGroup.getFormat(0)
                    val label = format.label ?: format.language?.uppercase() ?: "Piste ${index + 1}"
                    ChoiceRow(
                        label = label,
                        detail = "Dans le fichier",
                        selected = externalSubtitle == null && group.isTrackSelected(0),
                        onClick = {
                            subtitleDisabled = false
                            exoPlayer.trackSelectionParameters = exoPlayer
                                .trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(group.mediaTrackGroup, 0),
                                )
                                .build()
                            if (externalSubtitle != null) attachSubtitle(null, null)
                            format.language?.let { lang ->
                                scope.launch { settingsRepo.setPlayerSubtitleLang(lang) }
                            }
                            tracksVersion++
                            sheetOpen = false
                        },
                    )
                }
                sidecars.forEach { (name, uri) ->
                    ChoiceRow(
                        label = name,
                        detail = "Fichier du téléchargement",
                        selected = externalSubtitle?.second == uri,
                        onClick = {
                            attachSubtitle(uri, name)
                            sheetOpen = false
                        },
                    )
                }
                externalSubtitle?.takeIf { subtitle -> sidecars.none { it.second == subtitle.second } }
                    ?.let { (name, _) ->
                        ChoiceRow(
                            label = name,
                            detail = "Sous-titre chargé",
                            selected = true,
                            onClick = { sheetOpen = false },
                        )
                    }

                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                    ) { uri ->
                        if (uri != null) {
                            // Le selecteur ne donne qu'un acces temporaire : on copie dans
                            // le cache pour que le lecteur puisse le relire a tout moment.
                            scope.launch {
                                val copy = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val name = uri.lastPathSegment?.substringAfterLast('/')
                                            ?: "sous-titre.srt"
                                        val target = File(
                                            File(context.cacheDir, "subtitles"),
                                            name,
                                        )
                                        target.parentFile?.mkdirs()
                                        context.contentResolver.openInputStream(uri)?.use { input ->
                                            target.outputStream().use { output -> input.copyTo(output) }
                                        }
                                        target
                                    }.getOrNull()
                                }
                                if (copy != null) attachSubtitle(Uri.fromFile(copy).toString(), copy.name)
                                else AppLog.warn("Sous-titres", "Fichier choisi illisible")
                            }
                        }
                    }
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Text("Choisir un fichier…")
                    }
                    if (onlineResults == null) {
                        TextButton(
                            enabled = !onlineBusy,
                            onClick = {
                                onlineBusy = true
                                onlineError = null
                                scope.launch {
                                    val results = withContext(Dispatchers.IO) {
                                        subtitleClient.search(query, languages)
                                    }
                                    onlineBusy = false
                                    if (subtitleClient.keyRequired) {
                                        onlineError = "Ajoutez une clé OpenSubtitles dans Réglages → Sources"
                                    } else if (results.isEmpty()) {
                                        onlineError = "Aucun sous-titre trouvé pour « $query »"
                                    }
                                    onlineResults = results
                                }
                            },
                        ) {
                            Text("Chercher sur OpenSubtitles")
                        }
                    }
                }
                if (onlineBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text("Recherche…", style = MaterialTheme.typography.labelMedium)
                    }
                }
                onlineError?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                onlineResults?.forEach { subtitle ->
                    ChoiceRow(
                        label = "${subtitle.languageLabel} · ${subtitle.release ?: query}",
                        detail = "${subtitle.downloads} téléchargement(s)",
                        selected = false,
                        onClick = {
                            onlineBusy = true
                            scope.launch {
                                val file = withContext(Dispatchers.IO) {
                                    subtitleClient.download(subtitle, query)
                                }
                                onlineBusy = false
                                if (file != null) {
                                    attachSubtitle(Uri.fromFile(file).toString(), file.name)
                                    sheetOpen = false
                                } else {
                                    onlineError = "Téléchargement impossible (quota OpenSubtitles ?)"
                                }
                            }
                        },
                    )
                }

                // ---- chapitres
                if (chapters.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    SectionTitle("Chapitres")
                    chapters.forEach { chapter ->
                        ChoiceRow(
                            label = chapter.title,
                            detail = formatTime(chapter.startMs),
                            selected = false,
                            onClick = {
                                exoPlayer.seekTo(chapter.startMs)
                                sheetOpen = false
                            },
                        )
                    }
                }
            }
            }
        }
    }
}

/** Facteur de taille choisi pour le texte de la feuille des pistes. */
private val LocalPlayerFontScale = staticCompositionLocalOf { 1f }

/** Vitesses proposees dans le menu du lecteur. */
private val PLAYER_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private fun formatSpeed(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}×" else "$value×"

/** Applique le facteur de taille a un style de texte. */
@Composable
private fun scaledStyle(style: TextStyle, scale: Float): TextStyle {
    if (scale == 1f) return style
    val size = style.fontSize
    val line = style.lineHeight
    return style.copy(
        fontSize = if (size.isSpecified) size * scale else size,
        lineHeight = if (line.isSpecified) line * scale else line,
    )
}

/** Bouton de vitesse avec son menu (« 1× », « 1.25× »…). */
@Composable
private fun SpeedControl(speed: Float, onPick: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text(
                formatSpeed(speed),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PLAYER_SPEEDS.forEach { value ->
                DropdownMenuItem(
                    text = { Text(formatSpeed(value)) },
                    onClick = {
                        open = false
                        onPick(value)
                    },
                    leadingIcon = {
                        if (value == speed) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                        } else {
                            Spacer(Modifier.size(18.dp))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = scaledStyle(MaterialTheme.typography.labelMedium, LocalPlayerFontScale.current),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun ChoiceRow(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = scaledStyle(MaterialTheme.typography.bodyMedium, LocalPlayerFontScale.current),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    detail,
                    style = scaledStyle(MaterialTheme.typography.labelSmall, LocalPlayerFontScale.current),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "Sélectionné",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

/** Construit le media, avec un sous-titre externe optionnel. */
@OptIn(UnstableApi::class)
private fun buildItem(url: String, subtitleUri: String?, subtitleName: String? = null): MediaItem {
    val builder = MediaItem.Builder().setUri(url)
    if (subtitleUri != null) {
        builder.setSubtitleConfigurations(
            listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitleUri))
                    .setMimeType(SubtitleFiles.mimeTypeOf(subtitleName ?: subtitleUri))
                    .setLanguage(SubtitleFiles.languageOf(subtitleName ?: "") ?: "fr")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build(),
            ),
        )
    }
    return builder.build()
}

/** Traduit une erreur ExoPlayer en message exploitable (et journalisable). */
@OptIn(UnstableApi::class)
private fun describe(error: PlaybackException): String {
    val cause = error.cause
    if (cause is HttpDataSource.InvalidResponseCodeException) {
        return "La Freebox a répondu HTTP ${cause.responseCode} sur le flux."
    }
    if (cause is HttpDataSource.HttpDataSourceException) {
        return "Flux interrompu : ${cause.message ?: cause.javaClass.simpleName}"
    }
    return when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
            "Connexion au flux impossible."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Délai dépassé : la Freebox ne répond pas."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        -> "Ce téléphone ne sait pas décoder cette piste (audio ou vidéo). Essaie « Lire avec VLC »."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
            "Format de conteneur non pris en charge par le lecteur intégré."
        else -> "${error.errorCodeName} : ${cause?.message ?: error.message}"
    }
}
