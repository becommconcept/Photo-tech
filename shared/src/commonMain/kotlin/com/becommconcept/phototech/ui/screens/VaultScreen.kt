package com.becommconcept.phototech.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.becommconcept.phototech.domain.AppController
import com.becommconcept.phototech.domain.Format
import com.becommconcept.phototech.domain.Screen
import com.becommconcept.phototech.model.UnlockResult
import com.becommconcept.phototech.model.VaultItem
import com.becommconcept.phototech.model.VaultStatus
import com.becommconcept.phototech.ui.BottomActionBar
import com.becommconcept.phototech.ui.ConfirmDialog
import com.becommconcept.phototech.ui.EmptyState
import com.becommconcept.phototech.ui.PlayableVideo
import com.becommconcept.phototech.ui.VideoBadge
import com.becommconcept.phototech.ui.VideoSource
import kotlinx.coroutines.launch

private const val MIN_CODE = 6
private const val MAX_CODE = 12

/** Écran protégé : pas de capture possible, et le coffre se referme dès qu'on en sort. */
@Composable
private fun VaultGuard(controller: AppController) {
    DisposableEffect(Unit) {
        controller.platform.setSecure(true)
        onDispose {
            val next = controller.navigator.current
            if (next != Screen.Vault && next !is Screen.VaultViewer) {
                controller.platform.setSecure(false)
                controller.enrich.vault.lock()
                controller.enrich.forgetPending()
            }
        }
    }
}

@Composable
fun VaultScreen(controller: AppController, modifier: Modifier) {
    VaultGuard(controller)
    val status by controller.enrich.vault.status.collectAsState()
    val pending by controller.enrich.pendingForVault.collectAsState()
    when (status) {
        VaultStatus.NOT_CREATED -> CreateVault(controller, modifier)
        VaultStatus.LOCKED -> UnlockVault(controller, modifier)
        VaultStatus.UNLOCKED -> {
            VaultContent(controller, modifier)
            if (pending.isNotEmpty()) {
                ConfirmDialog(
                    title = "Mettre " + Format.media(pending) + " dans le coffre ?",
                    body = "Une copie chiffrée est créée et vérifiée, puis l'original est effacé de la galerie, sans passer " +
                        "par la corbeille. Une copie déjà envoyée à Google Photos ou à un autre service y reste : " +
                        "pensez à l'effacer là-bas aussi." +
                        if (pending.any { it.isVideo }) " Une longue vidéo peut prendre quelques minutes." else "",
                    confirmLabel = "Mettre au coffre",
                    onDismiss = controller.enrich::forgetPending,
                    onConfirm = { controller.enrich.moveToVault(pending) },
                )
            }
        }
    }
}

