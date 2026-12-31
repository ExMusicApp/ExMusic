package app.ymusic.m3e.dlna

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/*
 * DLNA / UPnP AV без сторонних библиотек и без Android-зависимостей: поиск приёмников (SSDP),
 * управление ими (SOAP) и маленький HTTP-сервер, с которого приёмник забирает звук с телефона.
 * HTTP к приёмнику идёт через обычный сокет: в приложении открытый (не HTTPS) трафик запрещён,
 * а DLNA-устройства в домашней сети умеют только его.
 */

/** Приёмник в сети: телевизор, ресивер, колонка. */
data class Renderer(
    val id: String,
    val name: String,
    val model: String,
    val host: String,
    val avControl: String,
    val rcControl: String?,
)

private const val AV = "urn:schemas-upnp-org:service:AVTransport:1"
private const val RC = "urn:schemas-upnp-org:service:RenderingControl:1"

object UpnpHttp {
    class Response(val code: Int, val body: String)

    fun request(method: String, url: String, headers: Map<String, String> = emptyMap(), body: String? = null): Response {
        val u = URI(url)
        val port = if (u.port > 0) u.port else 80
        Socket().use { s ->
            s.connect(InetSocketAddress(u.host, port), 4000)
            s.soTimeout = 6000
            val data = body?.toByteArray(Charsets.UTF_8)
            val path = (u.rawPath?.ifEmpty { "/" } ?: "/") + (u.rawQuery?.let { "?$it" } ?: "")
            val head = StringBuilder("$method $path HTTP/1.1\r\nHost: ${u.host}:$port\r\nConnection: close\r\n")
            headers.forEach { (k, v) -> head.append("$k: $v\r\n") }
            if (data != null) head.append("Content-Length: ${data.size}\r\n")
            head.append("\r\n")
            val out = s.getOutputStream()
            out.write(head.toString().toByteArray(Charsets.UTF_8))
            if (data != null) out.write(data)
            out.flush()

            val input = BufferedInputStream(s.getInputStream())
            val status = readLine(input) ?: error("Пустой ответ устройства")
            val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: error("Непонятный ответ устройства")
            var length = -1
            var chunked = false
            while (true) {
                val l = readLine(input)
                if (l.isNullOrEmpty()) break
                val name = l.substringBefore(':').trim().lowercase()
                val value = l.substringAfter(':').trim()
                if (name == "content-length") length = value.toIntOrNull() ?: -1
                if (name == "transfer-encoding" && value.contains("chunked", true)) chunked = true
            }
            val buf = ByteArrayOutputStream()
            if (chunked) {
                while (true) {
                    val size = readLine(input)?.substringBefore(';')?.trim()?.toIntOrNull(16) ?: break
                    if (size == 0) break
                    copy(input, buf, size)
                    readLine(input)
                }
            } else copy(input, buf, if (length >= 0) length else 2_000_000)
            return Response(code, buf.toString("UTF-8"))
        }
    }

    private fun copy(input: InputStream, out: ByteArrayOutputStream, count: Int) {
        var left = count
        val b = ByteArray(8192)
        while (left > 0) {
            val n = input.read(b, 0, minOf(left, b.size))
            if (n < 0) break
            out.write(b, 0, n)
            left -= n
        }
    }

    fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8000) return null
            sb.append(c.toChar())
        }
    }
}

fun xmlEscape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun xmlUnescape(s: String): String =
    s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

/** Содержимое первого тега с этим именем (префикс пространства имён не важен). */
internal fun tag(xml: String, name: String): String? =
    Regex("<(?:[\\w-]+:)?$name(?:\\s[^>]*)?>(.*?)</(?:[\\w-]+:)?$name>", RegexOption.DOT_MATCHES_ALL)
        .find(xml)?.groupValues?.get(1)?.trim()?.let(::xmlUnescape)

object Ssdp {
    /** Адреса телефона в локальной сети (Wi-Fi, точка доступа, Ethernet); VPN и мобильная сеть не подходят. */
    private fun localAddresses(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .filterNot { n -> listOf("tun", "ppp", "rmnet", "ccmni", "dummy").any { n.name.startsWith(it) } }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
    }.getOrDefault(emptyList())

