
package com.andaluciatv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.util.Xml
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

data class SavedPlaylist(val name: String, val url: String)
data class DeviceSyncResult(val name: String, val url: String, val epg: String, val deviceId: String = "", val deviceKey: String = "", val pairingPending: Boolean = false, val playlists: List<SavedPlaylist> = emptyList(), val playlistType: String = "m3u", val xtreamServer: String = "", val xtreamUsername: String = "", val xtreamPassword: String = "")

data class TVChannel(
    val name: String,
    val address: String,
    val category: String = "TV EN DIRECTO",
    val logo: String = "",
    val group: String = "",
    val epgId: String = ""
)

data class EpgProgram(
    val title: String,
    val description: String,
    val start: Long,
    val stop: Long
)

data class EpgSchedule(
    val current: EpgProgram?,
    val next: EpgProgram?
)

private fun favoriteListKey(name: String, url: String): String {
    val identity = normalizeChannelName(name).ifBlank { url.trim() }
    return "favorites_list_" + identity.hashCode()
}

private fun favoriteChannelKey(channel: TVChannel): String {
    val name = normalizeChannelName(channel.name)
    val group = normalizeChannelName(channel.group)
    return if (name.isNotBlank()) "$group:$name" else channel.address
}

private const val SYNC_URL =
    "https://tutpauxzvhwykcqxpnqt.supabase.co/functions/v1/sync-playlist"

private const val PLAYLIST_PROXY_URL =
    "https://tutpauxzvhwykcqxpnqt.supabase.co/functions/v1/playlist-proxy"

private const val SURFSHARK_PACKAGE =
    "com.surfshark.vpnclient.android"

// NOVA light blue/white palette shared by every internal screen.
private val Red = Color(0xFF2878D0)
private val RedLight = Color(0xFF2F80ED)
private val Dark = Color(0xFFF4F8FD)
private val Panel = Color(0xFFFFFFFF)
private val PanelSelected = Color(0xFFEAF3FF)
private val White = Color(0xFF17365D)
private val Muted = Color(0xFF58708F)

class MainActivity : ComponentActivity() {
    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hideSystemBars()
        setContent {
            AndaluciaTV()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }
}

