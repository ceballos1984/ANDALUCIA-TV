package com.andaluciatv

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Xml
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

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

private const val SYNC_URL =
    "https://tutpauxzvhwykcqxpnqt.supabase.co/functions/v1/sync-playlist"

private const val SURFSHARK_PACKAGE =
    "com.surfshark.vpnclient.android"

private val Green = Color(0xFFE50914)
private val GreenLight = Color(0xFFFF303A)
private val Dark = Color(0xFF080808)
private val Panel = Color(0xFF191919)
private val PanelSelected = Color(0xFF351014)
private val White = Color.White
private val Muted = Color(0xFFBDBDBD)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AndaluciaTV()
        }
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

    var deviceId by rememberSaveable {
        mutableStateOf(preferences.getString("device_id", "") ?: "")
    }
    var deviceKey by rememberSaveable {
        mutableStateOf(preferences.getString("device_key", "") ?: "")
    }
    var playlistUrl by rememberSaveable {
        mutableStateOf(preferences.getString("playlist_url", "") ?: "")
    }
    var playlistName by rememberSaveable {
        mutableStateOf(preferences.getString("playlist_name", "") ?: "")
    }
    var epgUrl by rememberSaveable {
        mutableStateOf(preferences.getString("epg_url", "") ?: "")
    }

    var channels by remember {
        mutableStateOf<List<TVChannel>>(emptyList())
    }
    var selectedChannel by remember {
        mutableStateOf<TVChannel?>(null)
    }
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
        mutableStateOf(setOf<String>())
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
    var showExitDialog by rememberSaveable {
        mutableStateOf(false)
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    BackHandler(enabled = fullscreen) {
        fullscreen = false
        showExitButton = true
    }

    BackHandler(enabled = !fullscreen) {
        showExitDialog = true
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

    LaunchedEffect(selectedChannel?.address) {
        val channel = selectedChannel

        if (channel != null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(channel.address))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    LaunchedEffect(fullscreen) {
        showExitButton = true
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

    fun saveSettings() {
        preferences.edit()
            .putString("device_id", deviceId)
            .putString("device_key", deviceKey)
            .putString("playlist_url", playlistUrl)
            .putString("playlist_name", playlistName)
            .putString("epg_url", epgUrl)
            .apply()
    }

    fun loadPlaylist(url: String) {
        scope.launch {
            loading = true
            message = "Cargando lista..."

            try {
                val result = withContext(Dispatchers.IO) {
                    downloadM3U(url)
                }

                channels = result
                selectedChannel = null
                fullscreen = false
                playlistUrl = url
                epgPrograms = emptyMap()
                saveSettings()

                message = if (result.isEmpty()) {
                    "No se encontraron contenidos"
                } else {
                    "Lista cargada: ${result.size} contenidos"
                }

                if (epgUrl.isNotBlank() && result.isNotEmpty()) {
                    epgLoading = true
                    epgMessage = "Descargando guía de programación..."

                    try {
                        val guide = withContext(Dispatchers.IO) {
                            downloadEpg(epgUrl, result)
                        }

                        epgPrograms = guide

                        epgMessage = if (guide.isEmpty()) {
                            "Guía descargada, pero no se encontraron coincidencias con los canales."
                        } else {
                            "Guía EPG cargada correctamente."
                        }
                    } catch (e: Exception) {
                        epgMessage = "No se pudo cargar la guía: ${e.message}"
                    } finally {
                        epgLoading = false
                    }
                } else {
                    epgMessage = if (epgUrl.isBlank()) {
                        "No hay una URL EPG configurada."
                    } else {
                        "No hay canales para consultar."
                    }
                }
            } catch (e: Exception) {
                message = "Error al cargar la lista: ${e.message}"
            }

            loading = false
        }
    }

    fun syncPlaylist() {
        scope.launch {
            loading = true
            message = "Sincronizando..."

            try {
                val result = withContext(Dispatchers.IO) {
                    syncDevice(deviceId, deviceKey)
                }

                playlistName = result.first
                playlistUrl = result.second
                epgUrl = result.third
                saveSettings()
                loadPlaylist(result.second)
            } catch (e: Exception) {
                message = "Error de sincronización: ${e.message}"
                loading = false
            }
        }
    }

    val liveChannels = channels.filter {
        it.category == "TV EN DIRECTO"
    }
    val movies = channels.filter {
        it.category == "PELÍCULAS"
    }
    val series = channels.filter {
        it.category == "SERIES"
    }
    val sports = channels.filter {
        it.category == "DEPORTES"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Dark)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Dark
        ) {
            Row(Modifier.fillMaxSize()) {

                // MENÚ LATERAL NUEVO CON EL LOGO DE LA APP
                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF090909))
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Image(
                        painter = painterResource(android.R.drawable.ic_menu_view),
                        contentDescription = "Logo ANDALUCÍA TV",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(105.dp)
                            .padding(8.dp),
                        contentScale = ContentScale.Fit
                    )

                    Text(
                        "ANDALUCÍA TV",
                        color = White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    listOf(
                        "INICIO",
                        "TV EN DIRECTO",
                        "PELÍCULAS",
                        "SERIES",
                        "DEPORTES",
                        "FAVORITOS",
                        "CAMBIAR LISTA",
                        "VPN",
                        "AJUSTES"
                    ).forEach { section ->
                        SidebarNavigationItem(
                            text = section,
                            selected = currentSection == section,
                            onClick = {
                                currentSection = section
                            }
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Dark)
                        .padding(22.dp)
                ) {
                    when (currentSection) {
       
@Composable
private fun HomeScreen(
    onSectionClick: (String) -> Unit
) {
    val sections = listOf(
        Triple("TV EN DIRECTO", "Canales de televisión", "▣"),
        Triple("PELÍCULAS", "Películas a la carta", "▶"),
        Triple("SERIES", "Series y temporadas", "▤"),
        Triple("DEPORTES", "Deportes en directo", "⚽"),
        Triple("FAVORITOS", "Tus contenidos favoritos", "★"),
        Triple("CAMBIAR LISTA", "Gestionar listas M3U", "☷"),
        Triple("VPN", "Conexión segura", "◆"),
        Triple("AJUSTES", "Configurar aplicación", "⚙")
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF080808))
    ) {
        Column(
            modifier = Modifier
                .width(220.dp)
                .fillMaxHeight()
                .background(Color(0xFF101010))
                .padding(18.dp)
        ) {
            Text(
                "ANDALUCÍA",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                "TV",
                color = Color(0xFFE50914),
                fontSize = 29.sp,
                fontWeight = FontWeight.Black
            )

            Spacer(Modifier.height(35.dp))

            sections.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .background(
                            Color(0xFF191919),
                            RoundedCornerShape(9.dp)
                        )
                        .clickable {
                            onSectionClick(item.first)
                        }
                        .padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.third,
                        color = Color(0xFFFF303A),
                        fontSize = 21.sp,
                        modifier = Modifier.width(35.dp)
                    )
                    Text(
                        item.first,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(25.dp)
        ) {
            Text(
                "BIENVENIDO A ANDALUCÍA TV",
                color = Color.White,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Text(
                "Todo tu entretenimiento en un solo lugar",
                color = Color(0xFFAAAAAA),
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 7.dp, bottom = 25.dp)
            )

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 155.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
                verticalArrangement = Arrangement.spacedBy(15.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(sections.take(5)) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(155.dp)
                            .background(
                                Color(0xFF191919),
                                RoundedCornerShape(13.dp)
                            )
                            .clickable {
                                onSectionClick(item.first)
                            }
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            item.third,
                            color = Color(0xFFFF303A),
                            fontSize = 35.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            item.first,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            item.second,
                            color = Color(0xFFAAAAAA),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}
