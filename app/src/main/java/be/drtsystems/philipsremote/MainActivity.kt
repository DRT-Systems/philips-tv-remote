@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package be.drtsystems.philipsremote

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private val Body = Color(0xFF16181D)
private val Surface1 = Color(0xFF23262E)
private val Surface2 = Color(0xFF2B2F38)
private val Wheel = Color(0xFF1E2128)
private val Ink = Color(0xFFECEEF2)
private val Dim = Color(0xFF8A909C)
private val Accent = Color(0xFF3B7DF6)
private val PowerRed = Color(0xFFE2403B)
private val Online = Color(0xFF3DD68C)

private const val REPO = "DRT-Systems/philips-tv-remote"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("remote", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Body, surface = Surface1, onSurface = Ink)) {
                RemoteApp(prefs, ::installApk)
            }
        }
    }

    private fun installApk(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteApp(prefs: android.content.SharedPreferences, install: (File) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var ip by remember { mutableStateOf(prefs.getString("ip", "192.168.1.80") ?: "192.168.1.80") }
    var mac by remember { mutableStateOf(prefs.getString("mac", "80:30:49:C7:15:1F") ?: "80:30:49:C7:15:1F") }
    val tv = remember { TvClient(ip) }
    tv.ip = ip

    var online by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    fun act(macro: Boolean = false, block: (TvClient) -> Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { try { block(tv) } catch (e: Exception) { false } }
            if (!macro) online = ok
            if (!ok) toast = "TV niet bereikbaar"
        }
    }

    LaunchedEffect(ip) {
        while (true) { online = withContext(Dispatchers.IO) { tv.ping() }; delay(5000) }
    }
    LaunchedEffect(Unit) {
        val res = withContext(Dispatchers.IO) { fetchLatest() }
        if (res != null && res.first > BuildConfig.VERSION_CODE) update = res
    }

    Scaffold(
        containerColor = Body,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Body, titleContentColor = Ink),
                title = { Text("Philips Remote", fontWeight = FontWeight.SemiBold) },
                actions = {
                    StatusChip(online)
                    OverflowMenu(
                        onSettings = { dialog = "settings" },
                        onInfo = { dialog = "info" },
                        onUpdate = {
                            toast = "Controleren…"
                            scope.launch {
                                val res = withContext(Dispatchers.IO) { fetchLatest() }
                                if (res != null && res.first > BuildConfig.VERSION_CODE) update = res
                                else toast = "Je hebt de laatste versie."
                            }
                        }
                    )
                }
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PowerButton(onTap = { act { it.key("Standby") } }, onLong = { act { it.wake(mac) }; toast = "Wake-on-LAN verstuurd" })
            Text("tik = aan/uit · lang indrukken = wake", color = Dim, fontSize = 11.sp)

            AmbilightBar { dialog = "ambilight" }

            Row3 {
                IconKey(Icons.Filled.Info, "Info", modifier = Modifier.weight(1f)) { act { it.key("Info") } }
                IconKey(Icons.Filled.Search, "Zoeken", modifier = Modifier.weight(1f)) { act { it.key("Find") } }
                IconKey(Icons.Filled.Input, "Bronnen", modifier = Modifier.weight(1f)) { dialog = "sources" }
            }

            DPad { k -> act { it.key(k) } }

            Row3 {
                IconKey(Icons.Filled.ArrowBack, modifier = Modifier.weight(1f)) { act { it.key("Back") } }
                IconKey(Icons.Filled.Home, modifier = Modifier.weight(1f)) { act { it.key("Home") } }
                IconKey(Icons.Filled.Tune, modifier = Modifier.weight(1f)) { act { it.key("Options") } }
            }
            Row3 {
                IconKey(Icons.Filled.FastRewind, modifier = Modifier.weight(1f)) { act { it.key("Rewind") } }
                IconKey(Icons.Filled.PlayArrow, modifier = Modifier.weight(1f)) { act { it.key("PlayPause") } }
                IconKey(Icons.Filled.FastForward, modifier = Modifier.weight(1f)) { act { it.key("FastForward") } }
            }
            Row3 {
                IconKey(Icons.Filled.Stop, modifier = Modifier.weight(1f)) { act { it.key("Stop") } }
                IconKey(Icons.Filled.Pause, modifier = Modifier.weight(1f)) { act { it.key("Pause") } }
                IconKey(Icons.Filled.FiberManualRecord, tint = PowerRed, modifier = Modifier.weight(1f)) { act { it.key("Record") } }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColourKey(Color(0xFFE23B3B), Modifier.weight(1f)) { act { it.key("RedColour") } }
                ColourKey(Color(0xFF35B86A), Modifier.weight(1f)) { act { it.key("GreenColour") } }
                ColourKey(Color(0xFFE8B23A), Modifier.weight(1f)) { act { it.key("YellowColour") } }
                ColourKey(Color(0xFF3D7DFF), Modifier.weight(1f)) { act { it.key("BlueColour") } }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconKey(Icons.Filled.VolumeUp, modifier = Modifier.fillMaxWidth()) { act { it.key("VolumeUp") } }
                    IconKey(Icons.Filled.VolumeOff, modifier = Modifier.fillMaxWidth()) { act { it.key("Mute") } }
                    IconKey(Icons.Filled.VolumeDown, modifier = Modifier.fillMaxWidth()) { act { it.key("VolumeDown") } }
                }
                Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppKey("NETFLIX", Color(0xFFE50914), Color.White, Modifier.fillMaxWidth()) { act(macro = true) { it.appMacro(0); true } }
                    AppKey("Smart TV", Surface2, Ink, Modifier.fillMaxWidth()) { dialog = "apps" }
                    AppKey("Rakuten", Surface2, Ink, Modifier.fillMaxWidth()) { act(macro = true) { it.appMacro(3); true } }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconKey(Icons.Filled.Add, modifier = Modifier.fillMaxWidth()) { act { it.key("ChannelStepUp") } }
                    TextKey("TV", Modifier.fillMaxWidth()) { act { it.key("WatchTV") } }
                    IconKey(Icons.Filled.Remove, modifier = Modifier.fillMaxWidth()) { act { it.key("ChannelStepDown") } }
                }
            }

            val padKeys = listOf("1","2","3","4","5","6","7","8","9","TEXT","0","GIDS")
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                padKeys.chunked(3).forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { lbl ->
                            TextKey(lbl, Modifier.weight(1f)) {
                                when (lbl) {
                                    "TEXT" -> act { it.key("Teletext") }
                                    "GIDS" -> act { it.key("Guide") }
                                    else -> act { it.key("Digit$lbl") }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    when (dialog) {
        "ambilight" -> AmbilightDialog({ dialog = null }) { b -> act(false, b) }
        "sources" -> ListDialog("Bronnen",
            listOf("Netwerk" to 2, "USB" to 3, "HDMI 1" to 4, "Gameconsole" to 5, "HDMI 3" to 6),
            { s -> act(macro = true) { it.sourceMacro(s); true } }, { dialog = null })
        "apps" -> ListDialog("Apps",
            listOf("Netflix" to 0, "Prime Video" to 1, "Plex" to 2, "Rakuten TV" to 3),
            { s -> act(macro = true) { it.appMacro(s); true } }, { dialog = null })
        "settings" -> SettingsDialog(ip, mac, { nip, nmac ->
            ip = nip; mac = nmac; tv.ip = nip
            prefs.edit().putString("ip", nip).putString("mac", nmac).apply()
            dialog = null; toast = "Opgeslagen"
        }, { dialog = null })
        "info" -> InfoDialog(ip, mac) { dialog = null }
    }

    update?.let { (build, url) ->
        AlertDialog(
            onDismissRequest = { update = null },
            title = { Text("Update beschikbaar") },
            text = { Text("Build $build is beschikbaar (jij hebt ${BuildConfig.VERSION_CODE}).") },
            confirmButton = {
                TextButton(onClick = {
                    update = null; toast = "Downloaden…"
                    scope.launch {
                        val f = withContext(Dispatchers.IO) { download(ctx, url) }
                        if (f != null) install(f) else toast = "Download mislukt"
                    }
                }) { Text("Download & installeer") }
            },
            dismissButton = { TextButton(onClick = { update = null }) { Text("Later") } }
        )
    }

    toast?.let { msg ->
        LaunchedEffect(msg) {
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show()
            toast = null
        }
    }
}

@Composable
fun Row3(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
fun StatusChip(online: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 4.dp)) {
        Box(Modifier.size(8.dp).background(if (online) Online else Dim, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(if (online) "Verbonden" else "Offline", color = if (online) Online else Dim, fontSize = 12.sp)
    }
}

@Composable
fun OverflowMenu(onSettings: () -> Unit, onInfo: () -> Unit, onUpdate: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "Menu", tint = Ink) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(text = { Text("Instellingen (IP / MAC)") }, onClick = { open = false; onSettings() })
        DropdownMenuItem(text = { Text("App-info") }, onClick = { open = false; onInfo() })
        DropdownMenuItem(text = { Text("Controleer op updates") }, onClick = { open = false; onUpdate() })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PowerButton(onTap: () -> Unit, onLong: () -> Unit) {
    Surface(shape = CircleShape, color = PowerRed,
        modifier = Modifier.padding(top = 6.dp).size(72.dp).combinedClickable(onClick = onTap, onLongClick = onLong)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PowerSettingsNew, "Aan/uit", tint = Color.White, modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
fun AmbilightBar(onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(22.dp), color = Surface1, modifier = Modifier.fillMaxWidth().height(46.dp)) {
        Box(contentAlignment = Alignment.Center) { Text("ambilight", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
    }
}

@Composable
fun IconKey(icon: ImageVector, label: String? = null, tint: Color = Ink, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = Surface1, modifier = modifier.height(if (label != null) 64.dp else 52.dp)) {
        Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
            if (label != null) { Spacer(Modifier.height(3.dp)); Text(label, color = Dim, fontSize = 11.sp) }
        }
    }
}

@Composable
fun TextKey(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = Surface1, modifier = modifier.height(48.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(text, color = Ink, fontSize = 15.sp) }
    }
}

@Composable
fun AppKey(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = bg, modifier = modifier.height(48.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun ColourKey(c: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(14.dp), color = c, modifier = modifier.height(44.dp)) { Box {} }
}

@Composable
fun DPad(onKey: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(248.dp).background(Wheel, CircleShape)) {
            IconButton({ onKey("CursorUp") }, Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) { Icon(Icons.Filled.KeyboardArrowUp, "Omhoog", tint = Ink, modifier = Modifier.size(36.dp)) }
            IconButton({ onKey("CursorDown") }, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { Icon(Icons.Filled.KeyboardArrowDown, "Omlaag", tint = Ink, modifier = Modifier.size(36.dp)) }
            IconButton({ onKey("CursorLeft") }, Modifier.align(Alignment.CenterStart).padding(start = 8.dp)) { Icon(Icons.Filled.KeyboardArrowLeft, "Links", tint = Ink, modifier = Modifier.size(36.dp)) }
            IconButton({ onKey("CursorRight") }, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { Icon(Icons.Filled.KeyboardArrowRight, "Rechts", tint = Ink, modifier = Modifier.size(36.dp)) }
            Surface(onClick = { onKey("Confirm") }, shape = CircleShape, color = Accent, modifier = Modifier.size(100.dp).align(Alignment.Center)) {
                Box(contentAlignment = Alignment.Center) { Text("OK", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            }
        }
    }
}

@Composable
fun AmbilightDialog(onClose: () -> Unit, run: ((TvClient) -> Boolean) -> Unit) {
    AlertDialog(onDismissRequest = onClose, confirmButton = {}, dismissButton = { TextButton(onClick = onClose) { Text("Sluiten") } },
        title = { Text("Ambilight") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { run { it.ambilightPower(true) } }, modifier = Modifier.weight(1f)) { Text("Aan") }
                    FilledTonalButton(onClick = { run { it.ambilightPower(false) } }, modifier = Modifier.weight(1f)) { Text("Uit") }
                }
                val styles = listOf("Standard" to "STANDARD", "Immersive" to "IMMERSIVE", "Vivid" to "VIVID", "Natural" to "NATURAL", "Game" to "GAME")
                styles.chunked(2).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        r.forEach { s -> OutlinedButton(onClick = { run { c -> c.ambilightStyle("FOLLOW_VIDEO", s.second) } }, modifier = Modifier.weight(1f)) { Text(s.first) } }
                        if (r.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { run { c -> c.ambilightStyle("FOLLOW_AUDIO", "VU_METER") } }, modifier = Modifier.weight(1f)) { Text("VU meter") }
                    OutlinedButton(onClick = { run { c -> c.ambilightStyle("FOLLOW_AUDIO", "SPECTRUM_ANALYZER") } }, modifier = Modifier.weight(1f)) { Text("Spectrum") }
                }
                val cols = listOf(
                    Triple(0,240,190) to Color(0xFFE23B3B), Triple(28,220,170) to Color(0xFFE8800F),
                    Triple(42,240,200) to Color(0xFFE8C20F), Triple(85,235,180) to Color(0xFF35B86A),
                    Triple(128,240,190) to Color(0xFF17C3C3), Triple(160,240,190) to Color(0xFF3D7DFF),
                    Triple(200,235,185) to Color(0xFFB05CFF), Triple(236,200,195) to Color(0xFFFF7AC2))
                cols.chunked(4).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        r.forEach { (hsb, col) ->
                            Surface(onClick = { run { c -> c.lounge(hsb.first, hsb.second, hsb.third) } }, shape = RoundedCornerShape(12.dp), color = col, modifier = Modifier.weight(1f).height(40.dp)) { Box {} }
                        }
                    }
                }
            }
        })
}

