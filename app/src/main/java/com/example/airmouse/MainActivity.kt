package com.example.airmouse

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

private const val KEYBOARD_ID = 1
private const val MOUSE_ID = 2

private val DESCRIPTOR = """
    05 01 09 06 A1 01 85 01 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02
    95 01 75 08 81 01 95 06 75 08 15 00 25 65 05 07 19 00 29 65 81 00 C0
    05 01 09 02 A1 01 85 02 09 01 A1 00 05 09 19 01 29 03 15 00 25 01 95 03
    75 01 81 02 95 01 75 05 81 01 05 01 09 30 09 31 15 81 25 7F 75 08 95 02
    81 06 C0 C0
""".trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

@SuppressLint("MissingPermission")
class MainActivity : ComponentActivity(), SensorEventListener {
    private var hid: BluetoothHidDevice? = null
    private var host by mutableStateOf<BluetoothDevice?>(null)
    private var status by mutableStateOf("Starting Bluetooth…")
    private var paired by mutableStateOf(listOf<BluetoothDevice>())
    private var speed by mutableFloatStateOf(900f)

    private var holding by mutableStateOf(false)
    private var lastTime = 0L
    private var restX = 0f
    private var restY = 0f
    private var smoothX = 0f
    private var smoothY = 0f
    private var roll = 0f
    private val bias = FloatArray(3)

