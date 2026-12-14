package be.drtsystems.philipsremote

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val net = Executors.newSingleThreadExecutor()
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var tv: TvClient
    private var mac = "80:30:49:C7:15:1F"

    private val repo = "DRT-Systems/philips-tv-remote"

    private lateinit var statusDot: TextView
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val poller = object : Runnable {
        override fun run() {
            net.execute {
                val ok = try { tv.ping() } catch (e: Exception) { false }
                runOnUiThread { setStatus(ok) }
            }
            ui.postDelayed(this, 5000)
        }
    }

    private fun setStatus(ok: Boolean) {
        if (!::statusDot.isInitialized) return
        statusDot.text = if (ok) "● Verbonden" else "● Geen verbinding"
        statusDot.setTextColor(if (ok) 0xFF3ECF8E.toInt() else 0xFF8B94A3.toInt())
    }

    // palette
    private val cBg = 0xFF15171C.toInt()
    private val cPanel = 0xFF262A32.toInt()
    private val cPanelHi = 0xFF2F343D.toInt()
    private val cInk = 0xFFE8EBF0.toInt()
    private val cDim = 0xFF9AA3B2.toInt()
    private val cRed = 0xFFD5342B.toInt()
    private val cAccent = 0xFF3D7DFF.toInt()
    private val cWheel = 0xFF1E222A.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("remote", Context.MODE_PRIVATE)
        tv = TvClient(prefs.getString("ip", "192.168.1.80") ?: "192.168.1.80")
        mac = prefs.getString("mac", mac) ?: mac

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
        }
        root.addView(topBar())

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(16))
        }
        buildRemote(content)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        }
        root.addView(scroll)
        setContentView(root)

        // Silent update check on launch (only prompts if a newer build exists)
        checkUpdates(false)

        // Live TV connection status
        ui.post(poller)
    }

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(poller)
        ui.post(poller)
    }

    override fun onPause() {
        ui.removeCallbacks(poller)
        super.onPause()
    }

    // ---- top bar with overflow menu ----
    private fun topBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(8), dp(10))
            setBackgroundColor(cBg)
        }
        val title = TextView(this).apply {
            text = "Philips Remote"
            setTextColor(cInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        val menu = TextView(this).apply {
            text = "⋮"
            setTextColor(cInk)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(dp(14), dp(2), dp(14), dp(2))
            setOnClickListener { showMenu(this) }
        }
        statusDot = TextView(this).apply {
            text = "● …"
            setTextColor(cDim)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), 0, dp(8), 0)
        }
        bar.addView(title)
        bar.addView(statusDot)
        bar.addView(menu)
        return bar
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Instellingen (IP / MAC)")
            menu.add("App-info")
            menu.add("Controleer op updates")
            setOnMenuItemClickListener {
                when (it.title) {
                    "Instellingen (IP / MAC)" -> showSettings()
                    "App-info" -> showAppInfo()
                    "Controleer op updates" -> checkUpdates(true)
                }
                true
            }
            show()
        }
    }

    // ---- the remote ----
    private fun buildRemote(c: LinearLayout) {
        // Power (red circle with a drawn power icon)
        val power = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_power)
            val pad = dp(16); setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cRed) }
            isClickable = true
            setOnClickListener { act("Power") { it.key("Standby") } }
            setOnLongClickListener { act("Wake") { it.wake(mac) }; toast("Wake-on-LAN verstuurd"); true }
        }
        c.addView(centered(power, 8))
        hint(c, "tik = aan/uit · lang = wake")

        // Ambilight bar
        c.addView(pill("ambilight", cPanel, cInk) { showAmbilight() }, lp(MATCH, dp(44), top = 10))

        // INFO · SEARCH · SOURCES
        c.addView(row(
            btn("ⓘ\nINFO") { act("Info") { it.key("Info") } },
            btn("🔍") { act("Find") { it.key("Find") } },
            btn("❐\nSOURCES") { showSources() }
        ), topLp(10))

        // D-pad
        c.addView(dpad(), topLp(10))

        // Back · Home · Options
        c.addView(row(
            btn("←") { act("Back") { it.key("Back") } },
            btn("🏠") { act("Home") { it.key("Home") } },
            btn("≡") { act("Options") { it.key("Options") } }
        ), topLp(10))

        // Playback
        c.addView(row(
            btn("⏪") { act("Rew") { it.key("Rewind") } },
            btn("▶") { act("Play") { it.key("PlayPause") } },
            btn("⏩") { act("FF") { it.key("FastForward") } }
        ), topLp(8))
        c.addView(row(
            btn("■") { act("Stop") { it.key("Stop") } },
            btn("⏸") { act("Pause") { it.key("Pause") } },
            btn("⏺") { act("Rec") { it.key("Record") } }
        ), topLp(8))

        // Colour buttons
        c.addView(row(
            colour(0xFFE23B3B.toInt()) { act("Red") { it.key("RedColour") } },
            colour(0xFF35B86A.toInt()) { act("Green") { it.key("GreenColour") } },
            colour(0xFFE8A13A.toInt()) { act("Yellow") { it.key("YellowColour") } },
            colour(0xFF3D7DFF.toInt()) { act("Blue") { it.key("BlueColour") } }
        ), topLp(10))

        // Vol rocker | apps | channel rocker  (3 columns)
        val block = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val volCol = col(
            btn("＋") { act("Vol+") { it.key("VolumeUp") } },
            btn("🔇") { act("Mute") { it.key("Mute") } },
            btn("−") { act("Vol-") { it.key("VolumeDown") } }
        )
        val appCol = col(
            appBtn("NETFLIX", 0xFFE50914.toInt()) { act("Netflix") { it.appMacro(0); true } },
            appBtn("Smart TV", cPanelHi) { showApps() },
            appBtn("Rakuten", cPanelHi) { act("Rakuten") { it.appMacro(3); true } }
        )
        val chCol = col(
            btn("＋") { act("Ch+") { it.key("ChannelStepUp") } },
            btn("TV") { act("TV") { it.key("WatchTV") } },
            btn("−") { act("Ch-") { it.key("ChannelStepDown") } }
        )
        block.addView(volCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        block.addView(appCol, LinearLayout.LayoutParams(0, WRAP, 1.4f))
        block.addView(chCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        c.addView(block, topLp(12))

        // Number pad
        val pad = listOf("1","2","3","4","5","6","7","8","9","TEXT","0","GIDS")
        var r: LinearLayout? = null
        pad.forEachIndexed { i, label ->
            if (i % 3 == 0) {
                r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                c.addView(r, topLp(6))
            }
            val b = btn(label) {
                when (label) {
                    "TEXT" -> act("Text") { it.key("Teletext") }
                    "GIDS" -> act("Guide") { it.key("Guide") }
                    else -> act("Digit$label") { it.key("Digit$label") }
                }
            }
            r!!.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f).also { it.setMargins(dp(4), 0, dp(4), 0) })
        }
    }

    // ---- dialogs ----
    private fun showAmbilight() {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        v.addView(row(
            btn("Aan") { act("AmbOn") { it.ambilightPower(true) } },
            btn("Uit") { act("AmbOff") { it.ambilightPower(false) } }
        ))
        val styles = listOf(
            "Standard" to "STANDARD", "Immersive" to "IMMERSIVE", "Vivid" to "VIVID",
            "Natural" to "NATURAL", "Game" to "GAME"
        )
        val audio = listOf("VU meter" to "VU_METER", "Spectrum" to "SPECTRUM_ANALYZER")
        var rr: LinearLayout? = null
        styles.forEachIndexed { i, s ->
            if (i % 3 == 0) { rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; v.addView(rr, topLp(6)) }
            rr!!.addView(btn(s.first) { act("Amb") { c2 -> c2.ambilightStyle("FOLLOW_VIDEO", s.second) } },
                LinearLayout.LayoutParams(0, dp(46), 1f).also { it.setMargins(dp(4),0,dp(4),0) })
        }
        val ar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        audio.forEach { a -> ar.addView(btn(a.first) { act("AmbA") { c2 -> c2.ambilightStyle("FOLLOW_AUDIO", a.second) } },
            LinearLayout.LayoutParams(0, dp(46), 1f).also { it.setMargins(dp(4),0,dp(4),0) }) }
        v.addView(ar, topLp(6))
        // lounge colours
        val cols = listOf(
            Triple(0,240,190) to 0xFFE23B3B.toInt(), Triple(18,240,190) to 0xFFE8800F.toInt(),
            Triple(42,240,200) to 0xFFE8C20F.toInt(), Triple(85,235,180) to 0xFF35B86A.toInt(),
            Triple(128,240,190) to 0xFF17C3C3.toInt(), Triple(160,240,190) to 0xFF3D7DFF.toInt(),
            Triple(200,235,185) to 0xFFB05CFF.toInt(), Triple(236,200,195) to 0xFFFF7AC2.toInt()
        )
        var cr: LinearLayout? = null
        cols.forEachIndexed { i, pair ->
            if (i % 4 == 0) { cr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; v.addView(cr, topLp(6)) }
            val sw = round(pair.second, "", 0).apply {
                val (h,s,b) = pair.first
                setOnClickListener { act("Lounge") { c2 -> c2.lounge(h, s, b) } }
            }
            cr!!.addView(sw, LinearLayout.LayoutParams(0, dp(42), 1f).also { it.setMargins(dp(4),0,dp(4),0) })
        }
        dialog("Ambilight", v)
    }

    private fun showSources() {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        listOf("Netwerk" to 2, "USB" to 3, "HDMI 1" to 4, "Gameconsole" to 5, "HDMI 3" to 6).forEach { (n, s) ->
            v.addView(btn(n) { act("Src") { it.sourceMacro(s); true } }, lp(MATCH, dp(50), top = 6))
        }
        dialog("Bronnen", v)
    }

    private fun showApps() {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        listOf("Netflix" to 0, "Prime Video" to 1, "Plex" to 2, "Rakuten TV" to 3).forEach { (n, s) ->
            v.addView(btn(n) { act("App") { it.appMacro(s); true } }, lp(MATCH, dp(50), top = 6))
        }
        dialog("Apps", v)
    }

    private fun showSettings() {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4)) }
        v.addView(label("TV IP-adres"))
        val ipIn = input(tv.ip); v.addView(ipIn)
        v.addView(label("MAC-adres (Wake-on-LAN)").also { it.setPadding(0, dp(12), 0, 0) })
        val macIn = input(mac); v.addView(macIn)
        AlertDialog.Builder(this)
            .setTitle("Instellingen")
            .setView(v)
            .setPositiveButton("Opslaan") { _, _ ->
                val ip = ipIn.text.toString().trim()
                val m = macIn.text.toString().trim()
                if (ip.isNotEmpty()) { tv.ip = ip; prefs.edit().putString("ip", ip).apply() }
                if (m.isNotEmpty()) { mac = m; prefs.edit().putString("mac", m).apply() }
                toast("Opgeslagen")
            }
            .setNegativeButton("Annuleren", null)
            .show()
    }

    private fun showAppInfo() {
        val name = BuildConfig.VERSION_NAME
        val code = BuildConfig.VERSION_CODE
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(4)) }
        v.addView(infoLine("Versie", "$name  (build $code)"))
        v.addView(infoLine("TV", "${tv.ip}  ·  $mac"))
        v.addView(infoLine("Repository", repo))
        AlertDialog.Builder(this)
            .setTitle("App-info")
            .setView(v)
            .setPositiveButton("Controleer op updates") { _, _ -> checkUpdates(true) }
            .setNeutralButton("Open op GitHub") { _, _ ->
                openUrl("https://github.com/$repo/releases/latest")
            }
            .setNegativeButton("Sluiten", null)
            .show()
    }

    // ---- updater ----
    private fun checkUpdates(interactive: Boolean) {
        if (interactive) toast("Controleren op updates…")
        net.execute {
            try {
                val json = httpGet("https://api.github.com/repos/$repo/releases/latest")
                val obj = JSONObject(json)
                val relName = obj.optString("name", obj.optString("tag_name", ""))
                val latest = Regex("(\\d+)").find(relName)?.value?.toIntOrNull() ?: -1
                val assets = obj.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) { apkUrl = a.optString("browser_download_url"); break }
                }
                runOnUiThread {
                    if (latest > BuildConfig.VERSION_CODE && apkUrl != null) {
                        AlertDialog.Builder(this)
                            .setTitle("Update beschikbaar")
                            .setMessage("Build $latest is beschikbaar (jij hebt ${BuildConfig.VERSION_CODE}).")
                            .setPositiveButton("Download & installeer") { _, _ -> downloadAndInstall(apkUrl!!) }
                            .setNegativeButton("Later", null)
                            .show()
                    } else if (interactive) {
                        toast("Je hebt de laatste versie (build ${BuildConfig.VERSION_CODE}).")
                    }
                }
            } catch (e: Exception) {
                if (interactive) runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Updatecontrole mislukt")
                        .setMessage("Kon de releases niet lezen (repo is mogelijk privé). Open de pagina in de browser?")
                        .setPositiveButton("Open browser") { _, _ -> openUrl("https://github.com/$repo/releases/latest") }
                        .setNegativeButton("Sluiten", null)
                        .show()
                }
            }
        }
    }

    private fun downloadAndInstall(url: String) {
        toast("Downloaden…")
        net.execute {
            try {
                val out = File(externalCacheDir, "update.apk")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000; readTimeout = 30000
                }
                conn.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
                conn.disconnect()
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runOnUiThread { startActivity(intent) }
            } catch (e: Exception) {
                runOnUiThread { openUrl(url) }
            }
        }
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 10000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }.also { conn.disconnect() }
    }

    // ---- helpers ----
    private fun act(tag: String, action: (TvClient) -> Boolean) {
        io.execute {
            val ok = try { action(tv) } catch (e: Exception) { false }
            runOnUiThread {
                setStatus(ok)
                if (!ok) toast("TV niet bereikbaar")
            }
        }
    }

    private fun dialog(title: String, body: View) {
        val sv = ScrollView(this).apply { addView(body) }
        AlertDialog.Builder(this).setTitle(title).setView(sv).setNegativeButton("Sluiten", null).show()
    }

    private fun btn(text: String, onClick: () -> Unit): TextView = make(text, cPanel, cInk, 14f, onClick)
    private fun appBtn(text: String, bg: Int, onClick: () -> Unit): TextView =
        make(text, bg, if (bg == 0xFFE50914.toInt()) Color.WHITE else cInk, 13f, onClick)

    private fun colour(c: Int, onClick: () -> Unit): TextView = make("", c, c, 12f, onClick)

    private fun make(text: String, bg: Int, fg: Int, size: Float, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(fg)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setLineSpacing(0f, 0.95f)
            background = pillBg(bg)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun round(bg: Int, text: String, sizeSp: Int): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            if (sizeSp > 0) setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(bg) }
            isClickable = true
            if (sizeSp > 0) { minWidth = dp(sizeSp); minHeight = dp(sizeSp) }
        }

    private fun pill(text: String, bg: Int, fg: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(fg)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(bg) }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun pillBg(bg: Int) = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(bg) }

    private fun row(vararg views: View): LinearLayout {
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        views.forEach { l.addView(it, LinearLayout.LayoutParams(0, dp(52), 1f).also { p -> p.setMargins(dp(4),0,dp(4),0) }) }
        return l
    }

    private fun col(vararg views: View): LinearLayout {
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        views.forEach { l.addView(it, LinearLayout.LayoutParams(MATCH, dp(48)).also { p -> p.setMargins(dp(4),dp(4),dp(4),dp(4)) }) }
        return l
    }

    private fun dpad(): View {
        val wheel = dp(236)
        val holder = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val fl = android.widget.FrameLayout(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cWheel) }
        }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rows = listOf(
            listOf(null, "up", null),
            listOf("left", "ok", "right"),
            listOf(null, "down", null)
        )
        rows.forEach { rr ->
            val hr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rr.forEach { cell ->
                val view: View = when (cell) {
                    "up" -> arrow("▲") { act("Up") { it.key("CursorUp") } }
                    "down" -> arrow("▼") { act("Down") { it.key("CursorDown") } }
                    "left" -> arrow("◀") { act("Left") { it.key("CursorLeft") } }
                    "right" -> arrow("▶") { act("Right") { it.key("CursorRight") } }
                    "ok" -> TextView(this).apply {
                        text = "OK"; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                        typeface = Typeface.DEFAULT_BOLD
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cAccent) }
                        isClickable = true
                        setOnClickListener { act("OK") { it.key("Confirm") } }
                    }
                    else -> View(this)
                }
                hr.addView(view, LinearLayout.LayoutParams(0, dp(66), 1f).also { it.setMargins(dp(8), dp(8), dp(8), dp(8)) })
            }
            grid.addView(hr)
        }
        fl.addView(grid, android.widget.FrameLayout.LayoutParams(wheel, wheel))
        holder.addView(fl, LinearLayout.LayoutParams(wheel, wheel))
        return holder
    }

    private fun arrow(glyph: String, onClick: () -> Unit) = TextView(this).apply {
        text = glyph; setTextColor(cInk); gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun centered(v: View, topDp: Int): LinearLayout {
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        l.addView(v, LinearLayout.LayoutParams(dp(64), dp(64)))
        (v.layoutParams as LinearLayout.LayoutParams).topMargin = dp(topDp)
        return l
    }

    private fun hint(c: LinearLayout, t: String) {
        c.addView(TextView(this).apply {
            text = t; setTextColor(cDim); gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); setPadding(0, dp(4), 0, 0)
        })
    }

    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(cDim); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) }
    private fun input(value: String) = EditText(this).apply {
        setText(value); setTextColor(cInk); setHintTextColor(cDim)
    }
    private fun infoLine(k: String, v: String) = TextView(this).apply {
        text = "$k:  $v"; setTextColor(cInk); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(0, dp(6), 0, dp(6))
    }

    private fun openUrl(u: String) =
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) {}

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun topLp(top: Int) = LinearLayout.LayoutParams(MATCH, WRAP).also { it.topMargin = dp(top) }
    private fun lp(w: Int, h: Int, top: Int = 0) = LinearLayout.LayoutParams(w, h).also { it.topMargin = dp(top) }

    override fun onDestroy() { ui.removeCallbacks(poller); io.shutdownNow(); net.shutdownNow(); super.onDestroy() }

    companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
