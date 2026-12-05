package com.newelski.irremote

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { PLAY, REMOTES, MAP, DEVICE }
enum class Link { OFF, STARTING, READY, NO_BRIDGE }

sealed class Sheet {
    data class Learn(val dev: String, val capture: IrCode? = null, val seen: Int = 0) : Sheet()
    data class EditCode(val dev: String, val code: IrCode, val isNew: Boolean) : Sheet()
    data class Name(val title: String, val kind: String, val target: String? = null, val canDelete: Boolean = false) : Sheet()
    data class Confirm(val title: String, val text: String, val yes: String, val kind: String, val target: String? = null) : Sheet()
}

class AppVm(app: Application) : AndroidViewModel(app) {

    // ---------------------------------------------------------------- state
    var data by mutableStateOf(Store.load(app)); private set
    var tab by mutableStateOf(Screen.PLAY)
    var link by mutableStateOf(Link.OFF); private set
    var fwVersion by mutableStateOf<String?>(null); private set
    var lastBig by mutableStateOf("—"); private set
    var lastSub by mutableStateOf("Press a mapped button on the controller"); private set
    var padName by mutableStateOf<String?>(null)
    var monitor by mutableStateOf("Press a controller button…")
    val pressed = mutableStateMapOf<String, Boolean>()
    var selectedInput by mutableStateOf<String?>(null)
    var sheet by mutableStateOf<Sheet?>(null); private set
    val log = mutableStateListOf<String>()
    var toast by mutableStateOf<String?>(null)
    var toastSeq by mutableIntStateOf(0); private set

    // Form fields used by the sheets
    var fName by mutableStateOf("")
    var fProto by mutableStateOf("NEC")
    var fAddr by mutableStateOf("")
    var fCmd by mutableStateOf("")
    var fBits by mutableStateOf("")
    var fError by mutableStateOf("")

    private val bridge = UsbBridge(app,
        onLine = ::handleLine,
        onOpened = ::onOpened,
        onClosed = { reason -> link = Link.OFF; fwVersion = null; addLog(reason); releaseActive(notifyUno = false) },
        onInfo = { msg -> addLog(msg); showToast(msg) },
    )

    // ---------------------------------------------------------------- helpers
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    fun addLog(s: String) {
        log.add("${timeFmt.format(Date())}  $s")
        if (log.size > 300) log.removeAt(0)
    }
    fun showToast(s: String) { toast = s; toastSeq++ }

    private fun update(f: (AppData) -> AppData) {
        data = f(data)
        val snapshot = data
        viewModelScope.launch(Dispatchers.IO) { runCatching { Store.save(getApplication(), snapshot) } }
    }

    private fun send(line: String, quiet: Boolean = false): Boolean {
        if (link != Link.READY) return false
        bridge.write(line)
        if (!quiet) addLog("→ " + if (line.length > 70) line.take(70) + "…" else line)
        return true
    }

    // ---------------------------------------------------------------- link
    fun connect(silent: Boolean = false) = bridge.connect(silent)
    fun disconnect() = bridge.close()
    val isOpen get() = bridge.isOpen

    private var readyJob: Job? = null
    private fun onOpened() {
        link = Link.STARTING
        addLog("Uno connected, waiting for it to restart…")
        readyJob?.cancel()
        readyJob = viewModelScope.launch {
            delay(2500)
            if (link == Link.STARTING) bridge.write("?")      // READY missed: ask for status
            delay(1500)
            if (link == Link.STARTING) {
                link = Link.NO_BRIDGE
                addLog("No reply. Is ir_bridge.ino uploaded to the Uno?")
                showToast("No reply from the Uno: upload ir_bridge.ino")
            }
        }
    }

    private fun markReady(v: String?) {
        readyJob?.cancel()
        if (link != Link.READY) addLog("IR bridge ready" + (v?.let { " (protocol v$it)" } ?: ""))
        if (v != null) fwVersion = v
        link = Link.READY
        if (sheet is Sheet.Learn) bridge.write("L 1")
    }

