package com.sorbos.fitness.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.data.Profile
import com.sorbos.fitness.domain.fmtNum

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(profile: Profile, onSave: (Profile) -> Unit, onBack: () -> Unit, extra: @Composable () -> Unit = {}) {
    var age by remember(profile) { mutableStateOf(profile.ageYears?.toString().orEmpty()) }
    var height by remember(profile) { mutableStateOf(profile.heightCm?.toString().orEmpty()) }
    var goal by remember(profile) { mutableStateOf(profile.goalKg?.let { fmtNum(it) }.orEmpty()) }
    var rate by remember(profile) { mutableStateOf(profile.targetRateKgPerWeek?.let { fmtNum(it) }.orEmpty()) }

    // Blank is allowed (= not set); anything else must parse and be plausible.
    val ageV = age.trim().toIntOrNull()?.takeIf { it in 10..100 }
    val heightV = height.trim().toIntOrNull()?.takeIf { it in 100..250 }
    val goalV = parseDecimal(goal)?.takeIf { it in 30.0..300.0 }
    val rateV = parseDecimal(rate)?.takeIf { it in 0.0..1.5 }
    fun bad(text: String, v: Any?) = text.isNotBlank() && v == null
    val valid = !bad(age, ageV) && !bad(height, heightV) && !bad(goal, goalV) && !bad(rate, rateV)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Stays on this phone. It's included when you copy your context for Claude, so the coach knows your goal.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Field("Age", age, "years", KeyboardType.Number, bad(age, ageV)) { age = it }
            Field("Height", height, "cm", KeyboardType.Number, bad(height, heightV)) { height = it }
            Field("Goal weight", goal, "kg", KeyboardType.Decimal, bad(goal, goalV)) { goal = it }
            Field("Target loss rate", rate, "kg/week", KeyboardType.Decimal, bad(rate, rateV)) { rate = it }
            Text(
                "Around 0.5% of bodyweight per week keeps strength best while cutting.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { onSave(Profile(ageYears = ageV, heightCm = heightV, goalKg = goalV, targetRateKgPerWeek = rateV)); onBack() },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
            extra()
        }
    }
}

@Composable
private fun Field(label: String, value: String, suffix: String, type: KeyboardType, error: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier.fillMaxWidth(),
    )
}
