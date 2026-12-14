package be.drtsystems.philipsremote

import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private data class Btn(val label: String, val action: (TvClient) -> Boolean)
    private data class Tab(val title: String, val cols: Int, val buttons: List<Btn>)

    private val io = Executors.newSingleThreadExecutor()
    private lateinit var tv: TvClient
    private lateinit var grid: GridLayout
    private lateinit var tabs: List<Tab>

    private val mac = "80:30:49:C7:15:1F"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("remote", Context.MODE_PRIVATE)
        tv = TvClient(prefs.getString("ip", "192.168.1.80") ?: "192.168.1.80")
        tabs = buildTabs()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        // IP field
        val ipField = EditText(this).apply {
            setText(tv.ip)
            hint = "TV IP (bv. 192.168.1.80)"
            setTextColor(0xFFE8EBF0.toInt())
            setHintTextColor(0xFF8B94A3.toInt())
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        ipField.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val v = ipField.text.toString().trim()
                if (v.isNotEmpty()) {
                    tv.ip = v
                    prefs.edit().putString("ip", v).apply()
                }
            }
        }
        root.addView(ipField)

        // Tabs
        val tabLayout = TabLayout(this).apply {
            tabMode = TabLayout.MODE_SCROLLABLE
        }
        tabs.forEach { tabLayout.addTab(tabLayout.newTab().setText(it.title)) }
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = render(tabs[tab.position])
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        root.addView(tabLayout)

        // Button grid in a scroll view
        grid = GridLayout(this).apply { useDefaultMargins = false }
        val scroll = ScrollView(this).apply {
            addView(grid)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(scroll)

        setContentView(root)
        render(tabs.first())
    }

    private fun render(tab: Tab) {
        grid.removeAllViews()
        grid.columnCount = tab.cols
        tab.buttons.forEach { btn ->
            val b = MaterialButton(this).apply {
                text = btn.label
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                cornerRadius = dp(12)
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(58)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            b.layoutParams = lp
            b.setOnClickListener { run(btn) }
            grid.addView(b)
        }
    }

    private fun run(btn: Btn) {
        io.execute {
            val ok = try { btn.action(tv) } catch (e: Exception) { false }
            if (!ok) runOnUiThread {
                Toast.makeText(this, "TV niet bereikbaar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun buildTabs(): List<Tab> {
        fun k(label: String, key: String) = Btn(label) { it.key(key) }
        fun style(label: String, s: String, m: String) = Btn(label) { it.ambilightStyle(s, m) }
        fun colour(label: String, h: Int, s: Int, b: Int) = Btn(label) { it.lounge(h, s, b) }

        return listOf(
            Tab("Power", 3, listOf(
                Btn("🔌 TV Aan") { it.wake(mac) },
                k("🔴 Standby", "Standby"),
                k("🔊 Vol +", "VolumeUp"),
                k("🔉 Vol −", "VolumeDown"),
                k("🔇 Mute", "Mute"),
                k("📺 Ch +", "ChannelStepUp"),
                k("📺 Ch −", "ChannelStepDown"),
            )),
            Tab("Navigatie", 3, listOf(
                k("⬆️", "CursorUp"),
                k("✅ OK", "Confirm"),
                k("⬇️", "CursorDown"),
                k("⬅️", "CursorLeft"),
                k("➡️", "CursorRight"),
                k("↩️ Back", "Back"),
                k("🏠 Home", "Home"),
                k("⚙️ Opties", "Options"),
            )),
            Tab("Apps", 3, listOf(
                Btn("🔴 Netflix") { it.appMacro(0); true },
                Btn("🟦 Prime") { it.appMacro(1); true },
                Btn("🟧 Plex") { it.appMacro(2); true },
            )),
            Tab("Bronnen", 3, listOf(
                Btn("🌐 Netwerk") { it.sourceMacro(2); true },
                Btn("💾 USB") { it.sourceMacro(3); true },
                Btn("🖥️ HDMI 1") { it.sourceMacro(4); true },
                Btn("🎮 Console") { it.sourceMacro(5); true },
                Btn("📺 HDMI 3") { it.sourceMacro(6); true },
            )),
            Tab("Ambilight", 3, listOf(
                Btn("💡 Aan") { it.ambilightPower(true) },
                Btn("🌑 Uit") { it.ambilightPower(false) },
                style("🎬 Standard", "FOLLOW_VIDEO", "STANDARD"),
                style("🌊 Immersive", "FOLLOW_VIDEO", "IMMERSIVE"),
                style("🌈 Vivid", "FOLLOW_VIDEO", "VIVID"),
                style("🍃 Natural", "FOLLOW_VIDEO", "NATURAL"),
                style("🎮 Game", "FOLLOW_VIDEO", "GAME"),
                style("🎵 VU meter", "FOLLOW_AUDIO", "VU_METER"),
                style("📊 Spectrum", "FOLLOW_AUDIO", "SPECTRUM_ANALYZER"),
            )),
            Tab("Lounge", 4, listOf(
                colour("🟥 Rood", 0, 240, 190),
                colour("🟧 Oranje", 18, 240, 190),
                colour("🔥 Warm", 28, 220, 170),
                colour("🟨 Geel", 42, 240, 200),
                colour("🟩 Groen", 85, 235, 180),
                colour("🩵 Teal", 120, 235, 180),
                colour("🟦 Cyaan", 128, 240, 190),
                colour("🔵 Blauw", 160, 240, 190),
                colour("🟣 Indigo", 178, 235, 180),
                colour("🟪 Paars", 200, 235, 185),
                colour("💗 Magenta", 222, 235, 190),
                colour("🌸 Roze", 236, 200, 195),
                colour("⬜ Wit", 0, 0, 220),
                colour("🌙 Zacht", 0, 0, 90),
            )),
            Tab("Extra", 3, listOf(
                Btn("🔆 Aan") { it.powerState(true) },
                Btn("🌙 Standby") { it.powerState(false) },
                Btn("🔈 Zacht") { it.volume(8) },
                Btn("🔉 Normaal") { it.volume(15) },
                Btn("🔊 Luid") { it.volume(25) },
                Btn("📢 Hard") { it.volume(38) },
            )),
        )
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }
}
