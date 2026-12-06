package com.leafvibe.leafsavoir

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.security.MessageDigest

private val LeafNavy = Color(0xFF0F1B2B)
private val LeafGreen = Color(0xFF22C55E)
private val LeafSurface = Color(0xFFF4F7F5)

private data class SavedItem(
    val id: String,
    val title: String,
    val kind: String,
    val mime: String,
    val text: String = "",
    val fileName: String = "",
    val created: Long = System.currentTimeMillis(),
    val folder: String = "Non classé"
)

private data class AppTile(val packageName: String, val defaultName: String, val customName: String = "", val visible: Boolean = true) {
    val label: String get() = customName.ifBlank { defaultName }
}

private val knownApps = listOf(
    AppTile("com.leafvibe.leafmath", "LeafMath"),
    AppTile("com.leafvibe.leafphysiquechimie", "LeafPhysique-chimie"),
    AppTile("com.leafvibe.leafhistoire", "LeafHistoire"),
    AppTile("com.leafvibe.leafbiology", "LeafBiology"),
    AppTile("com.leafvibe.leafscience", "LeafScience"),
    AppTile("com.leafvibe.leafastronomie", "LeafAstronomie"),
    AppTile("com.leafvibe.leafgeographie", "LeafGeographie"),
    AppTile("com.leafvibe.leafsavoir", "LeafSavoir")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncoming(intent)
        setContent { LeafSavoirApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun handleIncoming(source: Intent?) {
        if (source == null) return
        val prefs = getSharedPreferences("leaf_savoir", MODE_PRIVATE)
        val saved = loadItems(prefs).toMutableList()
        var changed = false
        val text = source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (!text.isNullOrBlank() && saved.none { it.kind == "TEXTE" && it.text == text }) {
            saved.add(0, SavedItem(UUID.randomUUID().toString(), text.lineSequence().first().take(70).ifBlank { "Texte partagé" }, "TEXTE", "text/plain", text))
            changed = true
        }
        val uris = mutableListOf<Uri>()
        @Suppress("DEPRECATION")
        (source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { uris.add(it) }
        source.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { if (it !in uris) uris.add(it) }
        }
        if (source.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { if (it !in uris) uris.add(it) }
        }
        uris.forEach { uri ->
            try {
                val name = queryDisplayName(uri) ?: "Document importé"
                val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                val extension = name.substringAfterLast('.', "bin").take(8).filter { it.isLetterOrDigit() }.ifBlank { "bin" }
                val target = File(filesDir, "leaf_${UUID.randomUUID()}.$extension")
                contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                if (target.exists() && target.length() > 0L) {
                    val digest = sha256(target)
                    val duplicate = saved.any { existing ->
                        existing.kind == "FICHIER" && File(filesDir, existing.fileName).let { it.exists() && sha256(it) == digest }
                    }
                    if (duplicate) target.delete()
                    else {
                        saved.add(0, SavedItem(UUID.randomUUID().toString(), name, "FICHIER", mime, fileName = target.name))
                        changed = true
                    }
                }
            } catch (_: Exception) { }
        }
        if (changed) prefs.edit().putString("items", encodeItems(saved)).apply()
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) { null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafSavoirApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("leaf_savoir", Context.MODE_PRIVATE) }
    var itemsState by remember { mutableStateOf(loadItems(prefs)) }
    var tiles by remember { mutableStateOf(loadTiles(prefs)) }
    var folders by remember { mutableStateOf((prefs.getStringSet("folders", null) ?: setOf("Non classé")).toList().sorted()) }
    var folderFilter by remember { mutableStateOf("Tous") }
    var query by remember { mutableStateOf("") }
    var currentTab by remember { mutableStateOf("Bibliothèque") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var editorText by remember { mutableStateOf("") }
    var editorTitle by remember { mutableStateOf("") }
    var showEditor by remember { mutableStateOf(false) }
    var editingItemId by remember { mutableStateOf<String?>(null) }
    var showAddTile by remember { mutableStateOf(false) }
    var newTileName by remember { mutableStateOf("") }
    var newTilePackage by remember { mutableStateOf("") }
    var renameTile by remember { mutableStateOf<AppTile?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Votre espace de connaissances est prêt.") }

    fun persist(next: List<SavedItem>) {
        itemsState = next
        prefs.edit().putString("items", encodeItems(next)).apply()
    }
    fun saveText(title: String, text: String) {
        val existingId = editingItemId
        val cleanTitle = title.ifBlank { text.lineSequence().firstOrNull()?.take(60).orEmpty().ifBlank { "Sans titre" } }
        if (existingId != null) {
            val existing = itemsState.find { it.id == existingId }
            if (existing != null) {
                persist(itemsState.map { item ->
                    if (item.id == existingId) item.copy(title = cleanTitle, text = if (item.kind == "TEXTE") text else item.text) else item
                })
                status = "Modification enregistrée."
            }
        } else if (text.isNotBlank()) {
            if (itemsState.any { it.kind == "TEXTE" && it.text == text }) {
                status = "Ce texte est déjà présent dans la bibliothèque."
            } else {
                val entry = SavedItem(UUID.randomUUID().toString(), cleanTitle, "TEXTE", "text/plain", text, folder = folderFilter.takeUnless { it == "Tous" } ?: "Non classé")
                persist(listOf(entry) + itemsState)
                status = "Contenu enregistré dans LeafSavoir."
            }
        }
        editingItemId = null
    }

    val backupExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) try {
            backupItems(context, uri, itemsState)
            status = "Sauvegarde ZIP créée avec les fiches et les fichiers."
        } catch (_: Exception) { status = "Échec de la création de la sauvegarde ZIP." }
    }
    val backupImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val restored = restoreItems(context, uri)
            val uniqueRestored = restored.filterNot { incoming ->
                itemsState.any { existing ->
                    if (incoming.kind == "TEXTE" && existing.kind == "TEXTE") incoming.text == existing.text
                    else if (incoming.kind == "FICHIER" && existing.kind == "FICHIER") {
                        val incomingFile = File(context.filesDir, incoming.fileName)
                        val existingFile = File(context.filesDir, existing.fileName)
                        incomingFile.exists() && existingFile.exists() && sha256(incomingFile) == sha256(existingFile)
                    } else false
                }
            }
            restored.filter { it !in uniqueRestored }.forEach { duplicate ->
                if (duplicate.fileName.isNotBlank()) File(context.filesDir, duplicate.fileName).delete()
            }
            val merged = uniqueRestored + itemsState
            persist(merged)
            folders = (merged.map { it.folder } + "Non classé").distinct().sorted()
            prefs.edit().putStringSet("folders", folders.toSet()).apply()
            selectedIds = emptySet()
            status = uniqueRestored.size.toString() + " nouvel(aux) élément(s) restauré(s), sans écraser la bibliothèque."
        } catch (_: Exception) { status = "Sauvegarde invalide ou impossible à restaurer." }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        var imported = 0
        var duplicates = 0
        uris.forEach { uri ->
            try {
                val name = queryName(context, uri) ?: "Document"
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val extension = name.substringAfterLast('.', "bin").take(8).filter { it.isLetterOrDigit() }.ifBlank { "bin" }
                val file = File(context.filesDir, "leaf_${UUID.randomUUID()}.$extension")
                context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use(input::copyTo) }
                val digest = sha256(file)
                val duplicate = itemsState.any { existing ->
                    existing.kind == "FICHIER" && File(context.filesDir, existing.fileName).let { it.exists() && sha256(it) == digest }
                }
                if (duplicate) { file.delete(); duplicates++ } else {
                    val item = SavedItem(UUID.randomUUID().toString(), name, "FICHIER", mime, fileName = file.name, folder = folderFilter.takeUnless { it == "Tous" } ?: "Non classé")
                    persist(listOf(item) + itemsState)
                    imported++
                }
            } catch (_: Exception) { status = "Impossible d'importer un fichier. Vérifiez son accès." }
        }
        if (imported > 0 || duplicates > 0) status = "$imported fichier(s) importé(s), $duplicates doublon(s) ignoré(s)."
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = LeafGreen, onPrimary = LeafNavy, secondary = LeafNavy, background = LeafSurface, surface = Color.White)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column { Text("LeafSavoir", fontWeight = FontWeight.Bold); Text("Collecter • Organiser • Partager", style = MaterialTheme.typography.labelSmall) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = LeafNavy, titleContentColor = Color.White, actionIconContentColor = LeafGreen)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = LeafNavy) {
                    listOf("Bibliothèque", "Applications", "Outils").forEach { tab ->
                        NavigationBarItem(selected = currentTab == tab, onClick = { currentTab = tab; selectedIds = emptySet() },
                            icon = { Icon(when(tab) { "Applications" -> Icons.Default.Folder; "Outils" -> Icons.Default.Settings; else -> Icons.Default.Book }, null) },
                            label = { Text(tab) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = LeafGreen, selectedTextColor = LeafGreen, unselectedIconColor = Color.LightGray, unselectedTextColor = Color.LightGray, indicatorColor = LeafNavy))
                    }
                }
            },
            floatingActionButton = {
                if (currentTab == "Bibliothèque") FloatingActionButton(onClick = { editingItemId = null; editorTitle = ""; editorText = ""; showEditor = true }, containerColor = LeafGreen, contentColor = LeafNavy) { Icon(Icons.Default.Add, "Créer") }
            }
        ) { padding ->
            when (currentTab) {
                "Bibliothèque" -> LibraryScreen(
                    Modifier.padding(padding), itemsState, tiles, query, { query = it }, selectedIds,
                    { id -> selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id },
                    { picker.launch(arrayOf("*/*")) },
                    {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val clip = clipboard.primaryClip
                        val first = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
                        val text = first?.coerceToText(context)?.toString().orEmpty()
                        val imageUri = first?.uri
                        if (imageUri != null) {
                            try {
                                val name = queryName(context, imageUri) ?: "Image collée"
                                val mime = context.contentResolver.getType(imageUri) ?: "image/*"
                                val ext = name.substringAfterLast('.', "jpg").take(8).filter { it.isLetterOrDigit() }.ifBlank { "jpg" }
                                val file = File(context.filesDir, "leaf_${UUID.randomUUID()}.$ext")
                                context.contentResolver.openInputStream(imageUri)?.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                                if (file.exists() && file.length() > 0L) {
                                    val duplicate = itemsState.any { existing ->
                                        existing.kind == "FICHIER" && File(context.filesDir, existing.fileName).let { it.exists() && sha256(it) == sha256(file) }
                                    }
                                    if (duplicate) { file.delete(); status = "Cette image est déjà dans la bibliothèque." }
                                    else {
                                        val entry = SavedItem(UUID.randomUUID().toString(), name, "FICHIER", mime, fileName = file.name, folder = folderFilter.takeUnless { it == "Tous" } ?: "Non classé")
                                        persist(listOf(entry) + itemsState)
                                        status = "Image du presse-papiers ajoutée."
                                    }
                                } else status = "Impossible de lire l'image copiée."
                            } catch (_: Exception) { status = "Impossible de récupérer l'image du presse-papiers." }
                        } else if (text.isNotBlank()) { saveText("Texte copié", text) }
                        else status = "Le presse-papiers ne contient pas de texte ou d'image accessible."
                    },
                    { chosen ->
                        val chosenItems = itemsState.filter { it.id in chosen }
                        shareItems(context, chosenItems, statusSetter = { status = it })
                    },
                    { packageName, chosen ->
                        val chosenItems = itemsState.filter { it.id in chosen }
                        shareItems(context, chosenItems, statusSetter = { status = it }, targetPackage = packageName)
                    },
                    { id ->
                        val removed = itemsState.find { it.id == id }
                        persist(itemsState.filterNot { it.id == id })
                        removed?.fileName?.takeIf { it.isNotBlank() }?.let { File(context.filesDir, it).delete() }
                        selectedIds = selectedIds - id
                        status = "Élément supprimé."
                    },
                    { item -> editingItemId = item.id; editorTitle = item.title; editorText = item.text; showEditor = true },
                    { item -> openSavedFile(context, item) { status = it } },
                    folderFilter, folders, { folderFilter = it },
                    { folder ->
                        folders = (folders + folder).distinct().sorted()
                        prefs.edit().putStringSet("folders", folders.toSet()).apply()
                        status = "Dossier $folder créé."
                    },
                    { folder ->
                        persist(itemsState.map { if (it.id in selectedIds) it.copy(folder = folder) else it })
                        selectedIds = emptySet()
                        status = "Contenus déplacés vers $folder."
                    }
                )
                "Applications" -> AppsScreen(Modifier.padding(padding), tiles, { tile -> renameTile = tile; renameValue = tile.label },
                    { tile -> launchLeafApp(context, tile, { status = it }) },
                    { tile -> tiles = tiles.map { if (it.packageName == tile.packageName) it.copy(visible = !it.visible) else it }; prefs.edit().putString("tiles", encodeTiles(tiles)).apply() },
                    { tile -> tiles = tiles.filterNot { it.packageName == tile.packageName }; prefs.edit().putString("tiles", encodeTiles(tiles)).apply() },
                    { showAddTile = true; newTileName = ""; newTilePackage = "" })
                else -> ToolsScreen(Modifier.padding(padding), status, { status = it }, { picker.launch(arrayOf("*/*")) },
                    { shareItems(context, itemsState, statusSetter = { status = it }) },
                    { backupExporter.launch("LeafSavoir-sauvegarde.zip") },
                    { backupImporter.launch(arrayOf("application/zip", "application/x-zip-compressed")) })
            }
        }
    }

    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editingItemId == null) "Nouvelle fiche / note" else "Modifier le contenu") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(editorTitle, { editorTitle = it }, label = { Text("Titre") }, singleLine = true)
            OutlinedTextField(editorText, { editorText = it }, label = { Text("Texte ou contenu") }, minLines = 4)
        } },
        confirmButton = { TextButton(onClick = { saveText(editorTitle, editorText); showEditor = false }) { Text("Enregistrer") } },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("Annuler") } }
    )
    if (showAddTile) {
        AlertDialog(
            onDismissRequest = { showAddTile = false },
            title = { Text("Ajouter une application") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newTileName, { newTileName = it }, label = { Text("Nom affiché") }, singleLine = true)
                OutlinedTextField(newTilePackage, { newTilePackage = it }, label = { Text("Identifiant Android (package)") }, singleLine = true)
                Text("Exemple : com.exemple.monapplication", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            } },
            confirmButton = { TextButton(onClick = {
                val pkg = newTilePackage.trim()
                val name = newTileName.trim()
                if (pkg.isNotBlank() && pkg.contains(".") && name.isNotBlank() && tiles.none { it.packageName == pkg }) {
                    tiles = tiles + AppTile(pkg, name)
                    prefs.edit().putString("tiles", encodeTiles(tiles)).apply()
                    status = "Bouton " + name + " ajouté."
                    showAddTile = false
                } else status = "Nom ou identifiant invalide, ou application déjà présente."
            }) { Text("Ajouter") } },
            dismissButton = { TextButton(onClick = { showAddTile = false }) { Text("Annuler") } }
        )
    }
    renameTile?.let { tile ->
        AlertDialog(onDismissRequest = { renameTile = null }, title = { Text("Renommer le bouton") },
            text = { OutlinedTextField(renameValue, { renameValue = it }, label = { Text("Nom personnalisé") }) },
            confirmButton = { TextButton(onClick = {
                tiles = tiles.map { if (it.packageName == tile.packageName) it.copy(customName = renameValue.trim()) else it }
                prefs.edit().putString("tiles", encodeTiles(tiles)).apply()
                renameTile = null
            }) { Text("Valider") } },
            dismissButton = { TextButton(onClick = { renameTile = null }) { Text("Annuler") } })
    }
}