@Composable
private fun CodeField(value: String, label: String, error: String? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.length <= MAX_CODE && v.all { it in '0'..'9' }) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Saisie d'un nouveau code, deux fois pour éviter une faute de frappe. */
@Composable
private fun NewCodeForm(confirmLabel: String, onConfirm: suspend (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val mismatch = again.length >= code.length && again.isNotEmpty() && again != code
    CodeField(code, "Code ($MIN_CODE à $MAX_CODE chiffres)") { code = it }
    CodeField(again, "Le même code, encore une fois", if (mismatch) "Les deux codes sont différents" else null) { again = it }
    Button(
        onClick = {
            working = true
            scope.launch {
                onConfirm(code)
                working = false
            }
        },
        enabled = !working && code.length >= MIN_CODE && code == again,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(confirmLabel) }
}

@Composable
private fun CreateVault(controller: AppController, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Text("Créer votre coffre", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Les photos et les vidéos du coffre sont chiffrées et disparaissent de la galerie. Idéal pour les papiers d'identité et les documents.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Retenez bien ce code : personne ne peut le retrouver, et sans lui le contenu du coffre est perdu. " +
                "Désinstaller Photo-tech ou effacer ses données supprime aussi le coffre : sortez d'abord ce que vous voulez garder.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        NewCodeForm("Créer le coffre") { controller.enrich.vault.create(it) }
    }
}

@Composable
private fun UnlockVault(controller: AppController, modifier: Modifier) {
    val vault = controller.enrich.vault
    val scope = rememberCoroutineScope()
    val biometric by vault.biometricEnabled.collectAsState()
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }

    fun submit() {
        if (working || code.length < MIN_CODE) return
        working = true
        scope.launch {
            error = when (val r = vault.unlock(code)) {
                UnlockResult.Ok -> null
                is UnlockResult.WrongCode -> "Code faux. Encore " + Format.count(r.triesLeft, "essai") + " avant une pause."
                is UnlockResult.Wait -> "Trop d'essais. Réessayez dans " +
                    if (r.seconds < 60) "${r.seconds} s." else "${(r.seconds + 59) / 60} min."
                UnlockResult.Failed -> "Le coffre ne peut pas être ouvert sur ce téléphone."
            }
            code = ""
            working = false
        }
    }

    LaunchedEffect(Unit) { if (biometric) vault.unlockWithBiometric() }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Text("Coffre verrouillé", style = MaterialTheme.typography.headlineSmall)
        CodeField(code, "Code", error, onDone = ::submit) {
            code = it
            error = null
        }
        Button(onClick = ::submit, enabled = !working && code.length >= MIN_CODE, modifier = Modifier.fillMaxWidth()) {
            Text(if (working) "Ouverture…" else "Ouvrir")
        }
        if (biometric) {
            OutlinedButton(onClick = { scope.launch { vault.unlockWithBiometric() } }, modifier = Modifier.fillMaxWidth()) {
                Text("Utiliser l'empreinte")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultContent(controller: AppController, modifier: Modifier) {
    val vault = controller.enrich.vault
    val items by vault.items.collectAsState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var options by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val selection = items.filter { it.id in selected }.map { it.id }

    if (options) {
        VaultOptions(controller, modifier) { options = false }
        return
    }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                countOf(items) + " · " + Format.bytes(items.sumOf { it.sizeBytes }),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { options = true }) { Text("Options") }
            TextButton(onClick = vault::lock) { Text("Verrouiller") }
        }
        if (items.isEmpty()) {
            EmptyState(
                "Le coffre est vide",
                "Ouvrez une photo ou une vidéo, ou sélectionnez-en plusieurs, puis touchez ⋮ et « Mettre dans le coffre ».",
                Modifier.weight(1f),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    fun toggle() {
                        selected = if (item.id in selected) selected - item.id else selected + item.id
                    }
                    VaultThumb(
                        controller, item, item.id in selected,
                        Modifier.combinedClickable(
                            onClick = {
                                if (selection.isNotEmpty()) toggle()
                                else controller.navigator.push(Screen.VaultViewer(items.map { it.id }, items.indexOf(item)))
                            },
                            onLongClick = ::toggle,
                        ),
                    )
                }
            }
        }
        if (selection.isNotEmpty()) {
            BottomActionBar {
                Text("${selection.size}", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = {
                    controller.enrich.takeOutOfVault(selection)
                    selected = emptySet()
                }) { Text("Remettre en galerie") }
                Button(
                    onClick = { deleting = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Effacer") }
            }
        }
    }
    if (deleting) {
        ConfirmDialog(
            title = "Effacer définitivement ?",
            body = countOf(items.filter { it.id in selected }) + " du coffre ne pourront plus être récupérées : le coffre n'a pas de corbeille.",
            confirmLabel = "Effacer",
            onDismiss = { deleting = false },
            onConfirm = {
                deleting = false
                controller.enrich.deleteFromVault(selection)
                selected = emptySet()
            },
        )
    }
}

private fun countOf(items: List<VaultItem>): String {
    val videos = items.count { it.isVideo }
    return Format.media(items.size - videos, videos)
}

@Composable
private fun VaultThumb(controller: AppController, item: VaultItem, selected: Boolean, modifier: Modifier) {
    val bytes by produceState<ByteArray?>(null, item.id) { value = controller.enrich.vault.thumbnail(item.id) }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier.aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .then(modifier),
    ) {
        if (bytes != null) {
            AsyncImage(bytes, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (item.isVideo) VideoBadge(item.durationMs, Modifier.align(Alignment.TopStart))
    }
}

@Composable
private fun VaultOptions(controller: AppController, modifier: Modifier, onClose: () -> Unit) {
    val vault = controller.enrich.vault
    val scope = rememberCoroutineScope()
    val biometric by vault.biometricEnabled.collectAsState()
    var result by remember { mutableStateOf<String?>(null) }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (vault.biometricAvailable()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ouvrir avec l'empreinte", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Le code reste nécessaire si vous changez les empreintes du téléphone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(biometric, onCheckedChange = { on -> scope.launch { vault.setBiometric(on) } })
            }
        }
        Text("Changer le code", style = MaterialTheme.typography.titleMedium)
        NewCodeForm("Changer le code") { result = if (vault.changeCode(it)) "Code changé." else "Le code n'a pas pu être changé." }
        result?.let { Text(it) }
        TextButton(onClick = onClose) { Text("Revenir au coffre") }
    }
}

/** Photo ou vidéo du coffre en plein écran, déchiffrée en mémoire seulement. */
@Composable
fun VaultViewerScreen(controller: AppController, itemIds: List<String>, startIndex: Int) {
    VaultGuard(controller)
    val vault = controller.enrich.vault
    val status by vault.status.collectAsState()
    val videos = remember(itemIds) { vault.items.value.filter { it.isVideo }.map { it.id }.toSet() }
    LaunchedEffect(status) { if (status != VaultStatus.UNLOCKED) controller.navigator.back() }
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, itemIds.lastIndex)) { itemIds.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { itemIds[it] }) { page ->
            val id = itemIds[page]
            val isVideo = id in videos
            var failed by remember { mutableStateOf(false) }
            val bytes by produceState<ByteArray?>(null, id) {
                // Une vidéo ne tient pas en mémoire : on montre sa miniature, puis le lecteur la déchiffre peu à peu.
                value = if (isVideo) vault.thumbnail(id) else vault.content(id)
                failed = value == null
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when {
                    bytes != null ->
                        AsyncImage(bytes, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                    failed -> Text("Ce fichier ne peut pas être lu.", color = Color.White)
                    else -> CircularProgressIndicator()
                }
                if (isVideo && !failed) PlayableVideo(VideoSource.Vault(id), active = pager.settledPage == page)
            }
        }
        IconButton(onClick = { controller.navigator.back() }, modifier = Modifier.safeDrawingPadding()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour", tint = Color.White)
        }
    }
}
