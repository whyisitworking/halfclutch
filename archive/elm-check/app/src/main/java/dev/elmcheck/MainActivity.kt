package dev.elmcheck

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.elmcheck.obd.CheckResult
import dev.elmcheck.obd.FakeElm
import dev.elmcheck.obd.Report
import dev.elmcheck.obd.Status
import dev.elmcheck.obd.Verdict
import dev.elmcheck.ui.CheckViewModel
import dev.elmcheck.ui.Target

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { CheckScreen() } }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun CheckScreen(vm: CheckViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var host by rememberSaveable { mutableStateOf("192.168.0.10") }
    var port by rememberSaveable { mutableStateOf("35000") }
    var btDenied by remember { mutableStateOf(false) }
    var watchIds by rememberSaveable { mutableStateOf(dev.elmcheck.obd.Watcher.DEFAULT_BLOCKS) }
    // Keep the screen on during a run, so a long scan or watch is not paused when the phone sleeps.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(state.running) {
        view.keepScreenOn = state.running
        onDispose { view.keepScreenOn = false }
    }

    val btPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.loadPaired() else btDenied = true
    }
    fun showPaired() {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT) else vm.loadPaired()
    }

    Scaffold { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("ELM Check", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Tests whether an ELM327 adapter can really read Mode 21/22 data from your car. " +
                        "Read-only: it never clears codes, changes settings or writes to the ECU.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Text("Connect to", style = MaterialTheme.typography.titleMedium)
                        val sims = listOf(Target.Simulator(FakeElm.Profile.GENUINE), Target.Simulator(FakeElm.Profile.BAD_CLONE), Target.Simulator(FakeElm.Profile.SLOW_CLONE), Target.Simulator(FakeElm.Profile.FIVE_FRAME_CLONE))
                        sims.forEach { t -> Choice(t.label, state.target == t, !state.running) { vm.select(t) } }

                        Spacer(Modifier.padding(4.dp))
                        Text("Bluetooth (pair the adapter in Android settings first; PIN is usually 1234 or 0000)",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        state.paired.forEach { d ->
                            val t = Target.Bluetooth(d)
                            Choice("${d.name}  ·  ${d.address}", state.target == t, !state.running) { vm.select(t) }
                        }
                        OutlinedButton(onClick = ::showPaired, enabled = !state.running) {
                            Text(if (state.paired.isEmpty()) "Show paired devices" else "Refresh paired devices")
                        }
                        if (btDenied) Text("Bluetooth permission denied.", color = MaterialTheme.colorScheme.error)

                        Spacer(Modifier.padding(4.dp))
                        val wifi = Target.Wifi(host.trim(), port.toIntOrNull() ?: 35000)
                        Choice("Wi-Fi adapter", state.target is Target.Wifi, !state.running) { vm.select(wifi) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(host, { host = it; if (state.target is Target.Wifi) vm.select(Target.Wifi(it.trim(), port.toIntOrNull() ?: 35000)) },
                                label = { Text("Host") }, singleLine = true, modifier = Modifier.weight(2f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                            OutlinedTextField(port, { port = it; if (state.target is Target.Wifi) vm.select(Target.Wifi(host.trim(), it.toIntOrNull() ?: 35000)) },
                                label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                    }
                }
            }

            item {
                Text(
                    "In the car: plug in, ignition ON (engine running is best for the speed test). A full run takes about a minute.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.padding(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.running) {
                        OutlinedButton(onClick = vm::stop) { Text("Stop") }
                    } else {
                        Button(onClick = vm::run) { Text("Run checks") }
                    }
                    Spacer(Modifier.width(12.dp))
                    state.shareText?.let { text ->
                        OutlinedButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, "ELM Check report")
                                .putExtra(Intent.EXTRA_TEXT, text)
                            ctx.startActivity(Intent.createChooser(send, "Share report"))
                        }) { Text("Share report") }
                    }
                }
                if (!state.running) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val done = state.scanDone
                        OutlinedButton(onClick = { vm.scan() }) {
                            Text(if (done == null) "Scan Mode 21 / 1A ids" else "Resume scan ($done done)")
                        }
                        if (done != null) {
                            Spacer(Modifier.width(12.dp))
                            OutlinedButton(onClick = { vm.scan(restart = true) }) { Text("Start over") }
                        }
                    }
                    OutlinedTextField(
                        value = watchIds, onValueChange = { watchIds = it }, singleLine = true,
                        label = { Text("Mode 21 ids to watch") }, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = { vm.watch(watchIds) }) { Text("Watch and log to CSV") }
                }
                if (state.watching) {
                    Spacer(Modifier.padding(4.dp))
                    Button(onClick = vm::mark) { Text("Mark this moment (${state.marks})") }
                }
                if (state.running) {
                    Spacer(Modifier.padding(4.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(state.progress ?: "", style = MaterialTheme.typography.bodySmall)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                state.savedTo?.let { Text("Saved to $it", style = MaterialTheme.typography.bodySmall) }
            }

            state.report?.let { r -> item { VerdictCard(r) } }
            items(state.results, key = { it.title }) { ResultCard(it) }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun statusColor(s: Status) = when (s) {
    Status.PASS -> Color(0xFF2E7D32)
    Status.WARN -> Color(0xFFA15C00)
    Status.FAIL -> Color(0xFFC62828)
    Status.SKIP -> Color(0xFF6B6B6B)
}

@Composable
private fun VerdictCard(r: Report) {
    val color = when (r.verdict) {
        Verdict.GOOD -> statusColor(Status.PASS)
        Verdict.ADAPTER_OK_CAR_SILENT, Verdict.GOOD_WITH_WORKAROUND -> statusColor(Status.WARN)
        Verdict.BAD, Verdict.NO_CAR -> statusColor(Status.FAIL)
    }
    Card(colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.padding(16.dp)) {
            Text(r.verdict.headline, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.padding(2.dp))
            Text("Adapter: ${r.adapterId}", color = Color.White)
            Text("Protocol: ${r.protocol}", color = Color.White)
            if (r.extendedServices.isNotEmpty()) Text("Car answers: ${r.extendedServices.joinToString()}", color = Color.White)
            r.requestsPerSecond?.let { Text("Speed: %.1f replies/s".format(it), color = Color.White) }
        }
    }
}

@Composable
private fun ResultCard(r: CheckResult) {
    var open by rememberSaveable(r.title) { mutableStateOf(r.status == Status.FAIL) }
    Card(Modifier.fillMaxWidth().clickable { open = !open }) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = statusColor(r.status), shape = MaterialTheme.shapes.small) {
                    Text(r.status.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(r.title, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.padding(2.dp))
            Text(r.summary, style = MaterialTheme.typography.bodyMedium)
            if (open && r.details.isNotEmpty()) {
                Spacer(Modifier.padding(4.dp))
                r.details.forEach {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (r.details.isNotEmpty()) {
                Text("Tap for details", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