    private val adapter: BluetoothAdapter? by lazy {
        getSystemService(BluetoothManager::class.java).adapter
    }
    private val sensors by lazy { getSystemService(SensorManager::class.java) }

    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.all { it }) startHid() else status = "Allow Nearby devices in app settings"
        }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            status = if (registered) "Ready. Pair or pick your laptop."
                     else "This phone did not accept the HID mouse mode"
            refreshPaired()
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> { host = device; status = "Connected to ${device.name}" }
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
        if (Build.VERSION.SDK_INT >= 31) {
            permissions.launch(arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE))
        } else startHid()
    }

    private fun startHid() {
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            status = "Turn on Bluetooth, then reopen the app"
            return
        }
        val supported = bt.getProfileProxy(this, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val device = proxy as BluetoothHidDevice
                hid = device
                val sdp = BluetoothHidDeviceAppSdpSettings(
                    "Air Mouse", "Presenter remote", "T-Yagoo",
                    BluetoothHidDevice.SUBCLASS1_COMBO, DESCRIPTOR)
                if (!device.registerApp(sdp, null, null, mainExecutor, callback))
                    status = "Phone refused mouse registration"
            }

            override fun onServiceDisconnected(profile: Int) { hid = null; host = null }
        }, BluetoothProfile.HID_DEVICE)
        if (!supported) status = "This phone does not support Bluetooth mouse mode"
    }

    private fun refreshPaired() {
        val allowed = Build.VERSION.SDK_INT < 31 || checkSelfPermission(
            Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (allowed) paired = adapter?.bondedDevices?.toList().orEmpty()
    }

    private fun send(id: Int, data: ByteArray) {
        host?.let { hid?.sendReport(it, id, data) }
    }

    private fun key(code: Int, modifier: Int = 0) {
        send(KEYBOARD_ID, byteArrayOf(modifier.toByte(), 0, code.toByte(), 0, 0, 0, 0, 0))
        send(KEYBOARD_ID, ByteArray(8))
    }

    private fun click() {
        send(MOUSE_ID, byteArrayOf(1, 0, 0))
        send(MOUSE_ID, byteArrayOf(0, 0, 0))
    }

    override fun onResume() {
        super.onResume()
        val gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (gyro == null) status = "This phone has no gyroscope"
        else sensors.registerListener(this, gyro, 10_000) // 100 readings a second
        sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sensors.registerListener(this, it, 20_000) }
    }

    override fun onPause() {
        super.onPause()
        holding = false
        sensors.unregisterListener(this)
    }

    override fun onDestroy() {
        hid?.let { it.unregisterApp(); adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (event.sensor.type == Sensor.TYPE_GRAVITY) {
            roll = atan2(v[0], v[2])
            return
        }
        val dt = (event.timestamp - lastTime) / 1_000_000_000f
        lastTime = event.timestamp

        // While the phone rests, learn the sensor's drift so it can be removed
        if (!holding && hypot(hypot(v[0], v[1]), v[2]) < 0.05f) {
            for (i in 0..2) bias[i] += (v[i] - bias[i]) * 0.02f
        }
        if (!holding || dt > 0.1f) { smoothX = 0f; smoothY = 0f; return }

        // Correct for a tilted wrist, so left stays left
        val wx = v[0] - bias[0]
        val wz = v[2] - bias[2]
        val yaw = wz * cos(roll) + wx * sin(roll)
        val pitch = wx * cos(roll) - wz * sin(roll)

        // Slow movement: smooth and fine. Fast movement: quick and responsive
        val rate = hypot(yaw, pitch)
        val follow = (0.25f + rate).coerceAtMost(1f)
        smoothX += (-yaw - smoothX) * follow
        smoothY += (-pitch - smoothY) * follow
        val gain = speed * (0.5f + rate).coerceAtMost(1.6f)
        if (rate > 0.012f) { // ignore hand tremor
            restX += smoothX * gain * dt
            restY += smoothY * gain * dt
        }
        val dx = restX.toInt().coerceIn(-127, 127)
        val dy = restY.toInt().coerceIn(-127, 127)
        if (dx != 0 || dy != 0) {
            send(MOUSE_ID, byteArrayOf(0, dx.toByte(), dy.toByte()))
            restX -= dx
            restY -= dy
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    @Composable
    private fun Screen() {
        val background = Brush.linearGradient(
            listOf(Color(0xFF000000), Color(0xFF2B3446), Color(0xFF0A0C12)))
        Column(
            Modifier.fillMaxSize().background(background).systemBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.air_mouse_icon_rounded), "Air Mouse logo",
                    Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Air Mouse", color = Color.White, fontSize = 22.sp)
                    Text(status, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                }
            }

            if (host == null) {
                Glass("Make phone visible for pairing", Modifier.fillMaxWidth()) {
                    if (hid != null) startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
                }
                paired.take(3).forEach { device ->
                    Glass("Connect to ${device.name}", Modifier.fillMaxWidth()) { hid?.connect(device) }
                }
            }

            val padScale by animateFloatAsState(if (holding) 0.97f else 1f, label = "pad")
            val shape = RoundedCornerShape(32.dp)
            Box(
                Modifier.fillMaxWidth().weight(1f).scale(padScale).clip(shape)
                    .background(Color.Black.copy(alpha = if (holding) 0.85f else 0.55f))
                    .border(if (holding) 2.dp else 1.dp,
                        Color.White.copy(alpha = if (holding) 0.8f else 0.25f), shape)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            holding = true
                            tryAwaitRelease()
                            holding = false
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(if (holding) "Pointing" else "Hold to point", color = Color.White, fontSize = 24.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glass("Previous", Modifier.weight(1f).height(72.dp)) { key(0x50) }
                Glass("Next", Modifier.weight(2f).height(72.dp)) { key(0x4F) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glass("Start", Modifier.weight(1f)) { key(0x3E) }
                Glass("Laser", Modifier.weight(1f)) { key(0x0F, 0x01) }
                Glass("Black", Modifier.weight(1f)) { key(0x05) }
                Glass("End", Modifier.weight(1f)) { key(0x29) }
            }
            Glass("Click", Modifier.fillMaxWidth()) { click() }
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 300f..2000f)
            Text("Created by T-Yagoo", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        }
    }

    @Composable
    private fun Glass(label: String, modifier: Modifier, action: () -> Unit) {
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val hovered by source.collectIsHoveredAsState()
        val size by animateFloatAsState(
            if (pressed) 0.94f else if (hovered) 1.03f else 1f, label = "size")
        val shape = RoundedCornerShape(18.dp)
        Box(
            modifier.scale(size).clip(shape)
                .background(Color.White.copy(alpha = if (pressed || hovered) 0.28f else 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
                .clickable(interactionSource = source, indication = null, onClick = action)
                .padding(vertical = 14.dp, horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = Color.White) }
    }
}
