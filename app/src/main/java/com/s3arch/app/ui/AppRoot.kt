package com.s3arch.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.s3arch.app.data.BottomBarStyle
import com.s3arch.app.data.TARGET_FREEBOX
import com.s3arch.app.data.TARGET_PHONE
import com.s3arch.app.data.ThemeMode
import com.s3arch.app.ui.components.DownloadTargetDialog
import com.s3arch.app.ui.components.FloatingPillBar
import com.s3arch.app.ui.components.LargeDownloadDialog
import com.s3arch.app.ui.components.LogoMark
import com.s3arch.app.ui.components.PillTab
import com.s3arch.app.ui.components.UpdateBanner
import com.s3arch.app.ui.components.UpdateDialog
import com.s3arch.app.ui.components.VpnConsentEffect
import com.s3arch.app.ui.theme.S3ARCHTheme
import com.s3arch.app.ui.screens.LibraryScreen
import com.s3arch.app.ui.screens.SearchScreen
import com.s3arch.app.ui.screens.SettingsScreen
import com.s3arch.app.ui.screens.SetupScreen

@Composable
fun AppRoot(vm: S3archViewModel, incoming: MutableState<Intent?>? = null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Lien recu d'une autre application (partage, magnet) ou lecture depuis une
    // notification : traite une seule fois, puis oublie.
    LaunchedEffect(incoming?.value) {
        val intent = incoming?.value ?: return@LaunchedEffect
        vm.handleIncomingIntent(context, intent)
        incoming.value = null
    }

    // Bascule LAN <-> VPN a chaque retour au premier plan, et coupe le tunnel quand
    // l'application passe en arriere-plan (le reste du telephone n'est pas ralenti).
    val lifecycleOwner = ProcessLifecycleOwner.get()
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    vm.applyNetworkMode()
                    // Retour au premier plan : les trackers muets sont retentes.
                    vm.refreshSourceHealth()
                }
                Lifecycle.Event.ON_STOP -> vm.onAppBackground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.loaded) {
        if (state.loaded) {
            vm.applyNetworkMode()
            vm.checkForUpdates()
        }
    }

    LaunchedEffect(state.message) {
        val text = state.message
        if (text != null) {
            snackbarHostState.showSnackbar(text, withDismissAction = true)
            vm.clearMessage()
        }
    }

    val themeMode = state.settings.themeMode
    S3ARCHTheme(
        darkTheme = when (themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK, ThemeMode.AMOLED -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        },
        dynamicColor = state.settings.dynamicColor,
        accentColor = state.settings.accentColor,
        amoled = themeMode == ThemeMode.AMOLED,
    ) {
        VpnConsentEffect(state, vm)
        DownloadTargetDialog(
            request = state.targetPrompt,
            onPhone = { vm.chooseDownloadTarget(TARGET_PHONE) },
            onFreebox = { vm.chooseDownloadTarget(TARGET_FREEBOX) },
            onDismiss = { vm.dismissTargetPrompt() },
        )
        LargeDownloadDialog(
            request = state.sizeWarning,
            onConfirm = { vm.confirmLargeDownload() },
            onDismiss = { vm.dismissLargeDownload() },
        )
        when {
            !state.loaded -> SplashScreen()
            !state.settings.onboardingDone -> SetupScreen(
                state = state,
                vm = vm,
                snackbarHostState = snackbarHostState,
                onFinish = { vm.finishOnboarding() },
            )
            else -> MainScaffold(state = state, vm = vm, snackbarHostState = snackbarHostState)
        }
    }
}

@Composable
private fun MainScaffold(
    state: UiState,
    vm: S3archViewModel,
    snackbarHostState: SnackbarHostState,
) {
    var tab by rememberSaveable { mutableStateOf(0) }

    // Onglet demande de l'exterieur (notification, lien partage).
    LaunchedEffect(state.requestedTab) {
        val requested = state.requestedTab ?: return@LaunchedEffect
        tab = requested
        vm.consumeRequestedTab()
    }

    // Page de reglages demandee depuis la recherche (« Ajouter plus de trackers »).
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    val activeDownloads = state.tasks.values.count { !it.isDone && !it.isError }
    val libraryLabel = if (activeDownloads > 0) "Bibliothèque ($activeDownloads)" else "Bibliothèque"
    val context = LocalContext.current

    UpdateDialog(
        update = state.update,
        visible = state.updateDialogOpen,
        busy = state.updateBusy,
        progress = state.updateProgress,
        onDismiss = { vm.closeUpdateDetails() },
        onInstall = { vm.installUpdate(context) },
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(modifier = Modifier.navigationBarsPadding()) {
                UpdateBanner(
                    update = state.update,
                    onIgnore = { vm.ignoreUpdate() },
                    onOpen = { vm.openUpdateDetails() },
                )
                if (state.settings.bottomBarStyle == BottomBarStyle.PILL) {
                    FloatingPillBar(
                        tabs = listOf(
                            PillTab("Recherche", Icons.Rounded.Search),
                            PillTab(libraryLabel, Icons.Rounded.VideoLibrary),
                            PillTab("Réglages", Icons.Rounded.Settings),
                        ),
                        selected = tab,
                        onSelect = {
                            tab = it
                            settingsPage = null
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                } else {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = {
                        tab = 0
                        settingsPage = null
                    },
                    icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Recherche") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ),
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = {
                        tab = 1
                        settingsPage = null
                    },
                    icon = { Icon(Icons.Rounded.VideoLibrary, contentDescription = null) },
                    label = { Text(libraryLabel) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ),
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = {
                        tab = 2
                        settingsPage = null
                    },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Réglages") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ),
                )
                }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            when (tab) {
                0 -> SearchScreen(
                    state = state,
                    vm = vm,
                    onOpenTrackerSettings = {
                        settingsPage = "sources"
                        tab = 2
                    },
                )
                1 -> LibraryScreen(state, vm)
                else -> SettingsScreen(state, vm, requestedPage = settingsPage)
            }
        }
    }
}

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LogoMark(64)
            Spacer(Modifier.height(18.dp))
            Text("S3ARCH", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(22.dp))
            CircularProgressIndicator(modifier = Modifier.height(26.dp))
        }
    }
}
