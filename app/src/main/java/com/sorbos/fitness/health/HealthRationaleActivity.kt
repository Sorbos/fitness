package com.sorbos.fitness.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sorbos.fitness.ui.FitnessTheme

/** Health Connect links here from its permission screen ("privacy policy"). */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FitnessTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("How Fitness uses your health data", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Fitness reads sleep, resting heart rate, heart rate variability and steps from Health Connect " +
                                "to show your recovery next to your training. It never writes to Health Connect.",
                        )
                        Text(
                            "The data stays on this phone. It leaves only when you tap \"Copy context\" and paste the " +
                                "result somewhere yourself, such as a chat with Claude.",
                        )
                        Button(onClick = { finish() }) { Text("OK") }
                    }
                }
            }
        }
    }
}
