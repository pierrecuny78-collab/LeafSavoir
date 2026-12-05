package com.leafvibe.leafsavoir

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private data class Entry(val title: String, val category: String, val summary: String, val destination: String)
private val samples = listOf(
    Entry("Volcan", "Sciences", "Ouverture de la fiche sur les volcans, leur formation et les risques associés.", "LeafScience"),
    Entry("Révolution française", "Histoire", "Repères chronologiques, acteurs et documents historiques.", "LeafHistoire"),
    Entry("Cellule", "Biologie", "Unité fondamentale du vivant : structure, organites et fonctions.", "LeafBiology"),
    Entry("Système solaire", "Astronomie", "Soleil, planètes, satellites et petits corps.", "LeafAstronomie"),
    Entry("Photosynthèse", "Biologie", "Transformation de l'énergie lumineuse en énergie chimique.", "LeafBiology"),
    Entry("Équation", "Mathématiques", "Notion mathématique et méthodes de résolution.", "LeafMath")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        setContent { LeafSavoirScreen(incoming) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafSavoirScreen(incoming: String) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(incoming) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var status by remember { mutableStateOf("Recherche locale prête — fonctionne hors connexion.") }
    val teal = Color(0xFF087E8B)
    val results = remember(query) {
        if (query.isBlank()) samples else samples.filter {
            it.title.contains(query, true) || it.category.contains(query, true) || it.summary.contains(query, true)
        }
    }
    MaterialTheme(colorScheme = lightColorScheme(primary = teal, secondary = Color(0xFF36A6A6))) {
        Scaffold(topBar = { TopAppBar(title = { Text("LeafSavoir  •  Le savoir connecté") }) }) { pad ->
            LazyColumn(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text("Une recherche pour tout l’écosystème Leaf", style = MaterialTheme.typography.titleLarge)
                    Text("Retrouve tes fiches, notes et contenus partagés. Envoie ensuite chaque résultat vers le Leaf spécialisé.")
                }
                item {
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Que souhaites-tu rechercher ?") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = {
                            if (query.isNotBlank()) {
                                val url = "https://fr.wikipedia.org/w/index.php?search=" + Uri.encode(query)
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }, enabled = query.isNotBlank()) { Text("Chercher sur Wikipédia") }
                        OutlinedButton(onClick = { query = ""; selected = null }) { Text("Effacer") }
                    }
                }
                item { Text("Résultats Leaf", style = MaterialTheme.typography.titleMedium) }
                if (results.isEmpty()) item { Text("Aucun résultat local. Essaie Wikipédia ou ajoute une fiche partagée.") }
                items(results) { entry ->
                    ElevatedCard(onClick = { selected = entry }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(entry.title, style = MaterialTheme.typography.titleMedium)
                            Text(entry.category, color = teal, style = MaterialTheme.typography.labelMedium)
                            Text(entry.summary)
                            Text("Ouvrir / transmettre → ${entry.destination}", color = teal)
                        }
                    }
                }
                selected?.let { entry ->
                    item {
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Transmettre : ${entry.title}", style = MaterialTheme.typography.titleMedium)
                                Text("Application proposée : ${entry.destination}")
                                Button(onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, entry.title)
                                        putExtra(Intent.EXTRA_TEXT, "${entry.title}\n${entry.summary}\nSource : LeafSavoir")
                                    }
                                    context.startActivity(Intent.createChooser(send, "Envoyer vers une application Leaf"))
                                    status = "Partage ouvert. Choisis l’application de destination."
                                }) { Text("Partager la fiche") }
                                OutlinedButton(onClick = { selected = null }) { Text("Fermer") }
                            }
                        }
                    }
                }
                item { Text(status, style = MaterialTheme.typography.bodySmall) }
                item { Text("Prochaine étape : connecteurs LeafBridge pour rechercher directement dans LeafNotes et les bibliothèques des autres Leaf.", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
