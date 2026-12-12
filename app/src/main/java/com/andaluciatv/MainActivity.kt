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
                        "INICIO" -> HomeScreen(
                            onSection = { currentSection = it },
                            playlistName = playlistName,
                            channelCount = liveChannels.size
                        )

                        "TV EN DIRECTO" -> ChannelScreen(
                            title = "TV EN DIRECTO",
                            channels = liveChannels,
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            showFolders = true,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            epgPrograms = epgPrograms,
                            epgLoading = epgLoading,
                            epgMessage = epgMessage,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { selectedChannel = it },
                            onFavorite = { channel ->
                                favorites =
                                    if (favorites.contains(channel.address)) {
                                        favorites - channel.address
                                    } else {
                                        favorites + channel.address
                                    }
                            }
                        )

                        "PELÍCULAS" -> ChannelScreen(
                            title = "PELÍCULAS",
                            channels = movies,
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
                            onFavorite = { channel ->
                                favorites =
                                    if (favorites.contains(channel.address)) {
                                        favorites - channel.address
                                    } else {
                                        favorites + channel.address
                                    }
                            }
                        )

                        "SERIES" -> ChannelScreen(
                            title = "SERIES",
                            channels = series,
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
                            onFavorite = { channel ->
                                favorites =
                                    if (favorites.contains(channel.address)) {
                                        favorites - channel.address
                                    } else {
                                        favorites + channel.address
                                    }
                            }
                        )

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
                            onFavorite = { channel ->
                                favorites =
                                    if (favorites.contains(channel.address)) {
                                        favorites - channel.address
                                    } else {
                                        favorites + channel.address
                                    }
                            }
                        )

                        "CAMBIAR LISTA" -> PlaylistScreen(
                            playlistUrl = playlistUrl,
                            onUrlChange = { playlistUrl = it },
                            onLoad = {
                                saveSettings()
                                loadPlaylist(playlistUrl)
                            },
                            onSync = { syncPlaylist() },
                            loading = loading,
                            message = message
                        )

                        "FAVORITOS" -> ChannelScreen(
                            title = "FAVORITOS",
                            channels = channels.filter {
                                favorites.contains(it.address)
                            },
                            selectedChannel = selectedChannel,
                            favorites = favorites,
                            exoPlayer = exoPlayer,
                            fullscreen = fullscreen,
                            onFullscreen = {
                                showExitButton = true
                                fullscreen = true
                            },
                            onSelect = { selectedChannel = it },
                            onFavorite = { channel ->
                                favorites = favorites - channel.address
                            }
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

                        "AJUSTES" -> SettingsScreen(
                            deviceId = deviceId,
                            deviceKey = deviceKey,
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
                                if (!deviceId.matches(Regex("""\d{6}"""))) {
                                    message = "Device ID debe tener exactamente 6 dígitos"
                                } else if (!deviceKey.matches(Regex("""\d{6}"""))) {
                                    message = "Device KEY debe tener exactamente 6 dígitos"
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
                        text = "¿Está seguro de que desea salir de ANDALUCÍA TV?",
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
                            color = GreenLight,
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
                        Text("CANCELAR", color = White)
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
    channelCount: Int
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "BIENVENIDO A",
                    color = Muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "ANDALUCÍA TV",
                    color = White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Text(
                "TU TELEVISIÓN",
                color = GreenLight,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.25f),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1.5f)
                    .fillMaxHeight()
                    .background(PanelSelected, RoundedCornerShape(18.dp))
                    .clickable { onSection("TV EN DIRECTO") }
                    .padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "AHORA EN TU TELEVISIÓN",
                        color = GreenLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "TV EN DIRECTO",
                        color = White,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "$channelCount canales disponibles",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }

                Text(
                    "▶  VER CANALES",
                    color = White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(Green, RoundedCornerShape(8.dp))
                        .padding(horizontal = 18.dp, vertical = 11.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTile(
                    title = "PELÍCULAS",
                    subtitle = "Cine y estrenos",
                    modifier = Modifier.weight(1f),
                    symbol = "▶"
                ) {
                    onSection("PELÍCULAS")
                }

                HomeTile(
                    title = "SERIES",
                    subtitle = "Tus series favoritas",
                    modifier = Modifier.weight(1f),
                    symbol = "▣"
                ) {
                    onSection("SERIES")
                }

                HomeTile(
                    title = "DEPORTES",
                    subtitle = "Deporte en directo",
                    modifier = Modifier.weight(1f),
                    symbol = "⚽"
                ) {
                    onSection("DEPORTES")
                }
            }

            Column(
                modifier = Modifier
                    .weight(0.8f)
                    .fillMaxHeight()
                    .background(Panel, RoundedCornerShape(18.dp))
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(android.R.drawable.ic_menu_view),
                    contentDescription = "Logo ANDALUCÍA TV",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(125.dp),
                    contentScale = ContentScale.Fit
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    "ANDALUCÍA TV",
                    color = White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )

                Text(
                    "ENTRETENIMIENTO",
                    color = GreenLight,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Text(
            "ACCESO RÁPIDO",
            color = White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeTile(
                "FAVORITOS",
                "Tus canales guardados",
                Modifier.weight(1f),
                "★"
            ) {
                onSection("FAVORITOS")
            }

            HomeTile(
                "CAMBIAR LISTA",
                playlistName.ifBlank { "Configurar lista IPTV" },
                Modifier.weight(1f),
                "▤"
            ) {
                onSection("CAMBIAR LISTA")
            }

            HomeTile(
                "VPN",
                "Conexión segura",
                Modifier.weight(1f),
                "◆"
            ) {
                onSection("VPN")
            }

            HomeTile(
                "AJUSTES",
                "Configuración",
                Modifier.weight(1f),
                "⚙"
            ) {
                onSection("AJUSTES")
            }
        }
    }
}

@Composable
private fun HomeTile(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    symbol: String = "",
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(15.dp),
        verticalArrangement = Arrangement.Center
    ) {
        if (symbol.isNotBlank()) {
            Text(
                symbol,
                color = GreenLight,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
        }

        Text(
            title,
            color = White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(5.dp))

        Text(
            subtitle,
            color = Muted,
            fontSize = 11.sp,
            maxLines = 2
        )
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
    onSelect: (TVChannel) -> Unit,
    onFavorite: (TVChannel) -> Unit,
    epgPrograms: Map<String, EpgSchedule> = emptyMap(),
    epgLoading: Boolean = false,
    epgMessage: String = ""
) {
    var selectedFolder by rememberSaveable(title) {
        mutableStateOf<String?>(null)
    }

    val folders = remember(channels) {
        channels.groupBy {
            it.group.trim().ifBlank { "SIN CARPETA" }
        }.toList()
    }

    val visibleChannels =
        if (showFolders && selectedFolder != null) {
            folders.firstOrNull { it.first == selectedFolder }
                ?.second.orEmpty()
        } else {
            channels
        }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1.15f)
                .fillMaxHeight()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        title,
                        color = White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Text(
                        "${channels.size} contenidos",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }

                if (showFolders && selectedFolder != null) {
                    Text(
                        "‹ CARPETAS",
                        color = GreenLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { selectedFolder = null }
                            .padding(8.dp)
                    )
                }
            }

            if (channels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No se encontraron contenidos.",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }
            } else if (showFolders && selectedFolder == null) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 145.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(items = folders, key = { it.first }) { folder ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(105.dp)
                                .background(Panel, RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedFolder = folder.first
                                }
                                .padding(13.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "📁",
                                fontSize = 25.sp
                            )

                            Spacer(Modifier.height(5.dp))

                            Text(
                                folder.first,
                                color = White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2
                            )

                            Text(
                                "${folder.second.size} contenidos",
                                color = GreenLight,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 145.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(
                        items = visibleChannels,
                        key = { it.address }
                    ) { channel ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(105.dp)
                                .background(
                                    if (selectedChannel?.address == channel.address) {
                                        PanelSelected
                                    } else {
                                        Panel
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    onSelect(channel)
                                }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "▶",
                                    color = GreenLight,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    if (favorites.contains(channel.address)) "★" else "☆",
                                    color = GreenLight,
                                    fontSize = 20.sp,
                                    modifier = Modifier.clickable {
                                        onFavorite(channel)
                                    }
                                )
                            }

                            Text(
                                channel.name,
                                color = White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            PlayerScreen(
                channel = selectedChannel,
                exoPlayer = exoPlayer,
                fullscreen = fullscreen,
                onFullscreen = onFullscreen
            )

            Spacer(Modifier.height(12.dp))

            Text(
                selectedChannel?.name ?: "Selecciona un contenido",
                color = White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2
            )

            if (title == "TV EN DIRECTO" && selectedChannel != null) {
                Spacer(Modifier.height(10.dp))

                EpgInfo(
                    channel = selectedChannel,
                    schedule = epgPrograms[epgLookupKey(selectedChannel)],
                    loading = epgLoading,
                    message = epgMessage
                )
            }
        }
    }
}

@Composable
private fun EpgInfo(
    channel: TVChannel,
    schedule: EpgSchedule?,
    loading: Boolean,
    message: String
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
            color = GreenLight,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )

        when {
            loading -> {
                Text(
                    "Descargando programación...",
                    color = Muted,
                    fontSize = 13.sp
                )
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
                    Text(
                        "AHORA",
                        color = GreenLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        program.title,
                        color = White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "${formatProgramTime(program.start)} - ${formatProgramTime(program.stop)}",
                        color = Muted,
                        fontSize = 12.sp
                    )

                    if (program.description.isNotBlank()) {
                        Text(
                            program.description,
                            color = Muted,
                            fontSize = 12.sp,
                            maxLines = 3
                        )
                    }
                } ?: Text(
                    "No se ha encontrado el programa actual.",
                    color = Muted,
                    fontSize = 13.sp
                )

                schedule.next?.let { program ->
                    Spacer(Modifier.height(4.dp))

                    Text(
                        "A CONTINUACIÓN",
                        color = GreenLight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        program.title,
                        color = White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )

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

private fun formatProgramTime(timestamp: Long): String {
    return SimpleDateFormat(
        "HH:mm",
        Locale.getDefault()
    ).format(Date(timestamp))
}

@Composable
private fun PlayerScreen(
    channel: TVChannel?,
    exoPlayer: ExoPlayer,
    fullscreen: Boolean,
    onFullscreen: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black, RoundedCornerShape(10.dp))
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
                    playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            )

            if (channel != null) {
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
    playlistUrl: String,
    onUrlChange: (String) -> Unit,
    onLoad: () -> Unit,
    onSync: () -> Unit,
    loading: Boolean,
    message: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        Text(
            "CAMBIAR LISTA",
            color = White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            "Introduce la dirección de tu lista M3U",
            color = Muted
        )

        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(
                color = Color.White,
                fontSize = 16.sp
            )
        ) {
            OutlinedTextField(
                value = playlistUrl,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(
                    color = Color.White,
                    fontSize = 16.sp
                ),
                label = {
                    Text("URL M3U", color = Color.White)
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    disabledTextColor = Color.White,
                    cursorColor = GreenLight,
                    focusedBorderColor = GreenLight,
                    unfocusedBorderColor = Green,
                    focusedLabelColor = GreenLight,
                    unfocusedLabelColor = Muted
                )
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onLoad,
                enabled = !loading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Green
                )
            ) {
                Text("CARGAR LISTA", color = White)
            }

            Button(
                onClick = onSync,
                enabled = !loading,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Green
                )
            ) {
                Text("SINCRONIZAR", color = White)
            }
        }

        if (message.isNotBlank()) {
            Text(message, color = GreenLight)
        }
    }
}

