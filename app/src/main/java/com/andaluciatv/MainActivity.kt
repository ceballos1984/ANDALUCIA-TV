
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
import java.net.HttpURLConnection
import java.net.URL

data class TVChannel(val name: String, val address: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AndaluciaTV()
        }
    }
}

private val Green = Color(0xFF087A45)
private val Dark = Color(0xFF101A18)
private val Panel = Color(0xFF1B2924)
private val White = Color.White

@Composable
fun AndaluciaTV() {
    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TVChannel>()) }
    var loading by remember { mutableStateOf(false) }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var selectedAddress by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf("INICIO") }

    var vpnStatus by rememberSaveable {
        mutableStateOf("Pulsa comprobar VPN")
    }
    var vpnConnected by rememberSaveable {
        mutableStateOf(false)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun checkVpn() {
        try {
            val manager = context.getSystemService(
                Context.CONNECTIVITY_SERVICE
            ) as ConnectivityManager

            val network = manager.activeNetwork
            val capabilities = manager.getNetworkCapabilities(network)

            vpnConnected = capabilities?.hasTransport(
                NetworkCapabilities.TRANSPORT_VPN
            ) == true

            vpnStatus = if (vpnConnected) {
                "VPN CONECTADA"
            } else {
                "VPN DESCONECTADA"
            }
        } catch (e: Exception) {
            vpnConnected = false
            vpnStatus = "No se pudo comprobar la VPN"
        }
    }

    fun openSurfshark() {
        try {
            val launchIntent = context.packageManager
                .getLaunchIntentForPackage("com.surfshark.vpnclient")

            if (launchIntent != null) {
                context.startActivity(launchIntent)
            } else {
                val marketIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(
                        "market://details?id=com.surfshark.vpnclient"
                    )
                )

                try {
                    context.startActivity(marketIntent)
                } catch (e: Exception) {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                "https://play.google.com/store/apps/details?id=com.surfshark.vpnclient"
                            )
                        )
                    )
                }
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
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Dark)
            ) {
                Column(
                    modifier = Modifier
                        .width(155.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF080F0C))
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(18.dp))

                    Text(
                        "ANDALUCÍA",
                        color = Green,
                        fontSize = 19.sp
                    )
                    Text(
                        "TV",
                        color = White,
                        fontSize = 27.sp
                    )

                    Spacer(Modifier.height(25.dp))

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

                    Text(
                        "VERSIÓN 1.0",
                        color = Color.Gray,
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            section,
                            color = White,
                            fontSize = 24.sp
                        )

                        Text(
                            "ANDALUCÍA TV",
                            color = Green,
                            fontSize = 17.sp
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    when (section) {
                        "INICIO" -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item {
                                    Text(
                                        "BIENVENIDO A ANDALUCÍA TV",
                                        color = White,
                                        fontSize = 21.sp
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Tu televisión en un solo lugar",
                                        color = Color.LightGray,
                                        fontSize = 14.sp
                                    )
                                    Spacer(Modifier.height(24.dp))
                                }

                                item {
                                    DashboardTile(
                                        "TV EN DIRECTO",
                                        "Ver canales de televisión",
                                        onClick = {
                                            section = "TV EN DIRECTO"
                                        }
                                    )
                                    DashboardTile(
                                        "PELÍCULAS",
                                        "Catálogo de películas",
                                        onClick = {
                                            section = "PELÍCULAS"
                                        }
                                    )
                                    DashboardTile(
                                        "SERIES",
                                        "Catálogo de series",
                                        onClick = {
                                            section = "SERIES"
                                        }
                                    )
                                    DashboardTile(
                                        "DEPORTES",
                                        "Sección deportiva",
                                        onClick = {
                                            section = "DEPORTES"
                                        }
                                    )
                                    DashboardTile(
                                        "FAVORITOS",
                                        "Tus canales favoritos",
                                        onClick = {
                                            section = "FAVORITOS"
                                        }
                                    )
                                    DashboardTile(
                                        "VPN",
                                        "Conexión segura con Surfshark",
                                        onClick = {
                                            section = "VPN"
                                        }
                                    )
                                }
                            }
                        }

                        "VPN" -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Dark),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    "PROTECCIÓN VPN",
                                    color = Green,
                                    fontSize = 25.sp
                                )

                                Spacer(Modifier.height(18.dp))

                                Text(
                                    "SURFSHARK",
                                    color = White,
                                    fontSize = 22.sp
                                )

                                Spacer(Modifier.height(18.dp))

                                Button(
                                    onClick = { openSurfshark() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Green
                                    )
                                ) {
                                    Text("ABRIR SURFSHARK")
                                }

                                Spacer(Modifier.height(12.dp))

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
                                    color = if (vpnConnected) {
                                        Green
                                    } else {
                                        White
                                    },
                                    fontSize = 19.sp
                                )

                                Spacer(Modifier.height(12.dp))

                                Text(
                                    "La comprobación detecta cualquier VPN activa en Android. No identifica por sí sola al proveedor.",
                                    color = Color.LightGray,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        "TV EN DIRECTO", "CAMBIAR LISTA" -> {
                            Column(
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text(
                                    "AÑADIR LISTA M3U",
                                    color = Green,
                                    fontSize = 18.sp
                                )

                                Spacer(Modifier.height(12.dp))

                                OutlinedTextField(
                                    value = playlistUrl,
                                    onValueChange = {
                                        playlistUrl = it
                                    },
                                    label = {
                                        Text("Dirección de lista M3U")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = Color.Black,
                                        unfocusedTextColor = Color.Black,
                                        focusedContainerColor = White,
                                        unfocusedContainerColor = White,
                                        cursorColor = Green,
                                        focusedLabelColor = Green,
                                        unfocusedLabelColor = Color.DarkGray,
                                        focusedBorderColor = Green,
                                        unfocusedBorderColor = Color.Gray
                                    )
                                )

                                Spacer(Modifier.height(10.dp))

                                Button(
                                    onClick = {
                                        if (playlistUrl.isBlank()) {
                                            message = "Escribe la dirección de tu lista."
                                        } else if (
                                            !playlistUrl.trim().startsWith("http://") &&
                                            !playlistUrl.trim().startsWith("https://")
                                        ) {
                                            message = "Dirección no válida."
                                        } else {
                                            scope.launch {
                                                loading = true
                                                message = "Cargando lista..."
                                                channels = emptyList()

                                                try {
                                                    val result = withContext(Dispatchers.IO) {
                                                        val connection =
                                                            URL(playlistUrl.trim())
                                                                .openConnection()
                                                                as HttpURLConnection

                                                        try {
                                                            connection.connectTimeout = 15000
                                                            connection.readTimeout = 20000
                                                            connection.requestMethod = "GET"
                                                            connection.setRequestProperty(
                                                                "User-Agent",
                                                                "AndaluciaTV/1.0"
                                                            )

                                                            connection.inputStream
                                                                .bufferedReader()
                                                                .use { it.readText() }
                                                                .let { parseM3U(it) }
                                                        } finally {
                                                            connection.disconnect()
                                                        }
                                                    }

                                                    channels = result
                                                    message = if (result.isEmpty()) {
                                                        "No se encontraron canales."
                                                    } else {
                                                        "Lista cargada: ${result.size} canales."
                                                    }
                                                } catch (e: Exception) {
                                                    message =
                                                        "No se pudo cargar la lista. Comprueba la conexión."
                                                } finally {
                                                    loading = false
                                                }
                                            }
                                        }
                                    },
                                    enabled = !loading,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Green
                                    )
                                ) {
                                    Text(
                                        if (loading) "CARGANDO..." else "AÑADIR LISTA"
                                    )
                                }

                                Spacer(Modifier.height(8.dp))

                                Text(
                                    message,
                                    color = White,
                                    fontSize = 14.sp
                                )

                                Spacer(Modifier.height(18.dp))

                                Text(
                                    "CANALES DISPONIBLES",
                                    color = Green,
                                    fontSize = 18.sp
                                )

                                Spacer(Modifier.height(8.dp))

                                LazyColumn {
                                    items(channels) { channel ->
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
                                            ),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(15.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "▶",
                                                    color = Green,
                                                    fontSize = 18.sp
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    channel.name,
                                                    color = White,
                                                    fontSize = 15.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Dark),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    section,
                                    color = Green,
                                    fontSize = 25.sp
                                )

                                Spacer(Modifier.height(15.dp))

                                Text(
                                    "SECCIÓN EN DESARROLLO",
                                    color = White,
                                    fontSize = 17.sp
                                )

                                Spacer(Modifier.height(8.dp))

                                Text(
                                    "Próximamente en ANDALUCÍA TV",
                                    color = Color.LightGray,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        shape = RoundedCornerShape(7.dp),
        contentPadding = PaddingValues(
            horizontal = 5.dp,
            vertical = 11.dp
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Green else Color.Transparent,
            contentColor = White
        )
    ) {
        Text(
            title,
            fontSize = 11.sp
        )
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
            .padding(vertical = 6.dp)
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = Panel
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp, 48.dp)
                    .background(
                        Green,
                        RoundedCornerShape(5.dp)
                    )
            )

            Spacer(Modifier.width(15.dp))

            Column {
                Text(
                    title,
                    color = White,
                    fontSize = 18.sp
                )
                Text(
                    description,
                    color = Color.LightGray,
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.weight(1f))

            Text(
                "›",
                color = Green,
                fontSize = 30.sp
            )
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

    var playbackError by remember(streamUrl) {
        mutableStateOf("")
    }

    DisposableEffect(activity) {
        val oldOrientation = activity?.requestedOrientation
        activity?.requestedOrientation =
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        val decorView = activity?.window?.decorView
        val oldVisibility = decorView?.systemUiVisibility ?: 0

        decorView?.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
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
            text = "ANDALUCÍA TV  |  $channelName",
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
            Text("VOLVER A CANALES", color = White)
        }
    }
}

fun parseM3U(content: String): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var name = ""

    for (line in content.lines()) {
        val value = line.trim()

        if (value.startsWith("#EXTINF", ignoreCase = true)) {
            name = value.substringAfterLast(",").trim()
        } else if (
            value.isNotEmpty() &&
            !value.startsWith("#") &&
            (
                value.startsWith("http://") ||
                value.startsWith("https://")
            )
        ) {
            result.add(
                TVChannel(
                    name = name.ifBlank {
                        "Canal ${result.size + 1}"
                    },
                    address = value
                )
            )
            name = ""
        }
    }

    return result
}