@Composable
private fun LibraryScreen(
    modifier: Modifier, data: List<SavedItem>, apps: List<AppTile>, query: String, onQuery: (String) -> Unit, selected: Set<String>,
    onSelect: (String) -> Unit, onImport: () -> Unit, onPaste: () -> Unit, onShare: (Set<String>) -> Unit,
    onSendToApp: (String, Set<String>) -> Unit,
    onDelete: (String) -> Unit, onEdit: (SavedItem) -> Unit, onOpen: (SavedItem) -> Unit,
    folderFilter: String, folders: List<String>, onFolderFilter: (String) -> Unit,
    onCreateFolder: (String) -> Unit, onMoveSelected: (String) -> Unit
) {
    var folderMenu by remember { mutableStateOf(false) }
    var moveMenu by remember { mutableStateOf(false) }
    var targetMenu by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf("") }
    val filtered = data.filter { (folderFilter == "Tous" || it.folder == folderFilter) && (query.isBlank() || it.title.contains(query, true) || it.text.contains(query, true) || it.mime.contains(query, true)) }
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Votre bibliothèque", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("${data.size} élément(s) conservé(s) sur cet appareil", color = Color.DarkGray)
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Rechercher dans vos contenus") }, leadingIcon = { Icon(Icons.Default.Search, null) })
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                TextButton(onClick = { folderMenu = true }) { Icon(Icons.Default.Folder, null); Text("Dossier : $folderFilter") }
                DropdownMenu(expanded = folderMenu, onDismissRequest = { folderMenu = false }) {
                    (listOf("Tous") + folders).forEach { folder -> DropdownMenuItem(text = { Text(folder) }, onClick = { onFolderFilter(folder); folderMenu = false }) }
                    DropdownMenuItem(text = { Text("Créer un dossier") }, onClick = { folderMenu = false; folderName = ""; showFolderDialog = true })
                }
            }
            if (selected.isNotEmpty()) Box {
                TextButton(onClick = { moveMenu = true }) { Icon(Icons.Default.Folder, null); Text("Déplacer") }
                DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                    folders.forEach { folder -> DropdownMenuItem(text = { Text(folder) }, onClick = { onMoveSelected(folder); moveMenu = false }) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPaste, modifier = Modifier.weight(1f)) { Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(5.dp)); Text("Coller") }
            OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(5.dp)); Text("Importer") }
        }
        if (selected.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("${selected.size} sélectionné(s)", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onShare(selected) }) { Icon(Icons.Default.IosShare, null); Text("Partager") }
                    Box {
                        OutlinedButton(onClick = { targetMenu = true }) { Icon(Icons.Default.Send, null); Text("Vers Leaf") }
                        DropdownMenu(expanded = targetMenu, onDismissRequest = { targetMenu = false }) {
                            apps.filter { it.visible }.forEach { app ->
                                DropdownMenuItem(text = { Text(app.label) }, onClick = { onSendToApp(app.packageName, selected); targetMenu = false })
                            }
                            if (apps.none { it.visible }) DropdownMenuItem(text = { Text("Aucune application configurée") }, onClick = { targetMenu = false })
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) Text("Aucun contenu. Collez du texte ou importez des images et documents.", color = Color.Gray)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { item ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = item.id in selected, onCheckedChange = { onSelect(item.id) })
                        Column(Modifier.weight(1f).selectable(selected = item.id in selected, onClick = { onSelect(item.id) })) {
                            Text(item.title, fontWeight = FontWeight.SemiBold)
                            Text(if (item.kind == "TEXTE") item.text.take(120) else "${item.mime} • fichier local", style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                            Text(item.folder, style = MaterialTheme.typography.labelSmall, color = LeafGreen)
                        }
                        if (item.kind == "FICHIER") IconButton(onClick = { onOpen(item) }) { Icon(Icons.Default.Book, "Ouvrir le fichier") }
                        IconButton(onClick = { onEdit(item) }) { Icon(Icons.Default.Edit, "Modifier") }
                        IconButton(onClick = { onDelete(item.id) }) { Icon(Icons.Default.Delete, "Supprimer") }
                    }
                }
            }
        }
    }
    if (showFolderDialog) AlertDialog(
        onDismissRequest = { showFolderDialog = false },
        title = { Text("Créer un dossier") },
        text = { OutlinedTextField(folderName, { folderName = it }, label = { Text("Nom du dossier") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val clean = folderName.trim()
            if (clean.isNotBlank() && clean !in folders && clean != "Tous") onCreateFolder(clean)
            showFolderDialog = false
        }) { Text("Créer") } },
        dismissButton = { TextButton(onClick = { showFolderDialog = false }) { Text("Annuler") } }
    )
}

