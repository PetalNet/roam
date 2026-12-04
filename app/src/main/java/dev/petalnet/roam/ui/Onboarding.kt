package dev.petalnet.roam.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.petalnet.roam.sim.MockEngine

private class Step(val title: String, val body: String, val optional: Boolean, val done: (Context) -> Boolean, val action: String, val run: (Context) -> Unit)

private fun Context.open(action: String, uri: Uri? = null) = runCatching {
    startActivity(Intent(action).apply { if (uri != null) data = uri }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

private fun devOptionsOn(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0

/** Walks through enabling Developer options and choosing Roam as the mock location app. */
@SuppressLint("BatteryLife")
@Composable
fun Onboarding(onDone: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val pkg = Uri.parse("package:${context.packageName}")

    val steps = listOf(
        Step(
            "Turn on Developer options",
            "Open Settings → About phone and tap Build number seven times. Android asks for your PIN, then says \"You are now a developer\".",
            false, ::devOptionsOn, "Open About phone",
        ) { it.open(Settings.ACTION_DEVICE_INFO_SETTINGS) },
        Step(
            "Choose Roam as the mock location app",
            "In Developer options, scroll to Debugging, tap Select mock location app and pick Roam. Apps can still tell a location is mocked; Roam doesn't hide that.",
            false, MockEngine::isMockApp, "Open Developer options",
        ) { it.open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) },
        Step(
            "Allow notifications",
            "Roam's notification shows what it is mocking and holds the Stop button.",
            false,
            { c -> Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED },
            "Allow",
        ) { if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
        Step(
            "Allow the floating joystick (optional)",
            "The joystick floats over other apps. Turn on Display over other apps for Roam.",
            true, Settings::canDrawOverlays, "Open setting",
        ) { it.open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg) },
        Step(
            "Let automation start Roam (optional)",
            "Tasker and broadcasts can only start Roam from the background when its battery usage is Unrestricted.",
            true, { c -> c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName) }, "Allow",
        ) { it.open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg) },
    )
    // Re-read every step's state each time the user comes back from Settings.
    val states = remember(refresh) { steps.map { it.done(context) } }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Set up Roam", style = MaterialTheme.typography.headlineMedium)
        Text("Android only accepts fake locations from the one app you pick in Developer options. This takes a minute, once.", style = MaterialTheme.typography.bodyLarge)
        steps.forEachIndexed { i, step ->
            val done = states[i]
            Card(colors = if (done) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(
                            if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null,
                            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, modifier = Modifier.size(24.dp),
                        )
                        Text("${i + 1}. ${step.title}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(step.body, style = MaterialTheme.typography.bodyMedium)
                    if (!done) FilledTonalButton({ step.run(context) }) { Text(step.action) }
                }
            }
        }
        Spacer(Modifier.size(4.dp))
        val ready = steps.indices.all { states[it] || steps[it].optional }
        Button(onDone, enabled = ready, modifier = Modifier.fillMaxWidth()) { Text(if (ready) "Done" else "Finish the required steps") }
    }
}