    private fun handleLine(line: String) {
        val p = line.split(Regex("\\s+"))
        when (p[0]) {
            "READY" -> if (p.getOrNull(1) == "IRBRIDGE") markReady(p.getOrNull(2)) else {
                link = Link.NO_BRIDGE
                addLog("Found an older sketch. Upload ir_bridge.ino.")
                showToast("Old sketch on the Uno: upload ir_bridge.ino")
            }
            "STATUS" -> { markReady(fwVersion); addLog("← $line") }
            "RX" -> {
                addLog("← $line")
                val proto = p.getOrNull(1) ?: return
                val addr = p.getOrNull(2)?.removePrefix("0x")?.toIntOrNull(16) ?: return
                val cmd = p.getOrNull(3)?.removePrefix("0x")?.toIntOrNull(16) ?: return
                onReceived(IrCode("", "", proto, addr, cmd, p.getOrNull(4)?.toIntOrNull() ?: 0))
            }
            "RXRAW" -> {
                val t = p.getOrNull(2)?.split(",")?.mapNotNull { it.toIntOrNull() }?.filter { it > 0 } ?: return
                addLog("← RXRAW ${t.size} timings")
                onReceived(IrCode("", "", rawKhz = p.getOrNull(1)?.toIntOrNull() ?: 38, raw = t))
            }
            "ERR" -> { addLog("← $line"); showToast("Uno: " + line.removePrefix("ERR ").replace('_', ' ').lowercase()) }
            else -> addLog("← $line")
        }
    }

    // ---------------------------------------------------------------- holding
    private var active: Pair<String, IrCode>? = null
    private var heartbeat: Job? = null

    private fun pressCode(key: String, label: String, dev: Device, code: IrCode) {
        active = key to code
        lastBig = code.name; lastSub = "${dev.name} · $label"
        if (!send(code.line(press = true), quiet = true)) showToast("Uno not connected")
        if (heartbeat?.isActive != true) {
            heartbeat = viewModelScope.launch {
                while (isActive && active != null) {
                    delay(100)
                    if (active != null) send("~", quiet = true)
                }
            }
        }
    }

    private fun releaseActive(notifyUno: Boolean = true) {
        if (active == null) return
        active = null
        if (notifyUno) send("U", quiet = true)
    }

    fun tapCode(dev: Device, code: IrCode) {
        lastBig = code.name; lastSub = "${dev.name} · test"
        if (!send(code.line(press = false))) showToast("Uno not connected")
    }

    /** Called when the app goes to the background, so nothing stays held. */
    fun onPause() { releaseActive(); pressed.clear(); axisOn.clear() }

    // ---------------------------------------------------------------- controller
    fun inputDown(id: String) {
        if (pressed[id] == true) return
        pressed[id] = true
        if (sheet != null) return
        when (tab) {
            Screen.PLAY -> {
                val found = data.find(data.profile.map[id])
                if (found != null) pressCode(id, INPUT_LABEL[id] ?: id, found.first, found.second)
                else { lastBig = "Not mapped"; lastSub = INPUT_LABEL[id] ?: id }
            }
            Screen.MAP -> selectedInput = id
            else -> {}
        }
    }

    fun inputUp(id: String) {
        if (pressed[id] != true) return
        pressed[id] = false
        if (active?.first == id) releaseActive()
    }

    private val axisOn = HashMap<String, Boolean>()
    private fun axis(id: String, value: Float, on: Float) {
        val now = if (axisOn[id] == true) value > maxOf(0.05f, on - 0.2f) else value > on
        if (now != (axisOn[id] == true)) { axisOn[id] = now; if (now) inputDown(id) else inputUp(id) }
    }

    fun onAxes(lx: Float, ly: Float, rx: Float, ry: Float, lt: Float, rt: Float, hx: Float, hy: Float, useTriggerAxes: Boolean) {
        val s = data.sens.stick
        axis("ls_left", -lx, s); axis("ls_right", lx, s); axis("ls_up", -ly, s); axis("ls_down", ly, s)
        axis("rs_left", -rx, s); axis("rs_right", rx, s); axis("rs_up", -ry, s); axis("rs_down", ry, s)
        if (useTriggerAxes) { axis("l2", lt, data.sens.trigger); axis("r2", rt, data.sens.trigger) }
        axis("dpad_left", -hx, 0.5f); axis("dpad_right", hx, 0.5f); axis("dpad_up", -hy, 0.5f); axis("dpad_down", hy, 0.5f)
    }

