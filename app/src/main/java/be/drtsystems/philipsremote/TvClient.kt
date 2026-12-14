package be.drtsystems.philipsremote

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Talks to a Philips Saphi TV over the open JointSpace API (port 1925, API v6).
 * All calls are fire-and-forget and must be run off the UI thread.
 */
class TvClient(@Volatile var ip: String) {

    private fun base() = "http://$ip:1925/6/"

    /** POST a JSON body to an API path. Returns true on a 2xx response. */
    fun post(path: String, json: String): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(base() + path)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            code in 200..299
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    /** Lightweight reachability check: GET /6/system. True when the TV answers. */
    fun ping(): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(base() + "system").openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500
                readTimeout = 1500
                requestMethod = "GET"
            }
            conn.responseCode in 200..299
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    fun key(k: String) = post("input/key", "{\"key\":\"$k\"}")

    fun ambilightPower(on: Boolean) =
        post("ambilight/power", "{\"power\":\"${if (on) "On" else "Off"}\"}")

    /** Read the active Ambilight styleName (null if unreachable). */
    fun ambilightStyleName(): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(base() + "ambilight/currentconfiguration").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000; readTimeout = 2000; requestMethod = "GET"
            }
            val txt = conn.inputStream.bufferedReader().use { it.readText() }
            Regex("\"styleName\"\\s*:\\s*\"([^\"]+)\"").find(txt)?.groupValues?.get(1)
        } catch (e: Exception) { null } finally { conn?.disconnect() }
    }

    /**
     * Turn Ambilight off via the on-screen style menu. The config/power APIs are
     * ignored on this set, so: read the current style, open the menu (it highlights
     * the current style) and step up to the top entry "Uit".
     * Menu order: Uit(0) · Video volgen(1) · Audio volgen(2) · Lounge Light(3) · Vlag volgen(4) · App volgen(5)
     */
    fun ambilightOff(): Boolean {
        val style = ambilightStyleName()
        val idx = when {
            style == null -> 1
            style.equals("OFF", true) -> return true
            style.equals("FOLLOW_VIDEO", true) -> 1
            style.equals("FOLLOW_AUDIO", true) -> 2
            style.contains("LOUNGE", true) || style.contains("COLOR", true) -> 3
            style.contains("FLAG", true) -> 4
            style.contains("APP", true) -> 5
            else -> 1
        }
        key("AmbilightOnOff")                                   // open menu (focus starts in the right sub-list)
        Thread.sleep(1700)
        key("CursorLeft")                                       // move into the style column (left)
        Thread.sleep(600)
        repeat(idx) { key("CursorUp"); Thread.sleep(550) }      // step up to Uit (top of the style column)
        Thread.sleep(350)
        return key("Confirm")                                   // select Uit (no sub-list → applies and closes)
    }

    fun ambilightStyle(style: String, menu: String) =
        post(
            "ambilight/currentconfiguration",
            "{\"styleName\":\"$style\",\"isExpert\":false,\"menuSetting\":\"$menu\"}"
        )

    fun lounge(h: Int, s: Int, b: Int) =
        post(
            "ambilight/lounge",
            "{\"color\":{\"hue\":$h,\"saturation\":$s,\"brightness\":$b}}"
        )

    /** Ensure Ambilight is on (leaving any follow-mode) before applying a lounge colour. */
    fun loungeColour(h: Int, s: Int, b: Int): Boolean {
        ambilightPower(true)
        Thread.sleep(250)
        return lounge(h, s, b)
    }

    fun powerState(on: Boolean) =
        post("powerstate", "{\"powerstate\":\"${if (on) "On" else "Standby"}\"}")

    fun volume(level: Int) =
        post("audio/volume", "{\"muted\":false,\"current\":$level}")

    /**
     * Walk the on-screen Source menu. It opens with focus on the top tab row, so
     * normalize (Up to the tabs, Down into the tiles), reset to the far-left tile,
     * step right to the target, confirm. Tile 0 = Screen mirroring.
     */
    fun sourceMacro(steps: Int) {
        key("Source")
        Thread.sleep(1000)
        key("CursorUp"); Thread.sleep(450)    // ensure on the tab row
        key("CursorDown"); Thread.sleep(450)  // drop into the source tiles
        repeat(8) { key("CursorLeft"); Thread.sleep(450) }   // far-left tile
        repeat(steps) { key("CursorRight"); Thread.sleep(450) }
        key("Confirm")
    }

    /** Open Home (anchors on Netflix) and step right to the target app, then confirm. */
    fun appMacro(rights: Int) {
        key("Home")
        Thread.sleep(1200)
        repeat(rights) { key("CursorRight"); Thread.sleep(450) }
        key("Confirm")
    }

    /** Wake-on-LAN magic packet to the broadcast address, port 9. */
    fun wake(mac: String): Boolean {
        return try {
            val bytes = mac.split(":", "-").map { it.toInt(16).toByte() }
            require(bytes.size == 6)
            val packet = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packet[i] = 0xFF.toByte()
            for (i in 1..16) for (j in 0 until 6) packet[i * 6 + j] = bytes[j]
            DatagramSocket().use { sock ->
                sock.broadcast = true
                val addr = InetAddress.getByName("255.255.255.255")
                sock.send(DatagramPacket(packet, packet.size, addr, 9))
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
