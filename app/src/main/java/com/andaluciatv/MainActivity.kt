
package com.andaluciatv

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class TVChannel(
    val name: String,
    val address: String,
    val category: String = "",
    val logo: String = ""
)

private const val SYNC_URL =
    "https://tutpauxzvhwykcqxpnqt.supabase.co/functions/v1/sync-playlist"

private val Green = Color(0xFF087A45)
private val Dark = Color(0xFF101A18)
private val Panel = Color(0xFF1B2924)
private val White = Color.White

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
    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TVChannel>()) }
    var favorites by remember { mutableStateOf(setOf<String>()) }
    var message by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf("INICIO") }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var selectedAddress by rememberSaveable { mutableStateOf("") }
    var vpnStatus by rememberSaveable { mutableStateOf("Pulsa comprobar VPN") }
    var vpnConnected by rememberSaveable { mutableStateOf(false) }

    fun checkVpn() {
        try {
            val manager = context.getSystemService(
                Context.CONNECTIVITY_SERVICE
            ) as ConnectivityManager
            val capabilities =
                manager.getNetworkCapabilities(manager.activeNetwork)

            vpnConnected = capabilities?.hasTransport(
                NetworkCapabilities.TRANSPORT_VPN
            ) == true

            vpnStatus = if (vpnConnected) {
                "VPN CONECTADA"
            } else {
                "VPN DESCONECTADA"
            }
        } catch (_: Exception) {
            vpnConnected = false
            vpnStatus = "No se pudo comprobar la VPN"
        }
    }

    fun openSurfshark() {
        try {
            val intent = context.packageManager.getLaunchIntentForPackage(
                "com.surfshark.vpnclient"
            )
            if (intent != null) {
                context.startActivity(intent)
            } else {
                context.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                            "https://play.google.com/store/apps/details?id=com.surfshark.vpnclient"
                        )
                    )
                )
            }
        } catch (_: Exception) {
            vpnStatus = "No se pudo abrir Surfshark"
        }
    }

    fun loadM3U(url: String, successMessage: String) {
        scope.launch {
            loading = true
            message = "Cargando lista..."
            try {
                val result = withContext(Dispatchers.IO) {
                    downloadM3U(url)
                }
                channels = result
                message = if (result.isEmpty()) {
                    "No se encontraron contenidos."
                } else {
                    "$successMessage ${result.size} elementos."
                }
            } catch (_: Exception) {
                message = "No se pudo cargar la lista. Comprueba la dirección."
            } finally {
                loading = false
            }
        }
    }

    fun synchronizePlaylist() {
        if (deviceId.isBlank() || deviceKey.isBlank()) {
            message = "Introduce tu Device ID y tu Device KEY."
            return
        }

        preferences.edit()
            .putString("device_id", deviceId.trim())
            .putString("device_key", deviceKey.trim())
            .apply()

        scope.launch {
            loading = true
            message = "Conectando con ANDALUCÍA TV..."
            try {
                val playlist = withContext(Dispatchers.IO) {
                    requestAssignedPlaylist(deviceId.trim(), deviceKey.trim())
                }
                playlistUrl = playlist.second

                val result = withContext(Dispatchers.IO) {
                    downloadM3U(playlist.second)
                }

                channels = result
                message = if (result.isEmpty()) {
                    "La lista se recibió, pero está vacía."
                } else {
                    "${playlist.first}: ${result.size} elementos sincronizados."
                }
            } catch (e: Exception) {
                message = e.message ?: "Error de sincronización."
            } finally {
                loading = false
            }
        }
    }

    val visibleChannels = when (section) {
        "PELÍCULAS" -> channels.filter { isMovie(it) }
        "SERIES" -> channels.filter { isSeries(it) }
        "DEPORTES" -> channels.filter { isSport(it) }
        "FAVORITOS" -> channels.filter { favorites.contains(it.address) }
        "TV EN DIRECTO" -> channels.filter {
            !isMovie(it) && !isSeries(it) && !isSport(it)
        }
        else -> emptyList()
    }

    MaterialTheme {
        if (selectedAddress.isNotEmpty()) {
            VideoPlayer(
                streamUrl = selectedAddress,
                channelName = selectedName,
                onBack = {
                    selectedAddress = ""
                    selectedName = ""
                }
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Dark)
            ) {
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF080F0C))
                        .padding(7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(18.dp))
                    Text("ANDALUCÍA", color = Green, fontSize = 19.sp)
                    Text("TV", color = White, fontSize = 27.sp)
                    Spacer(Modifier.height(22.dp))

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
                    ).forEach { item ->
                        SideMenuButton(
                            title = item,
                            selected = section == item,
                            onClick = { section = item }
                        )
                    }

                    Spacer(Modifier.weight(1f))
                    Text("VERSIÓN 1.2", color = Color.Gray, fontSize = 10.sp)
                    Spacer(Modifier.height(10.dp))
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(section, color = White, fontSize = 22.sp)
                        Text("ANDALUCÍA TV", color = Green, fontSize = 15.sp)
                    }

                    Spacer(Modifier.height(16.dp))

                    when (section) {
                        "INICIO" -> {
                            LazyColumn {
                                item {
                                    Text(
                                        "BIENVENIDO A ANDALUCÍA TV",
                                        color = White,
                                        fontSize = 21.sp
                                    )
                                    Text(
                                        "Tu televisión en un solo lugar",
                                        color = Color.LightGray
                                    )
                                    Spacer(Modifier.height(18.dp))
                                }
                                items(
                                    listOf(
                                        "TV EN DIRECTO",
                                        "PELÍCULAS",
                                        "SERIES",
                                        "DEPORTES",
                                        "FAVORITOS",
                                        "CAMBIAR LISTA",
                                        "VPN"
                                    )
                                ) { item ->
                                    DashboardTile(
                                        item,
                                        when (item) {
                                            "TV EN DIRECTO" -> "Canales de televisión"
                                            "PELÍCULAS" -> "Catálogo de películas"
                                            "SERIES" -> "Series disponibles"
                                            "DEPORTES" -> "Contenidos deportivos"
                                            "FAVORITOS" -> "Tus contenidos favoritos"
                                            "CAMBIAR LISTA" -> "Sincronizar tu lista"
                                            else -> "Protección VPN"
                                        }
                                    ) {
                                        section = item
                                    }
                                }
                            }
                        }

                        "CAMBIAR LISTA", "AJUSTES" -> {
                            LazyColumn {
                                item {
                                    Text(
                                        "SINCRONIZACIÓN CON TU PANEL",
                                        color = Green,
                                        fontSize = 17.sp
                                    )
                                    Spacer(Modifier.height(10.dp))

                                    OutlinedTextField(
                                        value = deviceId,
                                        onValueChange = { deviceId = it },
                                        label = { Text("Device ID") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                    Spacer(Modifier.height(8.dp))

                                    OutlinedTextField(
                                        value = deviceKey,
                                        onValueChange = { deviceKey = it },
                                        label = { Text("Device KEY") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                    Spacer(Modifier.height(10.dp))

                                    Button(
                                        onClick = { synchronizePlaylist() },
                                        enabled = !loading,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Green
                                        )
                                    ) {
                                        Text(
                                            if (loading) "SINCRONIZANDO..."
                                            else "SINCRONIZAR LISTA"
                                        )
                                    }

                                    Spacer(Modifier.height(18.dp))
                                    Text(
                                        "AÑADIR LISTA M3U MANUALMENTE",
                                        color = Green
                                    )
                                    Spacer(Modifier.height(8.dp))

                                    OutlinedTextField(
                                        value = playlistUrl,
                                        onValueChange = { playlistUrl = it },
                                        label = { Text("Dirección de lista M3U") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )

                                    Spacer(Modifier.height(8.dp))
                                    Button(
                                        onClick = {
                                            if (
                                                playlistUrl.startsWith("http://") ||
                                                playlistUrl.startsWith("https://")
                                            ) {
                                                loadM3U(
                                                    playlistUrl.trim(),
                                                    "Lista cargada:"
                                                )
                                            } else {
                                                message = "Dirección no válida."
                                            }
                                        },
                                        enabled = !loading,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Green
                                        )
                                    ) {
                                        Text("CARGAR LISTA")
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    Text(message, color = White)
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        "Los códigos del dispositivo se guardan en esta tablet.",
                                        color = Color.LightGray,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        "VPN" -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("PROTECCIÓN VPN", color = Green, fontSize = 24.sp)
                                Spacer(Modifier.height(16.dp))
                                Text("SURFSHARK", color = White, fontSize = 22.sp)
                                Spacer(Modifier.height(16.dp))

                                Button(
                                    onClick = { openSurfshark() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Green
                                    )
                                ) {
                                    Text("ABRIR SURFSHARK")
                                }

                                Button(
                                    onClick = { checkVpn() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Panel
                                    )
                                ) {
                                    Text("COMPROBAR VPN")
                                }

                                Spacer(Modifier.height(16.dp))
                                Text(
                                    vpnStatus,
                                    color = if (vpnConnected) Green else White,
                                    fontSize = 18.sp
                                )
                                Text(
                                    "Detecta una VPN activa en Android, pero no identifica por sí sola al proveedor.",
                                    color = Color.LightGray,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        else -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Text(
                                    when (section) {
                                        "PELÍCULAS" -> "PELÍCULAS DISPONIBLES"
                                        "SERIES" -> "SERIES DISPONIBLES"
                                        "DEPORTES" -> "DEPORTES DISPONIBLES"
                                        "FAVORITOS" -> "TUS FAVORITOS"
                                        else -> "CANALES DISPONIBLES"
                                    },
                                    color = Green,
                                    fontSize = 17.sp
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(message, color = Color.LightGray, fontSize = 12.sp)

                                if (channels.isEmpty()) {
                                    Text(
                                        "Primero sincroniza tu lista desde CAMBIAR LISTA.",
                                        color = White,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                } else if (visibleChannels.isEmpty()) {
                                    Text(
                                        "No hay contenidos en esta categoría. Comprueba las categorías de tu lista M3U.",
                                        color = White,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                } else {
                                    LazyColumn {
                                        items(visibleChannels) { channel ->
                                            Card(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp)
                                                    .clickable {
                                                        selectedName = channel.name
                                                        selectedAddress = channel.address
                                                    },
                                                colors = CardDefaults.cardColors(
                                                    containerColor = Panel
                                                )
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(13.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("▶", color = Green)
                                                    Spacer(Modifier.width(10.dp))
                                                    Column(
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Text(
                                                            channel.name,
                                                            color = White
                                                        )
                                                        if (channel.category.isNotBlank()) {
                                                            Text(
                                                                channel.category,
                                                                color = Color.LightGray,
                                                                fontSize = 10.sp
                                                            )
                                                        }
                                                    }

                                                    Text(
                                                        if (favorites.contains(channel.address))
                                                            "★" else "☆",
                                                        color = Green,
                                                        modifier = Modifier.clickable {
                                                            favorites = if (
                                                                favorites.contains(channel.address)
                                                            ) {
                                                                favorites - channel.address
                                                            } else {
                                                                favorites + channel.address
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isMovie(channel: TVChannel): Boolean {
    val text = "${channel.category} ${channel.name}".lowercase()
    return listOf(
        "movie", "pelicula", "película", "film", "vod"
    ).any { text.contains(it) }
}

private fun isSeries(channel: TVChannel): Boolean {
    val text = "${channel.category} ${channel.name}".lowercase()
    return listOf(
        "series", "serie", "season", "temporada", "episodio"
    ).any { text.contains(it) }
}

private fun isSport(channel: TVChannel): Boolean {
    val text = "${channel.category} ${channel.name}".lowercase()
    return listOf(
        "sport", "deporte", "deportes", "futbol", "fútbol",
        "football", "liga", "tenis", "nba"
    ).any { text.contains(it) }
}

private fun requestAssignedPlaylist(
    deviceId: String,
    deviceKey: String
): Pair<String, String> {
    val connection = URL(SYNC_URL).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("Accept", "application/json")

        val body = JSONObject().apply {
            put("device_id", deviceId)
            put("device_key", deviceKey)
        }

        connection.outputStream.bufferedWriter().use {
            it.write(body.toString())
        }

        val status = connection.responseCode
        val responseText = (
            if (status in 200..299) connection.inputStream
            else connection.errorStream
        )?.bufferedReader()?.use { it.readText() } ?: ""

        val json = JSONObject(responseText)

        if (status !in 200..299) {
            throw Exception(
                json.optString("error", "Error de sincronización: HTTP $status")
            )
        }

        val name = json.optString("playlist_name")
        val url = json.optString("playlist_url")

        if (url.isBlank()) {
            throw Exception("El servidor no ha devuelto una lista válida.")
        }

        return Pair(name, url)
    } finally {
        connection.disconnect()
    }
}

private fun downloadM3U(url: String): List<TVChannel> {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "AndaluciaTV/1.2")

        return connection.inputStream.bufferedReader().use {
            parseM3U(it.readText())
        }
    } finally {
        connection.disconnect()
    }
}

fun parseM3U(content: String): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var name = ""
    var category = ""
    var logo = ""

    for (line in content.lines()) {
        val value = line.trim()

        if (value.startsWith("#EXTINF", ignoreCase = true)) {
            name = value.substringAfterLast(",").trim()

            category = Regex("""group-title="([^"]*)"""")
                .find(value)?.groupValues?.getOrNull(1) ?: ""

            logo = Regex("""tvg-logo="([^"]*)"""")
                .find(value)?.groupValues?.getOrNull(1) ?: ""

        } else if (
            value.isNotEmpty() &&
            !value.startsWith("#") &&
            (value.startsWith("http://") || value.startsWith("https://"))
        ) {
            result.add(
                TVChannel(
                    name = name.ifBlank { "Contenido ${result.size + 1}" },
                    address = value,
                    category = category,
                    logo = logo
                )
            )
            name = ""
            category = ""
            logo = ""
        }
    }

    return result
}

@Composable
fun SideMenuButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        shape = RoundedCornerShape(7.dp),
        contentPadding = PaddingValues(
            horizontal = 4.dp,
            vertical = 10.dp
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Green else Color.Transparent,
            contentColor = White
        )
    ) {
        Text(title, fontSize = 10.sp)
    }
}

@Composable
fun DashboardTile(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp, 42.dp)
                    .background(Green, RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = White, fontSize = 16.sp)
                Text(description, color = Color.LightGray, fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("›", color = Green, fontSize = 28.sp)
        }
    }
}

@Composable
fun VideoPlayer(
    streamUrl: String,
    channelName: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    var playbackError by remember(streamUrl) { mutableStateOf("") }

    DisposableEffect(activity) {
        val oldOrientation = activity?.requestedOrientation
        activity?.requestedOrientation =
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        val decorView = activity?.window?.decorView
        val oldVisibility = decorView?.systemUiVisibility ?: 0

        decorView?.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

        onDispose {
            decorView?.systemUiVisibility = oldVisibility
            if (oldOrientation != null) {
                activity?.requestedOrientation = oldOrientation
            }
        }
    }

    val player = remember(streamUrl) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    playbackError =
                        "Error ${error.errorCodeName}: " +
                        (error.message ?: "No se pudo reproducir.")
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) {
                        playbackError = ""
                    }
                }
            })
            setMediaItem(MediaItem.fromUri(streamUrl))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_RESUME -> player.play()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.release()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Text(
            "ANDALUCÍA TV  |  $channelName",
            color = White,
            modifier = Modifier.padding(8.dp)
        )

        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    this.player = player
                    useController = true
                }
            },
            update = { it.player = player },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        if (playbackError.isNotEmpty()) {
            Text(
                playbackError,
                color = Color.Red,
                modifier = Modifier.padding(8.dp)
            )
        }

        TextButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("VOLVER", color = White)
        }
    }
}