    // ---------------------------------------------------------------- learning & editing
    fun openLearn(devId: String) {
        releaseActive()
        sheet = Sheet.Learn(devId); fName = ""; fError = ""
        send("L 1", quiet = true)
        if (link != Link.READY) showToast("Connect the Uno first")
    }

    private fun onReceived(c: IrCode) {
        val s = sheet as? Sheet.Learn ?: return
        sheet = if (s.capture != null && s.capture.sameAs(c)) s.copy(seen = s.seen + 1) else s.copy(capture = c, seen = 1)
    }

    fun saveLearned() {
        val s = sheet as? Sheet.Learn ?: return
        val cap = s.capture ?: return
        val name = fName.trim()
        if (name.isEmpty()) { fError = "Enter a name for this button"; return }
        update { d -> d.copy(devices = d.devices.map { if (it.id == s.dev) it.copy(open = true, codes = it.codes + cap.copy(id = newId("c"), name = name)) else it }) }
        showToast("Saved “$name”")
        closeSheet()
    }

    fun testLearned() {
        val s = sheet as? Sheet.Learn ?: return
        val cap = s.capture ?: return
        val dev = data.devices.firstOrNull { it.id == s.dev } ?: return
        tapCode(dev, cap.copy(name = "Learned code"))
    }

    fun openEditCode(devId: String, code: IrCode?) {
        val c = code ?: IrCode("", "")
        sheet = Sheet.EditCode(devId, c, isNew = code == null)
        fName = c.name; fProto = c.proto; fAddr = if (code != null) hex(c.addr) else ""
        fCmd = if (code != null) hex(c.cmd) else ""; fBits = if (c.bits > 0) c.bits.toString() else ""; fError = ""
    }

    private fun parseNum(v: String): Int? {
        val t = v.trim()
        val n = when {
            t.startsWith("0x", true) -> t.drop(2).toIntOrNull(16)
            t.matches(Regex("[0-9]+")) -> t.toIntOrNull()
            t.matches(Regex("[0-9a-fA-F]+")) -> t.toIntOrNull(16)
            else -> null
        }
        return n?.takeIf { it in 0..0xFFFF }
    }

    private fun formCode(s: Sheet.EditCode): IrCode? {
        if (s.code.raw != null) return s.code.copy(name = fName.trim())
        val addr = parseNum(fAddr) ?: run { fError = "Address must be a number, e.g. 0xC7EA"; return null }
        val cmd = parseNum(fCmd) ?: run { fError = "Command must be a number, e.g. 0x99"; return null }
        val bits = if (fBits.isBlank()) 0 else fBits.trim().toIntOrNull()?.takeIf { it in 1..64 }
            ?: run { fError = "Bits must be blank or 1–64"; return null }
        return s.code.copy(name = fName.trim(), proto = fProto, addr = addr, cmd = cmd, bits = bits)
    }

    fun testEdited() {
        val s = sheet as? Sheet.EditCode ?: return
        val c = formCode(s) ?: return
        val dev = data.devices.firstOrNull { it.id == s.dev } ?: return
        tapCode(dev, c.copy(name = c.name.ifEmpty { "Test" }))
    }

    fun saveEdited() {
        val s = sheet as? Sheet.EditCode ?: return
        val c = formCode(s) ?: return
        if (c.name.isEmpty()) { fError = "Enter a name for this button"; return }
        update { d -> d.copy(devices = d.devices.map { dev ->
            if (dev.id != s.dev) dev
            else if (s.isNew) dev.copy(codes = dev.codes + c.copy(id = newId("c")))
            else dev.copy(codes = dev.codes.map { if (it.id == c.id) c else it })
        }) }
        closeSheet()
    }

    fun deleteEdited() {
        val s = sheet as? Sheet.EditCode ?: return
        val ref = "${s.dev}/${s.code.id}"
        update { d -> d.copy(
            devices = d.devices.map { if (it.id == s.dev) it.copy(codes = it.codes.filter { c -> c.id != s.code.id }) else it },
            profiles = d.profiles.map { p -> p.copy(map = p.map.filterValues { it != ref }) },
        ) }
        showToast("Button deleted")
        closeSheet()
    }

