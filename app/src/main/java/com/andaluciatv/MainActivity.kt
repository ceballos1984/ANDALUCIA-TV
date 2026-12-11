
package com.andaluciatv

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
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
    val category: String = "TV EN DIRECTO",
    val logo: String = "",
    val group: String = ""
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

    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var deviceId by rememberSaveable {
        mutableStateOf(preferences.getString("device_id", "") ?: "")
    }
    var deviceKey by rememberSaveable {
        mutableStateOf(preferences.getString("device_key", "") ?: "")
    }
    var message by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TVChannel>()) }
    var loading by remember { mutableStateOf(false) }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var selectedAddress by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf("INICIO") }
    var vpnStatus by rememberSaveable { mutableStateOf("Pulsa comprobar VPN") }
    var vpnConnected by rememberSaveable { mutableStateOf(false) }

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
            } catch (e: Exception) {
                message = "No se pudo cargar la lista. Comprueba la conexión."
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
                    "La lista no contiene contenidos."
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

    fun checkVpn() {
        try {
            val manager = context.getSystemService(
                Context.CONNECTIVITY_SERVICE
            ) as ConnectivityManager
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
            vpnConnected = capabilities?.hasTransport(
                NetworkCapabilities.TRANSPORT_VPN
            ) == true
            vpnStatus = if (vpnConnected) "VPN CONECTADA" else "VPN DESCONECTADA"
        } catch (e: Exception) {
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
                        Uri.parse("https://play.google.com/store/apps/details?id=com.surfshark.vpnclient")
                    )
                )
            }
        } catch (e: Exception) {
            vpnStatus = "No se pudo abrir Surfshark"
        }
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
            Row(Modifier.fillMaxSize().background(Dark)) {
                Column(
                    Modifier.width(155.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF080F0C))
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(18.dp))
                    Text("ANDALUCÍA", color = Green, fontSize = 19.sp)
                    Text("TV", color = White, fontSize = 27.sp)
                    Spacer(Modifier.height(25.dp))

                    listOf(
                        "INICIO", "TV EN DIRECTO", "PELÍCULAS",
                        "SERIES", "DEPORTES", "CAMBIAR LISTA",
                        "VPN", "AJUSTES"
                    ).forEach { item ->
                        SideMenuButton(
                            title = item,
                            selected = section == item,
                            onClick = { section = item }
                        )
                    }

                    Spacer(Modifier.weight(1f))
                    Text("ANDALUCÍA TV", color = Color.Gray, fontSize = 10.sp)
                    Spacer(Modifier.height(12.dp))
                }

                Column(
                    Modifier.fillMaxSize().padding(18.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(section, color = White, fontSize = 24.sp)
                        Text("ANDALUCÍA TV", color = Green, fontSize = 17.sp)
                    }

                    Spacer(Modifier.height(20.dp))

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
                                    Spacer(Modifier.height(20.dp))
                                }
                                items(
                                    listOf(
                                        "TV EN DIRECTO", "PELÍCULAS",
                                        "SERIES", "DEPORTES",
                                        "CAMBIAR LISTA", "VPN"
                                    )
                                ) { item ->
                                    DashboardTile(item, "Abrir $item") {
                                        section = item
                                    }
                                }
                            }
                        }

                        "VPN" -> {
                            Column(
                                Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("PROTECCIÓN VPN", color = Green, fontSize = 25.sp)
                                Spacer(Modifier.height(18.dp))
                                Text("SURFSHARK", color = White, fontSize = 22.sp)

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

                                Spacer(Modifier.height(20.dp))
                                Text(
                                    vpnStatus,
                                    color = if (vpnConnected) Green else White,
                                    fontSize = 19.sp
                                )
                                Text(
                                    "Detecta cualquier VPN activa en Android.",
                                    color = Color.LightGray,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        "CAMBIAR LISTA" -> {
                            LazyColumn {
                                item {
                                    Text("SINCRONIZACIÓN CON TU PANEL", color = Green)
                                    Spacer(Modifier.height(10.dp))

                                    OutlinedTextField(
                                        value = deviceId,
                                        onValueChange = { deviceId = it },
                                        label = {
                                            Text("Device ID", color = Color.LightGray)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            disabledTextColor = Color.Gray,
                                            cursorColor = Color.White,
                                            focusedContainerColor = Panel,
                                            unfocusedContainerColor = Panel,
                                            focusedBorderColor = Green,
                                            unfocusedBorderColor = Color.LightGray,
                                            focusedLabelColor = Green,
                                            unfocusedLabelColor = Color.LightGray
                                        )
                                    )

                                    OutlinedTextField(
                                        value = deviceKey,
                                        onValueChange = { deviceKey = it },
                                        label = {
                                            Text("Device KEY", color = Color.LightGray)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White,
                                            disabledTextColor = Color.Gray,
                                            cursorColor = Color.White,
                                            focusedContainerColor = Panel,
                                            unfocusedContainerColor = Panel,
                                            focusedBorderColor = Green,
                                            unfocusedBorderColor = Color.LightGray,
                                            focusedLabelColor = Green,
                                            unfocusedLabelColor = Color.LightGray
                                        )
                                    )

                                    Button(
                                        onClick = { synchronizePlaylist() },
                                        enabled = !loading,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Green
                                        )
                                    ) {
                                        Text("SINCRONIZAR LISTA")
                                    }

                                    Spacer(Modifier.height(20.dp))
                                    Text("AÑADIR LISTA M3U MANUALMENTE", color = Green)

                                    OutlinedTextField(
                                        value = playlistUrl,
                                        onValueChange = { playlistUrl = it },
                                        label = { Text("Dirección de lista M3U") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )

                                    Button(
                                        onClick = {
                                            if (playlistUrl.startsWith("http://") ||
                                                playlistUrl.startsWith("https://")) {
                                                loadM3U(playlistUrl.trim(), "Lista cargada:")
                                            } else {
                                                message = "Dirección no válida."
                                            }
                                        },
                                        enabled = !loading
                                    ) {
                                        Text("AÑADIR LISTA MANUAL")
                                    }

                                    Spacer(Modifier.height(12.dp))
                                    Text(message, color = White)
                                }
                            }
                        }

                        "TV EN DIRECTO", "PELÍCULAS", "SERIES", "DEPORTES" -> {
                            val category = section
                            val visibleChannels = channels.filter {
                                it.category == category
                            }

                            LazyColumn {
                                item {
                                    Text(
                                        "CONTENIDOS: ${visibleChannels.size}",
                                        color = Green
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }
                                items(visibleChannels) { channel ->
                                    ChannelCard(channel) {
                                        selectedName = channel.name
                                        selectedAddress = channel.address
                                    }
                                }
                            }
                        }

                        "AJUSTES" -> {
                            Column {
                                Text("AJUSTES", color = Green, fontSize = 22.sp)
                                Text(
                                    "ANDALUCÍA TV",
                                    color = White,
                                    fontSize = 16.sp
                                )
                                Text(
                                    "Las listas deben proceder de servicios autorizados.",
                                    color = Color.LightGray
                                )
                            }
                        }

                        else -> {
                            Text(
                                "Carga tu lista M3U para ver los contenidos.",
                                color = White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelCard(channel: TVChannel, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(9.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (channel.logo.isNotBlank()) {
                ChannelLogo(channel.logo)
            } else {
                Box(
                    Modifier.size(58.dp)
                        .background(Dark, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("TV", color = Green, fontSize = 18.sp)
                }
            }

            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(channel.name, color = White, fontSize = 15.sp)
                if (channel.group.isNotBlank()) {
                    Text(
                        channel.group,
                        color = Color.LightGray,
                        fontSize = 11.sp
                    )
                }
            }
            Text("▶", color = Green, fontSize = 19.sp)
        }
    }
}

@Composable
fun ChannelLogo(url: String) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(url) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                connection.setRequestProperty("User-Agent", "AndaluciaTV/1.2")
                try {
                    connection.inputStream.use {
                        BitmapFactory.decodeStream(it)
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    if (bitmap != null) {
        AndroidView(
            factory = { viewContext ->
                ImageView(viewContext).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { it.setImageBitmap(bitmap) },
            modifier = Modifier.size(58.dp)
        )
    } else {
        Box(
            Modifier.size(58.dp)
                .background(Dark, RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("TV", color = Green, fontSize = 18.sp)
        }
    }
}

@Composable
fun SideMenuButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        shape = RoundedCornerShape(7.dp),
        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 11.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Green else Color.Transparent,
            contentColor = White
        )
    ) {
        Text(title, fontSize = 11.sp)
    }
}

@Composable
fun DashboardTile(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Panel),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(title, color = White, fontSize = 18.sp)
                Text(description, color = Color.LightGray, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("›", color = Green, fontSize = 30.sp)
        }
    }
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
            throw Exception(json.optString("error", "Error HTTP $status"))
        }

        val name = json.optString("playlist_name")
        val url = json.optString("playlist_url")
        if (url.isBlank()) {
            throw Exception("No se recibió una lista válida.")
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
        return connection.inputStream.bufferedReader()
            .use { it.readText() }
            .let { parseM3U(it) }
    } finally {
        connection.disconnect()
    }
}

fun parseM3U(content: String): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var name = ""
    var logo = ""
    var group = ""

    for (line in content.lines()) {
        val value = line.trim()
        if (value.startsWith("#EXTINF", ignoreCase = true)) {
            name = value.substringAfterLast(",").trim()
            logo = extractAttribute(value, "tvg-logo")
            group = extractAttribute(value, "group-title")
        } else if (
            value.isNotEmpty() &&
            !value.startsWith("#") &&
            (value.startsWith("http://") || value.startsWith("https://"))
        ) {
            result.add(
                TVChannel(
                    name = name.ifBlank { "Canal ${result.size + 1}" },
                    address = value,
                    category = detectCategory(group, value),
                    logo = logo,
                    group = group
                )
            )
            name = ""
            logo = ""
            group = ""
        }
    }
    return result
}

private fun extractAttribute(line: String, attribute: String): String {
    val regex = Regex(
        """${Regex.escape(attribute)}=["']([^"']*)["']""",
        RegexOption.IGNORE_CASE
    )
    return regex.find(line)?.groupValues?.getOrNull(1) ?: ""
}

private fun detectCategory(group: String, url: String): String {
    val value = group.lowercase()
    val address = url.lowercase()

    return when {
        listOf("series", "serie", "season", "temporada")
            .any { value.contains(it) } ||
            Regex("""s\d{1,2}e\d{1,2}""").containsMatchIn(address) ->
            "SERIES"

        listOf("movie", "pelicula", "película", "vod", "cine", "film")
            .any { value.contains(it) } ->
            "PELÍCULAS"

        listOf("deporte", "sport", "futbol", "fútbol", "football")
            .any { value.contains(it) } ->
            "DEPORTES"

        else -> "TV EN DIRECTO"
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
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        val decorView = activity?.window?.decorView
        val oldVisibility = decorView?.systemUiVisibility ?: 0

        decorView?.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            )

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
                    playbackError = "Error ${error.errorCodeName}: " +
                        (error.message ?: "No se pudo reproducir.")
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) playbackError = ""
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

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Text(
            "ANDALUCÍA TV | $channelName",
            color = White,
            fontSize = 16.sp,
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
            modifier = Modifier.fillMaxWidth().weight(1f)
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
            Text("VOLVER A CANALES", color = White)
        }
    }
}


