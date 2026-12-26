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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val KEYBOARD_ID = 1
private const val MOUSE_ID = 2

// Tells the laptop: "I am a keyboard (report 1) and a mouse (report 2)"
private val DESCRIPTOR = """
    05 01 09 06 A1 01 85 01 05 07 19 E0 29 E7 15 00 25 01 75 01 95 08 81 02
    95 01 75 08 81 01 95 06 75 08 15 00 25 65 05 07 19 00 29 65 81 00 C0
    05 01 09 02 A1 01 85 02 09 01 A1 00 05 09 19 01 29 03 15 00 25 01 95 03
    75 01 81 02 95 01 75 05 81 01 05 01 09 30 09 31 15 81 25 7F 75 08 95 02
    81 06 C0 C0
""".trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray()

@SuppressLint("MissingPermission") // permissions are requested before Bluetooth is used
class MainActivity : ComponentActivity(), SensorEventListener {
    private var hid: BluetoothHidDevice? = null
    private var host by mutableStateOf<BluetoothDevice?>(null)
    private var status by mutableStateOf("Starting Bluetooth…")
    private var paired by mutableStateOf(listOf<BluetoothDevice>())
    private var speed by mutableFloatStateOf(900f)

    private var holding = false
    private var lastTime = 0L
    private var restX = 0f
    private var restY = 0f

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
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Screen() } }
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
                    "Air Mouse", "Presenter remote", "Thiyagarasan",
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
        send(KEYBOARD_ID, ByteArray(8)) // release
    }

    private fun click() {
        send(MOUSE_ID, byteArrayOf(1, 0, 0))
        send(MOUSE_ID, byteArrayOf(0, 0, 0))
    }

    override fun onResume() {
        super.onResume()
        val gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (gyro == null) status = "This phone has no gyroscope"
        else sensors.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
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
        val dt = (event.timestamp - lastTime) / 1_000_000_000f
        lastTime = event.timestamp
        if (!holding || dt > 0.1f) return

        // Phone held flat: turning (z) moves sideways, tilting (x) moves up and down
        restX += -event.values[2] * speed * dt
        restY += -event.values[0] * speed * dt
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
        Column(
            Modifier.fillMaxSize().background(Color(0xFF14213D)).systemBarsPadding().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(status, color = Color.White)

            if (host == null) {
                Button(onClick = {
                    startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE))
                }, enabled = hid != null) { Text("Make phone visible for pairing") }
                paired.take(4).forEach { device ->
                    OutlinedButton(onClick = { hid?.connect(device) }) {
                        Text("Connect to ${device.name}")
                    }
                }
            }

            Box(
                Modifier.fillMaxWidth().weight(1f).background(Color(0xFFE5383B))
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            holding = true
                            tryAwaitRelease()
                            holding = false
                        })
                    },
                contentAlignment = Alignment.Center
            ) { Text("Hold to point", color = Color.White, fontSize = 24.sp) }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Key("Previous", Modifier.weight(1f).height(80.dp)) { key(0x50) }
                Key("Next", Modifier.weight(2f).height(80.dp)) { key(0x4F) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("Start", Modifier.weight(1f)) { key(0x3E) }          // F5
                Key("Laser", Modifier.weight(1f)) { key(0x0F, 0x01) }    // Ctrl+L
                Key("Black", Modifier.weight(1f)) { key(0x05) }          // B
                Key("End", Modifier.weight(1f)) { key(0x29) }            // Esc
            }
            Key("Click", Modifier.fillMaxWidth()) { click() }
            Text("Pointer speed", color = Color.White)
            Slider(value = speed, onValueChange = { speed = it }, valueRange = 300f..2000f)
        }
    }

    @Composable
    private fun Key(label: String, modifier: Modifier, action: () -> Unit) {
        Button(onClick = action, modifier = modifier, contentPadding = PaddingValues(4.dp)) {
            Text(label)
        }
    }
}
