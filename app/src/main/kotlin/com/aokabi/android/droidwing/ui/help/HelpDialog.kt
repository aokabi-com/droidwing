package com.aokabi.android.droidwing.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aokabi.android.droidwing.R

private val Topics = listOf(
    R.string.help_search_title to R.string.help_search,
    R.string.help_web_title to R.string.help_web,
    R.string.help_epwing_title to R.string.help_epwing,
    R.string.help_lists_title to R.string.help_lists,
)

/**
 * How to use the app. Shown once on first launch and from Settings;
 * [onOpenDictionaries] adds a shortcut to the Dictionaries tab.
 */
@Composable
fun HelpDialog(onDismiss: () -> Unit, onOpenDictionaries: (() -> Unit)? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.help)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                for ((title, body) in Topics) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        dismissButton = onOpenDictionaries?.let {
            { TextButton(onClick = it) { Text(stringResource(R.string.manage_dictionaries)) } }
        },
    )
}