@Composable
fun AndaluciaTV() {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val preferences = remember {
        context.getSharedPreferences("andalucia_tv", Context.MODE_PRIVATE)
    }
    val androidDeviceId = remember(context) {
        AndroidSettings.Secure.getString(context.contentResolver, AndroidSettings.Secure.ANDROID_ID).orEmpty()
    }

    var deviceId by rememberSaveable {
        mutableStateOf(preferences.getString("device_id", "") ?: "")
    }
    var deviceKey by rememberSaveable {
        mutableStateOf(preferences.getString("device_key", "") ?: "")
    }
    var pairingCode by rememberSaveable {
        mutableStateOf(preferences.getString("pairing_code", null) ?: String.format(Locale.US, "%06d", SecureRandom().nextInt(1_000_000)))
    }
    var pairingReady by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pairingCode) { preferences.edit().putString("pairing_code", pairingCode).apply() }
    var playlistUrl by rememberSaveable {
        mutableStateOf(preferences.getString("playlist_url", "") ?: "")
    }
    var playlistName by rememberSaveable {
        mutableStateOf(preferences.getString("playlist_name", "") ?: "")
    }
    var epgUrl by rememberSaveable {
        mutableStateOf(preferences.getString("epg_url", "") ?: "")
    }
    var playlistType by rememberSaveable { mutableStateOf(preferences.getString("playlist_type", "m3u") ?: "m3u") }
    var xtreamServer by rememberSaveable { mutableStateOf(preferences.getString("xtream_server", "") ?: "") }
    var xtreamUsername by rememberSaveable { mutableStateOf(preferences.getString("xtream_username", "") ?: "") }
    var xtreamPassword by rememberSaveable { mutableStateOf(preferences.getString("xtream_password", "") ?: "") }

    var savedPlaylists by remember {
        mutableStateOf(runCatching {
            val stored = org.json.JSONArray(preferences.getString("saved_playlists", "[]") ?: "[]")
            List(stored.length()) { index ->
                val item = stored.getJSONObject(index)
                SavedPlaylist(item.optString("name"), item.optString("url"))
            }.filter { it.url.isNotBlank() }
        }.getOrDefault(emptyList()))
    }

    val visiblePlaylists = buildList {
        addAll(savedPlaylists)
        if (playlistUrl.isNotBlank() && none { it.url == playlistUrl }) {
            add(SavedPlaylist(playlistName.ifBlank { "Lista activa" }, playlistUrl))
        }
    }

    var channelLayout by rememberSaveable { mutableStateOf(preferences.getString("channel_layout", "Lista") ?: "Lista") }
    var deviceType by rememberSaveable { mutableStateOf(preferences.getString("device_type", "Automático") ?: "Automático") }
    var timeFormat by rememberSaveable { mutableStateOf(preferences.getString("time_format", "24 h") ?: "24 h") }
    var streamFormat by rememberSaveable { mutableStateOf(preferences.getString("stream_format", "Automático") ?: "Automático") }
    var externalPlayerEnabled by rememberSaveable { mutableStateOf(preferences.getBoolean("external_player_enabled", false)) }
    var subtitlesEnabled by rememberSaveable { mutableStateOf(preferences.getBoolean("subtitles_enabled", true)) }
    var sortChannels by rememberSaveable {
        mutableStateOf(preferences.getBoolean("sort_channels", false))
    }
    var autoplay by rememberSaveable {
        mutableStateOf(preferences.getBoolean("autoplay", true))
    }
    var hideLiveCategories by rememberSaveable { mutableStateOf(preferences.getBoolean("hide_live_categories", false)) }
    var hideVodCategories by rememberSaveable { mutableStateOf(preferences.getBoolean("hide_vod_categories", false)) }
    var hideSeriesCategories by rememberSaveable { mutableStateOf(preferences.getBoolean("hide_series_categories", false)) }

    var channels by remember {
        mutableStateOf<List<TVChannel>>(emptyList())
    }
    var activeSeriesName by rememberSaveable { mutableStateOf("") }
    var seriesEpisodes by remember { mutableStateOf<List<TVChannel>>(emptyList()) }
    // Caché en memoria para cambiar entre listas ya descargadas sin esperar otra descarga.
    val playlistCache = remember { mutableMapOf<String, List<TVChannel>>() }
    fun readHistory(key: String) = runCatching {
        val stored = org.json.JSONArray(preferences.getString(key, "[]") ?: "[]")
        List(stored.length()) { index -> stored.optString(index) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun playlistScope(url: String = playlistUrl) = url.hashCode().toString()
    fun historyKey(kind: String, url: String = playlistUrl) = "${kind}_history_${playlistScope(url)}"
    var channelHistory by remember { mutableStateOf(readHistory(historyKey("channel"))) }
    var movieHistory by remember { mutableStateOf(readHistory(historyKey("movie"))) }
    var seriesHistory by remember { mutableStateOf(readHistory(historyKey("series"))) }
    var selectedChannel by remember {
        mutableStateOf<TVChannel?>(null)
    }
    val epgCache = remember { mutableMapOf<String, Map<String, EpgSchedule>>() }
    fun epgCacheKey(url: String = playlistUrl, guide: String = epgUrl) = "${playlistScope(url)}_${guide.hashCode()}"
    var epgPrograms by remember {
        mutableStateOf<Map<String, EpgSchedule>>(emptyMap())
    }
    var epgLoading by remember {
        mutableStateOf(false)
    }
    var epgMessage by remember {
        mutableStateOf("")
    }
    var currentSection by rememberSaveable {
        mutableStateOf("INICIO")
    }
    var message by remember {
        mutableStateOf("")
    }
    var loading by remember {
        mutableStateOf(false)
    }
    var favorites by rememberSaveable {
        mutableStateOf(runCatching {
            val stored = org.json.JSONArray(preferences.getString(favoriteListKey(playlistName, playlistUrl), "[]") ?: "[]")
            List(stored.length()) { stored.optString(it) }.toSet()
        }.getOrDefault(emptySet()))
    }
    var favoriteFolderNames by remember {
        mutableStateOf(runCatching {
            val stored = JSONObject(preferences.getString("favorite_folder_names_" + playlistUrl.hashCode(), "{}") ?: "{}")
            stored.keys().asSequence().associateWith { stored.optString(it) }
        }.getOrDefault(emptyMap()))
    }
    var favoriteFolders by remember {
        mutableStateOf(runCatching {
            val stored = org.json.JSONArray(preferences.getString("favorite_folders_" + playlistUrl.hashCode(), "[]") ?: "[]")
            List(stored.length()) { stored.optString(it) }.filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet()))
    }
    var favoriteAssignments by remember {
        mutableStateOf(runCatching {
            val stored = JSONObject(preferences.getString("favorite_assignments_" + playlistUrl.hashCode(), "{}") ?: "{}")
            stored.keys().asSequence().associateWith { stored.optString(it) }
        }.getOrDefault(emptyMap()))
    }
    var vpnActive by remember {
        mutableStateOf(isVpnActive(context))
    }
    var fullscreen by rememberSaveable {
        mutableStateOf(false)
    }
    var showExitButton by rememberSaveable {
        mutableStateOf(true)
    }

    // Nuevo: controla la ventana de confirmación de salida.
    var showExitDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val exoPlayer = remember {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderersFactory).build()
    }

    // Atrás en pantalla completa: vuelve al reproductor normal.
    BackHandler(enabled = fullscreen) {
        fullscreen = false
        showExitButton = true
    }

    // Atrás desde los episodios vuelve al catálogo de series.
    BackHandler(enabled = activeSeriesName.isNotBlank() && !fullscreen) {
        activeSeriesName = ""
        seriesEpisodes = emptyList()
    }

    // Atrás en la aplicación: vuelve a INICIO; solo allí pregunta antes de salir.
    BackHandler(enabled = !fullscreen && activeSeriesName.isBlank()) {
        if (currentSection != "INICIO") {
            currentSection = "INICIO"
        } else {
            showExitDialog = true
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> {
                    vpnActive = isVpnActive(context)
                }
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    LaunchedEffect(selectedChannel?.address, streamFormat, externalPlayerEnabled) {
        val channel = selectedChannel

        if (channel != null && externalPlayerEnabled) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(android.net.Uri.parse(channel.address), "video/*")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(Intent.createChooser(intent, "Reproducir con"))
                message = "Abriendo ${channel.name} en un reproductor externo."
            } catch (_: Exception) {
                externalPlayerEnabled = false
                preferences.edit().putBoolean("external_player_enabled", false).apply()
                message = "No hay reproductor externo compatible. Se usará el reproductor integrado."
                exoPlayer.setMediaItem(buildStreamMediaItem(channel, streamFormat))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = autoplay
            }
        } else if (channel != null) {
            exoPlayer.setMediaItem(buildStreamMediaItem(channel, streamFormat))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = autoplay
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    // Al salir de la sección actual, detener y limpiar el reproductor.
    // Evita que el audio siga sonando al volver al inicio o cambiar de sección.
    LaunchedEffect(currentSection) {
        selectedChannel = null
        fullscreen = false
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }

    LaunchedEffect(fullscreen, showExitButton) {
        if (fullscreen && showExitButton) {
            delay(3000)
            showExitButton = false
        } else if (!fullscreen) {
            showExitButton = true
        }
    }

    DisposableEffect(fullscreen, activity) {
        if (fullscreen && activity != null) {
            val window = activity.window
            val decorView = window.decorView
            val oldSystemUi = decorView.systemUiVisibility
            val oldStatusBarColor = window.statusBarColor
            val oldNavigationBarColor = window.navigationBarColor

            window.statusBarColor = android.graphics.Color.BLACK
            window.navigationBarColor = android.graphics.Color.BLACK
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

            decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

            onDispose {
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
                decorView.systemUiVisibility = oldSystemUi
                window.statusBarColor = oldStatusBarColor
                window.navigationBarColor = oldNavigationBarColor
            }
        } else {
            onDispose { }
        }
    }

    LaunchedEffect(deviceId, deviceKey) {
        preferences.edit().putString("device_id", deviceId).putString("device_key", deviceKey).apply()
    }

    LaunchedEffect(playlistUrl) {
        channelHistory = readHistory(historyKey("channel"))
        movieHistory = readHistory(historyKey("movie"))
        seriesHistory = readHistory(historyKey("series"))
        favoriteFolderNames = runCatching {
            val stored = JSONObject(preferences.getString("favorite_folder_names_" + playlistUrl.hashCode(), "{}") ?: "{}")
            stored.keys().asSequence().associateWith { stored.optString(it) }
        }.getOrDefault(emptyMap())
        epgPrograms = epgCache[epgCacheKey()].orEmpty()
        favoriteFolders = runCatching {
            val stored = org.json.JSONArray(preferences.getString("favorite_folders_" + playlistUrl.hashCode(), "[]") ?: "[]")
            List(stored.length()) { stored.optString(it) }.filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet())
        favoriteAssignments = runCatching {
            val stored = JSONObject(preferences.getString("favorite_assignments_" + playlistUrl.hashCode(), "{}") ?: "{}")
            stored.keys().asSequence().associateWith { stored.optString(it) }
        }.getOrDefault(emptyMap())
    }

    fun recordChannelHistory(channel: TVChannel) {
        channelHistory = (listOf(channel.name) + channelHistory.filterNot { it == channel.name }).take(50)
        preferences.edit().putString(historyKey("channel"), org.json.JSONArray(channelHistory).toString()).apply()
    }

    fun clearChannelHistory() {
        channelHistory = emptyList()
        preferences.edit().remove(historyKey("channel")).apply()
        message = "Historial de canales de esta lista borrado."
    }

    fun recordContentHistory(channel: TVChannel, key: String, update: (List<String>) -> Unit, current: List<String>) {
        val next = (listOf(channel.name) + current.filterNot { it == channel.name }).take(50)
        update(next)
        val kind = if (key.contains("movie")) "movie" else "series"
        preferences.edit().putString(historyKey(kind), org.json.JSONArray(next).toString()).apply()
    }

    fun clearContentHistory(key: String, update: (List<String>) -> Unit, label: String) {
        update(emptyList())
        val kind = if (key.contains("movie")) "movie" else "series"
        preferences.edit().remove(historyKey(kind)).apply()
        message = "Historial de $label de esta lista borrado."
    }

    fun saveSettings() {
        preferences.edit()
            .putString("device_id", deviceId)
            .putString("device_key", deviceKey)
            .putString("playlist_url", playlistUrl)
            .putString("playlist_name", playlistName)
            .putString("epg_url", epgUrl)
            .putString("playlist_type", playlistType)
            .putString("xtream_server", xtreamServer)
            .putString("xtream_username", xtreamUsername)
            .putString("xtream_password", xtreamPassword)
            .putString("channel_layout", channelLayout)
            .putString("device_type", deviceType)
            .putString("time_format", timeFormat)
            .putString("stream_format", streamFormat)
            .putBoolean("external_player_enabled", externalPlayerEnabled)
            .putBoolean("subtitles_enabled", subtitlesEnabled)
            .putBoolean("sort_channels", sortChannels)
            .putBoolean("autoplay", autoplay)
            .putBoolean("hide_live_categories", hideLiveCategories)
            .putBoolean("hide_vod_categories", hideVodCategories)
            .putBoolean("hide_series_categories", hideSeriesCategories)
            .putBoolean("external_player_enabled", externalPlayerEnabled)
            .putBoolean("subtitles_enabled", subtitlesEnabled)
            .apply()
    }

    fun toggleFavorite(channel: TVChannel) {
        val key = favoriteChannelKey(channel)
        favorites = if (favorites.contains(key)) favorites - key else favorites + key
        preferences.edit().putString(favoriteListKey(playlistName, playlistUrl), org.json.JSONArray(favorites.toList()).toString()).apply()
    }

    fun persistSavedPlaylists() {
        val json = org.json.JSONArray()
        visiblePlaylists.forEach { item ->
            json.put(JSONObject().put("name", item.name).put("url", item.url))
        }
        preferences.edit().putString("saved_playlists", json.toString()).apply()
    }

    fun addSavedPlaylist() {
        val url = playlistUrl.trim()
        if (url.isBlank()) {
            message = "Introduce una URL M3U."
            return
        }
        val name = playlistName.trim().ifBlank { "Lista ${savedPlaylists.size + 1}" }
        savedPlaylists = savedPlaylists.filterNot { it.url == url } + SavedPlaylist(name, url)
        persistSavedPlaylists()
        message = "Lista «$name» guardada."
    }

    fun removeSavedPlaylist(item: SavedPlaylist) {
        savedPlaylists = savedPlaylists.filterNot { it.url == item.url }
        persistSavedPlaylists()
        message = "Lista eliminada."
    }

    fun loadPlaylist(url: String, forceRefresh: Boolean = false, openAfterLoad: Boolean = false) {
        // No borrar la lista visible: primero recuperamos la caché local.
        // Así, al reabrir la app, el usuario ve sus canales sin esperar la red.
        if (url == playlistUrl && channels.isNotEmpty() && !forceRefresh) {
            selectedChannel = null
            fullscreen = false
            message = "Lista disponible"
            if (openAfterLoad) currentSection = "TV EN DIRECTO"
            return
        }
        selectedChannel = null
        fullscreen = false
        epgLoading = false
        epgMessage = ""
        scope.launch {
            loading = true
            message = "Abriendo lista guardada..."

            try {
                // Guardar las listas en filesDir: cacheDir puede ser limpiado por Android.
                val diskCacheFile = File(context.filesDir, "playlist_${url.hashCode()}.json")
                val legacyCacheFile = File(context.cacheDir, "playlist_${url.hashCode()}.json")
                // La caché local también se usa con Xtream: evita descargar miles de canales
                // cada vez que se abre la app. Solo "Actualizar ahora" fuerza una descarga nueva.
                val memoryCached = if (forceRefresh) null else playlistCache[url]
                val diskCached = if (forceRefresh || memoryCached != null) null else withContext(Dispatchers.IO) {
                    runCatching {
                        val cacheSource = when {
                            diskCacheFile.exists() -> diskCacheFile
                            legacyCacheFile.exists() -> legacyCacheFile
                            else -> null
                        } ?: return@withContext null
                        val array = org.json.JSONArray(cacheSource.readText())
                        List(array.length()) { index ->
                            val item = array.getJSONObject(index)
                            TVChannel(
                                name = item.optString("name"),
                                address = item.optString("address"),
                                category = item.optString("category", "TV EN DIRECTO"),
                                logo = item.optString("logo"),
                                group = item.optString("group"),
                                epgId = item.optString("epgId")
                            )
                        }.takeIf { it.isNotEmpty() }
                    }.getOrNull()
                }
                val result = memoryCached ?: diskCached ?: withContext(Dispatchers.IO) {
                    downloadM3U(url, deviceId, deviceKey, androidDeviceId, playlistType, xtreamServer, xtreamUsername, xtreamPassword)
                }.also { fresh ->
                    playlistCache[url] = fresh
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val array = org.json.JSONArray()
                            fresh.forEach { channel ->
                                array.put(JSONObject()
                                    .put("name", channel.name)
                                    .put("address", channel.address)
                                    .put("category", channel.category)
                                    .put("logo", channel.logo)
                                    .put("group", channel.group)
                                    .put("epgId", channel.epgId))
                            }
                            diskCacheFile.writeText(array.toString())
                        }
                    }
                }
                playlistCache[url] = result

                channels = result
                if (openAfterLoad && result.isNotEmpty()) currentSection = "TV EN DIRECTO"
                selectedChannel = null
                fullscreen = false
                val listKey = favoriteListKey(playlistName, url)
                val storedFavorites = preferences.getString(listKey, null)
                favorites = if (storedFavorites != null) {
                    runCatching {
                        val json = org.json.JSONArray(storedFavorites)
                        List(json.length()) { json.optString(it) }.toSet()
                    }.getOrDefault(emptySet())
                } else {
                    // Migra los favoritos antiguos basados en URL a identificadores de canal estables.
                    val legacy = runCatching {
                        val json = org.json.JSONArray(preferences.getString("favorites_" + url.hashCode(), "[]") ?: "[]")
                        List(json.length()) { json.optString(it) }.toSet()
                    }.getOrDefault(emptySet())
                    result.filter { legacy.contains(it.address) }.map { favoriteChannelKey(it) }.toSet()
                        .also { migrated ->
                            if (migrated.isNotEmpty()) preferences.edit()
                                .putString(listKey, org.json.JSONArray(migrated.toList()).toString()).apply()
                        }
                }
                playlistUrl = url
                epgPrograms = epgCache[epgCacheKey(url)] ?: emptyMap()
                saveSettings()

                message = if (result.isEmpty()) {
                    "No se encontraron contenidos"
                } else {
                    "Lista cargada: ${result.size} contenidos"
                }

                epgPrograms = emptyMap()
                epgLoading = false
                epgMessage = ""
            } catch (e: Exception) {
                message = "Error al cargar la lista: ${e.message}"
            }

            loading = false
        }
    }

    val importM3uLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true
                message = "Importando archivo M3U..."
                try {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("No se pudo leer el archivo")
                    }
                    val parsed = parseM3U(text)
                    if (parsed.isEmpty()) error("El archivo no contiene canales M3U válidos")
                    val localFile = withContext(Dispatchers.IO) {
                        File(context.filesDir, "playlist_${System.currentTimeMillis()}.m3u").apply { writeText(text) }
                    }
                    playlistName = localFile.nameWithoutExtension
                    playlistUrl = localFile.toURI().toString()
                    addSavedPlaylist()
                    saveSettings()
                    loadPlaylist(playlistUrl)
                } catch (e: Exception) {
                    message = "Error al importar M3U: ${e.message}"
                } finally {
                    loading = false
                }
            }
        }
    }

    fun syncPlaylist(forceRefresh: Boolean = true, openAfterLoad: Boolean = false) {
        scope.launch {
            loading = true
            pairingReady = false
            message = "Sincronizando..."

            try {
                val result = withContext(Dispatchers.IO) {
                    syncDevice(deviceId, deviceKey, androidDeviceId, pairingCode)
                }

                if (result.pairingPending) {
                    pairingReady = true
                    message = "Código válido durante 15 minutos. Introdúcelo en el portal web."
                    loading = false
                    return@launch
                }
                val previousPlaylistUrl = playlistUrl
                val wasLoadingSameList = previousPlaylistUrl.isNotBlank() &&
                    result.url.isNotBlank() && result.url == previousPlaylistUrl
                deviceId = result.deviceId
                deviceKey = result.deviceKey
                playlistName = result.name
                playlistType = result.playlistType
                xtreamServer = result.xtreamServer
                xtreamUsername = result.xtreamUsername
                xtreamPassword = result.xtreamPassword
                if (result.url.isNotBlank()) playlistUrl = result.url
                if (result.playlists.isNotEmpty()) {
                    savedPlaylists = result.playlists.distinctBy { it.url }
                    persistSavedPlaylists()
                }
                epgUrl = result.epg
                saveSettings()
                val assignedUrl = result.url.ifBlank { playlistUrl }
                if (assignedUrl.isNotBlank()) {
                    // Si ya tenemos esta lista cargada desde la caché local, conservarla
                    // y evitar volver a vaciar/recargar todos los canales al sincronizar.
                    // No iniciar una segunda descarga mientras la lista guardada
                    // ya se está recuperando al arrancar.
                    val samePlaylistAlreadyLoaded = assignedUrl == previousPlaylistUrl &&
                        (channels.isNotEmpty() || wasLoadingSameList)
                    if (!samePlaylistAlreadyLoaded || forceRefresh) {
                        loadPlaylist(assignedUrl, forceRefresh = forceRefresh, openAfterLoad = openAfterLoad)
                    }
                }
            } catch (e: Exception) {
                message = "Error de sincronización: ${e.message}"
                loading = false
            }
        }
    }

    // Al arrancar, hidratar primero los canales desde disco y mostrarlos inmediatamente.
    // La sincronización remota se hace después, sin dejar la pantalla vacía mientras tanto.
    LaunchedEffect(Unit) {
        val startupUrl = playlistUrl
        var restoredFromDisk = false
        if (startupUrl.isNotBlank()) {
            val cachedChannels = withContext(Dispatchers.IO) {
                runCatching {
                    val diskFile = File(context.filesDir, "playlist_${startupUrl.hashCode()}.json")
                    val legacyFile = File(context.cacheDir, "playlist_${startupUrl.hashCode()}.json")
                    val source = when {
                        diskFile.exists() -> diskFile
                        legacyFile.exists() -> legacyFile
                        else -> null
                    } ?: return@withContext null
                    val array = org.json.JSONArray(source.readText())
                    List(array.length()) { index ->
                        val item = array.getJSONObject(index)
                        TVChannel(
                            name = item.optString("name"),
                            address = item.optString("address"),
                            category = item.optString("category", "TV EN DIRECTO"),
                            logo = item.optString("logo"),
                            group = item.optString("group"),
                            epgId = item.optString("epgId")
                        )
                    }.takeIf { it.isNotEmpty() }
                }.getOrNull()
            }
            if (!cachedChannels.isNullOrEmpty()) {
                channels = cachedChannels
                playlistCache[startupUrl] = cachedChannels
                currentSection = "TV EN DIRECTO"
                selectedChannel = null
                fullscreen = false
                val storedFavorites = preferences.getString(favoriteListKey(playlistName, startupUrl), null)
                if (storedFavorites != null) {
                    favorites = runCatching {
                        val json = org.json.JSONArray(storedFavorites)
                        List(json.length()) { json.optString(it) }.toSet()
                    }.getOrDefault(emptySet())
                }
                message = "Canales listos: ${cachedChannels.size}"
                restoredFromDisk = true
            }
        }
        if (!restoredFromDisk && playlistUrl.isNotBlank()) {
            loadPlaylist(playlistUrl, openAfterLoad = true)
        }
        // Consultar siempre el vínculo al arrancar. Si el dispositivo ya está
        // vinculado, recupera automáticamente la lista asignada; si no, el servidor
        // devuelve pairing_pending y deja disponible el código para vincularlo.
        syncPlaylist(forceRefresh = false, openAfterLoad = true)
    }

    LaunchedEffect(currentSection, deviceId, pairingCode) {
        if (currentSection == "CUENTA" && deviceId.isBlank()) syncPlaylist()
    }

    // Preparar catálogos grandes fuera del hilo principal para que la navegación
    // y las pulsaciones no se bloqueen cuando la lista contiene miles de canales.
    val catalog by produceState(
        initialValue = ChannelCatalog(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
        channels, sortChannels
    ) {
        value = withContext(Dispatchers.Default) {
            val ordered = channels
            ChannelCatalog(
                all = ordered,
                movies = ordered.filter { it.category == "PELÍCULAS" },
                series = ordered.filter { it.category == "SERIES" },
                sports = ordered.filter {
                    it.category == "DEPORTES" || classifyContent(it.group, it.name, it.address) == "DEPORTES"
                },
                live = ordered.filter { it.category != "PELÍCULAS" && it.category != "SERIES" }
            )
        }
    }
    val orderedChannels = catalog.all
    val movies = catalog.movies
    val series = catalog.series
    val sports = catalog.sports
    val liveChannels = catalog.live

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Dark)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Dark
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Dark)
                        .padding(22.dp)
                ) {
                    when (currentSection) {
                        "INICIO" -> HomeScreen(
                            onSection = { currentSection = it },
                            playlistName = playlistName,
                            channelCount = liveChannels.size,
                            onRefresh = { syncPlaylist(forceRefresh = true) },
                            onExit = { showExitDialog = true },
                            onPairWeb = { currentSection = "CUENTA" },
                            onOpenList = { currentSection = "CAMBIAR LISTA" }
                        )

                        "TV EN DIRECTO" -> ChannelScreen(
                            title = "TV EN DIRECTO",
                            channels = liveChannels,
                            showFolders = true,
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            channelLayout = channelLayout,
                            timeFormat = timeFormat,
                            epgPrograms = epgPrograms,
                            epgLoading = epgLoading,
                            epgMessage = epgMessage,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { channel -> selectedChannel = channel; recordChannelHistory(channel) },
                            onFavorite = { channel -> toggleFavorite(channel) }
                        )

                        "PELÍCULAS" -> ChannelScreen(
                            title = "PELÍCULAS",
                            channels = movies,
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            showFolders = true,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            channelLayout = channelLayout,
                            timeFormat = timeFormat,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { channel ->
                                selectedChannel = channel
                                recordContentHistory(channel, "movie_history", { movieHistory = it }, movieHistory)
                            },
                            onFavorite = { channel -> toggleFavorite(channel) }
                        )

                        "SERIES" -> {
                            if (activeSeriesName.isBlank()) {
                                ChannelScreen(
                                    title = "SERIES",
                                    channels = series,
                                    selectedChannel = selectedChannel,
                                    favorites = favorites,
                                    exoPlayer = exoPlayer,
                                    fullscreen = fullscreen,
                                    onFullscreen = {
                                        showExitButton = true
                                        fullscreen = true
                                    },
                                    onSelect = { channel ->
                                        if (channel.address.startsWith("xtream-series://")) {
                                            scope.launch {
                                                loading = true
                                                message = "Cargando episodios de ${channel.name}..."
                                                try {
                                                    seriesEpisodes = downloadXtreamSeriesEpisodes(
                                                        xtreamServer, xtreamUsername, xtreamPassword,
                                                        channel.address.substringAfter("xtream-series://")
                                                    )
                                                    if (seriesEpisodes.isEmpty()) {
                                                        message = "Esta serie todavía no tiene episodios disponibles."
                                                    } else {
                                                        activeSeriesName = channel.name
                                                        message = "${seriesEpisodes.size} episodios disponibles."
                                                    }
                                                } catch (e: Exception) {
                                                    message = "No se pudieron cargar los episodios: ${e.message}"
                                                } finally {
                                                    loading = false
                                                }
                                            }
                                        } else {
                                            selectedChannel = channel
                                            recordContentHistory(channel, "series_history", { seriesHistory = it }, seriesHistory)
                                        }
                                    },
                                    onFavorite = { channel -> toggleFavorite(channel) }
                                )
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Text(
                                        "‹ VOLVER A SERIES",
                                        color = RedLight,
                                        modifier = Modifier.clickable {
                                            activeSeriesName = ""
                                            seriesEpisodes = emptyList()
                                        }.padding(bottom = 10.dp),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(activeSeriesName, color = White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    Box(Modifier.weight(1f)) {
                                        ChannelScreen(
                                            title = "EPISODIOS",
                                            channels = seriesEpisodes,
                                            showFolders = true,
                                            selectedChannel = selectedChannel,
                                            favorites = favorites,
                                            exoPlayer = exoPlayer,
                                            fullscreen = fullscreen,
                                            onFullscreen = {
                                                showExitButton = true
                                                fullscreen = true
                                            },
                                            onSelect = { episode ->
                                                selectedChannel = episode
                                                recordContentHistory(episode, "series_history", { seriesHistory = it }, seriesHistory)
                                            },
                                            onFavorite = { episode -> toggleFavorite(episode) }
                                        )
                                    }
                                }
                            }
                        }

                        "DEPORTES" -> ChannelScreen(
                            title = "DEPORTES",
                            channels = sports,
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            showFolders = true,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { selectedChannel = it },
                            onFavorite = { channel -> toggleFavorite(channel) }
                        )

                        "CAMBIAR LISTA" -> PlaylistScreen(
                            playlistName = playlistName,
                            playlistUrl = playlistUrl,
                            visiblePlaylists = visiblePlaylists,
                            onNameChange = { playlistName = it },
                            onUrlChange = { playlistUrl = it },
                            onAdd = { addSavedPlaylist() },
                            onImportFile = { importM3uLauncher.launch(arrayOf("audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/plain", "*/*")) },
                            onSelectSaved = { item ->
                                playlistName = item.name
                                playlistUrl = item.url
                                favorites = runCatching {
                                    val stored = org.json.JSONArray(preferences.getString(favoriteListKey(item.name, item.url), "[]") ?: "[]")
                                    List(stored.length()) { stored.optString(it) }.toSet()
                                }.getOrDefault(emptySet())
                                saveSettings()
                                loadPlaylist(item.url)
                            },
                            onDeleteSaved = { removeSavedPlaylist(it) },
                            onLoad = {
                                saveSettings()
                                loadPlaylist(playlistUrl, forceRefresh = true)
                            },
                            onSync = { syncPlaylist() },
                            loading = loading,
                            message = message
                        )

                        "HISTORIAL" -> ChannelScreen(
                            title = "HISTORIAL",
                            channels = orderedChannels.filter { channel ->
                                channel.name in (channelHistory + movieHistory + seriesHistory)
                            }.distinctBy { it.address },
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { channel ->
                                selectedChannel = channel
                                when (channel.category) {
                                    "PELÍCULAS" -> recordContentHistory(channel, "movie_history", { movieHistory = it }, movieHistory)
                                    "SERIES" -> recordContentHistory(channel, "series_history", { seriesHistory = it }, seriesHistory)
                                    else -> recordChannelHistory(channel)
                                }
                            },
                            onFavorite = { channel -> toggleFavorite(channel) }
                        )

                        "FAVORITOS" -> ChannelScreen(
                            title = "FAVORITOS",
                            channels = channels.filter {
                                favorites.contains(favoriteChannelKey(it))
                            },
                            showFolders = true,
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            favoriteFolders = favoriteFolders,
                            favoriteAssignments = favoriteAssignments,
                            onCreateFavoriteFolder = { name ->
                                favoriteFolders = favoriteFolders + name
                                preferences.edit().putString("favorite_folders_" + playlistUrl.hashCode(), org.json.JSONArray(favoriteFolders.toList()).toString()).apply()
                            },
                            onAssignFavoriteFolder = { channel, folder ->
                                val key = favoriteChannelKey(channel)
                                favoriteAssignments = if (folder.isBlank()) favoriteAssignments - key else favoriteAssignments + (key to folder)
                                val json = JSONObject()
                                favoriteAssignments.forEach { (channelKey, folderName) -> json.put(channelKey, folderName) }
                                preferences.edit().putString("favorite_assignments_" + playlistUrl.hashCode(), json.toString()).apply()
                            },
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { selectedChannel = it },
                            onFavorite = { channel -> toggleFavorite(channel) }
                        )

                        "VPN" -> VPNScreen(
                            vpnActive = vpnActive,
                            onCheck = {
                                vpnActive = isVpnActive(context)
                                message = if (vpnActive) {
                                    "VPN activa"
                                } else {
                                    "VPN no detectada"
                                }
                            },
                            onOpenSurfshark = {
                                val intent = context.packageManager
                                    .getLaunchIntentForPackage(SURFSHARK_PACKAGE)

                                if (intent != null) {
                                    try {
                                        context.startActivity(intent)
                                        message = "Abriendo Surfshark..."
                                    } catch (e: Exception) {
                                        message = "No se pudo abrir Surfshark"
                                    }
                                } else {
                                    message = "Surfshark no está instalada"
                                }
                            },
                            message = message
                        )

                        "CUENTA" -> AccountScreen(
                            pairingCode = pairingCode,
                            pairingReady = pairingReady,
                            loading = loading,
                            linked = deviceId.isNotBlank() && deviceKey.isNotBlank(),
                            onGenerateCode = {
                                pairingReady = false
                                pairingCode = String.format(Locale.US, "%06d", SecureRandom().nextInt(1_000_000))
                            },
                            message = message
                        )

                        "AJUSTES" -> SettingsScreen(
                            savedPlaylists = savedPlaylists,
                            activePlaylistName = playlistName,
                            activePlaylistUrl = playlistUrl,
                            deviceId = deviceId,
                            deviceKey = deviceKey,
                            onManagePlaylists = { currentSection = "CAMBIAR LISTA" },
                            onUpdateNow = {
                                if (deviceId.matches(Regex("\\d{6}")) && deviceKey.matches(Regex("\\d{6}"))) syncPlaylist()
                                else if (playlistUrl.isNotBlank()) loadPlaylist(playlistUrl, forceRefresh = true)
                                else { currentSection = "CAMBIAR LISTA"; message = "Configura tu portal para actualizar los contenidos." }
                            },
                            channelHistoryCount = channelHistory.size,
                            movieHistoryCount = movieHistory.size,
                            seriesHistoryCount = seriesHistory.size,
                            onClearChannelHistory = { clearChannelHistory() },
                            onClearMovieHistory = { clearContentHistory("movie_history", { movieHistory = it }, "películas") },
                            onClearSeriesHistory = { clearContentHistory("series_history", { seriesHistory = it }, "series") },
                            channelLayout = channelLayout,
                            deviceType = deviceType,
                            onDeviceTypeChange = { deviceType = it; saveSettings() },
                            timeFormat = timeFormat,
                            streamFormat = streamFormat,
                            selectedChannelName = selectedChannel?.name ?: "",
                            externalPlayerEnabled = externalPlayerEnabled,
                            subtitlesEnabled = subtitlesEnabled,
                            onExternalPlayerEnabledChange = { externalPlayerEnabled = it; saveSettings() },
                            onSubtitlesEnabledChange = { subtitlesEnabled = it; exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !it).build(); saveSettings() },
                            onOpenExternalPlayer = {
                                selectedChannel?.let { channel ->
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(android.net.Uri.parse(channel.address), "video/*")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(Intent.createChooser(intent, "Reproducir con"))
                                        message = "Abriendo ${channel.name} en un reproductor externo."
                                    } catch (_: Exception) {
                                        message = "No hay un reproductor externo compatible instalado."
                                    }
                                } ?: run { message = "Selecciona primero un canal." }
                            },
                            onStreamFormatChange = { streamFormat = it; saveSettings(); selectedChannel?.let { channel -> exoPlayer.setMediaItem(buildStreamMediaItem(channel, streamFormat)); exoPlayer.prepare(); exoPlayer.playWhenReady = autoplay } },
                            onTimeFormatChange = { timeFormat = it; saveSettings() },
                            onChannelLayoutChange = { channelLayout = it; saveSettings() },
                            sortChannels = sortChannels,
                            autoplay = autoplay,
                            hideLiveCategories = hideLiveCategories,
                            hideVodCategories = hideVodCategories,
                            hideSeriesCategories = hideSeriesCategories,
                            onHideLiveCategoriesChange = { hideLiveCategories = it; saveSettings() },
                            onHideVodCategoriesChange = { hideVodCategories = it; saveSettings() },
                            onHideSeriesCategoriesChange = { hideSeriesCategories = it; saveSettings() },
                            onSortChannelsChange = { sortChannels = it; saveSettings() },
                            onAutoplayChange = { autoplay = it; saveSettings() },
                            onDeviceIdChange = { value ->
                                if (
                                    value.length <= 6 &&
                                    value.all { it.isDigit() }
                                ) {
                                    deviceId = value
                                }
                            },
                            onDeviceKeyChange = { value ->
                                if (
                                    value.length <= 6 &&
                                    value.all { it.isDigit() }
                                ) {
                                    deviceKey = value
                                }
                            },
                            onSave = {
                                if (!deviceId.matches(Regex("""\d{4,6}"""))) {
                                    message = "Device ID debe tener entre 4 y 6 dígitos"
                                } else if (!deviceKey.matches(Regex("""\d{4,6}"""))) {
                                    message = "Device KEY debe tener entre 4 y 6 dígitos"
                                } else {
                                    saveSettings()
                                    message = "Device ID y KEY guardados correctamente"
                                }
                            },
                            message = message
                        )
                    }
                }
            }
        }

        if (fullscreen && selectedChannel != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(fullscreen) {
                        detectTapGestures {
                            showExitButton = true
                        }
                    }
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            player = exoPlayer
                            useController = true
                            controllerShowTimeoutMs = 3000
                            controllerAutoShow = true
                            controllerHideOnTouch = true
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            setKeepContentOnPlayerReset(true)
                            setBackgroundColor(android.graphics.Color.BLACK)
                        }
                    },
                    update = { playerView ->
                        playerView.player = exoPlayer
                        playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        playerView.setBackgroundColor(android.graphics.Color.BLACK)
                    }
                )

                if (showExitButton) {
                    Text(
                        "✕",
                        color = White,
                        fontSize = 25.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(20.dp)
                            .background(Panel, RoundedCornerShape(8.dp))
                            .clickable {
                                fullscreen = false
                                showExitButton = true
                            }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Ventana para confirmar que el usuario quiere salir.
        if (showExitDialog) {
            AlertDialog(
                onDismissRequest = {
                    showExitDialog = false
                },
                containerColor = Panel,
                title = {
                    Text(
                        text = "¿Quiere salir de la aplicación?",
                        color = White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "¿Está seguro de que desea salir de NOVA TELEVISIÓN?",
                        color = Muted,
                        fontSize = 15.sp
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            activity?.finish()
                        }
                    ) {
                        Text(
                            "SALIR",
                            color = RedLight,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showExitDialog = false
                        }
                    ) {
                        Text(
                            "CANCELAR",
                            color = White
                        )
                    }
                }
            )
        }
    }
}

