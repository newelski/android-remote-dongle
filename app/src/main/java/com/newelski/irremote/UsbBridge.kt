package com.newelski.irremote

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import com.hoho.android.usbserial.util.SerialInputOutputManager
import java.util.concurrent.Executors

/**
 * USB serial link to the Uno running ir_bridge.ino (115200 baud, newline-terminated lines).
 * All callbacks arrive on the main thread.
 */
class UsbBridge(
    private val ctx: Context,
    private val onLine: (String) -> Unit,
    private val onOpened: () -> Unit,
    private val onClosed: (String) -> Unit,
    private val onInfo: (String) -> Unit,
) : SerialInputOutputManager.Listener {

    private val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private var port: UsbSerialPort? = null
    private var io: SerialInputOutputManager? = null
    private val buf = StringBuilder()

    val isOpen get() = port != null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PERMISSION -> {
                    if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) connect()
                    else onInfo("USB access was not allowed. Tap Connect to ask again.")
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    if (port != null) close("Uno unplugged")
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun findDriver(): UsbSerialDriver? {
        val drivers = UsbSerialProber.getDefaultProber().findAllDrivers(usb)
        if (drivers.isNotEmpty()) return drivers.first()
        // Boards with unlisted USB IDs: try them as a standard USB serial (CDC) device
        val dev: UsbDevice = usb.deviceList.values.firstOrNull() ?: return null
        return CdcAcmSerialDriver(dev)
    }

    /** Opens the Uno, asking for USB permission first if needed. */
    fun connect(silent: Boolean = false) {
        if (port != null) return
        val driver = findDriver()
        if (driver == null) {
            if (!silent) onInfo("No Uno found. Plug it in with the USB-C OTG cable.")
            return
        }
        if (!usb.hasPermission(driver.device)) {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(ctx, 0, Intent(ACTION_PERMISSION).setPackage(ctx.packageName), flags)
            usb.requestPermission(driver.device, pi)
            onInfo("Allow USB access in the pop-up.")
            return
        }
        val conn = usb.openDevice(driver.device)
        if (conn == null) {
            onInfo("Couldn't open the Uno. Unplug it and plug it back in.")
            return
        }
        try {
            val p = driver.ports.first()
            p.open(conn)
            p.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            try { p.setDTR(true); p.setRTS(true) } catch (_: Exception) {}   // DTR restarts the Uno -> READY line
            port = p
            buf.clear()
            io = SerialInputOutputManager(p, this).also { it.start() }
            onOpened()
        } catch (e: Exception) {
            try { conn.close() } catch (_: Exception) {}
            port = null
            onInfo("Couldn't open the Uno: ${e.message}")
        }
    }

    fun write(line: String) {
        val p = port ?: return
        writer.execute {
            try { p.write((line + "\n").toByteArray(), 300) }
            catch (e: Exception) { main.post { if (port === p) close("Connection lost") } }
        }
    }

    fun close(reason: String = "Disconnected") {
        val p = port ?: return
        port = null
        try { io?.stop() } catch (_: Exception) {}
        io = null
        try { p.close() } catch (_: Exception) {}
        onClosed(reason)
    }

    fun release() {
        close()
        try { ctx.unregisterReceiver(receiver) } catch (_: Exception) {}
        writer.shutdown()
    }

    // --- SerialInputOutputManager.Listener (background thread) ---
    override fun onNewData(data: ByteArray) {
        val lines = ArrayList<String>()
        synchronized(buf) {
            buf.append(String(data, Charsets.US_ASCII))
            while (true) {
                val i = buf.indexOf("\n")
                if (i < 0) break
                val l = buf.substring(0, i).trim()
                buf.delete(0, i + 1)
                if (l.isNotEmpty()) lines.add(l)
            }
            if (buf.length > 4000) buf.clear()   // garbage (wrong baud rate)
        }
        if (lines.isNotEmpty()) main.post { lines.forEach(onLine) }
    }

    override fun onRunError(e: Exception) {
        main.post { if (port != null) close("Connection lost") }
    }

    companion object {
        const val ACTION_PERMISSION = "com.newelski.irremote.USB_PERMISSION"
    }
}
