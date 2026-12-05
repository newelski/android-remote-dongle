package com.newelski.irremote

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {

    private val vm: AppVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppUi(vm) }
        handleUsbIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Auto-connect if the Uno is already plugged in (asks for permission once)
        if (!vm.isOpen) vm.connect(silent = true)
        findController()?.let { vm.padName = it.name }
    }

    override fun onPause() {
        super.onPause()
        vm.onPause()
    }

    private fun handleUsbIntent(intent: Intent?) {
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED && !vm.isOpen) vm.connect()
    }

    private fun findController(): InputDevice? =
        InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }.firstOrNull { isPad(it) }

    private fun isPad(d: InputDevice?): Boolean {
        if (d == null || d.isVirtual) return false
        val s = d.sources
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    /** True if the controller reports analog triggers, so L2/R2 key events are ignored in favour of the axes. */
    private fun hasTriggerAxes(d: InputDevice?): Boolean =
        d != null && (d.getMotionRange(MotionEvent.AXIS_LTRIGGER) != null || d.getMotionRange(MotionEvent.AXIS_BRAKE) != null)

    private fun keyToInput(code: Int, device: InputDevice?): String? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> "cross"
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> "circle"
        KeyEvent.KEYCODE_BUTTON_X -> "square"
        KeyEvent.KEYCODE_BUTTON_Y -> "triangle"
        KeyEvent.KEYCODE_BUTTON_L1 -> "l1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "r1"
        KeyEvent.KEYCODE_BUTTON_L2 -> if (hasTriggerAxes(device)) "" else "l2"
        KeyEvent.KEYCODE_BUTTON_R2 -> if (hasTriggerAxes(device)) "" else "r2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "l3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "r3"
        KeyEvent.KEYCODE_BUTTON_START -> "options"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "create"
        KeyEvent.KEYCODE_BUTTON_MODE -> "ps"
        KeyEvent.KEYCODE_DPAD_UP -> "dpad_up"
        KeyEvent.KEYCODE_DPAD_DOWN -> "dpad_down"
        KeyEvent.KEYCODE_DPAD_LEFT -> "dpad_left"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "dpad_right"
        else -> null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dev = event.device
        if (isPad(dev)) {
            val id = keyToInput(event.keyCode, dev)
            vm.monitor = "Key: ${KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")}" +
                (if (event.action == KeyEvent.ACTION_DOWN) " down" else " up")
            if (vm.padName == null) vm.padName = dev?.name
            if (id != null) {
                if (id.isNotEmpty()) {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.inputDown(id)
                    else if (event.action == KeyEvent.ACTION_UP) vm.inputUp(id)
                }
                // While a sheet with a text box is open, let Circle still close it like Back
                if (vm.sheet != null && id == "circle" && event.action == KeyEvent.ACTION_UP) vm.closeSheet()
                return true   // the controller never navigates the app (e.g. Circle doesn't act as Back)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.action == MotionEvent.ACTION_MOVE) {
            val dev = event.device
            if (vm.padName == null) vm.padName = dev?.name
            fun ax(a: Int) = event.getAxisValue(a)
            val lt = maxOf(ax(MotionEvent.AXIS_LTRIGGER), ax(MotionEvent.AXIS_BRAKE))
            val rt = maxOf(ax(MotionEvent.AXIS_RTRIGGER), ax(MotionEvent.AXIS_GAS))
            vm.onAxes(
                lx = ax(MotionEvent.AXIS_X), ly = ax(MotionEvent.AXIS_Y),
                rx = ax(MotionEvent.AXIS_Z), ry = ax(MotionEvent.AXIS_RZ),
                lt = lt, rt = rt,
                hx = ax(MotionEvent.AXIS_HAT_X), hy = ax(MotionEvent.AXIS_HAT_Y),
                useTriggerAxes = hasTriggerAxes(dev),
            )
            vm.monitor = "L %.2f %.2f  R %.2f %.2f  L2 %.2f  R2 %.2f".format(
                ax(MotionEvent.AXIS_X), ax(MotionEvent.AXIS_Y), ax(MotionEvent.AXIS_Z), ax(MotionEvent.AXIS_RZ), lt, rt)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }
}