    /** Ищет приёмники около [timeoutMs] мс; каждый найденный сразу отдаётся в [onFound]. Вызывать в фоне. */
    fun discover(timeoutMs: Int = 4000, onFound: (Renderer) -> Unit) {
        val group = InetAddress.getByName("239.255.255.250")
        val targets = listOf("urn:schemas-upnp-org:device:MediaRenderer:1", AV)
        val sockets = localAddresses().mapNotNull { a ->
            runCatching { DatagramSocket(InetSocketAddress(a, 0)).also { it.soTimeout = 150 } }.getOrNull()
        }
        val pool = Executors.newFixedThreadPool(4)
        val seen = HashSet<String>()
        try {
            fun search() = sockets.forEach { s ->
                targets.forEach { st ->
                    val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n".toByteArray()
                    runCatching { s.send(DatagramPacket(msg, msg.size, group, 1900)) }
                }
            }
            search()
            val start = System.currentTimeMillis()
            var repeated = false
            val buf = ByteArray(4096)
            while (System.currentTimeMillis() - start < timeoutMs && sockets.isNotEmpty()) {
                // UDP теряется: через секунду спрашиваем ещё раз.
                if (!repeated && System.currentTimeMillis() - start > 1000) { repeated = true; search() }
                for (s in sockets) {
                    val p = DatagramPacket(buf, buf.size)
                    if (runCatching { s.receive(p) }.isFailure) continue
                    val location = String(p.data, 0, p.length).lineSequence()
                        .firstOrNull { it.startsWith("location:", true) }?.substringAfter(':')?.trim() ?: continue
                    if (seen.add(location)) pool.execute {
                        runCatching { describe(location) }.getOrNull()?.let(onFound)
                    }
                }
            }
        } finally {
            sockets.forEach { it.close() }
            pool.shutdown()
            runCatching { pool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS) }
        }
    }

    /** Читает описание устройства; null — если им нельзя управлять воспроизведением. */
    fun describe(location: String): Renderer? {
        val r = UpnpHttp.request("GET", location)
        if (r.code != 200) return null
        return parse(location, r.body)
    }

    fun parse(location: String, xml: String): Renderer? {
        val base = URI(tag(xml, "URLBase")?.takeIf { it.isNotBlank() } ?: location)
        var av: String? = null
        var rc: String? = null
        Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { m ->
            val s = m.groupValues[1]
            val type = tag(s, "serviceType").orEmpty()
            val ctl = tag(s, "controlURL")?.let { c ->
                runCatching { base.resolve(if (c.startsWith("/") || c.startsWith("http")) c else "/$c").toString() }.getOrNull()
            } ?: return@forEach
            if (type.contains(":AVTransport:")) av = ctl
            if (type.contains(":RenderingControl:")) rc = ctl
        }
        val control = av ?: return null
        val host = URI(location).host ?: return null
        return Renderer(
            id = tag(xml, "UDN") ?: location,
            name = tag(xml, "friendlyName") ?: host,
            model = listOfNotNull(tag(xml, "manufacturer"), tag(xml, "modelName")).joinToString(" "),
            host = host,
            avControl = control,
            rcControl = rc,
        )
    }
}

/** Команды приёмнику. Все вызовы блокирующие — только из фона. */
class RendererControl(val renderer: Renderer) {
    private fun soap(url: String, service: String, action: String, args: String): String {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$action xmlns:u=\"$service\"><InstanceID>0</InstanceID>$args</u:$action></s:Body></s:Envelope>"
        val r = UpnpHttp.request(
            "POST", url,
            mapOf("Content-Type" to "text/xml; charset=\"utf-8\"", "SOAPACTION" to "\"$service#$action\""),
            body,
        )
        if (r.code != 200) {
            error("Устройство отклонило $action: ${tag(r.body, "errorDescription") ?: "HTTP ${r.code}"} ${tag(r.body, "errorCode").orEmpty()}".trim())
        }
        return r.body
    }

    private fun av(action: String, args: String = "") = soap(renderer.avControl, AV, action, args)

    fun setUri(uri: String, metadata: String) {
        av("SetAVTransportURI", "<CurrentURI>${xmlEscape(uri)}</CurrentURI><CurrentURIMetaData>${xmlEscape(metadata)}</CurrentURIMetaData>")
    }

