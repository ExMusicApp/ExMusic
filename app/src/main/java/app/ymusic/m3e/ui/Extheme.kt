package app.ymusic.m3e.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64

/** A portable user theme button. Action names are interpreted by the host UI. */
data class ExthemeButton(val title: String, val icon: String = "star", val action: String = "open_settings") {
    companion object {
        fun encodeList(items: List<ExthemeButton>): String = JSONArray().apply {
            items.forEach { put(JSONObject().put("title", it.title).put("icon", it.icon).put("action", it.action)) }
        }.toString()
        fun decodeList(raw: String?): List<ExthemeButton> = runCatching {
            val a = JSONArray(raw ?: "[]")
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { ExthemeButton(it.optString("title"), it.optString("icon", "star"), it.optString("action", "open_settings")) } }
                .filter { it.title.isNotBlank() }.take(24)
        }.getOrDefault(emptyList())
    }
}

object ExthemeCodec {
    private const val VERSION = 1
    private const val MAX_BACKGROUND = 20 * 1024 * 1024

    private const val MAX_FONT = 15 * 1024 * 1024

    fun export(context: Context, embed: Boolean = true): String {
        val o = JSONObject()
            .put("format", "extheme")
            .put("version", VERSION)
            .put("hasBackground", ThemeSettings.backgroundPath != null)
            .put("style", StyleSettings.style.name)
            .put("mode", ThemeSettings.mode.name)
            .put("accent", ThemeSettings.accent ?: JSONObject.NULL)
            .put("uiScale", ThemeSettings.uiScale)
            .put("animSpeed", ThemeSettings.animSpeed)
            .put("amoled", ThemeSettings.amoled)
            .put("dockIsland", ThemeSettings.dockIsland)
            .put("dockBlur", ThemeSettings.dockBlur)
            .put("dockAutoHide", ThemeSettings.dockAutoHide)
            .put("glowPlayer", ThemeSettings.glowPlayer)
            .put("glowWave", ThemeSettings.glowWave)
            .put("glowPlaylists", ThemeSettings.glowPlaylists)
            .put("iconShape", ThemeSettings.iconShape.name)
            .put("avatarShape", ThemeSettings.avatarShape.name)
            .put("fontMode", ThemeSettings.fontMode.name)
            .put("seekStyle", ThemeSettings.seekStyle.name)
            .put("motionBlur", ThemeSettings.motionBlur)
            .put("motionBlurStrength", ThemeSettings.motionBlurStrength)
            .put("buttons", JSONArray(ExthemeButton.encodeList(ThemeSettings.customButtons)))
        ThemeStyle.export(o)
        val slots = JSONObject()
        ThemeSettings.slotColors.forEach { (k, v) -> slots.put(k.key, v) }
        o.put("slots", slots)
        ThemeSettings.backgroundPath?.takeIf { embed }?.let { path ->
            val f = File(path)
            if (f.isFile) {
                require(f.length() <= MAX_BACKGROUND) { "Фоновое фото больше 20 МБ" }
                o.put("backgroundName", f.name)
                o.put("backgroundBase64", Base64.getEncoder().encodeToString(f.readBytes()))
            }
        }
        val font = File(context.filesDir, "custom_font.ttf")
        if (embed && ThemeSettings.fontMode == FontMode.File && font.isFile) {
            require(font.length() <= MAX_FONT) { "Шрифт слишком большой" }
            o.put("fontName", ThemeSettings.customFontName ?: font.name)
            o.put("fontBase64", Base64.getEncoder().encodeToString(font.readBytes()))
        }
        return o.toString(2)
    }

