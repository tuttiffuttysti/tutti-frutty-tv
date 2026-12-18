package com.tuttifrutty.tv

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.view.KeyEvent
import android.widget.ImageView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class Item(val id: String, val type: String, val path: String, val durationSec: Int)

class MainActivity : Activity() {

    private val tag = "TuttiTV"
    private val syncEveryMs = TimeUnit.SECONDS.toMillis(15)
    private val syncing = java.util.concurrent.atomic.AtomicBoolean(false)

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private lateinit var playerView: PlayerView
    private lateinit var imageView: ImageView
    private lateinit var cover: ImageView          // muestra lo anterior y se difumina
    private var showingVideo = false
    private var currentPhoto: Bitmap? = null
    private val fadeMs = 800L
    private lateinit var status: TextView
    private lateinit var errorText: TextView
    private var firstFrame = false
    private var currentName = ""
    private val hideError = Runnable { errorText.visibility = View.GONE }
    private val watchdog = Runnable {
        if (!firstFrame) {
            showError("No se pudo mostrar el video: $currentName")
            next()
        }
    }
    private var player: ExoPlayer? = null

    @Volatile private var playlist: List<Item> = emptyList()
    private var index = -1
    private var currentFile: File? = null
    private var started = false
    private lateinit var chooser: LinearLayout
    private val prefs by lazy { getSharedPreferences("cfg", MODE_PRIVATE) }
    private val screen: String? get() = prefs.getString("screen", null)

    private val mediaDir by lazy { File(filesDir, "media").apply { mkdirs() } }
    private val cacheFile by lazy { File(filesDir, "playlist.json") }