    fun play() { av("Play", "<Speed>1</Speed>") }
    fun pause() { av("Pause") }
    fun stop() { av("Stop") }
    fun seek(ms: Long) { av("Seek", "<Unit>REL_TIME</Unit><Target>${formatTime(ms)}</Target>") }

    /** PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING, NO_MEDIA_PRESENT. */
    fun state(): String = tag(av("GetTransportInfo"), "CurrentTransportState").orEmpty()

    /** Позиция в мс или -1, если устройство её не сообщает. */
    fun position(): Long = parseTime(tag(av("GetPositionInfo"), "RelTime"))

    fun volume(): Int? = renderer.rcControl?.let {
        tag(soap(it, RC, "GetVolume", "<Channel>Master</Channel>"), "CurrentVolume")?.toIntOrNull()
    }

    fun setVolume(v: Int) {
        val url = renderer.rcControl ?: return
        soap(url, RC, "SetVolume", "<Channel>Master</Channel><DesiredVolume>${v.coerceIn(0, 100)}</DesiredVolume>")
    }
}

fun formatTime(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return "%d:%02d:%02d".format(java.util.Locale.US, s / 3600, s / 60 % 60, s % 60)
}

fun parseTime(t: String?): Long {
    val p = t?.substringBefore('.')?.split(':') ?: return -1
    if (p.size != 3) return -1
    val n = p.map { it.toLongOrNull() ?: return -1 }
    return (n[0] * 3600 + n[1] * 60 + n[2]) * 1000
}

private const val DLNA_FEATURES = "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

/** Описание трека (DIDL-Lite): название, исполнитель и обложка на экране приёмника. */
fun didl(title: String, artist: String, album: String?, art: String?, url: String, mime: String, durationMs: Long, size: Long): String =
    "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
        "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"0\" parentID=\"-1\" restricted=\"1\">" +
        "<dc:title>${xmlEscape(title)}</dc:title><dc:creator>${xmlEscape(artist)}</dc:creator>" +
        "<upnp:artist>${xmlEscape(artist)}</upnp:artist>" +
        (album?.let { "<upnp:album>${xmlEscape(it)}</upnp:album>" } ?: "") +
        (art?.let { "<upnp:albumArtURI>${xmlEscape(it)}</upnp:albumArtURI>" } ?: "") +
        "<upnp:class>object.item.audioItem.musicTrack</upnp:class>" +
        "<res protocolInfo=\"http-get:*:$mime:$DLNA_FEATURES\"" +
        (if (durationMs > 0) " duration=\"${formatTime(durationMs)}\"" else "") +
        (if (size > 0) " size=\"$size\"" else "") +
        ">${xmlEscape(url)}</res></item></DIDL-Lite>"

/** Тип звука по первым байтам: (MIME, расширение). */
fun sniffAudio(b: ByteArray): Pair<String, String> {
    fun at(i: Int, s: String) = b.size >= i + s.length && s.indices.all { b[i + it] == s[it].code.toByte() }
    val b0 = b.getOrNull(0)?.toInt()?.and(0xFF) ?: 0
    val b1 = b.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
    return when {
        at(4, "ftyp") -> "audio/mp4" to "m4a"
        at(0, "fLaC") -> "audio/flac" to "flac"
        at(0, "OggS") -> "audio/ogg" to "ogg"
        at(0, "RIFF") -> "audio/wav" to "wav"
        b0 == 0xFF && (b1 and 0xF6) == 0xF0 -> "audio/aac" to "aac"
        else -> "audio/mpeg" to "mp3"
    }
}

/** Что отдаёт сервер: тип, полный размер (-1 — неизвестен) и поток с нужного байта. */
class Resource(val mime: String, val length: Long, val open: (offset: Long) -> InputStream)

/** HTTP-сервер для приёмника. Имена файлов содержат случайный ключ: посторонний в той же сети их не угадает. */
class MediaServer {
    private var socket: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    private val files = ConcurrentHashMap<String, Resource>()
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val key = java.util.UUID.randomUUID().toString().replace("-", "")

