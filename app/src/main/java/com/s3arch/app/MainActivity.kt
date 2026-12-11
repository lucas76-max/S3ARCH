package com.s3arch.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.s3arch.app.ui.AppRoot
import com.s3arch.app.ui.S3archViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: S3archViewModel by viewModels()

    /** Dernier intent recu : partage d'un lien, magnet, ou lecture depuis une notification. */
    private val incoming = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        incoming.value = intent
        setContent {
            AppRoot(viewModel, incoming)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming.value = intent
    }
}
