package com.sorbos.fitness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sorbos.fitness.data.ExerciseState
import com.sorbos.fitness.domain.Plan
import com.sorbos.fitness.domain.PlanDiff
import com.sorbos.fitness.domain.load
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanScreen(
    active: Plan?,
    weights: Map<String, ExerciseState>,
    vm: MainViewModel,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
) {
    var importing by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Scaffold(topBar = { TopAppBar(title = { Text("Plan") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Talk to your coach", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "1. Copy your context and paste it into Claude (fitness-coach skill).\n" +
                            "2. Discuss. 3. Copy Claude's reply and import it here.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            vm.copyContext { text ->
                                clipboard.setText(AnnotatedString(text))
                                Toast.makeText(context, "Copied. Paste it into Claude.", Toast.LENGTH_SHORT).show()
                            }
                        }) { Text("Copy context") }
                        OutlinedButton(onClick = { importing = "" }) { Text("Import plan") }
                    }
                }
            }
            if (active == null) {
                OutlinedButton(onClick = { importing = vm.starterPlanText() }) { Text("Use starter plan") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onEdit) { Text("Edit plan") }
                    TextButton(onClick = onHistory) { Text("Plan history") }
                }
            }
            if (active == null) {
                Text("No plan yet. Paste a plan from Claude's fitness-coach skill.")
                return@Column
            }
            Text(active.name, style = MaterialTheme.typography.headlineSmall)
            if (active.changes.isNotEmpty()) {
                Text("Latest changes", style = MaterialTheme.typography.labelLarge)
                active.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
            active.notes?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            active.rotation.forEachIndexed { i, w ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${i + 1}. ${w.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        w.exercises.forEach { e ->
                            Text(
                                "${e.name}: ${PlanDiff.describe(e)} · " +
                                    (weights[e.id]?.let { load(it.workingWeightKg) } ?: "weight on first use") +
                                    " · rest ${e.rest}s",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }

    importing?.let { initial ->
        ImportDialog(initial, vm, onDismiss = { importing = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportDialog(initial: String, vm: MainViewModel, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    fun check() = scope.launch { preview = vm.previewImport(text) }
    LaunchedEffect(Unit) { if (initial.isNotEmpty()) preview = vm.previewImport(initial) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Import plan") },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close") } },
                )
            },
            bottomBar = {
                val valid = preview as? ImportPreview.Valid
                if (valid != null) {
                    Surface(tonalElevation = 3.dp) {
                        Row(
                            Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(onClick = { vm.acceptImport(valid.plan); onDismiss() }, modifier = Modifier.weight(1f)) {
                                Text("Accept")
                            }
                            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Paste Claude's reply or just the JSON block. Text around the block is ignored.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        text = clipboard.getText()?.text.orEmpty()
                        check()
                    }) { Text("Paste from clipboard") }
                    OutlinedButton(onClick = { check() }, enabled = text.isNotBlank()) { Text("Check") }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; preview = null },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    label = { Text("Plan") },
                )
                when (val p = preview) {
                    null -> {}
                    is ImportPreview.Invalid -> {
                        Text("Can't import this plan", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        p.errors.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
                        Text(
                            "Tip: paste these errors back to Claude and ask for a corrected plan.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    is ImportPreview.Valid -> {
                        Text(p.plan.name, style = MaterialTheme.typography.titleMedium)
                        if (p.plan.changes.isNotEmpty()) {
                            Text("Claude's changelog", style = MaterialTheme.typography.labelLarge)
                            p.plan.changes.forEach { Text("• $it") }
                        }
                        Text("What changes in the app", style = MaterialTheme.typography.labelLarge)
                        p.changes.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        Text(
                            "The rotation restarts at ${p.plan.rotation.first().name}.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}
