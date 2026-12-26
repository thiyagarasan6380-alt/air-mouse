package com.example.airmouse

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.*
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

// Report 1 = keyboard, report 2 = mouse (buttons, x, y, wheel)
private val DESCRIPTOR = """
    05 01 09 06 A1 01 85 01 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02
    95 01 75 08 81 01 95 06 75 08 15 00 25 65 05 07 19 00 29 65 81 00 C0
    05 01 09 02 A1 01 85 02 09 01 A1 00 05 09 19 01 29 03 15 00 25 01 95 03
    75 01 81 02 95 01 75 05 81 01 05 01 09 30 09 31 09 38 15 81 25 7F 75 08
    95 03 81 06 C0 C0
""".trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity(), SensorEventListener {
    private var hid: BluetoothHidDevice? = null
    private var host by mutableStateOf<BluetoothDevice?>(null)
    private var status by mutableStateOf("Starting Bluetooth…")
    private var paired by mutableStateOf(listOf<BluetoothDevice>())
    private var speed by mutableFloatStateOf(900f)
    private var trackpad by mutableStateOf(false)
    private var holding by mutableStateOf(false)
    private var buttons = 0
    private var lastTime = 0L
    private var restX = 0f
    private var restY = 0f
    private var restWheel = 0f
    private var smoothX = 0f
    private var smoothY = 0f
    private var roll = 0f
    private val bias = FloatArray(3)

    private val adapter: BluetoothAdapter? by lazy { getSystemService(BluetoothManager::class.java).adapter }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }

    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            if (r.values.all { it }) restartHid() else status = "Allow Nearby devices in app settings"
        }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            status = if (registered) "Ready. Pair or pick your laptop." else "HID mouse mode not accepted"
            ready = registered
            refreshPaired()
            val h = hid
            if (!registered || h == null) return
            handler.removeCallbacks(watchdog)
            val current = h.connectedDevices.firstOrNull()
            if (current != null) {
                host = current
                status = "Connected to ${current.name}"
            } else {
                val last = getPreferences(0).getString("last", null)
                (device ?: paired.find { it.address == last })?.let {
                    if (h.getDevicesMatchingConnectionStates(
                            intArrayOf(BluetoothProfile.STATE_CONNECTING)).isEmpty()) h.connect(it)
                }
            }
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> { getPreferences(0).edit().putString("last", device.address).apply(); host = device; status = "Connected to ${device.name}" }
                BluetoothProfile.STATE_CONNECTING -> status = "Connecting…"
                BluetoothProfile.STATE_DISCONNECTED -> { host = null; status = "Disconnected" }
            }
            refreshPaired()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color.White)) { Screen() } }
        if (Build.VERSION.SDK_INT >= 31) permissions.launch(arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE))
    }

    private fun startHid() {
        val bt = adapter
        if (bt == null || !bt.isEnabled) { starting = false; status = "Turn on Bluetooth, then reopen the app"; return }
        val supported = bt.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                starting = false
                val device = proxy as BluetoothHidDevice
                hid = device
                val sdp = BluetoothHidDeviceAppSdpSettings("Air Mouse", "Presenter remote",
                    "T-Yagoo", BluetoothHidDevice.SUBCLASS1_COMBO, DESCRIPTOR)
                if (!device.registerApp(sdp, null, null, mainExecutor, callback))
                    status = "Phone refused mouse registration"
            }
            override fun onServiceDisconnected(profile: Int) { hid = null; host = null }
        }, BluetoothProfile.HID_DEVICE)
        if (!supported) { starting = false; status = "This phone does not support Bluetooth mouse mode" }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var ready = false
    private var starting = false
    private var lastSent = 0L
    private var tries = 0
    private val watchdog = Runnable {
        if (ready) return@Runnable
        if (tries++ < 3) { starting = false; restartHid() }
        else status = "Bluetooth stuck. Turn it off and on, then tap here"
    }

    private fun restartHid() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        if (starting) return
        starting = true
        closeHid()
        status = "Starting Bluetooth…"
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, 4000)
        startHid()
    }

    private fun closeHid() {
        hid?.let { it.unregisterApp(); adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        hid = null
        host = null
        ready = false
    }

    private fun refreshPaired() {
        val allowed = Build.VERSION.SDK_INT < 31 || checkSelfPermission(
            Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (allowed) paired = adapter?.bondedDevices?.toList().orEmpty()
    }

    private fun send(id: Int, data: ByteArray) { host?.let { hid?.sendReport(it, id, data) } }

    private fun key(code: Int, modifier: Int = 0) {
        send(1, byteArrayOf(modifier.toByte(), 0, code.toByte(), 0, 0, 0, 0, 0))
        send(1, ByteArray(8))
    }

    private fun mouse(x: Int = 0, y: Int = 0, wheel: Int = 0) =
        send(2, byteArrayOf(buttons.toByte(), x.toByte(), y.toByte(), wheel.toByte()))

    private fun move(x: Float, y: Float) {
        restX += x
        restY += y
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastSent < 12) return
        lastSent = now
        val dx = restX.toInt().coerceIn(-127, 127)
        val dy = restY.toInt().coerceIn(-127, 127)
        if (dx != 0 || dy != 0) { mouse(dx, dy); restX -= dx; restY -= dy }
    }

    private fun press(bit: Int, down: Boolean) {
        buttons = if (down) buttons or bit else buttons and bit.inv()
        mouse()
    }

    override fun onResume() {
        super.onResume()
        if (!ready) { tries = 0; restartHid() }
        val gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (gyro != null) sensors.registerListener(this, gyro, 10_000)
        sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sensors.registerListener(this, it, 20_000) }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(watchdog)
        holding = false
        buttons = 0
        mouse()
        sensors.unregisterListener(this)
    }

    override fun onDestroy() {
        closeHid()
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (event.sensor.type == Sensor.TYPE_GRAVITY) { roll = atan2(v[0], v[2]); return }
        val dt = (event.timestamp - lastTime) / 1_000_000_000f
        lastTime = event.timestamp
        if (!holding && hypot(hypot(v[0], v[1]), v[2]) < 0.05f)
            for (i in 0..2) bias[i] += (v[i] - bias[i]) * 0.02f
        if (!holding || dt > 0.1f) { smoothX = 0f; smoothY = 0f; return }

        val wx = v[0] - bias[0]
        val wz = v[2] - bias[2]
        val yaw = wz * cos(roll) + wx * sin(roll)
        val pitch = wx * cos(roll) - wz * sin(roll)
        val rate = hypot(yaw, pitch)
        val follow = (0.25f + rate).coerceAtMost(1f)
        smoothX += (-yaw - smoothX) * follow
        smoothY += (-pitch - smoothY) * follow
        val gain = speed * (0.5f + rate).coerceAtMost(1.6f)
        if (rate > 0.012f) move(smoothX * gain * dt, smoothY * gain * dt)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private val card = Brush.verticalGradient(listOf(Color(0xFF1C1C1E), Color(0xFF0D0D0E)))
    private val line = Color.White.copy(alpha = 0.12f)

    @Composable
    private fun Screen() {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF050505)).systemBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(card)
                .border(1.dp, line, RoundedCornerShape(50)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.air_mouse_icon_rounded), "Logo", Modifier.size(36.dp))
                Spacer(Modifier.width(10.dp))
                Text(status, color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.clickable { tries = 0; starting = false; restartHid() })
            }

            if (host == null) {
                Pill("Make phone visible", Modifier.fillMaxWidth(), true) {
                    if (hid != null) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
                }
                paired.take(2).forEach { d ->
                    Pill("Connect to ${d.name}", Modifier.fillMaxWidth()) { hid?.connect(d) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Air mouse", Modifier.weight(1f), !trackpad) { trackpad = false }
                Pill("Trackpad", Modifier.weight(1f), trackpad) { trackpad = true; holding = false }
            }

            if (trackpad) Pad(Modifier.weight(1f).pointerInput(Unit) {
                awaitEachGesture {
                    val start = awaitFirstDown().uptimeMillis
                    var end = start
                    var fingers = 1
                    var travel = 0f
                    do {
                        val e = awaitPointerEvent()
                        val down = e.changes.filter { it.pressed }
                        fingers = max(fingers, down.size)
                        end = e.changes.first().uptimeMillis
                        if (down.isNotEmpty()) {
                            val d = down.fold(Offset.Zero) { a, c -> a + c.positionChange() } / down.size.toFloat()
                            travel += d.getDistance()
                            if (down.size >= 2) {
                                restWheel += d.y / (24 * density)
                                val w = restWheel.toInt()
                                if (w != 0) { mouse(wheel = w); restWheel -= w }
                            } else if (fingers == 1) {
                                move(d.x * speed / 450f / density, d.y * speed / 450f / density)
                            }
                        }
                        e.changes.forEach { it.consume() }
                    } while (e.changes.any { it.pressed })
                    if (travel < viewConfiguration.touchSlop && end - start < 250) {
                        val bit = if (fingers >= 2) 2 else 1
                        press(bit, true)
                        press(bit, false)
                    }
                }
            }, "Trackpad\nTap to click. Two fingers to scroll or right-click.")
            else Pad(Modifier.weight(1f).pointerInput(Unit) {
                detectTapGestures(onPress = { holding = true; tryAwaitRelease(); holding = false })
            }, if (holding) "Pointing" else "Hold to point")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Hold("Left click", 1, Modifier.weight(1f))
                Hold("Right click", 2, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Previous", Modifier.weight(1f)) { key(0x50) }
                Pill("Next", Modifier.weight(2f), true) { key(0x4F) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Start", Modifier.weight(1f)) { key(0x3E) }
                Pill("Laser", Modifier.weight(1f)) { key(0x0F, 0x01) }
                Pill("Black", Modifier.weight(1f)) { key(0x05) }
                Pill("End", Modifier.weight(1f)) { key(0x29) }
            }
            Slider(speed, { speed = it }, Modifier.height(28.dp), valueRange = 300f..2000f)
            Text("Created by T-Yagoo", color = Color.Gray, fontSize = 12.sp)
        }
    }

    @Composable
    private fun Pad(modifier: Modifier, label: String) {
        val shape = RoundedCornerShape(28.dp)
        Box(
            Modifier.fillMaxWidth().then(modifier).clip(shape).background(card)
                .border(1.dp, if (holding) Color.White else line, shape)
                .drawBehind {
                    val r = size.minDimension / 2
                    drawCircle(Brush.radialGradient(
                        listOf(Color.White.copy(alpha = if (holding) 0.22f else 0.09f), Color.Transparent),
                        radius = r), r)
                    for (i in 1..3) drawCircle(line, r * i / 3.5f, style = Stroke(1.dp.toPx()))
                },
            contentAlignment = Alignment.Center
        ) { Text(label, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp)) }
    }

    // Stays pressed while your finger is down, so you can drag with the other hand
    @Composable
    private fun Hold(label: String, bit: Int, modifier: Modifier) {
        var down by remember { mutableStateOf(false) }
        Face(label, down, down, modifier.pointerInput(Unit) {
            detectTapGestures(onPress = {
                down = true; press(bit, true)
                tryAwaitRelease()
                down = false; press(bit, false)
            })
        })
    }

    @Composable
    private fun Pill(label: String, modifier: Modifier, white: Boolean = false, action: () -> Unit) {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val hovered by source.collectIsHoveredAsState()
        Face(label, white, pressed || hovered,
            modifier.clickable(interactionSource = source, indication = null, onClick = action))
    }

    @Composable
    private fun Face(label: String, white: Boolean, active: Boolean, modifier: Modifier) {
        val size by animateFloatAsState(if (active) 0.95f else 1f, label = "size")
        val shape = RoundedCornerShape(50)
        Box(
            modifier.scale(size).clip(shape)
                .then(if (white) Modifier.background(Color.White) else Modifier.background(card))
                .border(1.dp, if (active) Color.White else line, shape)
                .padding(vertical = 13.dp, horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = if (white) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1) }
    }
}