    /** Сначала проверяет весь файл, потом применяет; при любой ошибке возвращает прежнее оформление. */
    fun import(context: Context, text: String): Result<Unit> = runCatching {
        val o = validate(text)
        val before = JSONObject(export(context, embed = false))
        val oldPhoto = ThemeSettings.backgroundPath
        try {
            apply(context, o)
        } catch (e: Throwable) {
            val failed = ThemeSettings.backgroundPath
            apply(context, before)
            ThemeSettings.applyBackgroundPath(oldPhoto)
            if (failed != oldPhoto) failed?.let { File(it).delete() }
            throw e
        }
        if (ThemeSettings.backgroundPath != oldPhoto) oldPhoto?.let { File(it).delete() }
    }

    /** Оформление по умолчанию: те же значения, что у только что установленного приложения. */
    fun reset(context: Context) = import(context, JSONObject(
        """{"format":"extheme","version":1,"style":"Material","mode":"System","accent":null,"uiScale":1,"animSpeed":1,
        "amoled":false,"dockIsland":true,"dockBlur":false,"dockAutoHide":false,"glowPlayer":true,"glowWave":true,"glowPlaylists":true,
        "iconShape":"Default","avatarShape":"Cookie12","fontMode":"GoogleSans","seekStyle":"Wavy","motionBlur":true,"motionBlurStrength":0.5,
        "buttons":[],"slots":{},"hasBackground":false,"dockCorner":32,"dockSide":0,"dockBottom":10,"dockAlign":0}""",
    ).toString())

