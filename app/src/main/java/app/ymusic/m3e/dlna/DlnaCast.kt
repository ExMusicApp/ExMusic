package app.ymusic.m3e.dlna

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import app.ymusic.m3e.App
import app.ymusic.m3e.data.VkHls
import app.ymusic.m3e.ui.AppLang
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.InputStream

data class DlnaState(
    val scanning: Boolean = false,
    val devices: List<Renderer> = emptyList(),
    val active: Renderer? = null,
    val loading: Boolean = false,
    val volume: Int? = null,
    val error: String? = null,
)

/**
 * Передача музыки на DLNA-приёмник.
 *
 * Очередью по-прежнему управляет плеер телефона, только без звука, а приёмник повторяет за ним треки, паузу и
 * перемотку. Поэтому уведомление, виджет, волна и все стили интерфейса работают как обычно.
 * Все поля и плеер трогаем только с главного потока, сеть — на IO.
 */
object DlnaCast {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DlnaState())
    val state = _state.asStateFlow()

    val active: Boolean get() = _state.value.active != null

    private val app get() = App.instance
    private val player get() = app.player

    private var control: RendererControl? = null
    private var server: MediaServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var loadJob: Job? = null
    private var pollJob: Job? = null
    private var volumeJob: Job? = null
    private val commands = Mutex()
    private var savedVolume = 1f

    private var loadedId: String? = null
    /** Откуда начать на приёмнике (пока трек готовится, пользователь может перемотать). */
    private var startAt = 0L
    /** Идёт наша собственная правка плеера — не пересылать её обратно на приёмник. */
    private var own = false
    private var commandAt = 0L
    private var stoppedByDevice = false
    private var counter = 0

    fun scan() {
        if (_state.value.scanning) return
        _state.update { s -> s.copy(scanning = true, devices = listOfNotNull(s.active), error = null) }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    // Без этого замка Wi-Fi чип отбрасывает ответы на поиск.
                    val lock = wifi?.createMulticastLock("exmusic-dlna")
                    runCatching { lock?.acquire() }
                    try {
                        Ssdp.discover { found ->
                            _state.update { s ->
                                if (s.devices.any { it.id == found.id }) s
                                else s.copy(devices = (s.devices + found).sortedBy { it.name.lowercase() })
                            }
                        }
                    } finally {
                        runCatching { if (lock?.isHeld == true) lock.release() }
                    }
                }
            } finally {
                _state.update { it.copy(scanning = false) }
            }
        }
    }

    fun connect(r: Renderer) {
        if (player.currentMediaItem == null) {
            fail("Сначала включите трек, потом выберите устройство")
            return
        }
        if (_state.value.active?.id == r.id) return
        if (active) disconnect()
        runCatching {
            server = MediaServer().also { it.start() }
        }.onFailure { fail("Не удалось запустить передачу: ${it.message}"); return }
        control = RendererControl(r)
        _state.update { it.copy(active = r, volume = null, error = null) }

        app.crossfade.abort()
        savedVolume = player.volume.takeIf { it > 0.01f } ?: 1f
        player.volume = 0f
        // Телефон молчит: чужое видео и выдернутые наушники не должны ставить ресивер на паузу.
        player.setAudioAttributes(player.audioAttributes, false)
        player.setHandleAudioBecomingNoisy(false)
        player.addListener(listener)
        val wifi = app.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        @Suppress("DEPRECATION")
        wifiLock = wifi?.createWifiLock(
            if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "exmusic-dlna",
        )?.also { runCatching { it.acquire() } }

        load()
        val c = control ?: return
        scope.launch {
            val v = withContext(Dispatchers.IO) { runCatching { c.volume() }.getOrNull() }
            if (control === c) _state.update { it.copy(volume = v) }
        }
        poll(c)
    }

    /** Вернуть звук на телефон. [pause] — не начинать играть из динамика (например, связь пропала). */
    fun disconnect(pause: Boolean = false) {
        val c = control ?: return
        val s = server
        control = null
        server = null
        loadedId = null
        stoppedByDevice = false
        loadJob?.cancel()
        pollJob?.cancel()
        volumeJob?.cancel()
        player.removeListener(listener)
        if (pause) player.pause()
        player.volume = savedVolume
        player.setAudioAttributes(player.audioAttributes, true)
        player.setHandleAudioBecomingNoisy(true)
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        _state.update { it.copy(active = null, loading = false, volume = null) }
        scope.launch(Dispatchers.IO) {
            runCatching { c.stop() }
            s?.stop()
        }
    }

    private fun fail(message: String) {
        _state.update { it.copy(error = message) }
        Toast.makeText(app, AppLang.tr(message), Toast.LENGTH_LONG).show()
    }

    fun setVolume(v: Int) {
        val c = control ?: return
        val value = v.coerceIn(0, 100)
        _state.update { it.copy(volume = value) }
        // Ползунок шлёт десятки значений в секунду — на устройство уходит только последнее.
        volumeJob?.cancel()
        volumeJob = scope.launch {
            delay(120)
            withContext(Dispatchers.IO) { runCatching { c.setVolume(value) } }
        }
    }

    /** Кнопки громкости телефона. true — обработано приёмником. */
    fun volumeKey(up: Boolean): Boolean {
        val v = _state.value.volume ?: return false
        if (!active) return false
        setVolume(v + if (up) 4 else -4)
        return true
    }

    private fun send(action: (RendererControl) -> Unit) {
        val c = control ?: return
        commandAt = SystemClock.uptimeMillis()
        scope.launch {
            commands.withLock {
                if (control === c) {
                    withContext(Dispatchers.IO) { runCatching { action(c) } }
                        .onFailure { fail(it.message ?: "Устройство не выполнило команду") }
                }
                Unit
            }
        }
    }

    private inline fun ownChange(block: () -> Unit) {
        own = true
        try { block() } finally { own = false }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Очередь пересобрали, а играет тот же трек с того же места — перезапускать приёмник незачем.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                mediaItem?.mediaId == loadedId && player.currentPosition > 1000
            ) return
            load()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (own || _state.value.loading) return
            if (playWhenReady && stoppedByDevice) load()
            else send { if (playWhenReady) it.play() else it.pause() }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (own || reason != Player.DISCONTINUITY_REASON_SEEK || oldPosition.mediaItemIndex != newPosition.mediaItemIndex) return
            val to = newPosition.positionMs
            if (_state.value.loading) startAt = to else send { it.seek(to) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) send { it.stop() }
        }
    }

    /** Ставит на приёмник то, что сейчас играет в плеере. */
    private fun load() {
        val c = control ?: return
        val s = server ?: return
        val item = player.currentMediaItem ?: return
        loadJob?.cancel()
        stoppedByDevice = false
        startAt = player.currentPosition.coerceAtLeast(0)
        _state.update { it.copy(loading = true, error = null) }
        loadJob = scope.launch {
            try {
                delay(250) // быстрое перелистывание треков — берём только последний
                withContext(Dispatchers.IO) { runCatching { c.stop() } }
                val n = ++counter
                val resource = withContext(Dispatchers.IO) { open(item, n) }
                val md = item.mediaMetadata
                val name = "$n.${resource.second}"
                val artName = "$n.jpg"
                val art = withContext(Dispatchers.IO) { cover(md.artworkUri) }
                s.keepOnly(setOf(name, artName))
                val url = s.publish(name, resource.first, c.renderer.host)
                val artUrl = art?.let { s.publish(artName, it, c.renderer.host) }
                val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: md.durationMs ?: 0L
                val meta = didl(
                    md.title?.toString().orEmpty(), md.artist?.toString().orEmpty(),
                    md.extras?.getString("albumTitle"), artUrl, url, resource.first.mime, duration, resource.first.length,
                )
                commands.withLock {
                    withContext(Dispatchers.IO) {
                        c.setUri(url, meta)
                        c.play()
                    }
                }
                // Перематывать и ставить на паузу многие устройства дают только после начала воспроизведения.
                for (i in 0 until 40) {
                    if (withContext(Dispatchers.IO) { runCatching { c.state() }.getOrNull() } == "PLAYING") break
                    delay(500)
                }
                val from = startAt
                if (from > 3000) withContext(Dispatchers.IO) { runCatching { c.seek(from) } }
                if (!player.playWhenReady) withContext(Dispatchers.IO) { runCatching { c.pause() } }
                loadedId = item.mediaId
                commandAt = SystemClock.uptimeMillis()
                ownChange { player.seekTo(from) }
                _state.update { it.copy(loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (control === c) {
                    disconnect(pause = true)
                    fail("«${c.renderer.name}»: ${e.message ?: "не удалось включить трек"}")
                }
            }
        }
    }

    /** Следит за приёмником: пауза с его пульта, расхождение позиции, пропажа из сети. */
    private fun poll(c: RendererControl) {
        pollJob = scope.launch {
            var failures = 0
            var last = -1L
            var wasPlaying = false
            while (isActive && control === c) {
                delay(1500)
                player.volume = 0f
                if (_state.value.loading) { wasPlaying = false; last = -1; continue }
                val res = withContext(Dispatchers.IO) { runCatching { c.state() to c.position() } }
                val (st, pos) = res.getOrNull() ?: run {
                    if (++failures >= 6) {
                        disconnect(pause = true)
                        fail("«${c.renderer.name}» пропал из сети")
                    }
                    null to -1L
                }
                if (st == null) continue
                failures = 0
                // Только что отправили команду — устройству нужно время, старое состояние не в счёт.
                if (SystemClock.uptimeMillis() - commandAt < 4000 || _state.value.loading) continue
                val duration = player.duration
                when (st) {
                    "PLAYING" -> {
                        wasPlaying = true
                        if (!player.playWhenReady) ownChange { player.play() }
                        else if (player.isPlaying && pos > 0 && pos != last && duration - pos > 3000 &&
                            kotlin.math.abs(player.currentPosition - pos) > 1800
                        ) ownChange { player.seekTo(pos) }
                    }
                    "PAUSED_PLAYBACK" -> if (player.playWhenReady) ownChange { player.pause() }
                    "STOPPED" -> {
                        // Остановили с пульта посреди трека (конец трека плеер переключит сам).
                        if (wasPlaying && player.playWhenReady && duration != C.TIME_UNSET && duration - player.currentPosition > 6000) {
                            stoppedByDevice = true
                            ownChange { player.pause() }
                        }
                        wasPlaying = false
                    }
                }
                last = pos
            }
        }
    }

    // ---------- Откуда брать звук ----------

    private fun cacheDir() = File(app.cacheDir, "dlna")

    private class SourceStream(private val source: DataSource) : InputStream() {
        private val one = ByteArray(1)
        override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else source.read(b, off, len)
        override fun close() = source.close()
    }

    private fun spec(uri: Uri, offset: Long = 0) = DataSpec.Builder().setUri(uri).setPosition(offset).build()

    private fun bytes(factory: DataSource.Factory, url: String): ByteArray {
        val ds = factory.createDataSource()
        ds.open(spec(Uri.parse(url)))
        return SourceStream(ds).use { it.readBytes() }
    }

    /**
     * Тот же источник, что и у плеера: ссылки сервисов, кэш, обход блокировок, скачанные и локальные файлы.
     * HLS (VK, SoundCloud) приёмники не понимают — такой трек сначала собирается в один файл.
     */
    private fun open(item: MediaItem, n: Int): Pair<Resource, String> {
        val uri = checkNotNull(item.localConfiguration?.uri) { "у трека нет ссылки" }
        val factory = app.sourceFactory()
        val probe = factory.createDataSource()
        val head = ByteArray(16)
        var got = 0
        val length: Long
        val realUrl: String
        try {
            length = probe.open(spec(uri))
            while (got < head.size) {
                val r = probe.read(head, got, head.size - got)
                if (r < 0) break
                got += r
            }
            realUrl = probe.uri?.toString() ?: uri.toString()
        } finally {
            probe.close()
        }
        val hls = String(head, 0, got).startsWith("#EXTM3U")
        if (!hls && length > 0) {
            val (mime, ext) = sniffAudio(head)
            return Resource(mime, length) { offset ->
                val ds = factory.createDataSource()
                ds.open(spec(uri, offset))
                SourceStream(ds)
            } to ext
        }
        // Размер неизвестен или это HLS: складываем во временный файл.
        val dir = cacheDir().apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "track$n")
        if (hls) {
            VkHls.assemble({ bytes(factory, it) }, realUrl, String(bytes(factory, uri.toString()), Charsets.UTF_8), file)
        } else {
            val ds = factory.createDataSource()
            ds.open(spec(uri))
            SourceStream(ds).use { input -> file.outputStream().use { input.copyTo(it) } }
        }
        val start = file.inputStream().use { input -> ByteArray(16).also { input.read(it) } }
        val (mime, ext) = sniffAudio(start)
        return Resource(mime, file.length()) { offset ->
            file.inputStream().also { it.channel.position(offset) }
        } to ext
    }

    /** Обложка через телефон: приёмники часто не умеют HTTPS. */
    private fun cover(uri: Uri?): Resource? {
        val u = uri?.toString() ?: return null
        return runCatching {
        val data = if (u.startsWith("http")) {
            app.http.newCall(Request.Builder().url(u).build()).execute().use { r ->
                if (r.isSuccessful) r.body?.bytes() else null
            }
        } else {
            app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: error("нет обложки")
        val mime = if (data.size > 1 && data[0] == 0x89.toByte()) "image/png" else "image/jpeg"
        Resource(mime, data.size.toLong()) { offset -> data.inputStream().also { it.skip(offset) } }
        }.getOrNull()
    }
}
