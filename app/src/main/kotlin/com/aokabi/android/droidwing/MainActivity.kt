package com.aokabi.android.droidwing

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.aokabi.android.droidwing.ui.DroidWingRoot
import com.aokabi.android.droidwing.ui.MainViewModel
import com.aokabi.android.droidwing.ui.theme.DroidWingTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsState()
            val current = settings ?: return@setContent
            DroidWingTheme(current.themeMode) {
                Surface {
                    DroidWingRoot(viewModel, current)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Accepts text from the search framework, share sheet and text selection menu. */
    private fun handleIntent(intent: Intent?) {
        val query = when (intent?.action) {
            Intent.ACTION_SEARCH -> intent.getStringExtra(SearchManager.QUERY)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
        if (!query.isNullOrBlank()) viewModel.receiveQuery(query)
    }
}
