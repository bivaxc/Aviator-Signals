package com.biva.aviatorsignals

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import java.util.Locale
import kotlin.math.sqrt
import kotlin.math.roundToInt

private val Navy = Color(0xFF101827)
private val Panel = Color(0xFF1B2738)
private val Red = Color(0xFFE53945)
private val Muted = Color(0xFF9BA9BA)
private const val PREFS = "aviator_local"
private const val HISTORY = "rounds"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()
        setContent { AviatorApp() }
    }
    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rounds", "Round updates", NotificationManager.IMPORTANCE_DEFAULT))
    }
}

@Composable
private fun AviatorApp() {
    val context = LocalContext.current
    var rounds by remember { mutableStateOf(loadRounds(context)) }
    var input by remember { mutableStateOf("") }
    var targetInput by remember { mutableStateOf("1.50") }
    var status by remember { mutableStateOf("Ready. Add a result or import a game screenshot.") }
    var preRoundSignal by remember { mutableStateOf("NOT GENERATED") }
    var signalExplanation by remember { mutableStateOf("Enter the latest result, then tap Predict Next Round for a historical baseline estimate. It cannot reliably predict Aviator.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) readScreenshot(context, uri) { text ->
            val found = Regex("""(?i)(\d{1,4}(?:[.,]\d{1,2})?)\s*x""").findAll(text)
                .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
                .filter { it >= 1.0 && it <= 10000.0 }.toList()
            if (found.isNotEmpty()) {
                rounds = (rounds + found).takeLast(300)
                saveRounds(context, rounds)
                status = "Imported ${found.size} multiplier(s) from screenshot."
                notify(context, "Results updated", "${found.size} round(s) added. Session signal refreshed.")
            } else status = "No multiplier like 1.25x was detected. Try a clearer screenshot."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val recent = rounds.takeLast(20)
    val average = if (recent.isNotEmpty()) recent.average() else 0.0
    val under2 = if (recent.isNotEmpty()) recent.count { it < 2.0 } * 100.0 / recent.size else 0.0
    val deviation = if (recent.size > 1) sqrt(recent.map { (it - average) * (it - average) }.average()) else 0.0
    val coefficient = if (average > 0.0) deviation / average else 0.0
    val volatility = when {
        recent.size < 10 -> "WAIT • COLLECTING DATA"
        coefficient >= 1.0 -> "HIGH VARIABILITY"
        coefficient >= 0.5 -> "MODERATE VARIABILITY"
        else -> "LOW VARIABILITY"
    }
    val lowRun = rounds.asReversed().takeWhile { it < 2.0 }.size
    val sessionAlert = lowRun >= 3
    val target = targetInput.replace(",", ".").toDoubleOrNull()?.takeIf { it in 1.01..100.0 }

    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Navy, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Navy).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("✈", color = Red, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                Column {
                    Text("AVIATOR", color = Color.White, style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("SIGNAL", color = Red, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black,
                            letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp))
                        Spacer(Modifier.width(6.dp))
                        Text("• LIVE ROUND LOG", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("CURRENT SESSION SIGNAL", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(8.dp))
                    Text("WAIT", color = Red, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text("No reliable next-round prediction is available. Use the volatility reading below as a description of recorded results, not a betting cue.",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Text("RECENT VOLATILITY", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Text(volatility, color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        Metric("ROUNDS", rounds.size.toString())
                        Metric("20-ROUND AVG", if (recent.isEmpty()) "-" else String.format(Locale.US, "%.2fx", average))
                        Metric("BELOW 2x", if (recent.isEmpty()) "-" else "${under2.roundToInt()}%")
                    }
                    if (sessionAlert) {
                        Spacer(Modifier.height(12.dp))
                        Text("SESSION ALERT: ${lowRun} consecutive results below 2x. Consider pausing. This does not predict the next round.",
                            color = Color(0xFFFFC36B), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("NEXT-ROUND CHECK", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(preRoundSignal, color = Red, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    Text(signalExplanation, color = Muted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = {
                        if (rounds.size < 10) {
                            preRoundSignal = "NEED MORE RESULTS"
                            signalExplanation = "Enter at least 10 recent round results. The estimate will use the latest 30 results when available."
                        } else {
                            val sample = rounds.takeLast(30).sorted()
                            val median = if (sample.size % 2 == 0)
                                (sample[sample.size / 2 - 1] + sample[sample.size / 2]) / 2.0
                            else sample[sample.size / 2]
                            val lower = sample[((sample.size - 1) * 25 / 100)]
                            val upper = sample[((sample.size - 1) * 75 / 100)]
                            preRoundSignal = String.format(Locale.US, "BASELINE GUESS: %.2fx", median)
                            signalExplanation = String.format(Locale.US,
                                "Based on the last %d results. The middle half of those results ranged from %.2fx to %.2fx. This is a simple historical baseline, not a reliable prediction. The next round may be far outside this range.",
                                sample.size, lower, upper)
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("PREDICT NEXT ROUND") }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("YOUR TEST CASH-OUT TARGET", color = Color.White, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = targetInput, onValueChange = { targetInput = it }, modifier = Modifier.weight(1f),
                    singleLine = true, placeholder = { Text("e.g. 1.50") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                Text(if (target != null) String.format(Locale.US, "%.2fx", target) else "Invalid", color = if (target != null) Color(0xFF55D6A0) else Red, fontWeight = FontWeight.Bold)
            }
            Text("This is your own testing threshold, not an app-generated winning recommendation.", color = Muted, style = MaterialTheme.typography.bodySmall)

            Spacer(Modifier.height(14.dp))
            Text("ADD ROUND RESULT", color = Color.White, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                    placeholder = { Text("e.g. 1.85") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                Button(onClick = {
                    val v = input.replace(",", ".").toDoubleOrNull()
                    if (v != null && v >= 1.0 && v <= 10000.0) {
                        rounds = (rounds + v).takeLast(300); saveRounds(context, rounds)
                        input = ""; status = "Round saved. Session signal refreshed."
                        notify(context, "Round saved", "New result: ${String.format(Locale.US, "%.2f", v)}x. Signal refreshed.")
                    } else status = "Enter a valid multiplier of at least 1.00."
                }) { Text("ADD") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                Text("IMPORT GAME SCREENSHOT (OCR)")
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ROUND HISTORY", color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { rounds = emptyList(); saveRounds(context, rounds); status = "History cleared." }) { Text("CLEAR") }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(rounds.asReversed().take(60).mapIndexed { i, v -> (rounds.size - i) to v }) { item ->
                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(10.dp)).padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("#${item.first}", color = Muted)
                        Text(String.format(Locale.US, "%.2fx", item.second), color = if (item.second < 2) Red else Color(0xFF55D6A0), fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("LOCAL ANALYSIS • MANUAL/OCR RESULTS • NO BET PLACEMENT", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

private fun loadRounds(context: Context): List<Double> = try {
    val a = JSONArray(context.getSharedPreferences(PREFS, 0).getString(HISTORY, "[]"))
    (0 until a.length()).map { a.getDouble(it) }
} catch (_: Exception) { emptyList() }

private fun saveRounds(context: Context, rounds: List<Double>) {
    val a = JSONArray()
    rounds.takeLast(300).forEach { a.put(it) }
    context.getSharedPreferences(PREFS, 0).edit().putString(HISTORY, a.toString()).apply()
}

private fun readScreenshot(context: Context, uri: Uri, done: (String) -> Unit) {
    try {
        val image = InputImage.fromFilePath(context, uri)
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
            .addOnSuccessListener { done(it.text) }
            .addOnFailureListener { done("") }
    } catch (_: Exception) { done("") }
}

private fun notify(context: Context, title: String, message: String) {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val n = NotificationCompat.Builder(context, "rounds").setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title).setContentText(message).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
    context.getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % Int.MAX_VALUE).toInt(), n)
}