@Composable
private fun HomeScreen(
    onSection: (String) -> Unit,
    playlistName: String,
    channelCount: Int,
    onRefresh: () -> Unit,
    onExit: () -> Unit,
    onPairWeb: () -> Unit,
    onOpenList: () -> Unit
) {
    var selectedItem by rememberSaveable { mutableStateOf("INICIO") }
    val frame = Color(0xFF17191D)
    val frameLight = Color(0xFF30343A)
    val screen = Color(0xFF101820)
    val cream = Color(0xFFF3EBDD)
    val muted = Color(0xFFB8B1A5)
    val gold = Color(0xFFD4A85C)
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(Color(0xFF090B0E)).padding(8.dp)
    ) {
        val compact = maxWidth < 650.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier.width(if (compact) 112.dp else 176.dp).fillMaxHeight()
                    .background(frame, RoundedCornerShape(18.dp))
                    .border(1.dp, frameLight, RoundedCornerShape(18.dp))
                    .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.nova_logo),
                    contentDescription = "Logo de NOVA TELEVISIÓN",
                    modifier = Modifier.fillMaxWidth().height(if (compact) 62.dp else 88.dp)
                )
                Spacer(Modifier.height(16.dp))
                HomeNavItem("⌂", "Inicio", "INICIO", selectedItem, gold, cream) { selectedItem = "INICIO" }
                HomeNavItem("▣", "TV en directo", "TV EN DIRECTO", selectedItem, gold, cream) { selectedItem = "TV EN DIRECTO"; onSection("TV EN DIRECTO") }
                HomeNavItem("★", "Favoritos", "FAVORITOS", selectedItem, gold, cream) { selectedItem = "FAVORITOS"; onSection("FAVORITOS") }
                HomeNavItem("▤", "Películas", "PELÍCULAS", selectedItem, gold, cream) { selectedItem = "PELÍCULAS"; onSection("PELÍCULAS") }
                HomeNavItem("▣", "Series", "SERIES", selectedItem, gold, cream) { selectedItem = "SERIES"; onSection("SERIES") }
                HomeNavItem("⚙", "Ajustes", "AJUSTES", selectedItem, gold, cream) { selectedItem = "AJUSTES"; onSection("AJUSTES") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onPairWeb) { Text(if (compact) "CUENTA" else "VINCULAR CUENTA", color = gold, fontWeight = FontWeight.Bold, fontSize = if (compact) 9.sp else 11.sp) }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().height(if (compact) 42.dp else 48.dp)
                        .background(frame, RoundedCornerShape(14.dp))
                        .border(1.dp, frameLight, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("NOVA • TELEVISIÓN", color = cream, fontSize = if (compact) 15.sp else 19.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (playlistName.isBlank()) "SIN LISTA" else playlistName, color = cream, fontSize = 10.sp, maxLines = 1)
                        Text("$channelCount canales disponibles", color = muted, fontSize = 9.sp)
                    }
                }
                Box(
                    Modifier.fillMaxWidth().weight(1.05f)
                        .background(Brush.verticalGradient(listOf(Color(0xFF343A42), Color(0xFF15191F), Color(0xFF080A0D))), RoundedCornerShape(24.dp))
                        .border(3.dp, Color(0xFF555B62), RoundedCornerShape(24.dp))
                        .padding(if (compact) 12.dp else 22.dp)
                ) {
                    Column(Modifier.align(Alignment.Center).fillMaxWidth(0.86f)
                        .background(screen, RoundedCornerShape(18.dp))
                        .border(2.dp, gold.copy(alpha = 0.8f), RoundedCornerShape(18.dp))
                        .padding(if (compact) 12.dp else 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Image(painter = painterResource(id = R.drawable.nova_logo), contentDescription = "NOVA TELEVISIÓN", modifier = Modifier.height(if (compact) 66.dp else 100.dp))
                        Text("TU TELEVISIÓN, A TU MANERA", color = cream, fontSize = if (compact) 10.sp else 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                        TextButton(
                            onClick = { selectedItem = "TV EN DIRECTO"; onSection("TV EN DIRECTO") },
                            modifier = Modifier.background(gold, RoundedCornerShape(10.dp))
                        ) { Text("▶  VER TV EN DIRECTO", color = Color(0xFF17191D), fontWeight = FontWeight.Black, fontSize = if (compact) 9.sp else 12.sp) }
                    }
                    Text("●", color = gold, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp))
                }
                Text("CANALES Y CONTENIDOS", color = cream, fontSize = if (compact) 12.sp else 15.sp, fontWeight = FontWeight.ExtraBold)
                Row(Modifier.fillMaxWidth().weight(0.72f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeQuickTile("▣", "TV en\ndirecto", gold, Modifier.weight(1f).fillMaxHeight()) { selectedItem = "TV EN DIRECTO"; onSection("TV EN DIRECTO") }
                    HomeQuickTile("★", "Favoritos", Color(0xFFB98B4B), Modifier.weight(1f).fillMaxHeight()) { selectedItem = "FAVORITOS"; onSection("FAVORITOS") }
                    HomeQuickTile("▤", "Películas", Color(0xFF687F91), Modifier.weight(1f).fillMaxHeight()) { selectedItem = "PELÍCULAS"; onSection("PELÍCULAS") }
                    HomeQuickTile("▣", "Series", Color(0xFF526879), Modifier.weight(1f).fillMaxHeight()) { selectedItem = "SERIES"; onSection("SERIES") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenList, modifier = Modifier.weight(1f).background(frame, RoundedCornerShape(10.dp))) { Text("MIS LISTAS", color = cream, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                    TextButton(onClick = onRefresh, modifier = Modifier.weight(1f).background(frame, RoundedCornerShape(10.dp))) { Text("ACTUALIZAR", color = cream, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                    TextButton(onClick = onExit, modifier = Modifier.weight(1f).background(frame, RoundedCornerShape(10.dp))) { Text("SALIR", color = cream, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                }
            }
        }
    }
}

@Composable
private fun HomeNavItem(
    icon: String,
    label: String,
    key: String,
    selected: String,
    accent: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    val active = selected == key
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp)
            .background(if (active) accent else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, color = if (active) Color.White else textColor, fontSize = 17.sp)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (active) Color.White else textColor, fontSize = 11.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun HomeQuickTile(
    icon: String,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier.background(Color.White, RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFFD8E6F7), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(icon, color = accent, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(5.dp))
        Text(label, color = Color(0xFF10233F), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 2)
    }
}

@Composable
private fun ChannelScreen(
    title: String,
    channels: List<TVChannel>,
    selectedChannel: TVChannel?,
    favorites: Set<String>,
    exoPlayer: ExoPlayer,
    fullscreen: Boolean,
    onFullscreen: () -> Unit,
    showFolders: Boolean = false,
    favoriteFolders: Set<String> = emptySet(),
    favoriteAssignments: Map<String, String> = emptyMap(),
    onCreateFavoriteFolder: (String) -> Unit = {},
    onAssignFavoriteFolder: (TVChannel, String) -> Unit = { _, _ -> },
    onSelect: (TVChannel) -> Unit,
    onFavorite: (TVChannel) -> Unit,
    epgPrograms: Map<String, EpgSchedule> = emptyMap(),
    epgLoading: Boolean = false,
    epgMessage: String = "",
    channelLayout: String = "Lista",
    timeFormat: String = "24 h"
) {
    var selectedFolder by rememberSaveable(title) {
        mutableStateOf<String?>(null)
    }
    // Atrás desde una carpeta vuelve al listado de carpetas, no al inicio.
    BackHandler(enabled = showFolders && selectedFolder != null && !fullscreen) {
        selectedFolder = null
    }
    var folderNameDraft by remember { mutableStateOf("") }
    var showCreateFolder by remember { mutableStateOf(false) }
    var assigningChannel by remember { mutableStateOf<TVChannel?>(null) }

    val folders = remember(channels, title, favorites, favoriteFolders, favoriteAssignments) {
        val grouped = channels.groupBy { channel ->
            channel.group.trim().ifBlank {
                if (title == "DEPORTES") {
                    val text = (channel.name + " " + channel.address).lowercase(Locale.ROOT)
                    when {
                        listOf("futbol", "football", "soccer", "liga", "champions", "laliga", "copa").any { it in text } -> "FÚTBOL"
                        listOf("nba", "basket", "baloncesto").any { it in text } -> "BALONCESTO"
                        listOf("f1", "formula", "motogp", "motor").any { it in text } -> "MOTOR"
                        else -> "OTROS DEPORTES"
                    }
                } else "OTROS CANALES"
            }
        }.toList()

        if (title == "FAVORITOS") {
            val assigned = favoriteFolders.map { folder ->
                folder to channels.filter { favoriteAssignments[favoriteChannelKey(it)] == folder }
            }
            val unassigned = channels.filter { favoriteAssignments[favoriteChannelKey(it)].isNullOrBlank() }
            assigned + (if (unassigned.isNotEmpty()) listOf("SIN CARPETA" to unassigned) else emptyList())
        } else if (title == "TV EN DIRECTO") {
            listOf("★ FAVORITOS" to channels.filter { favorites.contains(favoriteChannelKey(it)) }) + grouped
        } else {
            grouped
        }
    }

    val visibleChannels =
        if (showFolders && selectedFolder != null) {
            folders.firstOrNull { it.first == selectedFolder }?.second.orEmpty()
        } else {
            channels
        }

    if (showCreateFolder) {
        AlertDialog(
            onDismissRequest = { showCreateFolder = false; folderNameDraft = "" },
            containerColor = Panel,
            title = { Text("CREAR CARPETA", color = White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = folderNameDraft,
                    onValueChange = { folderNameDraft = it },
                    label = { Text("Nombre de la carpeta") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White,
                        unfocusedTextColor = White,
                        disabledTextColor = Muted,
                        cursorColor = Red,
                        focusedBorderColor = Red,
                        unfocusedBorderColor = Muted,
                        focusedLabelColor = Red,
                        unfocusedLabelColor = Muted
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = folderNameDraft.trim()
                    if (name.isNotBlank() && favoriteFolders.none { it.equals(name, true) }) onCreateFavoriteFolder(name)
                    folderNameDraft = ""
                    showCreateFolder = false
                }, enabled = folderNameDraft.isNotBlank()) { Text("CREAR", color = RedLight) }
            },
            dismissButton = { TextButton(onClick = { showCreateFolder = false; folderNameDraft = "" }) { Text("CANCELAR", color = Muted) } }
        )
    }

    if (assigningChannel != null) {
        AlertDialog(
            onDismissRequest = { assigningChannel = null },
            containerColor = Panel,
            title = { Text("GUARDAR EN CARPETA", color = White, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Canal: " + assigningChannel!!.name, color = Muted)
                    favoriteFolders.forEach { folder ->
                        TextButton(onClick = {
                            assigningChannel?.let { onAssignFavoriteFolder(it, folder) }
                            assigningChannel = null
                        }) { Text(folder, color = White) }
                    }
                    TextButton(onClick = {
                        assigningChannel?.let { onAssignFavoriteFolder(it, "") }
                        assigningChannel = null
                    }) { Text("SIN CARPETA", color = RedLight) }
                    TextButton(onClick = { assigningChannel = null; showCreateFolder = true }) {
                        Text("+ CREAR CARPETA", color = RedLight)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { assigningChannel = null }) { Text("CERRAR", color = Muted) } }
        )
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxHeight()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (title == "FAVORITOS" && selectedFolder == null) {
                    TextButton(onClick = { showCreateFolder = true }) { Text("+ CREAR CARPETA", color = RedLight) }
                }
            }

            if (showFolders && selectedFolder != null) {
                Text(
                    "‹ VOLVER A CARPETAS",
                    color = RedLight,
                    modifier = Modifier
                        .clickable { selectedFolder = null }
                        .padding(vertical = 12.dp),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(selectedFolder.orEmpty(), color = Muted, fontSize = 13.sp)
            }

            Spacer(Modifier.height(12.dp))

            if (channels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No se encontraron contenidos.", color = Muted, fontSize = 14.sp)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (showFolders && selectedFolder == null) {
                        items(items = folders, key = { it.first }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Panel, RoundedCornerShape(9.dp))
                                    .clickable { selectedFolder = folder.first }
                                    .padding(15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(folder.first, color = White, modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.width(10.dp))
                                Text("${folder.second.size}", color = RedLight, fontSize = 13.sp)

                            }
                        }
                    } else {
                        items(items = visibleChannels, key = { it.address }) { channel ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selectedChannel?.address == channel.address) {
                                            PanelSelected
                                        } else {
                                            Panel
                                        },
                                        RoundedCornerShape(9.dp)
                                    )
                                    .padding(if (channelLayout == "Compacta") 6.dp else 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    channel.name,
                                    color = White,
                                    modifier = Modifier
                                        .weight(1f)
                                        .pointerInput(channel.address) {
                                            detectTapGestures(
                                                onTap = { onSelect(channel) },
                                                onDoubleTap = {
                                                    onSelect(channel)
                                                    onFullscreen()
                                                }
                                            )
                                        },
                                    fontSize = if (channelLayout == "Compacta") 12.sp else 14.sp
                                )
                                if (title == "FAVORITOS") {
                                    Text("📁", modifier = Modifier.clickable { assigningChannel = channel }.padding(horizontal = 8.dp), fontSize = 18.sp)
                                }
                                Text(
                                    if (favorites.contains(favoriteChannelKey(channel))) "★" else "☆",
                                    color = RedLight,
                                    modifier = Modifier.clickable { onFavorite(channel) },
                                    fontSize = 20.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.weight(1.6f).fillMaxHeight()
        ) {
            PlayerScreen(
                channel = selectedChannel,
                exoPlayer = exoPlayer,
                fullscreen = fullscreen,
                onFullscreen = onFullscreen
            )

            Spacer(Modifier.height(10.dp))

            Text(
                selectedChannel?.name ?: "Selecciona un contenido",
                color = White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )

            if (selectedChannel != null) {
                PlayerTrackInfoPanel(exoPlayer = exoPlayer)
            }

        }
    }
}

private data class PlayerTrackLine(
    val title: String,
    val detail: String
)

private fun describePlayerTracks(tracks: Tracks): List<PlayerTrackLine> {
    val lines = mutableListOf<PlayerTrackLine>()
    tracks.groups.forEach { group ->
        val type = group.type
        if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_VIDEO) return@forEach
        val selectedIndex = (0 until group.length).firstOrNull { group.isTrackSelected(it) }
        val format = selectedIndex?.let { group.getTrackFormat(it) }
        if (format != null) {
            if (type == C.TRACK_TYPE_VIDEO) {
                val resolution = if (format.width > 0 && format.height > 0) {
                    "${format.width}×${format.height}"
                } else "Resolución no disponible"
                val fps = if (format.frameRate > 0f) " · ${format.frameRate.toInt()} fps" else ""
                val codec = format.codecs ?: format.sampleMimeType ?: "Códec no identificado"
                lines += PlayerTrackLine("VÍDEO", "$resolution$fps · $codec")
            } else {
                val language = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() && it != "und" }
                    ?: "Idioma no identificado"
                val channels = when (format.channelCount) {
                    1 -> "Mono"
                    2 -> "Estéreo"
                    in 3..Int.MAX_VALUE -> "${format.channelCount} canales"
                    else -> null
                }
                val sampleRate = if (format.sampleRate > 0) "${format.sampleRate / 1000f} kHz" else null
                val codec = format.codecs ?: format.sampleMimeType
                val detail = listOfNotNull(language, channels, sampleRate, codec).joinToString(" · ")
                lines += PlayerTrackLine("AUDIO", detail)
            }
        }
    }
    return lines
}

@Composable
private fun PlayerTrackInfoPanel(exoPlayer: ExoPlayer) {
    var tracks by remember(exoPlayer) { mutableStateOf(exoPlayer.currentTracks) }
    var expandedAudio by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracksNow: Tracks) {
                tracks = tracksNow
            }
        }
        exoPlayer.addListener(listener)
        tracks = exoPlayer.currentTracks
        onDispose { exoPlayer.removeListener(listener) }
    }

    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val audioOptions = audioGroups.flatMap { group ->
        (0 until group.length)
            .filter { group.isTrackSupported(it) }
            .map { index ->
                val format = group.getTrackFormat(index)
                val language = format.label?.takeIf { it.isNotBlank() }
                    ?: format.language?.takeIf { it.isNotBlank() && it != "und" }
                    ?: "Audio"
                val details = listOfNotNull(
                    when (format.channelCount) {
                        1 -> "Mono"
                        2 -> "Estéreo"
                        in 3..Int.MAX_VALUE -> "${format.channelCount} canales"
                        else -> null
                    },
                    format.codecs ?: format.sampleMimeType
                ).joinToString(" · ")
                Triple(group, index, if (details.isBlank()) language else "$language · $details")
            }
    }
    val selectedAudio = audioGroups.any { group ->
        (0 until group.length).any { group.isTrackSelected(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(Panel, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            "INFORMACIÓN DE AUDIO Y VÍDEO",
            color = RedLight,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        val videoLines = describePlayerTracks(tracks).filter { it.title == "VÍDEO" }
        videoLines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(line.title, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(line.detail, color = Muted, fontSize = 11.sp, maxLines = 2)
            }
        }

        if (audioOptions.isEmpty()) {
            Text(
                "El canal no ofrece pistas de audio seleccionables.",
                color = Muted,
                fontSize = 11.sp
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expandedAudio = !expandedAudio }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AUDIO", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (selectedAudio) {
                            audioOptions.firstOrNull { it.first.isTrackSelected(it.second) }?.third
                                ?: "Pista seleccionada"
                        } else "Automático · selección del reproductor",
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 2
                    )
                }
                Text(
                    if (expandedAudio) "CERRAR  ▲" else "CAMBIAR  ▼",
                    color = RedLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (expandedAudio) {
                Text(
                    "SELECCIONA UNA PISTA",
                    color = RedLight,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Automático",
                    color = White,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            exoPlayer.trackSelectionParameters =
                                exoPlayer.trackSelectionParameters.buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .build()
                            expandedAudio = false
                        }
                        .padding(vertical = 8.dp),
                    fontSize = 12.sp
                )
                audioOptions.forEach { option ->
                    val (group, index, label) = option
                    val isSelected = group.isTrackSelected(index)
                    Text(
                        text = (if (isSelected) "✓  " else "   ") + label,
                        color = if (isSelected) RedLight else White,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                exoPlayer.trackSelectionParameters =
                                    exoPlayer.trackSelectionParameters.buildUpon()
                                        .setOverrideForType(
                                            androidx.media3.common.TrackSelectionOverride(
                                                group.mediaTrackGroup,
                                                listOf(index)
                                            )
                                        )
                                        .build()
                                expandedAudio = false
                            }
                            .padding(vertical = 8.dp),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
private fun EpgInfo(
    channel: TVChannel,
    schedule: EpgSchedule?,
    loading: Boolean,
    message: String,
    timeFormat: String = "24 h"
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "GUÍA DE PROGRAMACIÓN",
            color = RedLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )

        when {
            loading -> {
                Text("Descargando programación...", color = Muted, fontSize = 13.sp)
            }

            schedule == null -> {
                Text(
                    message.ifBlank {
                        "No se ha encontrado programación para este canal."
                    },
                    color = Muted,
                    fontSize = 13.sp
                )
            }

            else -> {
                schedule.current?.let { program ->
                    Text("AHORA", color = RedLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(program.title, color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${formatProgramTime(program.start, timeFormat)} - ${formatProgramTime(program.stop, timeFormat)}",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    if (program.description.isNotBlank()) {
                        Text(program.description, color = Muted, fontSize = 12.sp, maxLines = 3)
                    }
                } ?: Text("No se ha encontrado el programa actual.", color = Muted, fontSize = 13.sp)

                schedule.next?.let { program ->
                    Spacer(Modifier.height(4.dp))
                    Text("A CONTINUACIÓN", color = RedLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(program.title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "${formatProgramTime(program.start)} - ${formatProgramTime(program.stop)}",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

private fun buildStreamMediaItem(channel: TVChannel, streamFormat: String): MediaItem {
    val mimeType = when (streamFormat) {
        "HLS" -> MimeTypes.APPLICATION_M3U8
        "MPEG-TS" -> MimeTypes.VIDEO_MP2T
        else -> null
    }
    return MediaItem.Builder().setUri(channel.address).apply {
        if (mimeType != null) setMimeType(mimeType)
    }.build()
}

private fun formatProgramTime(timestamp: Long, timeFormat: String = "24 h"): String {
    val pattern = if (timeFormat == "12 h") "hh:mm a" else "HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
}

@Composable
private fun PlayerScreen(
    channel: TVChannel?,
    exoPlayer: ExoPlayer,
    fullscreen: Boolean,
    onFullscreen: () -> Unit
) {
    var showFullscreenButton by remember(channel?.address, fullscreen) { mutableStateOf(true) }

    LaunchedEffect(channel?.address, fullscreen) {
        showFullscreenButton = true
        if (channel != null && !fullscreen) {
            delay(3000)
            showFullscreenButton = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black)
    ) {
        if (!fullscreen) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        player = exoPlayer
                        useController = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                    }
                },
                update = { playerView ->
                    playerView.player = exoPlayer
                    playerView.controllerShowTimeoutMs = 3000
                    playerView.controllerAutoShow = true
                    playerView.controllerHideOnTouch = true
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            )

            if (channel != null && showFullscreenButton) {
                Text(
                    "⛶",
                    color = White,
                    fontSize = 25.sp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(Panel, RoundedCornerShape(8.dp))
                        .clickable { onFullscreen() }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun PlaylistScreen(
    playlistName: String,
    playlistUrl: String,
    visiblePlaylists: List<SavedPlaylist>,
    onNameChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onAdd: () -> Unit,
    onImportFile: () -> Unit,
    onSelectSaved: (SavedPlaylist) -> Unit,
    onDeleteSaved: (SavedPlaylist) -> Unit,
    onLoad: () -> Unit,
    onSync: () -> Unit,
    loading: Boolean,
    message: String
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("CAMBIAR SERVIDOR", color = White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("ELIGE UN SERVIDOR", color = RedLight, fontWeight = FontWeight.Bold)

        // Los servidores guardados aparecen primero y en cuadros grandes.
        if (visiblePlaylists.isEmpty()) {
            Text("Todavía no has guardado ningún servidor.", color = Muted)
        } else {
            var selectedSavedUrl by rememberSaveable { mutableStateOf(playlistUrl) }
            val selectedSaved = visiblePlaylists.firstOrNull { it.url == selectedSavedUrl }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 190.dp)
            ) {
                items(visiblePlaylists, key = { it.url }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(125.dp)
                            .background(Panel, RoundedCornerShape(12.dp))
                            .then(
                                if (selectedSavedUrl == item.url) Modifier.border(2.dp, RedLight, RoundedCornerShape(12.dp))
                                else Modifier
                            )
                            .clickable { selectedSavedUrl = item.url }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(item.name, color = White, fontWeight = FontWeight.Bold, maxLines = 2)
                        Spacer(Modifier.height(5.dp))
                        Text(if (selectedSavedUrl == item.url) "SELECCIONADO" else "ELEGIR",
                            color = if (selectedSavedUrl == item.url) RedLight else Muted, fontSize = 10.sp)
                        TextButton(onClick = { onDeleteSaved(item) }) { Text("BORRAR", color = Muted, fontSize = 11.sp) }
                    }
                }
            }
            Button(
                onClick = { selectedSaved?.let { onSelectSaved(it) } },
                enabled = !loading && selectedSaved != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                Text(if (loading) "CONECTANDO..." else "CONECTAR SERVIDOR", color = White, fontWeight = FontWeight.Bold)
            }
        }

        Divider(color = Color.DarkGray)
        // Herramientas para añadir o importar servidores, en una zona más compacta.
        Text("AÑADIR OTRO SERVIDOR", color = RedLight, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        CompositionLocalProvider(LocalTextStyle provides TextStyle(color = White, fontSize = 13.sp)) {
            OutlinedTextField(
                value = playlistName,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Nombre del servidor", color = White) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White,
                        unfocusedTextColor = White,
                        disabledTextColor = Muted,
                        cursorColor = Red,
                        focusedBorderColor = Red,
                        unfocusedBorderColor = Muted,
                        focusedLabelColor = Red,
                        unfocusedLabelColor = Muted
                    )
            )
            OutlinedTextField(
                value = playlistUrl,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("URL M3U", color = White) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = White,
                        unfocusedTextColor = White,
                        disabledTextColor = Muted,
                        cursorColor = Red,
                        focusedBorderColor = Red,
                        unfocusedBorderColor = Muted,
                        focusedLabelColor = Red,
                        unfocusedLabelColor = Muted
                    )
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAdd, enabled = !loading && playlistUrl.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("GUARDAR", color = White, fontSize = 12.sp)
            }
            Button(onClick = onLoad, enabled = !loading && playlistUrl.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("CARGAR", color = White, fontSize = 12.sp)
            }
            Button(onClick = onSync, enabled = !loading,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("SINCRONIZAR", color = White, fontSize = 12.sp)
            }
        }
        OutlinedButton(
            onClick = onImportFile,
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            Text("IMPORTAR ARCHIVO M3U DEL DISPOSITIVO", color = RedLight, fontSize = 12.sp)
        }
        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = RedLight)
    }
}

@Composable
private fun AccountScreen(
    pairingCode: String,
    pairingReady: Boolean,
    loading: Boolean,
    linked: Boolean,
    onGenerateCode: () -> Unit,
    message: String
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("CUENTA", color = White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(if (linked) "Dispositivo vinculado al portal" else "Vincula este dispositivo desde la web", color = Muted, fontSize = 14.sp)
        Text("CÓDIGO DE VINCULACIÓN", color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (!linked) {
            // Mostrar el código desde el primer momento; la validación del servidor
            // ocurre en segundo plano y no debe ocultar el número al usuario.
            Text(pairingCode, color = White, fontSize = 38.sp, fontWeight = FontWeight.Black, letterSpacing = 5.sp)
            Text(
                when {
                    pairingReady -> "Código válido durante 15 minutos. Introdúcelo en el portal web."
                    loading -> "Preparando el código de vinculación..."
                    message.startsWith("Error") -> "No se pudo validar todavía. Puedes generar otro código."
                    else -> "Introduce este código en el portal web para vincular el dispositivo."
                },
                color = if (pairingReady) RedLight else Muted,
                fontSize = 14.sp
            )
            Button(
                onClick = onGenerateCode,
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = White)
            ) {
                Text(if (loading) "VALIDANDO..." else "GENERAR / RENOVAR CÓDIGO")
            }
        } else {
            Text("Este dispositivo ya está vinculado.", color = RedLight, fontSize = 14.sp)
        }
        Text("En el portal web, selecciona tu tablet y escribe el código. No introduzcas aquí DEVICE ID ni DEVICE KEY.", color = Muted, fontSize = 14.sp)
        if (linked) Text("Este dispositivo ya está vinculado. Tras reinstalar, la identidad se recuperará en este mismo equipo.", color = RedLight, fontSize = 14.sp)
        if (message.isNotBlank()) Text(message, color = RedLight, fontSize = 14.sp)
    }
}

@Composable
private fun SettingsScreen(
    savedPlaylists: List<SavedPlaylist>,
    activePlaylistName: String,
    activePlaylistUrl: String,
    deviceId: String,
    deviceKey: String,
    onManagePlaylists: () -> Unit,
    onUpdateNow: () -> Unit,
    channelHistoryCount: Int,
    movieHistoryCount: Int,
    seriesHistoryCount: Int,
    onClearChannelHistory: () -> Unit,
    onClearMovieHistory: () -> Unit,
    onClearSeriesHistory: () -> Unit,
    channelLayout: String,
    deviceType: String,
    onDeviceTypeChange: (String) -> Unit,
    timeFormat: String,
    streamFormat: String,
    selectedChannelName: String,
    externalPlayerEnabled: Boolean,
    subtitlesEnabled: Boolean,
    onExternalPlayerEnabledChange: (Boolean) -> Unit,
    onSubtitlesEnabledChange: (Boolean) -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onStreamFormatChange: (String) -> Unit,
    onTimeFormatChange: (String) -> Unit,
    onChannelLayoutChange: (String) -> Unit,
    sortChannels: Boolean,
    autoplay: Boolean,
    hideLiveCategories: Boolean,
    hideVodCategories: Boolean,
    hideSeriesCategories: Boolean,
    onHideLiveCategoriesChange: (Boolean) -> Unit,
    onHideVodCategoriesChange: (Boolean) -> Unit,
    onHideSeriesCategoriesChange: (Boolean) -> Unit,
    onSortChannelsChange: (Boolean) -> Unit,
    onAutoplayChange: (Boolean) -> Unit,
    onDeviceIdChange: (String) -> Unit,
    onDeviceKeyChange: (String) -> Unit,
    onSave: () -> Unit,
    message: String
) {
    var selectedSettingsSection by remember { mutableStateOf<String?>(null) }
    val visiblePlaylists = (savedPlaylists + if (activePlaylistUrl.isNotBlank() && savedPlaylists.none { it.url == activePlaylistUrl }) listOf(SavedPlaylist(activePlaylistName.ifBlank { "Lista activa" }, activePlaylistUrl)) else emptyList()).distinctBy { it.url }
    val settingsItems = listOf(
        "GESTIÓN DE LISTAS" to "Añadir y cambiar listas",
        "HISTORIAL" to "Canales, películas y series",
        "REPRODUCCIÓN" to "Vídeo, audio y subtítulos",
        "INTERFAZ" to "Diseño y apariencia",
        "CONEXIÓN Y AYUDA" to "VPN y actualizaciones"
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (selectedSettingsSection == null) {
            Text("AJUSTES", color = White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Elige una categoría para abrir sus opciones.", color = Muted, fontSize = 14.sp)
            settingsItems.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { item ->
                        Card(
                            Modifier.weight(1f).clickable { selectedSettingsSection = item.first },
                            colors = CardDefaults.cardColors(containerColor = Panel),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("▦", color = RedLight, fontSize = 26.sp)
                                Text(item.first, color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(item.second, color = White.copy(alpha = 0.88f), fontSize = 12.sp)
                                Text("ABRIR  ›", color = RedLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            TextButton(onClick = { selectedSettingsSection = null }) {
                Text("‹ VOLVER A AJUSTES", color = RedLight, fontWeight = FontWeight.Bold)
            }
            Text(selectedSettingsSection!!, color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }

        if (selectedSettingsSection == "GESTIÓN DE LISTAS") {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("GESTIÓN DE LISTAS", color = RedLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    SettingsActionRow("Añadir lista", "Guardar una nueva URL M3U", onManagePlaylists)
                    Divider(color = Color.DarkGray)
                    Divider(color = Color.DarkGray)
                    if (visiblePlaylists.isEmpty()) {
                        Text("Todavía no hay listas guardadas en este dispositivo.", color = Muted, fontSize = 13.sp)
                    } else {
                        Text("LISTAS DISPONIBLES (${savedPlaylists.size})", color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        visiblePlaylists.forEach { item ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(if (item.name == activePlaylistName) "Lista activa" else "Guardada", color = if (item.name == activePlaylistName) RedLight else Muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    SettingsActionRow("Cambiar lista", "Abrir el gestor para seleccionar, añadir o borrar listas", onManagePlaylists)
                }
            }
        }

        if (selectedSettingsSection == "HISTORIAL") {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("HISTORIAL", color = RedLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    SettingsInfoRow("Canales vistos", channelHistoryCount.toString())
                    SettingsActionRow("Borrar historial de canales", "Eliminar los últimos canales reproducidos", onClearChannelHistory)
                    SettingsInfoRow("Películas vistas", movieHistoryCount.toString())
                    SettingsActionRow("Borrar historial de películas", "Eliminar las últimas películas reproducidas", onClearMovieHistory)
                    SettingsInfoRow("Series vistas", seriesHistoryCount.toString())
                    SettingsActionRow("Borrar historial de series", "Eliminar las últimas series reproducidas", onClearSeriesHistory)
                }
            }
        }

        if (selectedSettingsSection == "REPRODUCCIÓN") {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("REPRODUCCIÓN", color = RedLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    SettingsInfoRow("Motor de reproducción", "ExoPlayer")
                    SettingsSwitchRow("Usar reproductor externo", "Abrir los canales seleccionados con otra aplicación", externalPlayerEnabled, onExternalPlayerEnabledChange)
                    SettingsActionRow("Abrir ahora con reproductor externo", if (selectedChannelName.isBlank()) "Selecciona primero un canal" else "Abrir $selectedChannelName en otra aplicación", onOpenExternalPlayer)
                    SettingsSwitchRow("Subtítulos", "Mostrar subtítulos cuando el stream los incluya", subtitlesEnabled, onSubtitlesEnabledChange)
                    Divider(color = Color.DarkGray)
                    Text("FORMATO DE STREAM", color = RedLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Automático", "HLS", "MPEG-TS").forEach { option ->
                            FilterChip(selected = streamFormat == option, onClick = { onStreamFormatChange(option) }, label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red, selectedLabelColor = White, containerColor = PanelSelected, labelColor = Muted))
                        }
                    }
                    SettingsInfoRow("Pantalla completa", "Desde el reproductor")
                    Text("FORMATO DE HORA", color = RedLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("24 h", "12 h").forEach { option ->
                            FilterChip(selected = timeFormat == option, onClick = { onTimeFormatChange(option) }, label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red, selectedLabelColor = White, containerColor = PanelSelected, labelColor = Muted))
                        }
                    }
                    SettingsSwitchRow("Reproducción automática", "Iniciar al seleccionar un canal", autoplay, onAutoplayChange)
                }
            }
        }

        if (selectedSettingsSection == "INTERFAZ") {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("INTERFAZ", color = RedLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("TIPO DE DISPOSITIVO", color = RedLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Automático", "TV", "Móvil").forEach { option ->
                            FilterChip(selected = deviceType == option, onClick = { onDeviceTypeChange(option) }, label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red, selectedLabelColor = White, containerColor = PanelSelected, labelColor = Muted))
                        }
                    }
                    Text("DISEÑO DE LISTAS", color = RedLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Lista", "Compacta").forEach { option ->
                            FilterChip(selected = channelLayout == option, onClick = { onChannelLayoutChange(option) }, label = { Text(option) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red, selectedLabelColor = White, containerColor = PanelSelected, labelColor = Muted))
                        }
                    }
                    SettingsInfoRow("Tema", "Negro y rojo")
                    SettingsInfoRow("Navegación", "Menú lateral")
                    SettingsInfoRow("Favoritos", "Guardados en este dispositivo")
                    SettingsSwitchRow("Orden alfabético", "Ordenar canales por nombre", sortChannels, onSortChannelsChange)
                    Divider(color = Color.DarkGray)
                    Text("OCULTAR SECCIONES", color = RedLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    SettingsSwitchRow("TV en directo", "Ocultar del menú lateral", hideLiveCategories, onHideLiveCategoriesChange)
                    SettingsSwitchRow("Películas", "Ocultar del menú lateral", hideVodCategories, onHideVodCategoriesChange)
                    SettingsSwitchRow("Series", "Ocultar del menú lateral", hideSeriesCategories, onHideSeriesCategoriesChange)
                }
            }
        }

        if (selectedSettingsSection == "CONEXIÓN Y AYUDA") {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("CONEXIÓN Y AYUDA", color = RedLight, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    SettingsInfoRow("Listas IPTV", "Gestionar desde CAMBIAR LISTA")
                    SettingsInfoRow("VPN", "Gestionar desde el apartado VPN")
                    SettingsActionRow("Actualizar ahora", "Descargar los últimos canales y contenidos del portal", onUpdateNow)
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = RedLight, fontSize = 14.sp)
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(description, color = Muted, fontSize = 12.sp)
        }
        Text("ABRIR  ›", color = RedLight, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(description, color = Muted, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = White, checkedTrackColor = Red, checkedBorderColor = RedLight, uncheckedThumbColor = Muted, uncheckedTrackColor = PanelSelected, uncheckedBorderColor = Muted)
        )
    }
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(value, color = Muted, fontSize = 13.sp)
    }
}
@Composable
private fun VPNScreen(
    vpnActive: Boolean,
    onCheck: () -> Unit,
    onOpenSurfshark: () -> Unit,
    message: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Text("VPN", color = White, fontSize = 24.sp, fontWeight = FontWeight.Bold)

        Text(
            if (vpnActive) "VPN ACTIVA" else "VPN DESCONECTADA",
            color = if (vpnActive) RedLight else Muted
        )

        Button(
            onClick = onOpenSurfshark,
            colors = ButtonDefaults.buttonColors(containerColor = Red)
        ) {
            Text("ABRIR SURFSHARK", color = White)
        }

        Button(
            onClick = onCheck,
            colors = ButtonDefaults.buttonColors(containerColor = Red)
        ) {
            Text("COMPROBAR VPN", color = White)
        }

        if (message.isNotBlank()) {
            Text(message, color = RedLight)
        }
    }
}

private suspend fun downloadXtream(server: String, username: String, password: String): List<TVChannel> = withContext(Dispatchers.IO) {
    require(server.isNotBlank() && username.isNotBlank() && password.isNotBlank()) {
        "Faltan los datos Xtream de la lista asignada"
    }
    val base = server.trim().trimEnd('/')
        .removeSuffix("/player_api.php").removeSuffix("/get.php").trimEnd('/')
    val apiEndpoint = "$base/player_api.php"
    val encodedUser = java.net.URLEncoder.encode(username, "UTF-8")
    val encodedPass = java.net.URLEncoder.encode(password, "UTF-8")
    val pathUser = encodedUser.replace("+", "%20")
    val pathPass = encodedPass.replace("+", "%20")
    val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    fun requestJson(action: String = ""): org.json.JSONArray {
        val query = "username=$encodedUser&password=$encodedPass" +
            if (action.isBlank()) "" else "&action=$action"
        val request = okhttp3.Request.Builder()
            .url("$apiEndpoint?$query")
            .get()
            .header("User-Agent", "TiviMate/4.7.0 (Android 13)")
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Encoding", "identity")
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                // Diagnóstico acotado: nunca mostrar URL completa ni parámetros de acceso.
                val safeBody = body
                    .replace(username, "[usuario oculto]")
                    .replace(password, "[clave oculta]")
                    .replace(encodedUser, "[usuario oculto]")
                    .replace(encodedPass, "[clave oculta]")
                    .replace(Regex("(?i)(username|password)=([^&\\s\\\"'<>]+)"), "$1=[oculto]")
                    .replace(Regex("[\\r\\n\\t]+"), " ")
                    .take(240)
                val contentType = response.header("Content-Type").orEmpty().take(80)
                val serverHeader = response.header("Server").orEmpty().take(80)
                val detail = listOf(
                    "HTTP ${response.code}",
                    if (contentType.isNotBlank()) "tipo=$contentType" else "",
                    if (serverHeader.isNotBlank()) "servidor=$serverHeader" else "",
                    if (safeBody.isNotBlank()) "respuesta=$safeBody" else ""
                ).filter { it.isNotBlank() }.joinToString("; ")
                error("La API Xtream rechazó la petición: $detail")
            }
            if (body.isBlank()) error("La API Xtream devolvió una respuesta vacía")
            val trimmed = body.trimStart()
            if (trimmed.startsWith("[")) return org.json.JSONArray(body)
            val obj = JSONObject(body)
            if (action.isBlank()) {
                val userInfo = obj.optJSONObject("user_info")
                if (userInfo != null && userInfo.optInt("auth", 1) != 1) {
                    error("El proveedor no ha autorizado el acceso Xtream")
                }
                return org.json.JSONArray()
            }
            error(obj.optString("message").ifBlank { "Respuesta inesperada de la API Xtream" })
        }
    }
    fun categories(action: String): Map<String, String> {
        val array = runCatching { requestJson(action) }.getOrDefault(org.json.JSONArray())
        return buildMap {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("category_id")
                val name = item.optString("category_name")
                if (id.isNotBlank() && name.isNotBlank()) put(id, name)
            }
        }
    }
    try {
        requestJson()
        val liveCategories = categories("get_live_categories")
        val vodCategories = categories("get_vod_categories")
        val seriesCategories = categories("get_series_categories")
        val channels = mutableListOf<TVChannel>()
        fun addStreams(action: String, categoryMap: Map<String, String>, kind: String, required: Boolean) {
            val streams = try {
                requestJson(action)
            } catch (error: Exception) {
                if (required) throw IllegalStateException("No se pudieron cargar los canales en directo: ${error.message}", error)
                return
            }
            for (i in 0 until streams.length()) {
                val item = streams.optJSONObject(i) ?: continue
                val id = item.optString("stream_id")
                if (id.isBlank()) continue
                val title = item.optString("name").ifBlank { "$kind ${channels.size + 1}" }
                val categoryName = categoryMap[item.optString("category_id")].orEmpty()
                val extension = item.optString("container_extension").ifBlank {
                    if (kind == "PELÍCULAS") "mp4" else "ts"
                }
                val pathKind = if (kind == "PELÍCULAS") "movie" else "live"
                val address = "$base/$pathKind/$pathUser/$pathPass/$id.$extension"
                channels.add(TVChannel(
                    name = title,
                    address = address,
                    category = kind,
                    logo = item.optString("stream_icon"),
                    group = categoryName.ifBlank { kind },
                    epgId = item.optString("epg_channel_id")
                ))
            }
        }
        // La TV en directo es el contenido principal: si falla, mostramos el error concreto.
        // VOD y series son complementarios y no deben impedir que aparezcan los canales.
        addStreams("get_live_streams", liveCategories, "TV EN DIRECTO", required = true)
        addStreams("get_vod_streams", vodCategories, "PELÍCULAS", required = false)
        val seriesItems = runCatching { requestJson("get_series") }.getOrDefault(org.json.JSONArray())
        for (i in 0 until seriesItems.length()) {
            val item = seriesItems.optJSONObject(i) ?: continue
            val id = item.optString("series_id")
            if (id.isBlank()) continue
            channels.add(TVChannel(
                name = item.optString("name").ifBlank { "Serie $id" },
                address = "xtream-series://$id",
                category = "SERIES",
                logo = item.optString("cover"),
                group = seriesCategories[item.optString("category_id")].orEmpty().ifBlank { "SERIES" },
                epgId = id
            ))
        }
        if (channels.isEmpty()) error("La API Xtream no devolvió canales en directo. Comprueba el servidor y los permisos de la cuenta.")
        channels
    } finally {
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }
}


private suspend fun downloadXtreamSeriesEpisodes(
    server: String,
    username: String,
    password: String,
    seriesId: String
): List<TVChannel> = withContext(Dispatchers.IO) {
    require(server.isNotBlank() && username.isNotBlank() && password.isNotBlank() && seriesId.isNotBlank()) {
        "Faltan datos para consultar los episodios"
    }
    val base = server.trim().trimEnd('/')
    val apiEndpoint = if (base.endsWith("/player_api.php", true)) base else "$base/player_api.php"
    val encodedUser = java.net.URLEncoder.encode(username, "UTF-8")
    val encodedPass = java.net.URLEncoder.encode(password, "UTF-8")
    val encodedSeriesId = java.net.URLEncoder.encode(seriesId, "UTF-8")
    val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    try {
        val request = okhttp3.Request.Builder()
            .url("$apiEndpoint?username=$encodedUser&password=$encodedPass&action=get_series_info&series_id=$encodedSeriesId")
            .get()
            .header("User-Agent", "TiviMate/4.7.0 (Android 13)")
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Encoding", "identity")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("El proveedor respondió HTTP ${response.code} al consultar la serie")
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) error("El proveedor devolvió los episodios vacíos")
            val json = JSONObject(body)
            val episodes = json.optJSONObject("episodes")
                ?: error("El proveedor no devolvió temporadas para esta serie")
            val result = mutableListOf<TVChannel>()
            val seasonKeys = episodes.keys().asSequence().toList().sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
            for (seasonKey in seasonKeys) {
                val seasonEpisodes = episodes.optJSONArray(seasonKey) ?: continue
                for (index in 0 until seasonEpisodes.length()) {
                    val episode = seasonEpisodes.optJSONObject(index) ?: continue
                    val episodeId = episode.optString("id")
                    if (episodeId.isBlank()) continue
                    val extension = episode.optString("container_extension").ifBlank { "mp4" }
                    val episodeNumber = episode.optString("episode_num").ifBlank { (index + 1).toString() }
                    val title = episode.optString("title").ifBlank { "Episodio $episodeNumber" }
                    val seasonName = "TEMPORADA ${seasonKey.toIntOrNull() ?: seasonKey}"
                    val address = "$base/series/$encodedUser/$encodedPass/$episodeId.$extension"
                    result.add(TVChannel(
                        name = "E$episodeNumber · $title",
                        address = address,
                        category = "SERIES",
                        logo = episode.optJSONObject("info")?.optString("movie_image").orEmpty(),
                        group = seasonName,
                        epgId = episodeId
                    ))
                }
            }
            result
        }
    } finally {
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }
}