    fun start() {
        val s = ServerSocket(0)
        socket = s
        pool.execute {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                clients.add(c)
                pool.execute {
                    runCatching { c.use(::serve) }
                    clients.remove(c)
                }
            }
        }
    }

    /** Выкладывает файл и возвращает ссылку, по которой его увидит приёмник [toHost]. */
    fun publish(name: String, resource: Resource, toHost: String): String {
        files[name] = resource
        // Адрес телефона именно в той сети, где стоит приёмник.
        // При VPN маршрут по умолчанию даёт адрес туннеля, до которого приёмник не достучится,
        // поэтому сначала ищем свой адрес в подсети приёмника.
        val target = InetAddress.getByName(toHost)
        val mine = lanAddressFor(target)
            ?: DatagramSocket().use { it.connect(target, 1900); it.localAddress.hostAddress }
        return "http://$mine:${checkNotNull(socket).localPort}/$key/$name"
    }

    private fun lanAddressFor(target: InetAddress): String? = runCatching {
        val t = target.address
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun") && !it.name.startsWith("ppp") }
            .flatMap { it.interfaceAddresses }
            .firstOrNull { ia ->
                val a = ia.address as? Inet4Address ?: return@firstOrNull false
                val bits = ia.networkPrefixLength.toInt()
                bits in 1..32 && (0 until bits).all { i ->
                    val mask = 0x80 shr (i % 8)
                    (a.address[i / 8].toInt() and mask) == (t[i / 8].toInt() and mask)
                }
            }?.address?.hostAddress
    }.getOrNull()

    fun keepOnly(names: Set<String>) { files.keys.retainAll(names) }

    fun stop() {
        runCatching { socket?.close() }
        clients.forEach { runCatching { it.close() } }
        files.clear()
        pool.shutdown()
    }

    private fun serve(c: Socket) {
        c.soTimeout = 15000
        val input = BufferedInputStream(c.getInputStream())
        val request = UpnpHttp.readLine(input)?.split(' ') ?: return
        var range: String? = null
        while (true) {
            val l = UpnpHttp.readLine(input)
            if (l.isNullOrEmpty()) break
            if (l.startsWith("range:", true)) range = l.substringAfter(':').trim()
        }
        val out = c.getOutputStream()
        fun head(status: String, extra: String) =
            out.write("HTTP/1.1 $status\r\nConnection: close\r\n$extra\r\n".toByteArray())

        val method = request.getOrNull(0)
        val path = request.getOrNull(1).orEmpty()
        val res = if (path.startsWith("/$key/")) files[path.removePrefix("/$key/")] else null
        if (res == null) return head("404 Not Found", "Content-Length: 0\r\n")
        if (method != "GET" && method != "HEAD") return head("405 Method Not Allowed", "Content-Length: 0\r\n")

        val m = range?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val from = if (res.length > 0) m?.groupValues?.get(1)?.toLongOrNull() ?: 0L else 0L
        if (res.length > 0 && from >= res.length) {
            return head("416 Range Not Satisfiable", "Content-Range: bytes */${res.length}\r\nContent-Length: 0\r\n")
        }
        val to = if (res.length > 0) minOf(m?.groupValues?.get(2)?.toLongOrNull() ?: (res.length - 1), res.length - 1) else -1L
        val common = "Content-Type: ${res.mime}\r\ntransferMode.dlna.org: Streaming\r\ncontentFeatures.dlna.org: $DLNA_FEATURES\r\n"
        val size = when {
            res.length <= 0 -> ""
            m != null -> "Accept-Ranges: bytes\r\nContent-Length: ${to - from + 1}\r\nContent-Range: bytes $from-$to/${res.length}\r\n"
            else -> "Accept-Ranges: bytes\r\nContent-Length: ${res.length}\r\n"
        }
        head(if (m != null && res.length > 0) "206 Partial Content" else "200 OK", common + size)
        if (method == "HEAD") return
        res.open(from).use { src ->
            var left = if (to >= 0) to - from + 1 else Long.MAX_VALUE
            val b = ByteArray(64 * 1024)
            while (left > 0) {
                val n = src.read(b, 0, minOf(left, b.size.toLong()).toInt())
                if (n < 0) break
                out.write(b, 0, n)
                left -= n
            }
        }
        out.flush()
    }
}