@Composable
private fun AppsScreen(modifier: Modifier, tiles: List<AppTile>, onRename: (AppTile) -> Unit, onLaunch: (AppTile) -> Unit, onHide: (AppTile) -> Unit, onDelete: (AppTile) -> Unit, onAdd: () -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mes applications Leaf", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Ajoutez vos applications par leur identifiant Android. Supprimer un bouton ne désinstalle jamais l'application.")
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Ajouter une application") }
        tiles.forEach { tile ->
            ElevatedCard {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Book, null, tint = LeafGreen)
                    Spacer(Modifier.width(10.dp))
                    Text(tile.label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    if (tile.visible) TextButton(onClick = { onLaunch(tile) }) { Text("Ouvrir") }
                    IconButton(onClick = { onRename(tile) }) { Icon(Icons.Default.Edit, "Renommer") }
                    TextButton(onClick = { onHide(tile) }) { Text(if (tile.visible) "Masquer" else "Afficher") }
                    IconButton(onClick = { onDelete(tile) }) { Icon(Icons.Default.Delete, "Supprimer le bouton") }
                }
            }
        }
        if (tiles.isEmpty()) Text("Aucune application ajoutée pour le moment.")
    }
}

@Composable
private fun ToolsScreen(modifier: Modifier, status: String, onStatus: (String) -> Unit, onImport: () -> Unit, onShareAll: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit) {
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Outils et sauvegardes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        ElevatedCard { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("État de LeafSavoir", fontWeight = FontWeight.Bold)
            Text(status)
            Text("Les fiches texte sont conservées localement. Les pièces jointes importées sont stockées dans l'espace privé de l'application.")
        } }
        OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Text("Importer des fichiers") }
        OutlinedButton(onClick = onShareAll, modifier = Modifier.fillMaxWidth()) { Text("Partager les éléments") }
        Button(onClick = onBackup, modifier = Modifier.fillMaxWidth()) { Text("Créer une sauvegarde ZIP") }
        OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Restaurer une sauvegarde ZIP") }
        Text("Les sauvegardes incluent les fiches et les fichiers importés. Conserve une copie du ZIP sur ta carte SD.", style = MaterialTheme.typography.bodySmall)
    }
}

