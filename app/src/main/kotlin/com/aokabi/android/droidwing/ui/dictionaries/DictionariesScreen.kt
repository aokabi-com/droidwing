package com.aokabi.android.droidwing.ui.dictionaries

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.DictionaryInfo
import com.aokabi.android.droidwing.data.WebDictionaryPresets
import com.aokabi.android.droidwing.data.usesAdvancedRequest
import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.data.db.HttpMethod
import com.aokabi.android.droidwing.ui.lists.ConfirmDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionariesScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val dictionaries by container.library.dictionaries.collectAsState()
    val scanning by container.library.scanning.collectAsState()
    val settings by container.settings.settings.collectAsState(null)

    var editingWeb by remember { mutableStateOf<DictionaryEntity?>(null) }
    var addingWeb by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DictionaryInfo?>(null) }
    var deleting by remember { mutableStateOf<DictionaryInfo?>(null) }
    var needsPermissionFor by rememberSaveable { mutableStateOf<String?>(null) }

    // Re-scan when returning from the permission settings page.
    LifecycleResumeEffect(Unit) {
        if (needsPermissionFor != null && StorageAccess.hasBroadAccess(context)) {
            needsPermissionFor = null
            scope.launch { container.library.refresh() }
        }
        onPauseOrDispose {}
    }

    val addFolder: (String) -> Unit = { path ->
        scope.launch {
            container.settings.update { it.copy(dictionaryFolders = it.dictionaryFolders + path) }
            if (!StorageAccess.canRead(path)) needsPermissionFor = path
            container.library.refresh()
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(StorageAccess::treeUriToPath)?.let(addFolder)
    }
    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            needsPermissionFor = null
            scope.launch { container.library.refresh() }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dictionaries)) },
                actions = {
                    IconButton(enabled = !scanning, onClick = { scope.launch { container.library.refresh() } }) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.rescan))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { addingWeb = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_web_dictionary)) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Box(Modifier.fillMaxWidth()) { if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (dictionaries.isEmpty() && !scanning) {
                item {
                    Text(
                        stringResource(R.string.no_dictionaries_help, container.defaultDictionaryFolder.path),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            itemsIndexed(dictionaries, key = { _, d -> d.id }) { index, dict ->
                DictionaryRow(
                    dict = dict,
                    canMoveUp = index > 0,
                    canMoveDown = index < dictionaries.lastIndex,
                    onEnabledChange = { enabled ->
                        scope.launch { container.database.dictionaries().update(dict.entity.copy(enabled = enabled)) }
                    },
                    onRename = { if (dict.isWeb) editingWeb = dict.entity else renaming = dict },
                    onMove = { delta -> scope.launch { container.database.dictionaries().move(index, index + delta) } },
                    onDelete = { deleting = dict },
                )
            }

            item {
                HorizontalDivider(Modifier.padding(top = 8.dp))
                Text(
                    stringResource(R.string.dictionary_folders),
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                ListItem(
                    leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                    headlineContent = { Text(stringResource(R.string.app_folder)) },
                    supportingContent = { Text(container.defaultDictionaryFolder.path) },
                )
            }
            val folders = settings?.dictionaryFolders.orEmpty().sorted()
            itemsIndexed(folders, key = { _, f -> "folder:$f" }) { _, folder ->
                val readable = StorageAccess.canRead(folder)
                ListItem(
                    leadingContent = {
                        Icon(if (readable) Icons.Default.Folder else Icons.Outlined.FolderOff, contentDescription = null)
                    },
                    headlineContent = { Text(folder) },
                    supportingContent = if (readable) null else {
                        { Text(stringResource(R.string.folder_not_accessible), color = MaterialTheme.colorScheme.error) }
                    },
                    trailingContent = {
                        IconButton(onClick = {
                            scope.launch {
                                container.settings.update { it.copy(dictionaryFolders = it.dictionaryFolders - folder) }
                            }
                        }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_folder)) }
                    },
                    modifier = if (readable) Modifier else Modifier.clickable { needsPermissionFor = folder },
                )
            }
            item {
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                    headlineContent = { Text(stringResource(R.string.add_folder)) },
                    modifier = Modifier.clickable { folderPicker.launch(null) },
                )
            }
        }
    }

    if (addingWeb || editingWeb != null) {
        WebDictionaryDialog(
            initial = editingWeb,
            otherNames = dictionaries.filter { it.id != editingWeb?.id }.map { it.entity.name },
            onDismiss = { addingWeb = false; editingWeb = null },
            onSave = { input ->
                val editing = editingWeb
                addingWeb = false
                editingWeb = null
                scope.launch {
                    val dao = container.database.dictionaries()
                    val base = editing
                        ?: DictionaryEntity(type = DictionaryType.Web, name = "", sortOrder = dao.nextSortOrder())
                    val entity = base.copy(
                        name = input.name,
                        urlTemplate = input.urlTemplate,
                        openExternally = input.openExternally,
                        httpMethod = input.method,
                        httpHeaders = input.headers,
                        httpBody = input.body,
                    )
                    if (editing != null) dao.update(entity) else dao.insert(entity)
                }
            },
        )
    }

    renaming?.let { dict ->
        RenameDialog(
            dict.entity,
            onDismiss = { renaming = null },
            onSave = { name, maxHits ->
                renaming = null
                scope.launch { container.database.dictionaries().update(dict.entity.copy(name = name, maxHits = maxHits)) }
            },
        )
    }

    deleting?.let { dict ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_delete_dictionary, dict.entity.name),
            confirm = stringResource(R.string.delete),
            onConfirm = { scope.launch { container.library.deleteDictionary(dict.id) } },
            onDismiss = { deleting = null },
        )
    }

    needsPermissionFor?.let { path ->
        AlertDialog(
            onDismissRequest = { needsPermissionFor = null },
            title = { Text(stringResource(R.string.storage_permission_title)) },
            text = { Text(stringResource(R.string.storage_permission_message, path)) },
            confirmButton = {
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        context.startActivity(StorageAccess.allFilesAccessIntent(context))
                    } else {
                        legacyPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                }) { Text(stringResource(R.string.grant)) }
            },
            dismissButton = {
                TextButton(onClick = { needsPermissionFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun DictionaryRow(
    dict: DictionaryInfo,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onRename: () -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        leadingContent = {
            Icon(if (dict.isWeb) Icons.Default.Public else Icons.Outlined.Book, contentDescription = null)
        },
        headlineContent = { Text(dict.entity.name) },
        supportingContent = {
            Column {
                // Paths share a long storage prefix; the book folder name identifies it.
                Text(
                    if (dict.isWeb) dict.location else java.io.File(dict.location).name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!dict.available) {
                    Text(stringResource(R.string.dictionary_unavailable), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = dict.entity.enabled, onCheckedChange = onEnabledChange)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.edit)) },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menu = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_up)) },
                            leadingIcon = { Icon(Icons.Default.ArrowUpward, null) },
                            enabled = canMoveUp,
                            onClick = { menu = false; onMove(-1) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.move_down)) },
                            leadingIcon = { Icon(Icons.Default.ArrowDownward, null) },
                            enabled = canMoveDown,
                            onClick = { menu = false; onMove(1) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            leadingIcon = { Icon(Icons.Default.Delete, null) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun RenameDialog(entity: DictionaryEntity, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf(entity.name) }
    var maxHits by rememberSaveable { mutableStateOf(entity.maxHits.toString()) }
    val hits = maxHits.toIntOrNull()?.takeIf { it in 1..1000 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_dictionary)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                OutlinedTextField(
                    maxHits,
                    { maxHits = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.max_hits)) },
                    singleLine = true,
                    isError = hits == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && hits != null, onClick = { onSave(name.trim(), hits!!) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private class WebDictionaryInput(
    val name: String,
    val urlTemplate: String,
    val openExternally: Boolean,
    val method: HttpMethod,
    val headers: String?,
    val body: String?,
)

private const val NO_PRESET = -2
private const val CUSTOM = -1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebDictionaryDialog(
    initial: DictionaryEntity?,
    otherNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (WebDictionaryInput) -> Unit,
) {
    var preset by rememberSaveable {
        mutableStateOf(
            when {
                initial == null -> NO_PRESET
                initial.usesAdvancedRequest -> CUSTOM
                else -> WebDictionaryPresets.indexOfFirst { it.urlTemplate == initial.urlTemplate }
                    .takeIf { it >= 0 } ?: CUSTOM
            },
        )
    }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(initial?.urlTemplate.orEmpty()) }
    var external by rememberSaveable { mutableStateOf(initial?.openExternally ?: false) }
    var method by rememberSaveable { mutableStateOf(initial?.httpMethod ?: HttpMethod.Get) }
    var headers by rememberSaveable { mutableStateOf(initial?.httpHeaders.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(initial?.httpBody.orEmpty()) }
    var presetsOpen by remember { mutableStateOf(false) }
    var editingAdvanced by rememberSaveable { mutableStateOf(false) }
    val presetNames = WebDictionaryPresets.map { stringResource(it.name) }
    val custom = preset == CUSTOM
    // A browser can only be handed a plain GET link.
    val advanced = custom && (method == HttpMethod.Post || headers.isNotBlank())
    val hasQuery = url.contains("%s") || (method == HttpMethod.Post && body.contains("%s"))
    // Names identify dictionaries in lists and search results, so they must not collide.
    val duplicateName = otherNames.any { it.equals(name.trim(), ignoreCase = true) }
    val valid = preset != NO_PRESET && name.isNotBlank() && !duplicateName && hasQuery &&
        (url.startsWith("https://") || url.startsWith("http://"))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial == null) R.string.add_web_dictionary else R.string.edit_dictionary))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExposedDropdownMenuBox(expanded = presetsOpen, onExpandedChange = { presetsOpen = it }) {
                    OutlinedTextField(
                        value = when (preset) {
                            NO_PRESET -> stringResource(R.string.choose_preset)
                            CUSTOM -> stringResource(R.string.preset_custom)
                            else -> presetNames[preset]
                        },
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(presetsOpen) },
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = presetsOpen, onDismissRequest = { presetsOpen = false }) {
                        WebDictionaryPresets.forEachIndexed { i, p ->
                            DropdownMenuItem(
                                text = { Text(presetNames[i]) },
                                onClick = {
                                    preset = i
                                    name = presetNames[i]
                                    url = p.urlTemplate
                                    external = p.openExternally
                                    method = HttpMethod.Get
                                    headers = ""
                                    body = ""
                                    presetsOpen = false
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.preset_custom)) },
                            onClick = {
                                // Keep the chosen preset's URL as a starting point.
                                preset = CUSTOM
                                presetsOpen = false
                            },
                        )
                    }
                }
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    supportingText = if (duplicateName) {
                        { Text(stringResource(R.string.duplicate_dictionary_name)) }
                    } else {
                        null
                    },
                    isError = duplicateName,
                    singleLine = true,
                )
                if (custom) {
                    OutlinedTextField(
                        url,
                        { url = it.trim() },
                        label = { Text(stringResource(R.string.url)) },
                        supportingText = { Text(stringResource(R.string.url_help)) },
                        isError = url.isNotEmpty() && !hasQuery,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(enabled = !advanced) { external = !external },
                ) {
                    Checkbox(checked = external && !advanced, onCheckedChange = { external = it }, enabled = !advanced)
                    Column {
                        Text(stringResource(R.string.open_externally))
                        if (advanced) {
                            Text(
                                stringResource(R.string.open_externally_unavailable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (custom) {
                    TextButton(onClick = { editingAdvanced = true }) {
                        Text(stringResource(R.string.advanced_settings))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onSave(
                        WebDictionaryInput(
                            name = name.trim(),
                            urlTemplate = url,
                            openExternally = external && !advanced,
                            method = if (custom) method else HttpMethod.Get,
                            headers = headers.takeIf { custom && method == HttpMethod.Get && it.isNotBlank() },
                            body = body.takeIf { custom && method == HttpMethod.Post && it.isNotBlank() },
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )

    if (editingAdvanced) {
        AdvancedRequestDialog(
            method = method,
            headers = headers,
            body = body,
            onDismiss = { editingAdvanced = false },
            onApply = { m, h, b ->
                method = m
                headers = h
                body = b
                editingAdvanced = false
            },
        )
    }
}

@Composable
private fun AdvancedRequestDialog(
    method: HttpMethod,
    headers: String,
    body: String,
    onDismiss: () -> Unit,
    onApply: (HttpMethod, String, String) -> Unit,
) {
    var m by rememberSaveable { mutableStateOf(method) }
    var h by rememberSaveable { mutableStateOf(headers) }
    var b by rememberSaveable { mutableStateOf(body) }
    val post = m == HttpMethod.Post

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.advanced_settings)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.http_method), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in HttpMethod.entries) {
                        FilterChip(
                            selected = option == m,
                            onClick = { m = option },
                            label = { Text(option.name.uppercase()) },
                        )
                    }
                }
                OutlinedTextField(
                    h,
                    { h = it },
                    enabled = !post,
                    label = { Text(stringResource(R.string.http_headers)) },
                    supportingText = {
                        Text(stringResource(if (post) R.string.http_headers_post_unsupported else R.string.http_headers_help))
                    },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    b,
                    { b = it },
                    enabled = post,
                    label = { Text(stringResource(R.string.http_body)) },
                    supportingText = {
                        Text(stringResource(if (post) R.string.http_body_help else R.string.http_body_get_unused))
                    },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onApply(m, h, b) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
