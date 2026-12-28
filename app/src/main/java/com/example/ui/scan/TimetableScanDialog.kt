package com.example.ui.scan

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.ClassTime
import com.example.data.remote.ScannedClass
import com.example.data.remote.ScannedTimetable
import com.example.ui.components.AnimatedCountText
import com.example.ui.components.ConfettiView
import com.example.ui.components.NeumorphicButton
import com.example.ui.components.bounceClick
import com.example.ui.components.staggeredEntrance
import com.example.ui.theme.AttendDanger
import com.example.ui.theme.AttendSuccess
import com.example.ui.theme.AttendWarning
import com.example.ui.viewmodel.AttendTrackViewModel
import com.example.ui.viewmodel.TimetableScanState
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalTime

private const val KEY_PAGE = "https://aistudio.google.com/apikey"

/** Full-screen flow: pick a timetable picture, watch Gemini read it, check the result, save. */
@Composable
fun TimetableScanDialog(viewModel: AttendTrackViewModel, onDismiss: () -> Unit) {
    val state by viewModel.scanState.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val hasAttendance = viewModel.allAttendanceRecords.collectAsState().value.isNotEmpty()

    val close = {
        viewModel.resetScan()
        onDismiss()
    }

    Dialog(
        onDismissRequest = { if (state !is TimetableScanState.Saving) close() },
        // An outside tap or stray back press must not silently throw away a finished scan
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box {
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Scan Timetable",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = close, enabled = state !is TimetableScanState.Saving) {
                            Icon(Icons.Default.Close, "Close scanner")
                        }
                    }
                    AnimatedContent(
                        targetState = state,
                        contentKey = { it::class },
                        transitionSpec = {
                            (fadeIn(tween(350)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 8 }) togetherWith
                                (fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 12 })
                        },
                        label = "scan_step",
                        modifier = Modifier.weight(1f)
                    ) { step ->
                        when (step) {
                            TimetableScanState.Idle -> PickStep(
                                viewModel = viewModel,
                                defaultHint = listOfNotNull(
                                    profile?.section?.takeIf { it.isNotBlank() }?.let { "Section $it" },
                                    profile?.group?.takeIf { it.isNotBlank() }?.let { "Group $it" }
                                ).joinToString(", ")
                            )
                            is TimetableScanState.Scanning -> ScanningStep(step.image)
                            is TimetableScanState.Review -> ReviewStep(
                                scan = step.scan,
                                hasAttendance = hasAttendance,
                                onChange = viewModel::updateScan,
                                onRetake = viewModel::resetScan,
                                onSave = { keep -> viewModel.importScan(step.scan, keep) }
                            )
                            TimetableScanState.Saving -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                            is TimetableScanState.Done -> DoneStep(step, close)
                            is TimetableScanState.Failed -> FailedStep(step, viewModel)
                        }
                    }
                }
                ConfettiView(trigger = state is TimetableScanState.Done)
            }
        }
    }
}

