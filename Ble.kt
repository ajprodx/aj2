package com.ajprodx.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.*
import androidx.compose.runtime.mutableStateOf
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/**
 * Packet format on one characteristic (write without response):
 *   [1, type, len0, len1, len2]  begin
 *   [2, ...bytes]                data (repeated)
 *   [3]                          end
 * types: 1 text-bitmap, 2 photo(jpeg), 3 video frame(jpeg),
 *        10 time, 11 notification, 12 weather, 13 battery
 */
@SuppressLint("MissingPermission")
object Ble {
    val SVC: UUID = UUID.fromString("7a1c0001-5b6d-4e21-9a10-0c0ffee0a1b2")
    val CH_DATA: UUID = UUID.fromString("7a1c0002-5b6d-4e21-9a10-0c0ffee0a1b2")

    val status = mutableStateOf("offline")
    @Volatile var ready = false

    private var ctx: Context? = null
    private var gatt: BluetoothGatt? = null
    private var data: BluetoothGattCharacteristic? = null
    private var mtu = 23
    private var scanning = false
    private val wsem = Semaphore(0)
    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())

    private fun st(s: String) { main.post { status.value = s } }

    fun start(c: Context) {
        ctx = c.applicationContext
        if (gatt != null || scanning) return
        scan()
    }

    private fun adapter(): BluetoothAdapter? =
        (ctx!!.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private fun scan() {
        if (gatt != null || scanning) return
        try {
            val ad = adapter()
            if (ad == null || !ad.isEnabled) {
                st("bluetooth off"); main.postDelayed({ scan() }, 3000); return
            }
            val sc = ad.bluetoothLeScanner ?: return
            scanning = true
            st("searching")
            val f = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()
            sc.startScan(
                listOf(f),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                scanCb
            )
        } catch (e: Exception) {
            scanning = false; st("no permission")
        }
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            if (!scanning) return
            scanning = false
            try { adapter()?.bluetoothLeScanner?.stopScan(this) } catch (_: Exception) {}
            st("connecting")
            gatt = r.device.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
        }
        override fun onScanFailed(code: Int) {
            scanning = false; main.postDelayed({ scan() }, 3000)
        }
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, s: Int, n: Int) {
            if (n == BluetoothProfile.STATE_CONNECTED) {
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                if (!g.requestMtu(247)) g.discoverServices()
            } else {
                ready = false; data = null
                g.close(); gatt = null
                st("offline")
                main.postDelayed({ scan() }, 2000)
            }
        }
        override fun onMtuChanged(g: BluetoothGatt, m: Int, s: Int) { mtu = m; g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, s: Int) {
            data = g.getService(SVC)?.getCharacteristic(CH_DATA)
            if (data == null) { g.disconnect(); return }
            ready = true; st("connected")
            Thread { Sync.all(ctx!!) }.start()
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, s: Int) {
            wsem.release()
        }
    }

    @Suppress("DEPRECATION")
    private fun write(b: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = data ?: return false
        repeat(60) {
            wsem.drainPermits()
            val ok = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, b, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS
            } else {
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                c.value = b
                g.writeCharacteristic(c)
            }
            if (ok) { wsem.tryAcquire(400, TimeUnit.MILLISECONDS); return true }
            SystemClock.sleep(5)
        }
        return false
    }

    /** Blocking. Call from a background thread. */
    fun send(type: Int, bytes: ByteArray): Boolean = synchronized(lock) {
        if (!ready) return false
        val chunk = (mtu - 4).coerceIn(16, 240)
        val n = bytes.size
        if (!write(byteArrayOf(1, type.toByte(), n.toByte(), (n shr 8).toByte(), (n shr 16).toByte()))) return false
        var i = 0
        while (i < n) {
            val k = minOf(chunk, n - i)
            val p = ByteArray(k + 1)
            p[0] = 2
            System.arraycopy(bytes, i, p, 1, k)
            if (!write(p)) return false
            i += k
        }
        write(byteArrayOf(3))
    }
}