@Composable
fun ListDialog(title: String, items: List<Pair<String, Int>>, onPick: (Int) -> Unit, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, confirmButton = {}, dismissButton = { TextButton(onClick = onClose) { Text("Sluiten") } },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { (name, v) -> FilledTonalButton(onClick = { onPick(v); onClose() }, modifier = Modifier.fillMaxWidth()) { Text(name) } }
            }
        })
}

@Composable
fun SettingsDialog(ip: String, mac: String, onSave: (String, String) -> Unit, onClose: () -> Unit) {
    var ipv by remember { mutableStateOf(ip) }
    var macv by remember { mutableStateOf(mac) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Instellingen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(ipv, { ipv = it }, label = { Text("TV IP-adres") }, singleLine = true)
                OutlinedTextField(macv, { macv = it }, label = { Text("MAC (Wake-on-LAN)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(ipv.trim(), macv.trim()) }) { Text("Opslaan") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuleren") } })
}

@Composable
fun InfoDialog(ip: String, mac: String, onClose: () -> Unit) {
    AlertDialog(onDismissRequest = onClose, title = { Text("App-info") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Versie ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", color = Ink)
                Text("TV: $ip", color = Dim)
                Text("MAC: $mac", color = Dim)
                Text("Repo: $REPO", color = Dim)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Sluiten") } })
}

private fun fetchLatest(): Pair<Int, String>? {
    return try {
        val conn = (URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 10000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        val txt = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()
        val obj = JSONObject(txt)
        val name = obj.optString("name", obj.optString("tag_name", ""))
        val build = Regex("(\\d+)").find(name)?.value?.toIntOrNull() ?: return null
        val assets = obj.optJSONArray("assets") ?: return null
        var url: String? = null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) { url = a.optString("browser_download_url"); break }
        }
        if (url == null) null else build to url
    } catch (e: Exception) { null }
}

private fun download(ctx: Context, url: String): File? {
    return try {
        val out = File(ctx.externalCacheDir, "update.apk")
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true; connectTimeout = 15000; readTimeout = 30000
        }
        conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        conn.disconnect()
        out
    } catch (e: Exception) { null }
}