    private val advance = Runnable { next() }
    private val syncLoop = object : Runnable {
        override fun run() {
            // no encolar otra revisión si la anterior sigue descargando
            if (syncing.compareAndSet(false, true)) io.execute { try { sync() } finally { syncing.set(false) } }
            main.postDelayed(this, syncEveryMs)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        playerView = layoutInflater.inflate(R.layout.player, root, false) as PlayerView
        imageView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 28f
            gravity = Gravity.CENTER
            text = "Tutti Frutty TV\nCargando…"
        }
        val mp = FrameLayout.LayoutParams.MATCH_PARENT
        root.addView(playerView, FrameLayout.LayoutParams(mp, mp))
        root.addView(imageView, FrameLayout.LayoutParams(mp, mp))
        cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        root.addView(cover, FrameLayout.LayoutParams(mp, mp))
        root.addView(status, FrameLayout.LayoutParams(mp, mp))
        errorText = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            textSize = 16f
            setPadding(24, 12, 24, 12)
            visibility = View.GONE
        }
        root.addView(errorText, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.START).apply { setMargins(24, 24, 24, 24) })
        chooser = buildChooser()
        root.addView(chooser, FrameLayout.LayoutParams(mp, mp))
        setContentView(root)

        if (BuildConfig.SUPABASE_URL.isBlank()) {
            status.text = "Falta configurar SUPABASE_URL"
            return
        }

        if (screen == null) {
            showChooser()
            return
        }
        begin()
    }

    private fun begin() {
        status.text = "Tutti Frutty TV · Pantalla ${screen}\nCargando…"
        // 1) Lo guardado en la TV, para arrancar aunque no haya internet
        io.execute {
            val cached = loadCachedPlaylist()
            main.post {
                playlist = cached
                if (!started && cached.isNotEmpty()) startPlayback()
            }
        }
        // 2) Buscar cambios ahora y cada 5 minutos
        main.post(syncLoop)
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        player?.play()
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        io.shutdownNow()
        super.onDestroy()
    }

    // ---------------- Elegir pantalla ----------------

    private fun buildChooser() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        visibility = View.GONE
        addView(TextView(context).apply {
            text = "¿Qué pantalla es esta TV?"
            setTextColor(Color.WHITE)
            textSize = 30f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 40)
        })
        listOf("1" to "Pantalla 1 (izquierda)", "2" to "Pantalla 2 (derecha)").forEach { (id, label) ->
            addView(Button(context).apply {
                text = label
                textSize = 24f
                isFocusable = true
                setOnClickListener { chooseScreen(id) }
            }, LinearLayout.LayoutParams(700, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = 20 })
        }
        addView(Button(context).apply {
            textSize = 18f
            isFocusable = true
            fun label() { text = if (debug) "Diagnóstico: encendido" else "Diagnóstico: apagado" }
            label()
            setOnClickListener {
                prefs.edit().putBoolean("debug", !debug).apply()
                if (!debug) errorText.visibility = View.GONE
                label()
            }
        }, LinearLayout.LayoutParams(700, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = 50 })
    }

    private fun showChooser() {
        main.removeCallbacks(advance)
        player?.stop()
        status.visibility = View.GONE
        chooser.visibility = View.VISIBLE
        chooser.getChildAt(if (screen == "2") 2 else 1).requestFocus()
    }

    private fun chooseScreen(id: String) {
        val firstTime = screen == null
        prefs.edit().putString("screen", id).apply()
        cacheFile.delete()
        chooser.visibility = View.GONE
        playlist = emptyList()
        index = -1
        started = false
        status.visibility = View.VISIBLE
        if (firstTime) begin() else {
            status.text = "Tutti Frutty TV · Pantalla $id\nCargando…"
            io.execute { sync() }
        }
    }

    // Mantener presionado OK en el control = cambiar de pantalla
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            event.startTracking()
            if (chooser.visibility != View.VISIBLE) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            showChooser()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }

    // ---------------- Reproducción ----------------

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val p = ExoPlayer.Builder(this).build()
        p.volume = 1f
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) next()
            }

            override fun onRenderedFirstFrame() {
                firstFrame = true
                main.removeCallbacks(watchdog)
                reveal()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(tag, "Error de video", error)
                main.removeCallbacks(watchdog)
                showError("Error de video (${error.errorCodeName}): $currentName")
                main.removeCallbacks(advance)
                main.postDelayed(advance, 1000)
            }
        })
        playerView.player = p
        player = p
        return p
    }

    private fun startPlayback() {
        if (chooser.visibility == View.VISIBLE) return
        started = true
        status.visibility = View.GONE
        next()
    }

    private val debug: Boolean get() = prefs.getBoolean("debug", false)

    private fun showError(msg: String) {
        Log.w(tag, msg)
        if (!debug) return                       // en el local no se muestra nada
        errorText.text = msg
        errorText.visibility = View.VISIBLE
        main.removeCallbacks(hideError)
        main.postDelayed(hideError, 10_000)
    }

    private fun next() {
        main.removeCallbacks(advance)
        main.removeCallbacks(watchdog)
        val list = playlist
        if (list.isEmpty()) {
            player?.stop()
            showingVideo = false
            imageView.visibility = View.GONE
            cover.visibility = View.GONE
            status.visibility = View.VISIBLE
            status.text = "Tutti Frutty TV\nSin contenido todavía"
            started = false
            return
        }

        // Buscar el siguiente archivo que exista en la TV
        var tries = 0
        var item: Item
        var file: File
        do {
            index = (index + 1) % list.size
            item = list[index]
            file = localFile(item)
            tries++
        } while (!file.exists() && tries <= list.size)

        if (!file.exists()) {
            main.postDelayed(advance, 10_000)
            return
        }
        currentFile = file
        currentName = item.path.substringAfter('_')

        // Congelar lo que se ve ahora en la capa "cover"; luego se difumina sobre lo nuevo
        val snap: Bitmap? = if (showingVideo) {
            (playerView.videoSurfaceView as? TextureView)?.bitmap
        } else currentPhoto
        cover.animate().cancel()
        cover.setImageBitmap(snap)
        cover.alpha = 1f
        cover.visibility = if (snap != null) View.VISIBLE else View.GONE

        if (item.type == "video") {
            showingVideo = true
            currentPhoto = null
            imageView.visibility = View.GONE
            imageView.setImageDrawable(null)
            val p = ensurePlayer()
            firstFrame = false
            main.postDelayed(watchdog, 15_000)
            p.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            p.prepare()
            p.play()
        } else {
            val bmp = decodeSampled(file, 1920, 1080)
            if (bmp == null) {
                main.postDelayed(advance, 500)
                return
            }
            imageView.setImageBitmap(bmp)
            imageView.visibility = View.VISIBLE
            player?.stop()
            showingVideo = false
            currentPhoto = bmp
            reveal()
            main.postDelayed(advance, item.durationSec.coerceAtLeast(3) * 1000L)
        }
    }

    private fun reveal() {
        if (cover.visibility != View.VISIBLE) return
        cover.animate().alpha(0f).setDuration(fadeMs).withEndAction {
            cover.visibility = View.GONE
            cover.setImageDrawable(null)
        }.start()
    }

    private fun decodeSampled(file: File, reqW: Int, reqH: Int) = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        // Girar según la orientación guardada por el celular (EXIF)
        val deg = when (ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (bmp == null || deg == 0f) bmp
        else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
    } catch (e: Throwable) {
        Log.e(tag, "No se pudo abrir imagen", e)
        null
    }

    // ---------------- Sincronización con Supabase ----------------

    private fun localFile(item: Item): File {
        val safe = item.path.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(mediaDir, "${item.id}_$safe")
    }

    private fun parse(json: String): List<Item> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o: JSONObject = arr.getJSONObject(i)
            Item(
                id = o.getString("id"),
                type = o.getString("type"),
                path = o.getString("storage_path"),
                durationSec = o.optInt("duration_sec", 10)
            )
        }
    }

    private fun loadCachedPlaylist(): List<Item> = try {
        if (cacheFile.exists()) parse(cacheFile.readText()).filter { localFile(it).exists() } else emptyList()
    } catch (e: Throwable) {
        emptyList()
    }

    private fun sync() {
        val scr = screen ?: return
        try {
            val base = BuildConfig.SUPABASE_URL.trimEnd('/')
            val url = "$base/rest/v1/media_items" +
                    "?select=id,type,storage_path,duration_sec" +
                    "&active=eq.true&screen=in.($scr,ambas)" +
                    "&order=position.asc,created_at.asc"
            val json = httpGetText(url)
            val items = parse(json)

            // Descargar lo que falte
            for ((n, item) in items.withIndex()) {
                val f = localFile(item)
                if (f.exists()) continue
                main.post {
                    if (!started) status.text = "Tutti Frutty TV · Pantalla $scr\nDescargando ${n + 1} de ${items.size}…"
                }
                val encoded = item.path.split("/").joinToString("/") {
                    URLEncoder.encode(it, "UTF-8").replace("+", "%20")
                }
                download("$base/storage/v1/object/public/media/$encoded", f)
            }

            val ready = items.filter { localFile(it).exists() }
            cacheFile.writeText(json)

            // Borrar de la TV lo que ya no está en la lista (menos lo que se está viendo)
            val keep = ready.map { localFile(it).name }.toSet()
            val playing = currentFile?.name
            mediaDir.listFiles()?.forEach {
                if (it.name !in keep && it.name != playing) it.delete()
            }

            main.post {
                val changed = ready != playlist
                playlist = ready
                if (!started && ready.isNotEmpty()) startPlayback()
                else if (ready.isEmpty()) next()
                else if (changed && index >= ready.size) index = -1
            }
        } catch (e: Throwable) {
            Log.w(tag, "Sin conexión o error al sincronizar: ${e.message}")
        }
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 60_000
        c.setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
        return c
    }

    private fun httpGetText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String, dest: File) {
        val tmp = File(dest.parentFile, dest.name + ".part")
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode} en $url")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(dest)) error("No se pudo guardar ${dest.name}")
        } finally {
            c.disconnect()
            tmp.delete()
        }
    }
}
