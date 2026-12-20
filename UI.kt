@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.chatmakerpro

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chatmakerpro.core.*
import com.chatmakerpro.export.ExportMode
import com.chatmakerpro.net.AudioPlayer
import com.chatmakerpro.render.ChatRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ======================= utilidades =======================

@Composable
fun rememberThumb(path: String?, max: Int = 256): ImageBitmap? {
    val st = produceState<ImageBitmap?>(null, path) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            try {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, o)
                var s = 1
                while (o.outWidth / s > max || o.outHeight / s > max) s *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })?.asImageBitmap()
            } catch (e: Exception) { null }
        }
    }
    return st.value
}

@Composable
fun PreviewCanvas(project: Project, tMs: Long, modifier: Modifier = Modifier) {
    val renderer = remember { ChatRenderer() }
    val timeline = remember(project) { TimelineBuilder.build(project) }
    Canvas(modifier.aspectRatio(9f / 16f).clip(MaterialTheme.shapes.medium)) {
        drawIntoCanvas { c -> renderer.draw(c.nativeCanvas, size.width, size.height, project, timeline, tMs) }
    }
}

/** Vista previa con el vídeo de fondo detrás (si hay) y el chat encima. Admite arrastrar/pellizcar para colocar el chat. */
@Composable
fun ChatStage(
    p: Project, tMs: Long, playing: Boolean, startMs: Long, modifier: Modifier = Modifier,
    gestures: ((Float, Float, Float) -> Unit)? = null
) {
    val videoUri = if (p.floating) p.bgVideoUri else null
    val renderer = remember { ChatRenderer() }
    val timeline = remember(p) { TimelineBuilder.build(p) }
    Box(modifier.aspectRatio(9f / 16f).clip(MaterialTheme.shapes.medium).background(Color.Black)) {
        if (videoUri != null) BgVideo(videoUri, p.bgVideoDurMs, startMs, tMs, playing, Modifier.fillMaxSize())
        var cm = Modifier.fillMaxSize()
        if (gestures != null) {
            cm = cm.pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ -> gestures(pan.x / size.width, pan.y / size.height, zoom) }
            }
        }
        Canvas(cm) {
            drawIntoCanvas { c -> renderer.draw(c.nativeCanvas, size.width, size.height, p, timeline, tMs, transparent = videoUri != null) }
        }
    }
}

// ======================= inicio =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel) {
    var showNew by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Project?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Chat Maker Pro") }, actions = {
                IconButton(onClick = { vm.screen = Screen.SETTINGS }) { Icon(Icons.Default.Settings, "Ajustes") }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { showNew = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nuevo chat") })
        }
    ) { pad ->
        if (vm.projects.isEmpty()) {
            Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Aún no tienes proyectos.\nPulsa «Nuevo chat» para empezar.", textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(vm.projects, key = { it.id }) { p ->
                    var menu by remember { mutableStateOf(false) }
                    Card(onClick = { vm.open(p.id) }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.titleMedium)
                                Text("${p.style.label} · ${p.messages.size} mensajes", style = MaterialTheme.typography.bodySmall)
                            }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Más") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Duplicar") }, onClick = { menu = false; vm.duplicate(p.id) })
                                    DropdownMenuItem(text = { Text("Eliminar") }, onClick = { menu = false; toDelete = p })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showNew) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { showNew = false },
            title = { Text("Nuevo chat") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nombre del proyecto") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { showNew = false; vm.newProject(name) }) { Text("Crear") } },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancelar") } })
    }
    toDelete?.let { p ->
        AlertDialog(onDismissRequest = { toDelete = null },
            title = { Text("Eliminar proyecto") }, text = { Text("¿Eliminar «${p.name}» y sus audios? No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { vm.delete(p.id); toDelete = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancelar") } })
    }
}

