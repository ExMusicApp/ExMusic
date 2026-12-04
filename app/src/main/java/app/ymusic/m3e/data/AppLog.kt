package app.ymusic.m3e.data

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.os.Process
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Журнал клиента для режима разработчика (Настройки → Для разработчиков).
 *
 * Два файла во внутренней папке `files/logs/`:
 *  - `current.log`  — журнал текущего запуска (пишется сразу, строка за строкой);
 *  - `previous.log` — полный журнал прошлого запуска (при старте `current.log` переименовывается в него).
 *
 * В журнал попадают: события запуска и закрытия (жизненный цикл Activity), собственные записи через [d]/[i]/[w]/[e],
 * необработанные исключения (с трассировкой) и всё, что процесс приложения пишет в logcat.
 */
object AppLog {
    private const val MAX_BYTES = 1_500_000L

    private val lock = Any()
    private lateinit var dir: File
    private lateinit var current: File
    private lateinit var previous: File
    private var writer: Writer? = null
    private var written = 0L
    private var inited = false
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    /** Вызывать из [Application.onCreate] как можно раньше. */
    fun init(app: Application) {
        synchronized(lock) {
            if (inited) return
            inited = true
            dir = File(app.filesDir, "logs").apply { mkdirs() }
            current = File(dir, "current.log")
            previous = File(dir, "previous.log")
            // Прошлый запуск закончился аварией: в этом случае `current.log` — журнал аварии.
            val crashFlag = File(dir, "crash.flag")
            val crashed = crashFlag.exists() && current.exists() && current.length() > 0
            // Журнал прошлого запуска сохраняем целиком.
            runCatching {
                if (current.exists() && current.length() > 0) {
                    previous.delete()
                    if (!current.renameTo(previous)) {
                        current.copyTo(previous, overwrite = true)
                        current.delete()
                    }
                }
            }
            if (crashed) runCatching {
                // Отдельная копия, которую не затрёт следующий запуск, и отметка «предложить отправить».
                previous.copyTo(File(dir, "crash.log"), overwrite = true)
                File(dir, "crash.pending").writeText(crashFlag.readText())
            }
            crashFlag.delete()
            openWriter(append = false)
        }
        header(app)
        installCrashHandler()
        registerLifecycle(app)
        logPreviousExits(app)
        startMemoryProbe()
        startLogcat()
    }

    /**
     * Раз в минуту пишет в журнал расход памяти (тег `Mem`): куча Java, нативная куча и RSS процесса. Если приложение убивает система
     * за память, по этим строкам видно, растёт ли она при долгом прослушивании и что именно (Java, нативная часть или графика).
     */
    private fun startMemoryProbe() {
        thread(name = "AppLog-mem", isDaemon = true) {
            try {
                while (true) {
                    runCatching {
                        val rt = Runtime.getRuntime()
                        val heap = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
                        val native = android.os.Debug.getNativeHeapAllocatedSize() / 1_048_576
                        val st = File("/proc/self/status").readLines()
                        fun kb(name: String) = st.firstOrNull { it.startsWith(name) }?.filter { it.isDigit() }?.toLongOrNull()?.div(1024)
                        i("Mem", "heap=$heap МБ, native=$native МБ, rss=${kb("VmRSS")} МБ, anon=${kb("RssAnon")} МБ, файлы=${kb("RssFile")} МБ")
                    }
                    Thread.sleep(60_000)
                }
            } catch (_: InterruptedException) {
            }
        }
    }

