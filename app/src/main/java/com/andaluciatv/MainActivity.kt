
package com.andaluciatv

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class TVChannel(
    val name: String,
    val address: String,
    val category: String = "TV EN DIRECTO",
    val logo: String = "",
    val group: String = ""
)

private const val SYNC_URL =
    "https://tutpauxzvhwykcqxpnqt.supabase.co/functions/v1/sync-playlist"

private val Green = Color(0xFF526B59)
private val GreenLight = Color(0xFF718776)
private val Dark = Color(0xFF090D0B)
private val Panel = Color(0xFF18211B)
private val PanelSelected = Color(0xFF26372B)
private val White = Color.White
private val Muted = Color(0xFFB7C0B9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AndaluciaTV() }
    }
}

@Composable
fun AndaluciaTV() {
    val context = LocalContext.current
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
    var channels by remember { mutableStateOf<List<TVChannel>>(emptyList()) }
    var selectedChannel by remember { mutableStateOf<TVChannel?>(null) }
    var currentSection by rememberSaveable { mutableStateOf("INICIO") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var favorites by rememberSaveable { mutableStateOf(setOf<String>()) }
    var vpnActive by remember { mutableStateOf(false) }

    fun saveSettings() {
        preferences.edit()
            .putString("device_id", deviceId)
            .putString("device_key", deviceKey)
            .putString("playlist_url", playlistUrl)
            .putString("playlist_name", playlistName)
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
                playlistUrl = url
                saveSettings()
                message = if (result.isEmpty()) {
                    "No se encontraron contenidos"
                } else {
                    "Lista cargada: ${result.size} contenidos"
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
                saveSettings()
                loadPlaylist(result.second)
            } catch (e: Exception) {
                message = "Error de sincronización: ${e.message}"
                loading = false
            }
        }
    }

    val liveChannels = channels.filter { it.category == "TV EN DIRECTO" }
    val movies = channels.filter { it.category == "PELÍCULAS" }
    val series = channels.filter { it.category == "SERIES" }
    val sports = channels.filter { it.category == "DEPORTES" }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Dark
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .width(210.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF101712))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "ANDALUCÍA TV",
                    color = White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 18.dp)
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
                        onClick = { currentSection = section }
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
                        onSelect = { selectedChannel = it },
                        onFavorite = { channel ->
                            favorites = if (favorites.contains(channel.address)) {
                                favorites - channel.address
                            } else {
                                favorites + channel.address
                            }
                        }
                    )

                    "PELÍCULAS" -> ContentScreen(
                        title = "PELÍCULAS",
                        description = "Películas disponibles en tu lista",
                        channels = movies,
                        selectedChannel = selectedChannel,
                        onSelect = { selectedChannel = it }
                    )

                    "SERIES" -> ContentScreen(
                        title = "SERIES",
                        description = "Series disponibles en tu lista",
                        channels = series,
                        selectedChannel = selectedChannel,
                        onSelect = { selectedChannel = it }
                    )

                    "DEPORTES" -> ContentScreen(
                        title = "DEPORTES",
                        description = "Deportes disponibles en tu lista",
                        channels = sports,
                        selectedChannel = selectedChannel,
                        onSelect = { selectedChannel = it }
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
                        message = message
                    )

                    "AJUSTES" -> SettingsScreen(
                        deviceId = deviceId,
                        deviceKey = deviceKey,
                        onDeviceIdChange = { deviceId = it },
                        onDeviceKeyChange = { deviceKey = it },
                        onSave = {
                            saveSettings()
                            message = "Datos guardados"
                        },
                        message = message
                    )
                }
            }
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
                    .background(PanelSelected, RoundedCornerShape(18.dp))
                    .clickable { onSection("TV EN DIRECTO") }
                    .padding(22.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "▶",
                    color = GreenLight,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "TV EN DIRECTO",
                    color = White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "$channelCount canales disponibles",
                    color = Muted,
                    fontSize = 14.sp
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTile(
                    "PELÍCULAS",
                    "Explora películas",
                    Modifier.weight(1f)
                ) { onSection("PELÍCULAS") }

                HomeTile(
                    "SERIES",
                    "Tus series favoritas",
                    Modifier.weight(1f)
                ) { onSection("SERIES") }

                HomeTile(
                    "DEPORTES",
                    "Deporte en directo",
                    Modifier.weight(1f)
                ) { onSection("DEPORTES") }
            }

            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .background(Panel, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "ANDALUCÍA",
                    color = White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "TV",
                    color = GreenLight,
                    fontSize = 58.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "TU TELEVISIÓN",
                    color = Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HomeTile(
                "AJUSTES",
                "Configuración",
                Modifier.weight(1f)
            ) { onSection("AJUSTES") }

            HomeTile(
                "FAVORITOS",
                "Canales guardados",
                Modifier.weight(1f)
            ) { onSection("FAVORITOS") }

            HomeTile(
                "VPN",
                "Conexión segura",
                Modifier.weight(1f)
            ) { onSection("VPN") }

            HomeTile(
                "CAMBIAR LISTA",
                playlistName.ifBlank { "Configurar lista IPTV" },
                Modifier.weight(1f)
            ) { onSection("CAMBIAR LISTA") }
        }
    }
}