// ======================= ajustes =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    var url by remember { mutableStateOf(vm.backendUrl) }
    var token by remember { mutableStateOf(vm.appToken) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Ajustes") }, navigationIcon = {
            IconButton(onClick = { vm.screen = Screen.HOME }) { Icon(Icons.Default.ArrowBack, "Volver") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tu clave de ElevenLabs vive solo en el backend (variable de entorno). Aquí solo pones la dirección del backend y el APP_TOKEN que definiste en su .env.", style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(url, { url = it }, label = { Text("URL del backend (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(token, { token = it }, label = { Text("APP_TOKEN") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.saveSettings(url, token) }) { Text("Guardar") }
                OutlinedButton(onClick = { vm.saveSettings(url, token); vm.testConnection() }) { Text("Probar conexión") }
            }
            vm.credits?.let { Text("Caracteres usados: ${it.used} / ${it.limit}") }
        }
    }
}

// ======================= proyecto =======================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(vm: AppViewModel) {
    val p = vm.current
    if (p == null) { LaunchedEffect(Unit) { vm.screen = Screen.HOME }; return }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Mensajes", "Personajes", "Estilo", "Lugar del chat", "Vista previa")
    Scaffold(topBar = {
        TopAppBar(title = { Text(p.name, maxLines = 1) }, navigationIcon = {
            IconButton(onClick = { vm.screen = Screen.HOME }) { Icon(Icons.Default.ArrowBack, "Volver") }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) }) }
            }
            when (tab) {
                0 -> MessagesTab(vm, p)
                1 -> CharactersTab(vm, p)
                2 -> StyleTab(vm, p)
                3 -> PlaceTab(vm, p)
                else -> PreviewTab(vm, p)
            }
        }
    }
}

// ----------------------- mensajes -----------------------

@Composable
fun MessagesTab(vm: AppViewModel, p: Project) {
    var input by remember { mutableStateOf("") }
    var showStories by remember { mutableStateOf(false) }
    var pendingPhoto by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = pendingPhoto
        if (uri != null && id != null) vm.setMessageImage(id, uri)
        pendingPhoto = null
    }
    if (showStories) StoriesDialog(vm) { showStories = false }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Escribe con comandos (una línea = un mensaje)", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(input, { input = it }, modifier = Modifier.fillMaxWidth(), minLines = 4,
                        placeholder = { Text("d: Hola, ¿estás ahí?\ni: Sí, dime.\nf:\nd: Mira esta foto.") })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("d:", "i:", "f:").forEach { cmd ->
                            AssistChip(onClick = { input = (if (input.isEmpty() || input.endsWith("\n")) input else input + "\n") + "$cmd " }, label = { Text(cmd) })
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { vm.addFromCommands(input); input = "" }, enabled = input.isNotBlank()) { Text("Añadir") }
                    }
                    Text("d: = derecha · i: = izquierda · f: = foto de la galería", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { showStories = true }) { Text("Crear varias historias de golpe") }
                }
            }
        }
        if (p.messages.isEmpty()) item { Text("Aún no hay mensajes.", style = MaterialTheme.typography.bodyMedium) }
        items(p.messages, key = { it.id }) { m ->
            val idx = p.messages.indexOf(m)
            MessageRow(m, idx, p.messages.size, vm) { id ->
                pendingPhoto = id
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }
}

@Composable
fun StoriesDialog(vm: AppViewModel, onClose: () -> Unit) {
    var txt by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Crear varias historias") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pega varias historias separadas por una línea con --- . Cada una crea un proyecto nuevo con los mismos personajes, voces, estilo, fondo y lugar del chat que este.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(txt, { txt = it }, minLines = 8, modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    placeholder = { Text("d: Hola\ni: Qué tal\n---\nd: Otra historia\ni: ...") })
            }
        },
        confirmButton = { TextButton(onClick = { vm.createStories(txt); onClose() }, enabled = txt.isNotBlank()) { Text("Crear") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancelar") } }
    )
}