    private fun validate(text: String): JSONObject {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: error("Файл повреждён или это не тема .extheme")
        require(o.opt("format") == "extheme") { "Это не файл темы .extheme" }
        val version = if (o.has("version")) o.opt("version") as? Int else 1
        require(version != null && version >= 1) { "Неверный номер версии темы" }
        require(version <= VERSION) { "Тема создана в более новой версии приложения" }
        fun check(keys: String, ok: (Any) -> Boolean) = keys.split(' ').forEach { k ->
            if (o.has(k)) require(ok(o.get(k))) { "Неверное значение поля «$k»" }
        }
        val number: (Any) -> Boolean = { it is Number && it.toDouble().isFinite() }
        check("style mode fontMode seekStyle iconShape avatarShape fontName fontBase64 backgroundBase64") { it is String }
        check("amoled dockIsland dockBlur dockAutoHide glowPlayer glowWave glowPlaylists motionBlur hasBackground") { it is Boolean }
        check("uiScale animSpeed motionBlurStrength surfaceAlpha gradient buttonScale screenPadding dockOpacity photoAlpha photoDim photoBlur photoX photoY", number)
        check("color_text color_icon color_dock dockCorner dockSide dockBottom dockAlign", number)
        check("accent") { it == JSONObject.NULL || number(it) }
        check("slots") { s -> s is JSONObject && s.keys().asSequence().all { number(s.get(it)) } }
        check("buttons") { b -> b is JSONArray && (0 until b.length()).all { b.optJSONObject(it)?.opt("title") is String } }
        val photo = o.optString("backgroundBase64")
        if (photo.isNotBlank()) {
            require(photo.length <= MAX_BACKGROUND * 4L / 3 + 4) { "Фоновое фото больше 20 МБ" }
            val bytes = runCatching { Base64.getDecoder().decode(photo) }.getOrNull() ?: error("Фоновое фото повреждено")
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth > 0) { "Фоновое фото повреждено" }
        }
        return o
    }

    private fun apply(context: Context, o: JSONObject) {
        o.optString("style").takeIf { it.isNotBlank() }?.let { StyleSettings.update(AppStyle.entries.firstOrNull { s -> s.name == it } ?: AppStyle.Material) }
        o.optString("mode").takeIf { it.isNotBlank() }?.let { ThemeSettings.updateMode(ThemeMode.entries.firstOrNull { m -> m.name == it } ?: ThemeMode.System) }
        if (o.has("accent")) ThemeSettings.updateAccent(if (o.isNull("accent")) null else o.optInt("accent"))
        if (o.has("uiScale")) ThemeSettings.updateUiScale(o.optDouble("uiScale", 1.0).toFloat())
        if (o.has("animSpeed")) ThemeSettings.updateAnimSpeed(o.optDouble("animSpeed", 1.0).toFloat())
        o.optString("fontMode").takeIf { it.isNotBlank() }?.let { ThemeSettings.updateFontMode(FontMode.entries.firstOrNull { f -> f.name == it } ?: FontMode.GoogleSans) }
        o.optString("seekStyle").takeIf { it.isNotBlank() }?.let { ThemeSettings.updateSeekStyle(SeekBarStyle.entries.firstOrNull { st -> st.name == it } ?: SeekBarStyle.Wavy) }
        if (o.has("motionBlur")) ThemeSettings.updateMotionBlur(o.optBoolean("motionBlur"))
        if (o.has("motionBlurStrength")) ThemeSettings.updateMotionBlurStrength(o.optDouble("motionBlurStrength", 0.5).toFloat())
        if (o.has("amoled")) ThemeSettings.updateAmoled(o.optBoolean("amoled"))
        if (o.has("dockIsland")) ThemeSettings.updateDockIsland(o.optBoolean("dockIsland"))
        if (o.has("dockBlur")) ThemeSettings.updateDockBlur(o.optBoolean("dockBlur"))
        if (o.has("dockAutoHide")) ThemeSettings.updateDockAutoHide(o.optBoolean("dockAutoHide"))
        if (o.has("glowPlayer")) ThemeSettings.updateGlowPlayer(o.optBoolean("glowPlayer"))
        if (o.has("glowWave")) ThemeSettings.updateGlowWave(o.optBoolean("glowWave"))
        if (o.has("glowPlaylists")) ThemeSettings.updateGlowPlaylists(o.optBoolean("glowPlaylists"))
        o.optString("iconShape").takeIf { it.isNotBlank() }?.let { ThemeSettings.updateIconShape(IconShape.entries.firstOrNull { s -> s.name == it } ?: IconShape.Default) }
        o.optString("avatarShape").takeIf { it.isNotBlank() }?.let { ThemeSettings.updateAvatarShape(AvatarShape.entries.firstOrNull { s -> s.name == it } ?: AvatarShape.Cookie12) }
        ThemeStyle.import(o)
        val slots = o.optJSONObject("slots")
        if (slots != null) ThemeSettings.resetSlots()
        if (slots != null) AccentSlot.entries.forEach { slot -> if (slots.has(slot.key)) ThemeSettings.updateSlot(slot, slots.optInt(slot.key)) }
        if (o.has("buttons")) ThemeSettings.applyCustomButtons(ExthemeButton.decodeList(o.optJSONArray("buttons")?.toString()))
        val b64 = o.optString("backgroundBase64", "")
        if (b64.isNotBlank()) {
            val bytes = Base64.getDecoder().decode(b64)
            require(bytes.size <= MAX_BACKGROUND)
            val f = File(context.filesDir, "extheme_background_${System.nanoTime()}")
            f.writeBytes(bytes)
            ThemeSettings.applyBackgroundPath(f.absolutePath)
        } else if (o.has("hasBackground") && !o.getBoolean("hasBackground")) ThemeSettings.applyBackgroundPath(null)
        val font64 = o.optString("fontBase64", "")
        if (font64.isNotBlank()) {
            require(font64.length <= MAX_FONT * 4 / 3 + 4)
            // Имя из файла темы чужое: убираем разделители пути.
            val name = o.optString("fontName").replace(Regex("[/\\\\]"), "_").takeLast(80).trim('.').ifBlank { "theme-font.ttf" }
            val tmp = File(context.cacheDir, name)
            try {
                tmp.writeBytes(Base64.getDecoder().decode(font64))
                require(ThemeSettings.importFont(Uri.fromFile(tmp))) { "Шрифт внутри темы повреждён" }
                ThemeSettings.updateFontMode(FontMode.File)
            } finally { tmp.delete() }
        }
    }
}
