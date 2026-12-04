package app.ymusic.m3e.ui

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import uwu.realness.gitveu.ble.BleConnectionState
import uwu.realness.gitveu.ble.BudsConnectionManager
import uwu.realness.gitveu.protocol.BudsProtocol.AncMode
import uwu.realness.gitveu.protocol.BudsProtocol.BudsModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Управление наушниками (шумоподавление / прозрачность / выкл) поверх протоколов из Realness.
 * Всё ленивое: пока в приложении не открыт главный экран или плеер, ничего не создаётся и не опрашивается.
 */
object Headphones {
    data class Info(val name: String, val anc: AncMode?)

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> get() = _info

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var mgr: BudsConnectionManager? = null
    private var a2dp: BluetoothA2dp? = null
    private var receiverOn = false
    private var refreshJob: Job? = null
    @Volatile private var devName = ""
    var permAsked = false

    fun missingPerms(c: Context): List<String> {
        if (Build.VERSION.SDK_INT < 31) return emptyList()
        return listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
            .filter { ContextCompat.checkSelfPermission(c, it) != PackageManager.PERMISSION_GRANTED }
    }

    private fun manager(c: Context): BudsConnectionManager = mgr ?: BudsConnectionManager(c.applicationContext).also { m ->
        mgr = m
        scope.launch {
            m.budsState.collect { st -> if (devName.isNotEmpty()) _info.value = Info(devName, st.ancMode) }
        }
    }

    /** Ищет подключённые по A2DP наушники с поддержкой ANC и подключается к ним. */
    fun refresh(c: Context) {
        val app = c.applicationContext
        if (missingPerms(app).isNotEmpty()) return
        if (!receiverOn) {
            receiverOn = true
            val f = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, i: Intent) {
                    refreshJob?.cancel()
                    refreshJob = scope.launch { delay(1500); refresh(ctx) }
                }
            }, f, ContextCompat.RECEIVER_EXPORTED)
        }
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return
        if (!adapter.isEnabled) { _info.value = null; return }
        runCatching {
            adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                @Suppress("MissingPermission")
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                    val p = proxy as? BluetoothA2dp ?: return
                    runCatching {
                        val dev = p.connectedDevices.firstOrNull {
                            val m = BudsModel.fromDeviceName(it.name); m.isSupported && m.supportsAnc
                        }
                        if (dev == null) {
                            devName = ""; _info.value = null
                        } else {
                            val model = BudsModel.fromDeviceName(dev.name)
                            devName = dev.name ?: ""
                            val m = manager(app)
                            if (!m.isConnectedOrConnectingTo(dev.address, model)) m.connect(dev, model)
                            _info.value = Info(devName, m.budsState.value.ancMode)
                        }
                    }
                    adapter.closeProfileProxy(BluetoothProfile.A2DP, p)
                }
                override fun onServiceDisconnected(profile: Int) {}
            }, BluetoothProfile.A2DP)
        }
    }

    /** Выбрать режим шума вручную. */
    fun set(next: AncMode) {
        val m = mgr ?: return
        if (m.connectionState.value != BleConnectionState.CONNECTED) return
        m.setAncMode(next)
        _info.value = _info.value?.copy(anc = next)
    }

    /** Шумоподавление → прозрачность → выкл → ... */
    fun cycle() {
        val m = mgr ?: return
        if (m.connectionState.value != BleConnectionState.CONNECTED) return
        val next = when (_info.value?.anc) {
            AncMode.NOISE_REDUCTION -> AncMode.TRANSPARENCY
            AncMode.TRANSPARENCY -> AncMode.OFF
            else -> AncMode.NOISE_REDUCTION
        }
        m.setAncMode(next)
        _info.value = _info.value?.copy(anc = next)
    }
}

private fun AncMode?.label() = when (this) {
    AncMode.NOISE_REDUCTION -> "Шумоподавление"
    AncMode.TRANSPARENCY -> "Прозрачность"
    AncMode.OFF -> "Выключено"
    null -> "Режим шума"
}

private fun AncMode?.icon(): ImageVector = when (this) {
    AncMode.TRANSPARENCY -> Icons.Rounded.Hearing
    AncMode.OFF -> Icons.Rounded.HearingDisabled
    else -> Icons.Rounded.Headphones
}

/** Один раз за запуск просит права Bluetooth и обновляет список наушников. Возвращает текущую информацию или null. */
@Composable
private fun rememberHeadphones(): Info? {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { Headphones.refresh(ctx) }
    LaunchedEffect(Unit) {
        val miss = Headphones.missingPerms(ctx)
        if (miss.isEmpty()) Headphones.refresh(ctx)
        else if (!Headphones.permAsked) { Headphones.permAsked = true; launcher.launch(miss.toTypedArray()) }
    }
    return Headphones.info.collectAsState().value
}

private typealias Info = Headphones.Info

private val ancModes = listOf(AncMode.NOISE_REDUCTION, AncMode.TRANSPARENCY, AncMode.OFF)

/** Список режимов шума: показывается по нажатию, текущий отмечен галочкой. */
@Composable
private fun AncMenu(expanded: Boolean, current: AncMode?, onDismiss: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        ancModes.forEach { mode ->
            DropdownMenuItem(
                text = { Text(mode.label()) },
                leadingIcon = { Icon(mode.icon(), null) },
                trailingIcon = { if (mode == current) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) },
                onClick = { Headphones.set(mode); onDismiss() },
            )
        }
    }
}

/** Плитка для главного экрана. Показывается только когда подключены наушники с ANC. */
@Composable
internal fun HeadphonesHomeTile(modifier: Modifier = Modifier) {
    val i = rememberHeadphones() ?: return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open = true },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(i.anc.icon(), contentDescription = null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(i.anc.label(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(i.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        AncMenu(open, i.anc) { open = false }
    }
}

/** Компактная «таблетка» для плеера (в блоке с названием трека, не в нижнем ряду). */
@Composable
internal fun HeadphonesPlayerChip(modifier: Modifier = Modifier) {
    val i = rememberHeadphones() ?: return
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Row(Modifier.height(30.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(i.anc.icon(), contentDescription = null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(i.anc.label(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        AncMenu(open, i.anc) { open = false }
    }
}