private fun shareItems(context: Context, items: List<SavedItem>, statusSetter: (String) -> Unit = {}, targetPackage: String? = null) {
    if (items.isEmpty()) { statusSetter("Sélectionnez au moins un élément."); return }
    try {
        val uris = ArrayList<Uri>()
        val texts = items.filter { it.kind == "TEXTE" }.joinToString("\n\n") { "${it.title}\n${it.text}" }
        items.filter { it.kind == "FICHIER" }.forEach { item ->
            val file = File(context.filesDir, item.fileName)
            if (file.exists()) uris.add(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
        }
        val intent = if (uris.size > 1) Intent(Intent.ACTION_SEND_MULTIPLE) else Intent(Intent.ACTION_SEND)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.isNotEmpty()) {
            intent.type = if (uris.size == 1) items.first { it.kind == "FICHIER" }.mime else "*/*"
            if (uris.size > 1) intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) else intent.putExtra(Intent.EXTRA_STREAM, uris.first())
            if (texts.isNotBlank()) intent.putExtra(Intent.EXTRA_TEXT, texts)
        } else {
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_TEXT, texts)
        }
        if (targetPackage.isNullOrBlank()) {
            context.startActivity(Intent.createChooser(intent, "Partager depuis LeafSavoir"))
            statusSetter("Partage Android ouvert.")
        } else {
            intent.setPackage(targetPackage)
            context.startActivity(intent)
            statusSetter("Envoi transmis à l'application sélectionnée.")
        }
    } catch (_: Exception) { statusSetter("Le partage n'a pas pu être préparé.") }
}