@Composable
private fun SettingsScreen(
    deviceId: String,
    deviceKey: String,
    onDeviceIdChange: (String) -> Unit,
    onDeviceKeyChange: (String) -> Unit,
    onSave: () -> Unit,
    message: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "AJUSTES",
            color = White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(
                color = Color.White,
                fontSize = 16.sp
            )
        ) {
            OutlinedTextField(
                value = deviceId,
                onValueChange = onDeviceIdChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(
                    color = Color.White,
                    fontSize = 16.sp
                ),
                label = {
                    Text("Device ID (6 dígitos)", color = Color.White)
                },
                supportingText = {
                    Text(
                        "Introduce exactamente 6 números",
                        color = Muted
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    disabledTextColor = Color.White,
                    cursorColor = GreenLight,
                    focusedBorderColor = GreenLight,
                    unfocusedBorderColor = Green,
                    focusedLabelColor = GreenLight,
                    unfocusedLabelColor = Muted
                )
            )

            OutlinedTextField(
                value = deviceKey,
                onValueChange = onDeviceKeyChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = LocalTextStyle.current.copy(
                    color = Color.White,
                    fontSize = 16.sp
                ),
                label = {
                    Text("Device KEY (6 dígitos)", color = Color.White)
                },
                supportingText = {
                    Text(
                        "Introduce exactamente 6 números",
                        color = Muted
                    )
                },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    disabledTextColor = Color.White,
                    cursorColor = GreenLight,
                    focusedBorderColor = GreenLight,
                    unfocusedBorderColor = Green,
                    focusedLabelColor = GreenLight,
                    unfocusedLabelColor = Muted
                )
            )
        }

        Button(
            onClick = onSave,
            colors = ButtonDefaults.buttonColors(
                containerColor = Green
            )
        ) {
            Text("GUARDAR", color = White)
        }

        if (message.isNotBlank()) {
            Text(message, color = GreenLight)
        }
    }
}