@Composable
fun MessageRow(m: Message, index: Int, count: Int, vm: AppViewModel, onPickPhoto: (String) -> Unit) {
    var edit by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip(onClick = { vm.swapSide(m.id) }, label = { Text(if (m.side == Side.LEFT) "Izquierda ⇄" else "Derecha ⇄") })
                Spacer(Modifier.width(8.dp))
                Text("#${index + 1}", style = MaterialTheme.typography.labelMedium)
                if (m.audioPath != null) { Spacer(Modifier.width(8.dp)); Text("🔊 ${m.durationMs / 1000f}s", style = MaterialTheme.typography.labelMedium) }
            }
            Spacer(Modifier.height(6.dp))
            if (m.type == MessageType.TEXT) Text(m.text)
            else {
                val thumb = rememberThumb(m.imagePath)
                if (thumb != null) Image(thumb, null, Modifier.height(120.dp).clip(MaterialTheme.shapes.small), contentScale = ContentScale.Fit)
                TextButton(onClick = { onPickPhoto(m.id) }) { Text(if (m.imagePath == null) "Elegir foto" else "Cambiar foto") }
            }
            Row {
                IconButton(onClick = { vm.moveMessage(m.id, -1) }, enabled = index > 0) { Icon(Icons.Default.KeyboardArrowUp, "Subir") }
                IconButton(onClick = { vm.moveMessage(m.id, 1) }, enabled = index < count - 1) { Icon(Icons.Default.KeyboardArrowDown, "Bajar") }
                if (m.type == MessageType.TEXT) IconButton(onClick = { edit = true }) { Icon(Icons.Default.Edit, "Editar") }
                IconButton(onClick = { vm.removeMessage(m.id) }) { Icon(Icons.Default.Delete, "Eliminar") }
                if (m.audioPath != null) IconButton(onClick = { AudioPlayer.play(m.audioPath) }) { Icon(Icons.Default.PlayArrow, "Escuchar") }
            }
        }
    }
    if (edit) {
        var t by remember { mutableStateOf(m.text) }
        AlertDialog(onDismissRequest = { edit = false }, title = { Text("Editar mensaje") },
            text = { OutlinedTextField(t, { t = it }, modifier = Modifier.fillMaxWidth(), minLines = 2) },
            confirmButton = { TextButton(onClick = { vm.editText(m.id, t); edit = false }, enabled = t.isNotBlank()) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Cancelar") } })
    }
}

// ----------------------- personajes -----------------------

@Composable
fun CharactersTab(vm: AppViewModel, p: Project) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Voces de ElevenLabs", style = MaterialTheme.typography.titleSmall)
                Text(if (vm.voices.isEmpty()) "Aún no se han cargado voces." else "${vm.voices.size} voces disponibles.", style = MaterialTheme.typography.bodySmall)
                vm.credits?.let { Text("Caracteres usados: ${it.used} / ${it.limit}", style = MaterialTheme.typography.bodySmall) }
                Button(onClick = { vm.fetchVoices() }) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Cargar voces") }
            }
        }
        PersonaCard("Personaje izquierdo (i:)", p.left, true, vm) { n -> vm.update { it.copy(left = n) } }
        PersonaCard("Personaje derecho (d:)", p.right, false, vm) { n -> vm.update { it.copy(right = n) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaCard(title: String, c: Persona, isLeft: Boolean, vm: AppViewModel, onChange: (Persona) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.setAvatar(isLeft, uri) }
    val thumb = rememberThumb(c.avatarPath, 128)
    var exp by remember { mutableStateOf(false) }
    val s = c.voiceSettings
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.extraLarge), contentAlignment = Alignment.Center) {
                    if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, null) }
                    }
                }
                OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Foto de perfil") }
            }
            OutlinedTextField(c.name, { onChange(c.copy(name = it)) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(c.username, { onChange(c.copy(username = it)) }, label = { Text("Nombre de usuario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ExposedDropdownMenuBox(expanded = exp, onExpandedChange = { exp = it }) {
                OutlinedTextField(c.voiceName ?: "Sin voz asignada", {}, readOnly = true, label = { Text("Voz") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(exp) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                ExposedDropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
                    if (vm.voices.isEmpty()) DropdownMenuItem(text = { Text("Pulsa «Cargar voces» primero") }, onClick = { exp = false })
                    vm.voices.forEach { v ->
                        DropdownMenuItem(text = { Text(v.name) }, onClick = { onChange(c.copy(voiceId = v.id, voiceName = v.name)); exp = false })
                    }
                }
            }
            LabeledSlider("Velocidad", s.speed, 0.7f..1.2f) { onChange(c.copy(voiceSettings = s.copy(speed = it))) }
            LabeledSlider("Estabilidad", s.stability, 0f..1f) { onChange(c.copy(voiceSettings = s.copy(stability = it))) }
            LabeledSlider("Similitud", s.similarityBoost, 0f..1f) { onChange(c.copy(voiceSettings = s.copy(similarityBoost = it))) }
            OutlinedButton(onClick = { vm.testVoice(c) }, enabled = c.voiceId != null) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Probar voz") }
        }
    }
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text("$label: ${"%.2f".format(value)}", style = MaterialTheme.typography.labelMedium)
        Slider(value, onChange, valueRange = range)
    }
}

// ----------------------- estilo -----------------------

@Composable
fun StyleTab(vm: AppViewModel, p: Project) {
    val tl = remember(p) { TimelineBuilder.build(p) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Estilo del chat", style = MaterialTheme.typography.titleSmall)
        ChatStyle.values().forEach { s ->
            Card(onClick = { vm.update { it.copy(style = s) } }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = p.style == s, onClick = { vm.update { it.copy(style = s) } })
                    Text(s.label, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        val vidPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.setBgVideo(uri) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Vídeo de fondo", style = MaterialTheme.typography.titleSmall)
                Text("Elige un clip largo (1 minuto, 10 minutos o más). Cada vez que exportes un MP4 se usa una parte distinta, una detrás de otra.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vidPicker.launch(arrayOf("video/*")) }) { Text(if (p.bgVideoUri == null) "Elegir vídeo" else "Cambiar vídeo") }
                    if (p.bgVideoUri != null) TextButton(onClick = { vm.clearBgVideo() }) { Text("Quitar") }
                }
                if (p.bgVideoUri != null) {
                    val cur = vm.bgStart(p)
                    Text("${p.bgVideoName ?: "vídeo"} · dura ${mmss(p.bgVideoDurMs)}", style = MaterialTheme.typography.bodySmall)
                    Text("La próxima exportación empieza en ${mmss(cur)}", style = MaterialTheme.typography.bodyMedium)
                    LabeledSlider("Empezar en (segundos)", cur / 1000f, 0f..maxOf(1f, p.bgVideoDurMs / 1000f - 1f)) { vm.setCursor(p, (it * 1000).toLong()) }
                    OutlinedButton(onClick = { vm.setCursor(p, 0L) }) { Text("Volver al inicio del clip") }
                    Text("El audio del vídeo de fondo se silencia: solo suenan las voces.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.popSound, onCheckedChange = { v -> vm.update { it.copy(popSound = v) } })
            Spacer(Modifier.width(8.dp))
            Text("Sonido de aviso al llegar cada mensaje", style = MaterialTheme.typography.bodyMedium)
        }
        val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.setBackground(uri) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Solo el chat (fondo transparente)", style = MaterialTheme.typography.titleSmall)
                        Text("Chat oscuro en 9:16 anclado arriba: crece hacia abajo y luego se desplaza. El resto queda transparente al exportar en PNG. La imagen de fondo es solo opcional para el MP4.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = p.floating, onCheckedChange = { v -> vm.update { it.copy(floating = v) } })
                }
                if (p.floating) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Elegir imagen de fondo") }
                    if (p.bgPath != null) TextButton(onClick = { vm.update { it.copy(bgPath = null) } }) { Text("Quitar") }
                }
            }
        }
        var unreadTxt by remember(p.id) { mutableStateOf(if (p.unread > 0) p.unread.toString() else "") }
        OutlinedTextField(
            unreadTxt,
            { v -> val d = v.filter { it.isDigit() }.take(3); unreadTxt = d; vm.update { it.copy(unread = d.toIntOrNull() ?: 0) } },
            label = { Text("Mensajes pendientes (número junto a «atrás»)") },
            placeholder = { Text("Ej.: 78") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        LabeledSlider("Pausa entre mensajes (s)", p.pauseMs / 1000f, 0.2f..3f) { v -> vm.update { it.copy(pauseMs = (v * 1000).toLong()) } }
        LabeledSlider("Velocidad de aparición", p.speed, 0.5f..2f) { v -> vm.update { it.copy(speed = v) } }
        Text("Así se verá el final del chat:", style = MaterialTheme.typography.bodySmall)
        PreviewCanvas(p, tl.totalMs, Modifier.height(420.dp).align(Alignment.CenterHorizontally))
    }
}

// ----------------------- lugar del chat -----------------------

@Composable
fun PlaceTab(vm: AppViewModel, p: Project) {
    val tl = remember(p) { TimelineBuilder.build(p) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Elegir lugar del chat", style = MaterialTheme.typography.titleMedium)
        Text("Arrastra el chat con un dedo para moverlo y pellizca con dos dedos para agrandarlo o achicarlo. También puedes usar los controles de abajo.", style = MaterialTheme.typography.bodySmall)
        ChatStage(p, tl.totalMs, false, vm.bgStart(p), Modifier.height(430.dp), gestures = { dx, dy, zoom ->
            vm.update { q ->
                q.copy(
                    chatCx = (q.chatCx + dx).coerceIn(0f, 1f),
                    chatTop = (q.chatTop + dy).coerceIn(0f, 0.95f),
                    chatScale = (q.chatScale * zoom).coerceIn(0.3f, 1.4f)
                )
            }
        })
        LabeledSlider("Tamaño: ${(p.chatScale * 100).toInt()}%", p.chatScale, 0.3f..1.4f) { v -> vm.update { it.copy(chatScale = v) } }
        LabeledSlider("Horizontal: ${(p.chatCx * 100).toInt()}%", p.chatCx, 0f..1f) { v -> vm.update { it.copy(chatCx = v) } }
        LabeledSlider("Vertical: ${(p.chatTop * 100).toInt()}%", p.chatTop, 0f..0.95f) { v -> vm.update { it.copy(chatTop = v) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.update { it.copy(chatCx = 0.5f) } }) { Text("Centrar") }
            OutlinedButton(onClick = { vm.update { it.copy(chatScale = 1f, chatCx = 0.5f, chatTop = 0.056f) } }) { Text("Restablecer") }
        }
        Text("Si el chat es grande y lo bajas, su altura máxima se ajusta y el texto se desplaza antes.", style = MaterialTheme.typography.bodySmall)
    }
}

// ----------------------- vista previa y exportación -----------------------

@Composable
fun PreviewTab(vm: AppViewModel, p: Project) {
    val tl = remember(p) { TimelineBuilder.build(p) }
    var t by remember { mutableLongStateOf(tl.totalMs) }
    var playing by remember { mutableStateOf(false) }

    LaunchedEffect(playing) {
        if (!playing) { AudioPlayer.stop(); return@LaunchedEffect }
        if (t >= tl.totalMs) t = 0L
        val startWall = System.nanoTime() - t * 1_000_000L
        val played = HashSet<Int>()
        tl.slots.forEachIndexed { i, s -> if (s.startMs < t) played += i }
        while (playing) {
            withFrameNanos { }
            val now = (System.nanoTime() - startWall) / 1_000_000L
            t = now
            tl.slots.forEachIndexed { i, s ->
                val path = p.messages.getOrNull(i)?.audioPath
                if (i !in played && s.startMs <= now) { played += i; if (path != null) AudioPlayer.play(path); if (p.popSound) AudioPlayer.playPop() }
            }
            if (now >= tl.totalMs) { t = tl.totalMs; playing = false }
        }
    }
    DisposableEffect(Unit) { onDispose { AudioPlayer.stop() } }

    val needAudio = p.messages.count { it.type == MessageType.TEXT && it.audioPath == null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        ChatStage(p, t, playing, vm.bgStart(p), Modifier.height(440.dp))
        if (p.bgVideoUri != null) Text("Fondo desde ${mmss(vm.bgStart(p))}: es la parte que usará la próxima exportación MP4.", style = MaterialTheme.typography.bodySmall)
        Slider(value = t.toFloat(), onValueChange = { t = it.toLong(); playing = false }, valueRange = 0f..tl.totalMs.toFloat())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { playing = !playing }, enabled = p.messages.isNotEmpty()) {
                if (!playing) Icon(Icons.Default.PlayArrow, null) else Icon(Icons.Default.Close, null)
                Spacer(Modifier.width(6.dp)); Text(if (playing) "Detener" else "Reproducir")
            }
            OutlinedButton(onClick = { playing = false; t = 0L }) { Text("Inicio") }
        }
        HorizontalDivider()
        Text(if (needAudio == 0) "Todos los mensajes de texto tienen audio." else "$needAudio mensaje(s) sin audio.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { playing = false; vm.generateAudios() }, modifier = Modifier.fillMaxWidth(), enabled = p.messages.any { it.type == MessageType.TEXT }) {
            Text("Generar audios con ElevenLabs")
        }
        Text("Exportar", style = MaterialTheme.typography.titleSmall)
        Text("Se exporta en segundo plano y en cola: puedes pulsar varios y seguir usando la app.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { playing = false; vm.export(ExportMode.PNG_MESSAGES) }, modifier = Modifier.fillMaxWidth(), enabled = p.messages.isNotEmpty()) {
            Text("PNG transparentes por mensaje + audio (ZIP)")
        }
        OutlinedButton(onClick = { playing = false; vm.export(ExportMode.PNG_SEQUENCE) }, modifier = Modifier.fillMaxWidth(), enabled = p.messages.isNotEmpty()) {
            Text("Secuencia PNG 30 fps + audio (ZIP, pesado)")
        }
        OutlinedButton(onClick = { playing = false; vm.export(ExportMode.MP4_GREEN) }, modifier = Modifier.fillMaxWidth(), enabled = p.messages.isNotEmpty()) {
            Text("MP4 con fondo verde (para quitarlo en tu editor)")
        }
        OutlinedButton(onClick = { playing = false; vm.export(ExportMode.MP4) }, modifier = Modifier.fillMaxWidth(), enabled = p.messages.isNotEmpty()) {
            Text(if (p.bgVideoUri != null) "MP4 con vídeo de fondo (usa la siguiente parte)" else "MP4 normal (con imagen de fondo)")
        }
    }
}


// ======================= cola de exportaciones =======================

private fun shareFile(ctx: Context, uri: Uri, mode: ExportMode) {
    val mime = if (mode == ExportMode.MP4 || mode == ExportMode.MP4_GREEN) "video/mp4" else "application/zip"
    val i = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try { ctx.startActivity(Intent.createChooser(i, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

@Composable
fun ExportBanner(vm: AppViewModel, modifier: Modifier = Modifier) {
    if (vm.jobs.isEmpty()) return
    val ctx = LocalContext.current
    Card(modifier.fillMaxWidth().padding(8.dp), elevation = CardDefaults.cardElevation(8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Exportaciones", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (vm.jobs.any { it.state == JobState.DONE || it.state == JobState.FAILED })
                    TextButton(onClick = { vm.clearFinished() }) { Text("Limpiar") }
            }
            vm.jobs.takeLast(4).forEach { j ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(j.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(
                                when (j.state) {
                                    JobState.QUEUED -> "En cola"
                                    JobState.RUNNING -> "Exportando ${(j.progress * 100).toInt()}%"
                                    JobState.DONE -> "Listo · ${j.message ?: ""}"
                                    JobState.FAILED -> "Error: ${j.message ?: ""}"
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (j.state == JobState.DONE && j.result != null)
                            TextButton(onClick = { shareFile(ctx, j.result, j.mode) }) { Text("Compartir") }
                        if (j.state == JobState.QUEUED || j.state == JobState.FAILED)
                            TextButton(onClick = { vm.removeJob(j.id) }) { Text("Quitar") }
                    }
                    if (j.state == JobState.RUNNING) LinearProgressIndicator(progress = { j.progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