private fun openSavedFile(context: Context, item: SavedItem, status: (String) -> Unit) {
    val file = File(context.filesDir, item.fileName)
    if (!file.exists()) { status("Le fichier local est introuvable."); return }
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mime.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Ouvrir avec"))
        status("Ouverture du fichier demandée.")
    } catch (_: Exception) { status("Aucune application compatible pour ouvrir ce fichier.") }
}

private fun launchLeafApp(context: Context, tile: AppTile, status: (String) -> Unit) {
    val launch = context.packageManager.getLaunchIntentForPackage(tile.packageName)
    if (launch != null) context.startActivity(launch) else status("${tile.label} n'est pas installée ou son identifiant doit être configuré.")
}

private fun queryName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
} catch (_: Exception) { null }

private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun backupItems(context: Context, uri: Uri, items: List<SavedItem>) {
    val output = context.contentResolver.openOutputStream(uri) ?: error("Destination inaccessible")
    ZipOutputStream(output.buffered()).use { zip ->
        zip.putNextEntry(ZipEntry("items.json"))
        zip.write(encodeItems(items).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        items.filter { it.kind == "FICHIER" }.forEach { item ->
            val file = File(context.filesDir, item.fileName)
            if (file.exists() && file.isFile) {
                zip.putNextEntry(ZipEntry("files/" + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

private fun restoreItems(context: Context, uri: Uri): List<SavedItem> {
    val input = context.contentResolver.openInputStream(uri) ?: error("Archive inaccessible")
    var json = ""
    val restoredFiles = mutableMapOf<String, String>()
    ZipInputStream(input.buffered()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            when {
                entry.name == "items.json" -> json = zip.readBytes().toString(Charsets.UTF_8)
                entry.name.startsWith("files/") && !entry.isDirectory -> {
                    val oldName = entry.name.substringAfterLast('/').filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
                    if (oldName.isNotBlank()) {
                        val newName = "restore_" + UUID.randomUUID().toString() + "_" + oldName
                        val target = File(context.filesDir, newName)
                        target.outputStream().use { zip.copyTo(it) }
                        restoredFiles[oldName] = newName
                    }
                }
            }
            zip.closeEntry()
        }
    }
    require(json.isNotBlank()) { "Archive sans index" }
    val array = JSONArray(json)
    return (0 until array.length()).map { index ->
        val item = array.getJSONObject(index)
        val oldFile = item.optString("fileName")
        SavedItem(
            id = UUID.randomUUID().toString(),
            title = item.optString("title", "Élément restauré"),
            kind = item.optString("kind", "TEXTE"),
            mime = item.optString("mime", "text/plain"),
            text = item.optString("text"),
            fileName = restoredFiles[oldFile] ?: "",
            created = item.optLong("created", System.currentTimeMillis()),
            folder = item.optString("folder", "Non classé")
        )
    }
}

private fun loadItems(prefs: android.content.SharedPreferences): List<SavedItem> = try {
    val array = JSONArray(prefs.getString("items", "[]"))
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        SavedItem(o.getString("id"), o.getString("title"), o.getString("kind"), o.getString("mime"), o.optString("text"), o.optString("fileName"), o.optLong("created"), o.optString("folder", "Non classé"))
    }
} catch (_: Exception) { emptyList() }

private fun encodeItems(items: List<SavedItem>): String = JSONArray().apply {
    items.forEach { item -> put(JSONObject().put("id", item.id).put("title", item.title).put("kind", item.kind).put("mime", item.mime).put("text", item.text).put("fileName", item.fileName).put("created", item.created).put("folder", item.folder)) }
}.toString()

private fun loadTiles(prefs: android.content.SharedPreferences): List<AppTile> = try {
    val stored = prefs.getString("tiles", null) ?: return knownApps
    val array = JSONArray(stored)
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        val base = knownApps.find { it.packageName == o.getString("packageName") } ?: AppTile(o.getString("packageName"), o.optString("defaultName", "Leaf"))
        base.copy(customName = o.optString("customName"), visible = o.optBoolean("visible", true))
    }
} catch (_: Exception) { knownApps }

private fun encodeTiles(tiles: List<AppTile>): String = JSONArray().apply {
    tiles.forEach { tile -> put(JSONObject().put("packageName", tile.packageName).put("defaultName", tile.defaultName).put("customName", tile.customName).put("visible", tile.visible)) }
}.toString()
