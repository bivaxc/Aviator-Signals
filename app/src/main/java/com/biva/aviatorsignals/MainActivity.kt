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
    var status by remember { mutableStateOf("Ready. Add a result or import a game screenshot.") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) readScreenshot(context, uri) { text ->
            val found = Regex("""(?i)(\d{1,4}(?:[.,]\d{1,2})?)\s*x""").findAll(text)
                .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
                .filter { it >= 1.0 && it <= 10000.0 }.toList()
            if (found.isNotEmpty()) {
                rounds = (rounds + found).takeLast(300)
                saveRounds(context, rounds)
                status = "Imported ${found.size} multiplier(s) from screenshot."
                notify(context, "Screenshot processed", "${found.size} multiplier(s) added to history.")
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
    val signal = when {
        rounds.size < 10 -> "COLLECTING DATA"
        under2 >= 50 -> "HIGH RECENT LOW-CRASH FREQUENCY"
        under2 >= 30 -> "MIXED RECENT DISTRIBUTION"
        else -> "FEWER LOW CRASHES IN RECENT SAMPLE"
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Navy, surface = Panel)) {
        Column(Modifier.fillMaxSize().background(Navy).padding(18.dp)) {
            Text("AVIATOR", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text("SIGNALS  •  STATISTICS  •  ROUND LOG", color = Muted, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("STATISTICAL STATUS", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(signal, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("Not a prediction of the next crash. Past rounds do not determine future outcomes.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Metric("ROUNDS", rounds.size.toString())
                        Metric("20-ROUND AVG", if (recent.isEmpty()) "-" else String.format(Locale.US, "%.2fx", average))
                        Metric("BELOW 2x", if (recent.isEmpty()) "-" else "${under2.roundToInt()}%")
                    }
                }
            }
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
                        input = ""; status = "Round saved locally."; notify(context, "Round saved", "New result: ${"%.2f".format(v)}x")
                    } else status = "Enter a valid multiplier of at least 1.00."
                }) { Text("ADD") }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                Text("IMPORT GAME SCREENSHOT (OCR)")
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(14.dp))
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
            Text("LOCAL DEMO • NO BET PLACEMENT • NO GUARANTEED SIGNALS", color = Muted, style = MaterialTheme.typography.labelSmall)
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