@Composable
private fun HomeTile(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title,
            color = White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            color = Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun ChannelScreen(
    title: String,
    channels: List<TVChannel>,
    selectedChannel: TVChannel?,
    favorites: Set<String>,
    onSelect: (TVChannel) -> Unit,
    onFavorite: (TVChannel) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Text(
                title,
                color = White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(channels) { channel ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selectedChannel == channel) {
                                    PanelSelected
                                } else {
                                    Panel
                                },
                                RoundedCornerShape(9.dp)
                            )
                            .clickable { onSelect(channel) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            channel.name,
                            color = White,
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp
                        )
                        Text(
                            if (favorites.contains(channel.address)) "★" else "☆",
                            color = GreenLight,
                            modifier = Modifier.clickable {
                                onFavorite(channel)
                            },
                            fontSize = 20.sp
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1.6f)
                .fillMaxHeight()
        ) {
            PlayerScreen(channel = selectedChannel)
            Spacer(Modifier.height(10.dp))
            Text(
                selectedChannel?.name ?: "Selecciona un contenido",
                color = White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ContentScreen(
    title: String,
    description: String,
    channels: List<TVChannel>,
    selectedChannel: TVChannel?,
    onSelect: (TVChannel) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            Text(
                title,
                color = White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(7.dp))
            Text(description, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(14.dp))

            if (channels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No se encontraron contenidos en esta categoría.",
                        color = Muted,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(channels) { channel ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selectedChannel == channel) {
                                        PanelSelected
                                    } else {
                                        Panel
                                    },
                                    RoundedCornerShape(9.dp)
                                )
                                .clickable { onSelect(channel) }
                                .padding(13.dp)
                        ) {
                            Text(
                                channel.name,
                                color = White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (channel.group.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    channel.group,
                                    color = Muted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1.6f)
                .fillMaxHeight()
        ) {
            PlayerScreen(channel = selectedChannel)
            Spacer(Modifier.height(10.dp))
            Text(
                selectedChannel?.name ?: "Selecciona un contenido",
                color = White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PlayerScreen(channel: TVChannel?) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    LaunchedEffect(channel?.address) {
        if (channel != null) {
            player.setMediaItem(MediaItem.fromUri(channel.address))
            player.prepare()
            player.playWhenReady = true
        } else {
            player.stop()
        }
    }

    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(Color.Black),
        factory = {
            PlayerView(it).apply {
                this.player = player
                useController = true
            }
        },
        update = { it.player = player }
    )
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
            "Dirección de la lista M3U",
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
                    color = Color(0xFFFFFFFF),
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

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    color = Color(0xFFFFFFFF),
                    fontSize = 16.sp
                ),
                label = {
                    Text("Device ID", color = Color.White)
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
                    color = Color(0xFFFFFFFF),
                    fontSize = 16.sp
                ),
                label = {
                    Text("Device KEY", color = Color.White)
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
            if (vpnActive) "VPN activa" else "Estado de VPN no confirmado",
            color = if (vpnActive) GreenLight else Muted
        )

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
}

private suspend fun downloadM3U(url: String): List<TVChannel> {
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

    content.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()

        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                name = line.substringAfterLast(",").trim()

                logo = Regex("""tvg-logo="([^"]*)"""")
                    .find(line)?.groupValues?.getOrNull(1) ?: ""

                group = Regex("""group-title="([^"]*)"""")
                    .find(line)?.groupValues?.getOrNull(1) ?: ""
            }

            line.isNotBlank() &&
                !line.startsWith("#") &&
                (line.startsWith("http://") || line.startsWith("https://")) -> {

                val category = classifyContent(
                    group = group,
                    name = name,
                    address = line
                )

                result.add(
                    TVChannel(
                        name = name.ifBlank {
                            "Contenido ${result.size + 1}"
                        },
                        address = line,
                        category = category,
                        logo = logo,
                        group = group
                    )
                )

                name = ""
                logo = ""
                group = ""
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

    // Series: se comprueba antes que películas para evitar
    // clasificar episodios como películas.
    if (containsAny(
            "series",
            "serie",
            "temporada",
            "season",
            "episodio",
            "episode",
            "capitulo",
            "capítulo",
            "tv shows",
            "tvshow"
        )
    ) {
        return "SERIES"
    }

    // Películas y cine.
    if (containsAny(
            "peliculas",
            "películas",
            "movies",
            "movie",
            "vod",
            "cine",
            "films",
            "film",
            "estrenos",
            "documentales",
            ".mkv",
            ".avi",
            ".mp4"
        )
    ) {
        return "PELÍCULAS"
    }

    // Deportes.
    if (containsAny(
            "deportes",
            "deporte",
            "sports",
            "sport",
            "futbol",
            "fútbol",
            "football",
            "soccer",
            "liga",
            "champions",
            "europa league",
            "nba",
            "tenis",
            "tennis",
            "formula 1",
            "f1",
            "moto gp",
            "motogp",
            "golf",
            "rugby",
            "baloncesto",
            "basket",
            "beinsport",
            "dazn"
        )
    ) {
        return "DEPORTES"
    }

    return "TV EN DIRECTO"
}

private suspend fun syncDevice(
    deviceId: String,
    deviceKey: String
): Pair<String, String> {
    return withContext(Dispatchers.IO) {
        require(deviceId.isNotBlank()) { "Introduce Device ID" }
        require(deviceKey.isNotBlank()) { "Introduce Device KEY" }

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
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream.bufferedReader().use { it.readText() }

            if (responseCode !in 200..299) {
                error("Servidor respondió $responseCode: $response")
            }

            val json = JSONObject(response)
            val name = json.optString("playlist_name")
            val url = json.optString("playlist_url")

            require(url.isNotBlank()) { "No hay una lista asignada" }
            Pair(name, url)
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