@Composable
private fun VPNScreen(
    vpnActive: Boolean,
    onCheck: () -> Unit,
    onOpenSurfshark: () -> Unit,
    message: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        Text(
            "VPN",
            color = White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        Text(
            if (vpnActive) "VPN ACTIVA" else "VPN DESCONECTADA",
            color = if (vpnActive) GreenLight else Muted,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )

        Button(
            onClick = onOpenSurfshark,
            colors = ButtonDefaults.buttonColors(
                containerColor = Green
            )
        ) {
            Text("ABRIR SURFSHARK", color = White)
        }

        Button(
            onClick = onCheck,
            colors = ButtonDefaults.buttonColors(
                containerColor = Green
            )
        ) {
            Text("COMPROBAR VPN", color = White)
        }

        if (message.isNotBlank()) {
            Text(message, color = GreenLight)
        }
    }
}private suspend fun downloadM3U(url: String): List<TVChannel> {
    return withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.requestMethod = "GET"

        try {
            val text = connection.inputStream.bufferedReader().use {
                it.readText()
            }
            parseM3U(text)
        } finally {
            connection.disconnect()
        }
    }
}

private fun parseM3U(content: String): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var name = ""
    var logo = ""
    var group = ""
    var epgId = ""

    content.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()

        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                name = line.substringAfterLast(",").trim()

                logo = Regex("tvg-logo=\"([^\"]*)\"")
                    .find(line)?.groupValues?.getOrNull(1) ?: ""

                group = Regex("group-title=\"([^\"]*)\"")
                    .find(line)?.groupValues?.getOrNull(1) ?: ""

                epgId = Regex("tvg-id=\"([^\"]*)\"")
                    .find(line)?.groupValues?.getOrNull(1) ?: ""
            }

            line.isNotBlank() &&
                !line.startsWith("#") &&
                (line.startsWith("http://") || line.startsWith("https://")) -> {

                val category = classifyContent(group, name, line)

                result.add(
                    TVChannel(
                        name = name.ifBlank {
                            "Contenido ${result.size + 1}"
                        },
                        address = line,
                        category = category,
                        logo = logo,
                        group = group,
                        epgId = epgId
                    )
                )

                name = ""
                logo = ""
                group = ""
                epgId = ""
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
    val text = "$group $name $address"
        .lowercase(Locale.ROOT)
        .replace("_", " ")
        .replace("-", " ")

    fun containsAny(vararg words: String): Boolean {
        return words.any { text.contains(it) }
    }

    if (containsAny(
            "series", "serie", "temporada", "season", "episodio",
            "episode", "capitulo", "capítulo", "tv shows", "tvshow"
        )
    ) {
        return "SERIES"
    }

    if (containsAny(
            "peliculas", "películas", "movies", "movie", "vod",
            "cine", "films", "film", "estrenos", "documentales",
            ".mkv", ".avi", ".mp4"
        )
    ) {
        return "PELÍCULAS"
    }

    if (containsAny(
            "deportes", "deporte", "sports", "sport", "futbol",
            "fútbol", "football", "soccer", "liga", "champions",
            "europa league", "nba", "tenis", "tennis", "formula 1",
            "f1", "moto gp", "motogp", "golf", "rugby",
            "baloncesto", "basket", "beinsport", "dazn"
        )
    ) {
        return "DEPORTES"
    }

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
    deviceKey: String
): Triple<String, String, String> {
    return withContext(Dispatchers.IO) {
        require(deviceId.matches(Regex("""\d{6}"""))) {
            "Device ID debe tener exactamente 6 dígitos"
        }

        require(deviceKey.matches(Regex("""\d{6}"""))) {
            "Device KEY debe tener exactamente 6 dígitos"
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
                .toString()

            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode

            val stream =
                if (responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

            val response = stream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                error("Servidor respondió $responseCode: $response")
            }

            val json = JSONObject(response)
            val name = json.optString("playlist_name")
            val playlist = json.optString("playlist_url")
            val epg = json.optString("epg_url")

            require(playlist.isNotBlank()) {
                "No hay una lista asignada"
            }

            Triple(name, playlist, epg)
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
    val symbol = when (text) {
        "INICIO" -> "⌂"
        "TV EN DIRECTO" -> "▣"
        "PELÍCULAS" -> "▶"
        "SERIES" -> "▤"
        "DEPORTES" -> "⚽"
        "FAVORITOS" -> "★"
        "CAMBIAR LISTA" -> "☷"
        "VPN" -> "◆"
        "AJUSTES" -> "⚙"
        else -> "•"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) Color(0xFF351014)
                else Color.Transparent,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = symbol,
            color = if (selected) Color(0xFFFF303A)
                    else Color(0xFFAAAAAA),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(34.dp)
        )

        Text(
            text = text,
            color = if (selected) Color.White
                    else Color(0xFFCCCCCC),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.ExtraBold
                         else FontWeight.Medium
        )
    }
}

    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) PanelSelected else Color.Transparent,
                RoundedCornerShape(9.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(25.dp)
                    .background(GreenLight, RoundedCornerShape(4.dp))
            )

            Spacer(Modifier.width(10.dp))
        }

        Text(
            text = text,
            color = if (selected) GreenLight else White,
            fontSize = 13.sp,
            fontWeight = if (selected) {
                FontWeight.ExtraBold
            } else {
                FontWeight.Medium
            }
        )
    }
}