private suspend fun downloadM3U(url: String, deviceId: String, deviceKey: String, androidId: String, playlistType: String = "m3u", xtreamServer: String = "", xtreamUsername: String = "", xtreamPassword: String = ""): List<TVChannel> {
    if (playlistType.equals("xtream", ignoreCase = true)) {
        return downloadXtream(xtreamServer, xtreamUsername, xtreamPassword)
    }
    return withContext(Dispatchers.IO) {
        val requestedUrl = url.trim()
        require(requestedUrl.isNotBlank()) { "La URL de la lista está vacía" }

        if (requestedUrl.startsWith("file:")) {
            val file = File(java.net.URI(requestedUrl))
            val parsed = parseM3U(file.readText())
            if (parsed.isEmpty()) error("El archivo no contiene entradas M3U válidas")
            return@withContext parsed
        }

        // OkHttp ofrece una pila HTTP/TLS distinta a HttpURLConnection y maneja
        // mejor negociación TLS, HTTP/2, redirecciones y recuperación de conexión.
        val client = okhttp3.OkHttpClient.Builder()
            .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(40, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val candidateUrls = linkedSetOf(requestedUrl)
        if (requestedUrl.startsWith("http://", ignoreCase = true)) {
            runCatching {
                val original = java.net.URI(requestedUrl)
                candidateUrls.add(java.net.URI("https", original.userInfo, original.host, -1,
                    original.path, original.query, original.fragment).toASCIIString())
            }
        }

        // Un único perfil Android TV evita repetir hasta tres descargas completas
        // cuando el servidor tarda o rechaza la petición.
        // Algunos proveedores aceptan clientes IPTV conocidos y rechazan navegadores genéricos.
        // Se prueban perfiles alternativos solo en la descarga directa; la URL y credenciales no cambian.
        val userAgents = listOf(
            "TiviMate/4.7.0 (Android 13)",
            "IPTVSmartersPro",
            "OTT Navigator/1.7.0.4 (Linux;Android 13)",
            "VLC/3.0.20 LibVLC/3.0.20",
            "Kodi/21.0 (Linux; Android 13; Android TV)",
            "Mozilla/5.0 (Linux; Android 13; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )
        var lastFailure = "No se pudo descargar la lista M3U"

        for (candidate in candidateUrls) {
            for (agent in userAgents) {
                val request = okhttp3.Request.Builder()
                    .url(candidate)
                    .get()
                    .header("User-Agent", agent)
                    .header("Accept", "audio/x-mpegurl, application/vnd.apple.mpegurl, application/x-mpegURL, text/plain, */*")
                    .header("Accept-Encoding", "identity")
                    .header("Connection", "keep-alive")
                    .build()
                try {
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            lastFailure = "El servidor de la lista respondió HTTP ${response.code}"
                            return@use
                        }
                        val responseText = response.body?.string().orEmpty()
                        if (responseText.isBlank()) {
                            lastFailure = "El servidor devolvió una lista vacía (HTTP ${response.code})"
                            return@use
                        }
                        if (responseText.trimStart().startsWith("<")) {
                            lastFailure = "El servidor devolvió una página web en lugar de una lista M3U (HTTP ${response.code})"
                            return@use
                        }
                        val parsed = parseM3U(responseText, response.request.url.toString())
                        if (parsed.isNotEmpty()) return@withContext parsed
                        lastFailure = "La respuesta no contiene entradas M3U válidas (HTTP ${response.code})"
                    }
                } catch (e: Exception) {
                    lastFailure = e.message ?: "Error de conexión al descargar la lista"
                }
            }
        }

        // El proxy se mantiene como respaldo, pero no sustituye la descarga directa.
        try {
            val proxy = URL(PLAYLIST_PROXY_URL).openConnection() as HttpURLConnection
            proxy.connectTimeout = 15000
            proxy.readTimeout = 45000
            proxy.requestMethod = "POST"
            proxy.doOutput = true
            proxy.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            proxy.setRequestProperty("Accept", "audio/x-mpegurl, text/plain, */*")
            try {
                val body = JSONObject().put("url", requestedUrl).put("device_id", deviceId)
                    .put("device_key", deviceKey).put("android_id", androidId).toString()
                proxy.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val status = proxy.responseCode
                val stream = if (status in 200..299) proxy.inputStream else proxy.errorStream
                val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val detail = runCatching { JSONObject(responseText).optString("error") }.getOrNull()
                    error(detail?.takeIf { it.isNotBlank() } ?: "El proxy respondió HTTP $status")
                }
                val parsed = parseM3U(responseText, requestedUrl)
                if (parsed.isNotEmpty()) return@withContext parsed
                error("El proxy no devolvió canales M3U válidos")
            } finally {
                proxy.disconnect()
            }
        } catch (proxyError: Exception) {
            error("No se pudo descargar la lista directamente ($lastFailure) ni mediante el servidor alternativo (" +
                (proxyError.message ?: "error desconocido") + ").")
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
private fun parseM3U(content: String, baseUrl: String? = null): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var name = ""
    var logo = ""
    var group = ""
    var extGroup = ""
    var epgId = ""

    // Acepta atributos entrecomillados o sin comillas, en cualquier orden.
    fun valueOfAttribute(line: String, attribute: String): String {
        val pattern = Regex(
            """(?:^|\s)$attribute\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]*))""",
            RegexOption.IGNORE_CASE
        )
        val match = pattern.find(line) ?: return ""
        return sequenceOf(1, 2, 3).mapNotNull { match.groups[it]?.value }
            .firstOrNull().orEmpty()
    }

    fun displayName(extinf: String): String {
        var quote: Char? = null
        for (index in extinf.indices) {
            val char = extinf[index]
            if (quote == null && (char == '"' || char == '\'')) quote = char
            else if (quote == char) quote = null
            else if (char == ',' && quote == null) return extinf.substring(index + 1).trim()
        }
        return ""
    }

    fun resolveAddress(value: String): String {
        val candidate = value.trim().trim('"', '\'')
        if (candidate.startsWith("http://", true) || candidate.startsWith("https://", true)) return candidate
        if (baseUrl.isNullOrBlank()) return ""
        return runCatching {
            val resolved = java.net.URI(baseUrl).resolve(candidate)
            resolved.takeIf { it.scheme.equals("http", true) || it.scheme.equals("https", true) }
                ?.toASCIIString().orEmpty()
        }.getOrDefault("")
    }

    content.removePrefix("\uFEFF").lineSequence().forEach { rawLine ->
        val line = rawLine.trim().removePrefix("\uFEFF").trim()
        when {
            line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                extGroup = line.substringAfter(":").trim().trim('"', '\'')
            }
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                name = displayName(line)
                logo = valueOfAttribute(line, "tvg-logo")
                group = valueOfAttribute(line, "group-title")
                    .ifBlank { valueOfAttribute(line, "tvg-group") }
                    .ifBlank { extGroup }
                epgId = valueOfAttribute(line, "tvg-id")
            }
            line.isNotBlank() && !line.startsWith("#") -> {
                val address = resolveAddress(line)
                if (address.isNotBlank()) {
                    result.add(
                        TVChannel(
                            name = name.ifBlank { "Contenido ${result.size + 1}" },
                            address = address,
                            category = classifyContent(group, name, address),
                            logo = logo,
                            group = group,
                            epgId = epgId
                        )
                    )
                    name = ""
                    logo = ""
                    group = ""
                    extGroup = ""
                    epgId = ""
                }
            }
        }
    }
    return result
}

