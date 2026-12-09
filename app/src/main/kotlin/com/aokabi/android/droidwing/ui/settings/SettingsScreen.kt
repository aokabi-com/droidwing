package com.aokabi.android.droidwing.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aokabi.android.droidwing.BuildConfig
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.Settings
import com.aokabi.android.droidwing.data.ThemeMode
import com.aokabi.android.droidwing.ui.help.HelpDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt

private val MaxHitsOptions = listOf(0, 10, 20, 50, 100, 200)
private val VoiceLanguages = listOf("ja-JP", "en-US", "en-GB", "zh-CN", "zh-TW", "ko-KR", "fr-FR", "de-DE", "es-ES")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val settings = container.settings.settings.collectAsState(null).value ?: return
    val snackbar = remember { SnackbarHostState() }
    val update: ((Settings) -> Settings) -> Unit = { f -> scope.launch { container.settings.update(f) } }

    var choosingTheme by rememberSaveable { mutableStateOf(false) }
    var choosingVoice by rememberSaveable { mutableStateOf(false) }
    var choosingMaxHits by rememberSaveable { mutableStateOf(false) }
    var showingLicense by rememberSaveable { mutableStateOf(false) }
    var showingHelp by rememberSaveable { mutableStateOf(false) }

    val backupDone = stringResource(R.string.backup_done)
    val restoreDone = stringResource(R.string.restore_done)
    val backupFailed = stringResource(R.string.backup_failed)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { container.backup.export(it) }
                }
            }.isSuccess
            snackbar.showSnackbar(if (ok) backupDone else backupFailed)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { container.backup.import(it) }
                }
            }.isSuccess
            snackbar.showSnackbar(if (ok) restoreDone else backupFailed)
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.settings_display))
            ListItem(
                headlineContent = { Text(stringResource(R.string.theme)) },
                supportingContent = { Text(stringResource(settings.themeMode.label())) },
                modifier = Modifier.clickable { choosingTheme = true },
            )
            TextSizeItem(settings.textZoom) { zoom -> update { it.copy(textZoom = zoom) } }
            SwitchItem(
                stringResource(R.string.inline_images),
                stringResource(R.string.inline_images_summary),
                settings.inlineImages,
            ) { v -> update { it.copy(inlineImages = v) } }

            Section(stringResource(R.string.settings_behavior))
            SwitchItem(
                stringResource(R.string.focus_search_on_start),
                stringResource(R.string.focus_search_on_start_summary),
                settings.focusSearchOnStart,
            ) { v -> update { it.copy(focusSearchOnStart = v) } }
            ListItem(
                headlineContent = { Text(stringResource(R.string.max_hits_override)) },
                supportingContent = { Text(maxHitsLabel(settings.maxHits)) },
                modifier = Modifier.clickable { choosingMaxHits = true },
            )
            SwitchItem(
                stringResource(R.string.swipe_between_entries),
                stringResource(R.string.swipe_between_entries_summary),
                settings.swipeBetweenEntries,
            ) { v -> update { it.copy(swipeBetweenEntries = v) } }
            ListItem(
                headlineContent = { Text(stringResource(R.string.voice_search_language)) },
                supportingContent = { Text(settings.voiceSearchLanguage) },
                modifier = Modifier.clickable { choosingVoice = true },
            )

            Section(stringResource(R.string.settings_backup))
            ListItem(
                headlineContent = { Text(stringResource(R.string.backup)) },
                supportingContent = { Text(stringResource(R.string.backup_summary)) },
                modifier = Modifier.clickable { exportLauncher.launch("droidwing-${LocalDate.now()}.json") },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.restore)) },
                supportingContent = { Text(stringResource(R.string.restore_summary)) },
                modifier = Modifier.clickable { importLauncher.launch(arrayOf("*/*")) },
            )

            Section(stringResource(R.string.settings_about))
            ListItem(
                headlineContent = { Text(stringResource(R.string.help)) },
                supportingContent = { Text(stringResource(R.string.help_summary)) },
                modifier = Modifier.clickable { showingHelp = true },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.app_name)) },
                supportingContent = { Text(stringResource(R.string.version, BuildConfig.VERSION_NAME)) },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.eb_library)) },
                supportingContent = { Text(stringResource(R.string.eb_library_credit)) },
                modifier = Modifier.clickable { showingLicense = true },
            )
        }
    }

    if (choosingTheme) {
        ChoiceDialog(
            title = stringResource(R.string.theme),
            options = ThemeMode.entries.map { stringResource(it.label()) },
            selected = settings.themeMode.ordinal,
            onSelect = { i -> update { it.copy(themeMode = ThemeMode.entries[i]) } },
            onDismiss = { choosingTheme = false },
        )
    }
    if (choosingVoice) {
        ChoiceDialog(
            title = stringResource(R.string.voice_search_language),
            options = VoiceLanguages,
            selected = VoiceLanguages.indexOf(settings.voiceSearchLanguage),
            onSelect = { i -> update { it.copy(voiceSearchLanguage = VoiceLanguages[i]) } },
            onDismiss = { choosingVoice = false },
        )
    }
    if (choosingMaxHits) {
        ChoiceDialog(
            title = stringResource(R.string.max_hits_override),
            options = MaxHitsOptions.map { maxHitsLabel(it) },
            selected = MaxHitsOptions.indexOf(settings.maxHits),
            onSelect = { i -> update { it.copy(maxHits = MaxHitsOptions[i]) } },
            onDismiss = { choosingMaxHits = false },
        )
    }
    if (showingHelp) {
        HelpDialog(onDismiss = { showingHelp = false })
    }
    if (showingLicense) {
        val text = remember {
            context.resources.openRawResource(R.raw.eb_license).bufferedReader().use { it.readText() }
        }
        AlertDialog(
            onDismissRequest = { showingLicense = false },
            title = { Text(stringResource(R.string.eb_library)) },
            text = {
                Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = { TextButton(onClick = { showingLicense = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun maxHitsLabel(maxHits: Int) =
    if (maxHits > 0) maxHits.toString() else stringResource(R.string.max_hits_use_dictionary)

private fun ThemeMode.label() = when (this) {
    ThemeMode.System -> R.string.theme_system
    ThemeMode.Light -> R.string.theme_light
    ThemeMode.Dark -> R.string.theme_dark
}

@Composable
private fun Section(title: String) {
    HorizontalDivider()
    Text(
        title,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SwitchItem(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.selectable(selected = checked, role = Role.Switch, onClick = { onChange(!checked) }),
    )
}

@Composable
private fun TextSizeItem(zoom: Int, onChange: (Int) -> Unit) {
    var value by remember(zoom) { mutableFloatStateOf(zoom.toFloat()) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.text_size)) },
        supportingContent = {
            Column {
                Text("${value.roundToInt()}%")
                Slider(
                    value = value,
                    onValueChange = { value = it },
                    onValueChangeFinished = { onChange(value.roundToInt()) },
                    valueRange = 50f..250f,
                    steps = 19,
                )
            }
        },
    )
}

@Composable
private fun ChoiceDialog(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { i, option ->
                    ListItem(
                        leadingContent = { RadioButton(selected = i == selected, onClick = null) },
                        headlineContent = { Text(option) },
                        modifier = Modifier.selectable(selected = i == selected, role = Role.RadioButton) {
                            onSelect(i)
                            onDismiss()
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