    fun toggleDevice(id: String) = update { d -> d.copy(devices = d.devices.map { if (it.id == id) it.copy(open = !it.open) else it }) }

    fun openName(title: String, kind: String, value: String, target: String? = null, canDelete: Boolean = false) {
        sheet = Sheet.Name(title, kind, target, canDelete); fName = value; fError = ""
    }

    fun saveName() {
        val s = sheet as? Sheet.Name ?: return
        val v = fName.trim()
        if (v.isEmpty()) { fError = "Enter a name"; return }
        when (s.kind) {
            "newDev" -> update { d -> d.copy(devices = d.devices + Device(newId("d"), v, emptyList(), open = true)) }
            "dev" -> update { d -> d.copy(devices = d.devices.map { if (it.id == s.target) it.copy(name = v) else it }) }
            "newProfile" -> update { d ->
                val p = Profile(newId("p"), v, d.profile.map)
                d.copy(profiles = d.profiles + p, activeProfile = p.id)
            }
            "profile" -> update { d -> d.copy(profiles = d.profiles.map { if (it.id == d.profile.id) it.copy(name = v) else it }) }
        }
        closeSheet()
    }

    fun askDelete() {
        val s = sheet as? Sheet.Name ?: return
        sheet = when (s.kind) {
            "dev" -> {
                val dev = data.devices.first { it.id == s.target }
                Sheet.Confirm("Delete “${dev.name}”?", "Its ${dev.codes.size} buttons will be removed from every profile.", "Delete remote", "delDev", dev.id)
            }
            else -> Sheet.Confirm("Delete profile “${data.profile.name}”?", "Its button mapping will be lost.", "Delete profile", "delProfile")
        }
    }

    fun askReset() {
        sheet = Sheet.Confirm("Reset to defaults?", "Learned buttons, extra remotes and profiles will be removed. Export first if you want a copy.", "Reset", "reset")
    }

    fun confirm() {
        val s = sheet as? Sheet.Confirm ?: return
        when (s.kind) {
            "delDev" -> update { d -> d.copy(
                devices = d.devices.filter { it.id != s.target },
                profiles = d.profiles.map { p -> p.copy(map = p.map.filterValues { !it.startsWith(s.target + "/") }) },
            ) }
            "delProfile" -> update { d ->
                val rest = d.profiles.filter { it.id != d.profile.id }
                d.copy(profiles = rest, activeProfile = rest.first().id)
            }
            "reset" -> { update { defaultData() }; showToast("Reset to defaults") }
        }
        closeSheet()
    }

    fun closeSheet() {
        if (sheet is Sheet.Learn) send("L 0", quiet = true)
        sheet = null; fError = ""
    }

    // ---------------------------------------------------------------- mapping & settings
    fun setProfile(id: String) = update { it.copy(activeProfile = id) }
    fun assign(input: String, ref: String?) = update { d ->
        d.copy(profiles = d.profiles.map { p ->
            if (p.id != d.profile.id) p else p.copy(map = if (ref == null) p.map - input else p.map + (input to ref))
        })
    }
    fun setStick(v: Float) = update { it.copy(sens = it.sens.copy(stick = v)) }
    fun setTrigger(v: Float) = update { it.copy(sens = it.sens.copy(trigger = v)) }

    fun switchTab(t: Screen) { releaseActive(); tab = t; selectedInput = null }

    fun sendManual(cmd: String): Boolean {
        if (cmd.isBlank()) return false
        if (!send(cmd.trim())) { showToast("Uno not connected"); return false }
        return true
    }

    // ---------------------------------------------------------------- backup
    fun exportTo(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(Json.encode(data).toByteArray()) }
            showToast("Backup saved")
        } catch (e: Exception) { showToast("Couldn't save the backup") }
    }

    fun importFrom(uri: Uri) {
        try {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
            val d = Json.decode(text)
            update { d }
            showToast("Backup imported")
        } catch (e: Exception) { showToast("That file isn’t an IR Remote backup") }
    }

    override fun onCleared() { bridge.release() }
}