private fun classifyContent(
    group: String,
    name: String,
    address: String
): String {
    fun normalized(value: String): String = Normalizer.normalize(
        value.lowercase(Locale.ROOT),
        Normalizer.Form.NFD
    ).replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    val groupText = normalized(group)
    val nameText = normalized(name)

    fun hasWord(text: String, vararg words: String): Boolean {
        val tokens = text.split(" ").filter { it.isNotBlank() }.toSet()
        return words.any { it in tokens }
    }

    val seriesWords = arrayOf("series", "serie", "temporada", "season", "episodio", "episode", "capitulo", "shows")
    val movieWords = arrayOf("peliculas", "movies", "movie", "vod", "cine", "films", "film", "estrenos", "documentales")
    val sportsWords = arrayOf("deportes", "deporte", "sports", "sport", "futbol", "football", "soccer", "liga", "champions", "nba", "tenis", "tennis", "f1", "motogp", "golf", "rugby", "baloncesto", "basket", "beinsport", "dazn")
    val liveWords = arrayOf("tv", "live", "directo", "canales", "iptv", "general", "internacional", "locales", "nacionales")

    // La carpeta M3U manda sobre el nombre del canal y sobre la URL.
    // Nunca se usa la extensión .mp4/.mkv: también puede aparecer en enlaces de TV en directo.
    if (groupText.isNotBlank()) {
        if (hasWord(groupText, *seriesWords)) return "SERIES"
        if (hasWord(groupText, *movieWords)) return "PELÍCULAS"
        if (hasWord(groupText, *sportsWords)) return "DEPORTES"
        if (hasWord(groupText, *liveWords)) return "TV EN DIRECTO"
        // Una carpeta que no identifica VOD se mantiene en TV en directo.
        return "TV EN DIRECTO"
    }

    if (hasWord(nameText, *seriesWords)) return "SERIES"
    if (hasWord(nameText, *movieWords)) return "PELÍCULAS"
    if (hasWord(nameText, *sportsWords)) return "DEPORTES"
    return "TV EN DIRECTO"
}
/*
 * Normaliza nombres para comparar canales.
 */