    /**
     * Почему закончились прошлые запуски процесса (Android 11+). Аварии без исключения Java — убийство процесса системой за память
     * (Android 17 так делает с приложениями, которые «раздулись»), падение в нативном коде, зависание (ANR) — в обычный журнал не попадают,
     * зато система помнит их причину. Пишем её в начало журнала: так видно, что именно случилось при прошлом запуске.
     */
    private fun logPreviousExits(app: Application) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        thread(name = "AppLog-exits", isDaemon = true) {
            runCatching {
                val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val list = am.getHistoricalProcessExitReasons(app.packageName, 0, 6)
                for (e in list) {
                    val reason = when (e.reason) {
                        android.app.ApplicationExitInfo.REASON_ANR -> "ANR (приложение зависло)"
                        android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH (исключение Java)"
                        android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE (падение нативного кода)"
                        android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (системе не хватило памяти)"
                        android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE (слишком много ресурсов)"
                        android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
                        android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (убит сигналом)"
                        android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED (закрыт пользователем)"
                        android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
                        android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
                        android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
                        android.app.ApplicationExitInfo.REASON_FREEZER -> "FREEZER (заморожен системой)"
                        android.app.ApplicationExitInfo.REASON_OTHER -> "OTHER"
                        else -> "код ${e.reason}"
                    }
                    val at = synchronized(fmt) { fmt.format(Date(e.timestamp)) }
                    i(
                        "ExitInfo",
                        "прошлый запуск (pid ${e.pid}) закончился $at: $reason; статус=${e.status}; важность=${e.importance}; " +
                            "память pss=${e.pss / 1024} МБ, rss=${e.rss / 1024} МБ; описание=${e.description ?: "-"}",
                    )
                }
            }.onFailure { w("ExitInfo", "не удалось прочитать причины закрытия: ${it.message}") }
        }
    }

    private fun header(app: Application) {
        val ver = runCatching {
            val pi = app.packageManager.getPackageInfo(app.packageName, 0)
            pi.versionName
        }.getOrNull() ?: "?"
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
        raw("==================== ЗАПУСК ПРИЛОЖЕНИЯ ====================")
        raw("Время: $stamp")
        raw("Версия: $ver · пакет ${app.packageName}")
        raw("Устройство: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        raw("PID: ${Process.myPid()}")
        raw("============================================================")
        i("App", "Процесс запущен (Application.onCreate)")
    }

    private fun openWriter(append: Boolean) {
        runCatching { writer?.close() }
        writer = runCatching {
            OutputStreamWriter(FileOutputStream(current, append), Charsets.UTF_8) as Writer
        }.getOrNull()
        written = if (append) current.length() else 0L
    }

    private fun raw(line: String) {
        synchronized(lock) {
            if (!inited) return
            runCatching {
                if (written > MAX_BYTES) trimLocked()
                val w = writer ?: return
                val s = line + "\n"
                w.write(s)
                w.flush()
                written += s.length
            }
        }
    }

    /** Файл слишком большой: оставляем вторую половину (самые свежие строки). */
    private fun trimLocked() {
        runCatching {
            writer?.close()
            val text = current.readText()
            val tail = text.substring(text.length / 2).substringAfter('\n')
            current.writeText("--- начало журнала обрезано (слишком большой) ---\n$tail")
            openWriter(append = true)
        }
    }

    private fun log(level: Char, tag: String, msg: String, t: Throwable? = null) {
        val sb = StringBuilder()
        sb.append(synchronized(fmt) { fmt.format(Date()) }).append(" [APP] ").append(level).append('/').append(tag)
            .append(": ").append(msg)
        if (t != null) sb.append('\n').append(android.util.Log.getStackTraceString(t).trimEnd())
        raw(sb.toString())
    }

    fun d(tag: String, msg: String) = log('D', tag, msg)
    fun i(tag: String, msg: String) = log('I', tag, msg)
    fun w(tag: String, msg: String, t: Throwable? = null) = log('W', tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = log('E', tag, msg, t)

    // ---------- Чтение ----------

    /** Файл журнала текущего запуска. */
    fun currentFile(): File? = if (inited) current else null

    /** Файл журнала прошлого запуска (null, если прошлого запуска ещё не было). */
    fun previousFile(): File? = if (inited && previous.exists() && previous.length() > 0) previous else null

    /** Журнал аварии, о которой ещё не предлагали сообщить (после аварийного закрытия прошлого запуска), иначе null. */
    fun pendingCrashReport(): File? {
        if (!inited) return null
        val f = File(dir, "crash.log")
        return if (File(dir, "crash.pending").exists() && f.exists() && f.length() > 0) f else null
    }

    /** Больше не предлагать отправить этот журнал (сам файл остаётся, пока его не заменит следующая авария). */
    fun markCrashHandled() {
        if (inited) runCatching { File(dir, "crash.pending").delete() }
    }

    /** Весь текст журнала (при [maxChars] > 0 — только последние [maxChars] символов). */
    fun read(file: File?, maxChars: Int = 0): String {
        if (file == null) return ""
        return synchronized(lock) {
            runCatching {
                val text = file.readText()
                if (maxChars > 0 && text.length > maxChars) text.substring(text.length - maxChars) else text
            }.getOrDefault("")
        }
    }

    // ---------- Источники записей ----------

    private fun installCrashHandler() {
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, ex ->
            runCatching { e("CRASH", "Необработанное исключение в потоке ${th.name}", ex) }
            runCatching { raw("==================== АВАРИЙНОЕ ЗАКРЫТИЕ ====================") }
            runCatching { File(dir, "crash.flag").writeText(synchronized(fmt) { fmt.format(Date()) }) }
            old?.uncaughtException(th, ex)
        }
    }

    private fun registerLifecycle(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private fun n(a: Activity) = a.javaClass.simpleName
            override fun onActivityCreated(a: Activity, s: Bundle?) =
                i("Lifecycle", "ОТКРЫТИЕ ${n(a)}: onCreate (${if (s == null) "чистый запуск" else "восстановление состояния"})")
            override fun onActivityStarted(a: Activity) = i("Lifecycle", "${n(a)}: onStart")
            override fun onActivityResumed(a: Activity) = i("Lifecycle", "${n(a)}: onResume — на экране")
            override fun onActivityPaused(a: Activity) = i("Lifecycle", "${n(a)}: onPause")
            override fun onActivityStopped(a: Activity) = i("Lifecycle", "${n(a)}: onStop — свёрнуто/закрыто")
            override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(a: Activity) = i(
                "Lifecycle",
                "ЗАКРЫТИЕ ${n(a)}: onDestroy (finishing=${a.isFinishing}, смена конфигурации=${a.isChangingConfigurations})",
            )
        })
        app.registerComponentCallbacks(object : android.content.ComponentCallbacks2 {
            override fun onConfigurationChanged(c: android.content.res.Configuration) {}
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = w("System", "onLowMemory")
            override fun onTrimMemory(level: Int) = d("System", "onTrimMemory level=$level")
        })
    }

    private val noiseTags = listOf("VSPA", "ReflectedParamUpdater", "InsetsController", "ImeTracker", "WindowOnBackDispatcher")

    private fun isNoise(line: String): Boolean = noiseTags.any { line.contains(" $it ") || line.contains(" $it:") }

    /** Всё, что процесс пишет в logcat (на своём PID видно без особых прав), дописываем в тот же файл. */
    private fun startLogcat() {
        thread(name = "AppLog-logcat", isDaemon = true) {
            var p: java.lang.Process? = null
            try {
                p = Runtime.getRuntime().exec(arrayOf("logcat", "-v", "threadtime", "--pid=${Process.myPid()}"))
                // Шумные системные теги (тысячи строк в секунду на некоторых прошивках) вытесняли из журнала всё полезное.
                p.inputStream.bufferedReader().useLines { lines -> lines.forEach { if (!isNoise(it)) raw(it) } }
            } catch (t: Throwable) {
                w("AppLog", "logcat недоступен: ${t.message}")
            } finally {
                runCatching { p?.destroy() }
            }
        }
    }
}
