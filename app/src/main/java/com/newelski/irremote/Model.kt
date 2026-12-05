package com.newelski.irremote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// ---------------------------------------------------------------------------
// Data. The JSON format is the same as the PC "IR Hub.html" backup, so an
// export from the PC can be imported on the phone and the other way round.
// ---------------------------------------------------------------------------

fun hex(n: Int) = "0x" + n.toString(16).uppercase()

data class IrCode(
    val id: String,
    val name: String,
    val proto: String = "NEC",
    val addr: Int = 0,
    val cmd: Int = 0,
    val bits: Int = 0,
    val rawKhz: Int = 38,
    val raw: List<Int>? = null,
) {
    fun describe() = if (raw != null) "Raw · ${raw.size} timings" else "$proto · ${hex(addr)} · ${hex(cmd)}"

    /** Command line for the IR bridge. press = hold until release, otherwise a single tap. */
    fun line(press: Boolean): String =
        if (raw != null) "${if (press) "W" else "X"} $rawKhz ${raw.joinToString(",")}"
        else "${if (press) "P" else "T"} $proto ${hex(addr)} ${hex(cmd)}" + (if (bits > 0) " $bits" else "")

    fun sameAs(o: IrCode) = raw == null && o.raw == null &&
        proto.equals(o.proto, ignoreCase = true) && addr == o.addr && cmd == o.cmd
}

data class Device(val id: String, val name: String, val codes: List<IrCode>, val open: Boolean = false)
data class Profile(val id: String, val name: String, val map: Map<String, String>)
data class Sens(val stick: Float = 0.6f, val trigger: Float = 0.5f)
data class AppData(val devices: List<Device>, val profiles: List<Profile>, val activeProfile: String, val sens: Sens) {
    val profile: Profile get() = profiles.firstOrNull { it.id == activeProfile } ?: profiles.first()
    fun find(ref: String?): Pair<Device, IrCode>? {
        if (ref == null) return null
        val parts = ref.split("/", limit = 2)
        if (parts.size != 2) return null
        val dev = devices.firstOrNull { it.id == parts[0] } ?: return null
        val code = dev.codes.firstOrNull { it.id == parts[1] } ?: return null
        return dev to code
    }
}

val PROTOCOLS = listOf(
    "NEC", "NEC2", "Onkyo", "Apple", "Samsung", "Samsung48", "SamsungLG", "Sony", "Panasonic",
    "Kaseikyo_JVC", "Kaseikyo_Denon", "Kaseikyo_Sharp", "Kaseikyo_Mitsubishi", "Denon", "Sharp", "LG", "JVC", "RC5", "RC6",
)

// Controller inputs. IDs match the PC hub so mappings carry over.
data class InputDef(val id: String, val label: String, val group: String)

val INPUTS = listOf(
    InputDef("dpad_up", "D-pad ↑", "D-pad"),
    InputDef("dpad_down", "D-pad ↓", "D-pad"),
    InputDef("dpad_left", "D-pad ←", "D-pad"),
    InputDef("dpad_right", "D-pad →", "D-pad"),
    InputDef("cross", "✕ Cross", "Face buttons"),
    InputDef("circle", "○ Circle", "Face buttons"),
    InputDef("square", "□ Square", "Face buttons"),
    InputDef("triangle", "△ Triangle", "Face buttons"),
    InputDef("l1", "L1", "Shoulders"),
    InputDef("r1", "R1", "Shoulders"),
    InputDef("l2", "L2 trigger", "Shoulders"),
    InputDef("r2", "R2 trigger", "Shoulders"),
    InputDef("ls_up", "Left stick ↑", "Sticks"),
    InputDef("ls_down", "Left stick ↓", "Sticks"),
    InputDef("ls_left", "Left stick ←", "Sticks"),
    InputDef("ls_right", "Left stick →", "Sticks"),
    InputDef("l3", "L3 (press left stick)", "Sticks"),
    InputDef("rs_up", "Right stick ↑", "Sticks"),
    InputDef("rs_down", "Right stick ↓", "Sticks"),
    InputDef("rs_left", "Right stick ←", "Sticks"),
    InputDef("rs_right", "Right stick →", "Sticks"),
    InputDef("r3", "R3 (press right stick)", "Sticks"),
    InputDef("options", "Options", "System"),
    InputDef("create", "Create", "System"),
    InputDef("ps", "PS button", "System"),
)
val INPUT_LABEL = INPUTS.associate { it.id to it.label }

fun newId(prefix: String) = prefix + (1..6).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")