private fun normalizeChannelName(value: String): String {
    return Normalizer.normalize(
        value.lowercase(Locale.ROOT),
        Normalizer.Form.NFD
    )
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("\\b(hd|fhd|uhd|4k|sd)\\b"), "")
        .replace(Regex("[^a-z0-9]"), "")
        .trim()
}

private fun epgLookupKey(channel: TVChannel): String {
    return channel.epgId.trim().ifBlank {
        channel.name
    }
}

/*
 * Busca primero una coincidencia exacta normalizada.
 * Si no la encuentra, intenta una coincidencia parcial.
 */
private fun findEpgChannel(
    channelName: String,
    epgNames: Map<String, String>
): String? {
    val target = normalizeChannelName(channelName)
    if (target.isBlank()) return null

    epgNames[target]?.let { return it }

    return epgNames.entries
        .filter { (name, _) ->
            name.length >= 5 &&
                (name.contains(target) || target.contains(name))
        }
        .maxByOrNull { (name, _) ->
            minOf(name.length, target.length)
        }
        ?.value
}

/*
 * Descarga y procesa la guía XMLTV.
 * Admite XML normal y XML comprimido en GZIP.
 */
private suspend fun downloadEpg(
    url: String,
    channels: List<TVChannel>
): Map<String, EpgSchedule> {
    return withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 30000
        connection.readTimeout = 60000
        connection.requestMethod = "GET"

        try {
            val rawStream = connection.inputStream

            val inputStream = if (
                url.lowercase(Locale.ROOT)
                    .substringBefore("?")
                    .endsWith(".gz")
            ) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }

            val epgNames = mutableMapOf<String, String>()
            val schedulesByEpgId = mutableMapOf<String, EpgSchedule>()

            try {
                val parser = Xml.newPullParser()
                parser.setInput(inputStream, "UTF-8")

                val now = System.currentTimeMillis()

                var event = parser.eventType
                var currentEpgChannel = ""
                var inProgram = false
                var programChannel = ""
                var programStart = 0L
                var programStop = 0L
                var programTitle = ""
                var programDescription = ""

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name) {
                                "channel" -> {
                                    currentEpgChannel =
                                        parser.getAttributeValue(null, "id") ?: ""
                                }

                                "display-name" -> {
                                    if (currentEpgChannel.isNotBlank()) {
                                        val displayName = parser.nextText()
                                        val normalized =
                                            normalizeChannelName(displayName)

                                        if (normalized.isNotBlank()) {
                                            epgNames.putIfAbsent(
                                                normalized,
                                                currentEpgChannel
                                            )
                                        }
                                    }
                                }

                                "programme" -> {
                                    inProgram = true

                                    programChannel =
                                        parser.getAttributeValue(null, "channel") ?: ""

                                    programStart = parseXmltvDate(
                                        parser.getAttributeValue(null, "start") ?: ""
                                    )

                                    programStop = parseXmltvDate(
                                        parser.getAttributeValue(null, "stop") ?: ""
                                    )

                                    programTitle = ""
                                    programDescription = ""
                                }

                                "title" -> {
                                    if (inProgram) {
                                        programTitle = parser.nextText()
                                    }
                                }

                                "desc" -> {
                                    if (inProgram) {
                                        programDescription = parser.nextText()
                                    }
                                }
                            }
                        }

                        XmlPullParser.END_TAG -> {
                            if (parser.name == "channel") {
                                currentEpgChannel = ""
                            }

                            if (parser.name == "programme" && inProgram) {
                                if (
                                    programChannel.isNotBlank() &&
                                    programStart > 0L &&
                                    programStop > programStart
                                ) {
                                    val program = EpgProgram(
                                        title = programTitle,
                                        description = programDescription,
                                        start = programStart,
                                        stop = programStop
                                    )

                                    val old = schedulesByEpgId[programChannel]

                                    val current = if (
                                        programStart <= now &&
                                        programStop > now
                                    ) {
                                        program
                                    } else {
                                        old?.current
                                    }

                                    val nextCandidate =
                                        if (programStart > now) program else null

                                    val oldNext = old?.next

                                    val next = when {
                                        nextCandidate == null -> oldNext
                                        oldNext == null -> nextCandidate
                                        nextCandidate.start < oldNext.start ->
                                            nextCandidate
                                        else -> oldNext
                                    }

                                    schedulesByEpgId[programChannel] =
                                        EpgSchedule(
                                            current = current,
                                            next = next
                                        )
                                }

                                inProgram = false
                            }
                        }
                    }

                    event = parser.next()
                }
            } finally {
                inputStream.close()
            }

            val result = mutableMapOf<String, EpgSchedule>()

            channels.forEach { channel ->
                val key = epgLookupKey(channel)

                val matchedId = if (channel.epgId.isNotBlank()) {
                    channel.epgId.takeIf {
                        schedulesByEpgId.containsKey(it)
                    } ?: findEpgChannel(channel.name, epgNames)
                } else {
                    findEpgChannel(channel.name, epgNames)
                }

                if (matchedId != null) {
                    val schedule = schedulesByEpgId[matchedId]

                    if (schedule != null) {
                        result[key] = schedule
                    }
                }
            }

            result
        } finally {
            connection.disconnect()
        }
    }
}

