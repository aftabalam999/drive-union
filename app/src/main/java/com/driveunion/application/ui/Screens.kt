package com.driveunion.application.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.driveunion.application.core.Placement
import com.driveunion.application.core.formatBytes
import com.driveunion.application.data.DriveItem

@Composable
fun SignInScreen(message: String?, onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Drive Union", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "All your Google Drive accounts in one place. Sign in with your main account first; you can add more after.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(28.dp))
        Button(onClick = onSignIn) { Text("Sign in with Google") }
        if (message != null) {
            Spacer(Modifier.height(16.dp))
            Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState,
    vm: MainViewModel,
    onAddAccount: () -> Unit,
    onUpload: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    var toTrash by remember { mutableStateOf<DriveItem?>(null) }
    var toRemove by remember { mutableStateOf<String?>(null) }
    var newFolder by remember { mutableStateOf(false) }
    val folder = state.path.lastOrNull()

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(folder?.name ?: "Drive Union", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (folder != null) IconButton(onClick = { vm.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { newFolder = true }) { Text("New folder") }
                    IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
                },
            )
        },
        floatingActionButton = {
            if (state.upload == null) ExtendedFloatingActionButton(
                onClick = onUpload,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Upload") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
        ) {
            if (folder == null) {
                item { StorageCard(state, onAddAccount, onRemove = { toRemove = it }, onPrimary = vm::makePrimary) }
            } else {
                item { Text("In ${folder.account}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp)) }
            }
            state.upload?.let { u ->
                item {
                    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Uploading ${u.index} of ${u.count}: ${u.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("to ${u.account}", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            if (u.total > 0) LinearProgressIndicator(progress = { (u.sent.toFloat() / u.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("${formatBytes(u.sent)}${if (u.total > 0) " of ${formatBytes(u.total)}" else ""} · keep the app open", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = vm::search,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    singleLine = true,
                    placeholder = { Text("Search all accounts") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) IconButton(onClick = { vm.search("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Clear search")
                        }
                    },
                )
            }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (!state.loading && state.items.isEmpty()) item {
                Text(
                    if (state.query.isNotEmpty()) "No files match." else "Nothing here yet. Tap Upload to add a file.",
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    textAlign = TextAlign.Center,
                )
            }
            items(state.items, key = { it.account + "/" + it.id }) { item ->
                FileRow(
                    item = item,
                    showAccount = folder == null && state.accounts.size > 1,
                    onClick = { if (item.isFolder) vm.open(item) else item.webViewLink?.let(onOpen) },
                    onTrash = { toTrash = item },
                )
                HorizontalDivider()
            }
        }
    }

    toTrash?.let { item ->
        AlertDialog(
            onDismissRequest = { toTrash = null },
            title = { Text("Move to trash?") },
            text = { Text("${item.name} will go to the trash of ${item.account}. Google deletes it for good after 30 days.") },
            confirmButton = { TextButton(onClick = { vm.trash(item); toTrash = null }) { Text("Move to trash") } },
            dismissButton = { TextButton(onClick = { toTrash = null }) { Text("Cancel") } },
        )
    }
    toRemove?.let { email ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Remove this account?") },
            text = { Text("$email will leave this app. Its files stay safe in its Google Drive.") },
            confirmButton = { TextButton(onClick = { vm.removeAccount(email); toRemove = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancel") } },
        )
    }
    if (newFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newFolder = false },
            title = { Text("New folder") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Folder name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.createFolder(name.trim()); newFolder = false }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newFolder = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StorageCard(state: UiState, onAddAccount: () -> Unit, onRemove: (String) -> Unit, onPrimary: (String) -> Unit) {
    val quotas = state.accounts.mapNotNull { it.quota }
    val (limit, used) = Placement.total(quotas)
    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Total storage", style = MaterialTheme.typography.labelLarge)
            if (quotas.isEmpty()) {
                Text("Loading…", style = MaterialTheme.typography.headlineSmall)
            } else {
                Text("${formatBytes(used)} of ${formatBytes(limit)} used", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${formatBytes((limit - used).coerceAtLeast(0))} free across ${state.accounts.size} account${if (state.accounts.size == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Bar(if (limit > 0) used.toFloat() / limit else 0f)
            }
            Spacer(Modifier.height(12.dp))
            state.accounts.forEachIndexed { index, a ->
                var menu by remember(a.email) { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(a.email + if (index == 0) "  ·  Primary" else "", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val q = a.quota
                        when {
                            a.error != null -> Text(a.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            q == null -> Text("Loading…", style = MaterialTheme.typography.bodySmall)
                            q.limit == null -> Text("${formatBytes(q.usage)} used · no limit", style = MaterialTheme.typography.bodySmall)
                            else -> {
                                Text("${formatBytes(q.usage)} of ${formatBytes(q.limit)} · ${formatBytes(q.free)} free", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                Bar(q.usage.toFloat() / q.limit, thin = true)
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${a.email}") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (index != 0) DropdownMenuItem(text = { Text("Make primary") }, onClick = { menu = false; onPrimary(a.email) })
                            DropdownMenuItem(text = { Text("Remove from app") }, onClick = { menu = false; onRemove(a.email) })
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onAddAccount, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add another Google account")
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, thin: Boolean = false) {
    val f = fraction.coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = { f },
        modifier = Modifier.fillMaxWidth().height(if (thin) 4.dp else 10.dp),
        color = if (f > 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        drawStopIndicator = {},
    )
}

@Composable
private fun FileRow(item: DriveItem, showAccount: Boolean, onClick: () -> Unit, onTrash: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).background(if (item.isFolder) Color(0xFFFFE082) else Color(0xFFC8E6C9), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (item.isFolder) "▤" else item.name.substringAfterLast('.', "").take(3).uppercase().ifEmpty { "•" }, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val parts = listOfNotNull(
                if (item.isFolder) "Folder" else item.size?.let(::formatBytes),
                item.modifiedTime.take(10).ifBlank { null },
                item.account.takeIf { showAccount },
            )
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${item.name}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Move to trash") }, onClick = { menu = false; onTrash() })
            }
        }
    }
}