fun defaultData(): AppData {
    val r = 0xC7EA
    fun c(id: String, name: String, a: Int, cmd: Int) = IrCode(id, name, "NEC", a, cmd)
    return AppData(
        devices = listOf(
            Device("roku", "Roku TV", open = true, codes = listOf(
                c("up", "Up", r, 0x99), c("down", "Down", r, 0x33), c("left", "Left", r, 0x1E), c("right", "Right", r, 0x2D),
                c("ok", "OK", r, 0x2A), c("back", "Back", r, 0x66), c("home", "Home", r, 0x03), c("options", "Options ✱", r, 0x61),
                c("play", "Play / Pause", r, 0x4C), c("rew", "Rewind", r, 0x34), c("ffwd", "Fast forward", r, 0x55),
                c("replay", "Instant replay", r, 0x78), c("volup", "TV volume +", r, 0x0F), c("voldown", "TV volume −", r, 0x10),
                c("mute", "TV mute", r, 0x20), c("power", "Power", r, 0x17),
            )),
            Device("soundbar", "Soundbar", codes = listOf(
                c("volup", "Volume +", 0x0, 0x19), c("voldown", "Volume −", 0x0, 0x16),
            )),
        ),
        profiles = listOf(Profile("roku-games", "Roku games", mapOf(
            "dpad_up" to "roku/up", "dpad_down" to "roku/down", "dpad_left" to "roku/left", "dpad_right" to "roku/right",
            "ls_up" to "roku/up", "ls_down" to "roku/down", "ls_left" to "roku/left", "ls_right" to "roku/right",
            "cross" to "roku/ok", "circle" to "roku/back", "triangle" to "roku/mute", "ps" to "roku/home", "options" to "roku/power",
            "l1" to "soundbar/voldown", "r1" to "soundbar/volup", "l2" to "roku/rew", "r2" to "roku/ffwd",
            "r3" to "roku/play", "l3" to "roku/options",
        ))),
        activeProfile = "roku-games",
        sens = Sens(),
    )
}

// ---------------------------------------------------------------------------
// JSON
// ---------------------------------------------------------------------------

object Json {
    fun encode(d: AppData): String {
        val o = JSONObject()
        o.put("version", 1)
        o.put("devices", JSONArray().apply {
            d.devices.forEach { dev ->
                put(JSONObject().apply {
                    put("id", dev.id); put("name", dev.name); put("open", dev.open)
                    put("codes", JSONArray().apply {
                        dev.codes.forEach { c ->
                            put(JSONObject().apply {
                                put("id", c.id); put("name", c.name)
                                if (c.raw != null) {
                                    put("raw", JSONObject().apply { put("khz", c.rawKhz); put("t", JSONArray(c.raw)) })
                                } else {
                                    put("proto", c.proto); put("addr", c.addr); put("cmd", c.cmd); put("bits", c.bits)
                                }
                            })
                        }
                    })
                })
            }
        })
        o.put("profiles", JSONArray().apply {
            d.profiles.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("name", p.name)
                    put("map", JSONObject().apply { p.map.forEach { (k, v) -> put(k, v) } })
                })
            }
        })
        o.put("activeProfile", d.activeProfile)
        o.put("sens", JSONObject().apply { put("stick", d.sens.stick.toDouble()); put("trigger", d.sens.trigger.toDouble()) })
        return o.toString(2)
    }

    /** Throws if the text isn't a valid backup. */
    fun decode(text: String): AppData {
        val o = JSONObject(text)
        require(o.optInt("version") == 1) { "Not an IR Remote backup" }
        val devices = o.getJSONArray("devices").let { arr ->
            (0 until arr.length()).map { i ->
                val d = arr.getJSONObject(i)
                val codesArr = d.getJSONArray("codes")
                Device(
                    id = d.getString("id"), name = d.getString("name"), open = d.optBoolean("open", false),
                    codes = (0 until codesArr.length()).map { j ->
                        val c = codesArr.getJSONObject(j)
                        val raw = c.optJSONObject("raw")
                        if (raw != null) {
                            val t = raw.getJSONArray("t")
                            IrCode(c.getString("id"), c.getString("name"), rawKhz = raw.optInt("khz", 38),
                                raw = (0 until t.length()).map { t.getInt(it) })
                        } else {
                            IrCode(c.getString("id"), c.getString("name"), c.optString("proto", "NEC"),
                                c.getInt("addr"), c.getInt("cmd"), c.optInt("bits", 0))
                        }
                    },
                )
            }
        }
        val profiles = o.getJSONArray("profiles").let { arr ->
            (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                val m = p.optJSONObject("map") ?: JSONObject()
                Profile(p.getString("id"), p.getString("name"), m.keys().asSequence().associateWith { m.getString(it) })
            }
        }
        require(profiles.isNotEmpty()) { "Backup has no profiles" }
        val sens = o.optJSONObject("sens")
        return AppData(
            devices, profiles,
            o.optString("activeProfile", profiles.first().id),
            Sens(sens?.optDouble("stick", 0.6)?.toFloat() ?: 0.6f, sens?.optDouble("trigger", 0.5)?.toFloat() ?: 0.5f),
        )
    }
}

object Store {
    private fun file(ctx: Context) = File(ctx.filesDir, "state.json")
    fun load(ctx: Context): AppData = try { Json.decode(file(ctx).readText()) } catch (e: Exception) { defaultData() }
    fun save(ctx: Context, d: AppData) {
        val f = file(ctx)
        val tmp = File(f.parentFile, "state.json.tmp")
        tmp.writeText(Json.encode(d))
        tmp.renameTo(f)
    }
}