/*
 * Convierte fechas XMLTV a milisegundos.
 */
private fun parseXmltvDate(value: String): Long {
    if (value.isBlank()) return 0L

    val formats = listOf(
        SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US),
        SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
    )

    for (format in formats) {
        try {
            format.isLenient = false

            if (format.toPattern() == "yyyyMMddHHmmss") {
                format.timeZone = TimeZone.getDefault()
            }

            val date = format.parse(value.trim())

            if (date != null) {
                return date.time
            }
        } catch (_: Exception) {
            // Prueba el siguiente formato.
        }
    }

    return 0L
}

private suspend fun syncDevice(
    deviceId: String,
    deviceKey: String,
    androidId: String,
    pairingCode: String
): DeviceSyncResult {
    return withContext(Dispatchers.IO) {
        require(androidId.matches(Regex("""[a-fA-F0-9]{16,64}"""))) {
            "No se pudo identificar este dispositivo Android"
        }

        val connection = URL(SYNC_URL).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")

        try {
            val body = JSONObject()
                .put("device_id", deviceId)
                .put("device_key", deviceKey)
                .put("android_id", androidId)
                .put("pairing_code", pairingCode)
                .toString()

            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }

            if (responseCode !in 200..299) {
                val errorJson = runCatching { JSONObject(response) }.getOrNull()
                error(errorJson?.optString("error")?.takeIf { it.isNotBlank() } ?: "Servidor respondió $responseCode")
            }

            val json = JSONObject(response)
            if (json.optBoolean("pairing_pending", false)) return@withContext DeviceSyncResult("", "", "", pairingPending = true)
            val name = json.optString("playlist_name")
            val playlist = json.optString("playlist_url")
            val epg = json.optString("epg_url")
            val syncedPlaylists = buildList {
                val array = json.optJSONArray("playlists")
                if (array != null) {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val itemUrl = item.optString("url")
                        if (itemUrl.isNotBlank()) add(SavedPlaylist(item.optString("name").ifBlank { "Lista ${index + 1}" }, itemUrl))
                    }
                }
                if (isEmpty() && playlist.isNotBlank()) add(SavedPlaylist(name.ifBlank { "Lista principal" }, playlist))
            }
            require(playlist.isNotBlank()) { "No hay una lista principal asignada" }
            val returnedId = json.optString("device_id")
            val returnedKey = json.optString("device_key")
            require(returnedId.isNotBlank() && returnedKey.isNotBlank()) { "El servidor no devolvió los códigos del dispositivo" }

            DeviceSyncResult(name, playlist, epg, returnedId, returnedKey, playlists = syncedPlaylists, playlistType = json.optString("playlist_type", "m3u"), xtreamServer = json.optString("xtream_server"), xtreamUsername = json.optString("xtream_username"), xtreamPassword = json.optString("xtream_password"))
        } finally {
            connection.disconnect()
        }
    }
}

private fun isVpnActive(context: Context): Boolean {
    val manager = context.getSystemService(
        Context.CONNECTIVITY_SERVICE
    ) as ConnectivityManager

    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false

    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
}

@Composable
private fun SidebarNavigationItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = text,
        color = White,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) PanelSelected else Color.Transparent,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        fontSize = 14.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
    )
}