/** Invitation shown while there is no timetable yet. */
@Composable
fun ScanPromoCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shift by rememberInfiniteTransition(label = "promo").animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Reverse),
        label = "promo_shift"
    )
    Row(
        modifier
            .fillMaxWidth()
            .bounceClick(pressedScale = 0.96f, onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.primary),
                    start = Offset(shift - 600f, 0f),
                    end = Offset(shift + 600f, 400f)
                )
            )
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(38.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text("Scan your timetable", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            Text(
                "One screenshot sets up your subjects, teachers, rooms and reminders",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun PickStep(viewModel: AttendTrackViewModel, defaultHint: String) {
    val context = LocalContext.current
    var hasKey by remember { mutableStateOf(viewModel.getEffectiveGeminiApiKey().isNotBlank()) }
    var hint by rememberSaveable(defaultHint) { mutableStateOf(defaultHint) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.scanTimetable(it, hint) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) cameraUri?.let { viewModel.scanTimetable(it, hint) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PulsingBadge(Icons.Default.AutoAwesome, MaterialTheme.colorScheme.primary)
        Text(
            "Your timetable, from one picture",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center
        )
        Text(
            "Pick a screenshot or take a photo. Gemini reads every class, then you check it before anything is saved.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.75f),
            textAlign = TextAlign.Center
        )

        AnimatedContent(hasKey, label = "key_or_pick") { ready ->
            if (!ready) {
                KeyCard(onSave = {
                    viewModel.saveCustomGeminiApiKey(it)
                    hasKey = true
                })
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(
                        value = hint,
                        onValueChange = { hint = it },
                        label = { Text("Your section and group (optional)") },
                        supportingText = { Text("Helps when one sheet lists several sections") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    NeumorphicButton(
                        onClick = {
                            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth().testTag("scan_gallery")
                    ) { ButtonLabel(Icons.Default.PhotoLibrary, "Choose screenshot") }
                    NeumorphicButton(
                        onClick = {
                            val dir = File(context.cacheDir, "timetable_photos").apply { mkdirs() }
                            dir.listFiles()?.forEach { it.delete() }
                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.files", File(dir, "${System.currentTimeMillis()}.jpg")
                            )
                            cameraUri = uri
                            runCatching { camera.launch(uri) } // no camera app installed: nothing to open
                        },
                        backgroundColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) { ButtonLabel(Icons.Default.PhotoCamera, "Take a photo", MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        Text(
            "The picture is sent to Google Gemini using your own key.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun KeyCard(onSave: (String) -> Unit) {
    val context = LocalContext.current
    var key by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Key, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("One-time setup", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Scanning needs a free Gemini key. Open Google AI Studio, tap Create API key, copy it and paste it here.",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedButton(
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(KEY_PAGE))) } },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Get a free key") }
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim() },
            label = { Text("Paste your key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("scan_key")
        )
        NeumorphicButton(
            onClick = { onSave(key) },
            enabled = key.length >= 20,
            backgroundColor = MaterialTheme.colorScheme.primary.copy(alpha = if (key.length >= 20) 1f else 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) { ButtonLabel(Icons.Default.CheckCircle, "Save key") }
    }
}

@Composable
private fun ScanningStep(image: Uri) {
    val messages = listOf("Looking at the grid", "Matching days and times", "Reading subjects and rooms", "Finding teachers", "Almost there")
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (index < messages.lastIndex) {
            delay(3500)
            index++
        }
    }
    val sweep by rememberInfiniteTransition(label = "scan").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "sweep"
    )
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically)
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(2.dp, Brush.linearGradient(listOf(primary, secondary)), RoundedCornerShape(24.dp))
        ) {
            AsyncImage(image, "Timetable being scanned", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            // Glow trailing the laser line
            Box(
                Modifier
                    .offset(y = (maxHeight + 60.dp) * sweep - 60.dp)
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.45f))))
            )
            Box(
                Modifier
                    .offset(y = (maxHeight + 60.dp) * sweep)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Brush.horizontalGradient(listOf(primary, secondary, primary)))
            )
        }
        AnimatedContent(
            targetState = messages[index],
            transitionSpec = {
                (fadeIn() + slideInVertically { it }) togetherWith (fadeOut() + slideOutVertically { -it })
            },
            label = "scan_message"
        ) { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        Text(
            "This usually takes under a minute",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReviewStep(
    scan: ScannedTimetable,
    hasAttendance: Boolean,
    onChange: (ScannedTimetable) -> Unit,
    onRetake: () -> Unit,
    onSave: (keepAttendance: Boolean) -> Unit
) {
    var editing by remember { mutableStateOf<ScannedClass?>(null) }
    var keepAttendance by rememberSaveable { mutableStateOf(true) }
    val byDay = remember(scan) { scan.classes.groupBy { it.day }.toSortedMap() }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedCountText(
                scan.classes.size.toFloat(),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text("classes found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    scan.title.ifBlank { "Tap a class to fix it before saving" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
        }
        if (scan.skipped > 0) {
            Text(
                "${scan.skipped} could not be read. Add ${if (scan.skipped == 1) "it" else "them"} by hand after saving.",
                style = MaterialTheme.typography.bodySmall,
                color = AttendWarning
            )
        }
        LazyColumn(
            Modifier.weight(1f).padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            byDay.forEach { (day, classes) ->
                stickyHeader(key = "day_$day") {
                    Text(
                        ScannedTimetable.DAY_NAMES[day - 1],
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(vertical = 6.dp)
                    )
                }
                items(classes, key = { it.id }) { item ->
                    ScannedClassRow(
                        item = item,
                        onEdit = { editing = item },
                        onDelete = { onChange(scan.copy(classes = scan.classes - item)) },
                        modifier = Modifier
                            .animateItem()
                            .staggeredEntrance(classes.indexOf(item))
                    )
                }
            }
        }
        if (hasAttendance) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Keep my attendance", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                    AnimatedContent(keepAttendance, label = "keep_note") { keep ->
                        Text(
                            if (keep) "Only the weekly timetable is replaced"
                            else "Deletes all attendance, exams and study goals",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (keep) MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f) else AttendDanger
                        )
                    }
                }
                Switch(keepAttendance, { keepAttendance = it })
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onRetake, modifier = Modifier.weight(1f).height(50.dp)) { Text("Rescan") }
            NeumorphicButton(
                onClick = { onSave(keepAttendance) },
                enabled = scan.classes.isNotEmpty(),
                modifier = Modifier.weight(2f).testTag("scan_save")
            ) { ButtonLabel(Icons.Default.CheckCircle, "Save timetable") }
        }
    }

    editing?.let { original ->
        EditScannedClassDialog(
            original = original,
            onDismiss = { editing = null },
            onSave = { changed ->
                onChange(
                    scan.copy(
                        classes = scan.classes.map { if (it.id == changed.id) changed else it }
                            .sortedWith(compareBy({ it.day }, { it.start }))
                    )
                )
                editing = null
            }
        )
    }
}

@Composable
private fun ScannedClassRow(item: ScannedClass, onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val accent = if (item.isLab) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Row(
        modifier
            .fillMaxWidth()
            .bounceClick(pressedScale = 0.97f, onClick = onEdit)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).height(40.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.subject, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
            Text(
                listOf(
                    "${display(item.start)} - ${display(item.end)}",
                    if (item.isLab) "Lab" else "Lecture",
                    item.code, item.room, item.teacher
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, "Remove ${item.subject}", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun EditScannedClassDialog(original: ScannedClass, onDismiss: () -> Unit, onSave: (ScannedClass) -> Unit) {
    var draft by remember { mutableStateOf(original) }
    val validTime = draft.end > draft.start

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit class", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(draft.subject, { draft = draft.copy(subject = it) }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.code, { draft = draft.copy(code = it) }, label = { Text("Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.teacher, { draft = draft.copy(teacher = it) }, label = { Text("Teacher") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(draft.room, { draft = draft.copy(room = it) }, label = { Text("Room") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((1..7).toList()) { day ->
                        FilterChip(draft.day == day, { draft = draft.copy(day = day) }, { Text(ScannedTimetable.DAY_NAMES[day - 1].take(3)) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("Starts", draft.start, Modifier.weight(1f)) { draft = draft.copy(start = it) }
                    TimeButton("Ends", draft.end, Modifier.weight(1f)) { draft = draft.copy(end = it) }
                }
                AnimatedVisibility(!validTime) {
                    Text("The class must end after it starts", color = AttendDanger, style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!draft.isLab, { draft = draft.copy(isLab = false) }, { Text("Lecture") })
                    FilterChip(draft.isLab, { draft = draft.copy(isLab = true) }, { Text("Lab") })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = validTime && draft.subject.isNotBlank(),
                onClick = { onSave(draft.copy(subject = draft.subject.trim(), code = draft.code.trim())) }
            ) { Text("Done", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Opens the system clock picker, so a time can never be typed in a form the app cannot read. */
@Composable
fun TimeButton(label: String, value: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val context = LocalContext.current
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .clickable {
                val current = ClassTime.parse(value) ?: LocalTime.of(9, 0)
                TimePickerDialog(
                    context,
                    { _, hour, minute -> onPick(ClassTime.to24Hour(LocalTime.of(hour, minute))) },
                    current.hour, current.minute, false
                ).show()
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
        Text(display(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DoneStep(done: TimetableScanState.Done, onClose: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        AnimatedVisibility(
            shown,
            enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) + fadeIn()
        ) { Icon(Icons.Default.CheckCircle, null, tint = AttendSuccess, modifier = Modifier.size(110.dp)) }
        Text("Timetable saved", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(
            "${done.classes} weekly classes across ${done.subjects} subjects. Reminders are set.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        NeumorphicButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("See my timetable", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FailedStep(failed: TimetableScanState.Failed, viewModel: AttendTrackViewModel) {
    val profile by viewModel.profile.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PulsingBadge(Icons.Default.ErrorOutline, AttendDanger)
        Text(failed.message, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        val retry = {
            failed.image?.let {
                viewModel.scanTimetable(it, listOfNotNull(profile?.section, profile?.group).filter(String::isNotBlank).joinToString(", "))
            } ?: viewModel.resetScan()
        }
        if (failed.keyProblem) {
            KeyCard(onSave = {
                viewModel.saveCustomGeminiApiKey(it)
                retry()
            })
        } else if (failed.image != null) {
            NeumorphicButton(onClick = retry, modifier = Modifier.fillMaxWidth()) {
                Text("Try again", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        OutlinedButton(onClick = viewModel::resetScan, modifier = Modifier.fillMaxWidth()) { Text("Use another picture") }
    }
}

@Composable
private fun PulsingBadge(icon: ImageVector, color: Color) {
    val pulse by rememberInfiniteTransition(label = "badge").animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    Box(
        Modifier.padding(top = 12.dp).size(104.dp).scale(pulse).clip(CircleShape)
            .background(Brush.radialGradient(listOf(color.copy(alpha = 0.4f), color.copy(alpha = 0.08f)))),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = color, modifier = Modifier.size(48.dp)) }
}

@Composable
private fun ButtonLabel(icon: ImageVector, text: String, color: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontWeight = FontWeight.Bold)
    }
}

private fun display(time: String): String = ClassTime.parse(time)?.let { ClassTime.to12Hour(it) } ?: time
