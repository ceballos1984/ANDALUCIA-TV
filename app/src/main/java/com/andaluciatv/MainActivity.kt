

package com.andaluciatv

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

@Composable
fun AndaluciaTV() {
    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TVChannel>()) }
    var loading by remember { mutableStateOf(false) }
    var selectedName by rememberSaveable { mutableStateOf("") }
    var selectedAddress by rememberSaveable { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val green = Color(0xFF087A45)
    val dark = Color(0xFF101A18)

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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(dark)
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Text(
                        "ANDALUCÍA TV",
                        color = Color.White,
                        fontSize = 30.sp
                    )

                    Spacer(Modifier.height(20.dp))

                    OutlinedTextField(
                        value = playlistUrl,
                        onValueChange = { playlistUrl = it },
                        label = { Text("Dirección de lista M3U") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.Black,
                            unfocusedTextColor = Color.Black,
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White,
                            cursorColor = green,
                            focusedLabelColor = green,
                            unfocusedLabelColor = Color.DarkGray,
                            focusedBorderColor = green,
                            unfocusedBorderColor = Color.Gray
                        )
                    )

                    Spacer(Modifier.height(12.dp))

                    Button(
                        onClick = {
                            if (playlistUrl.isBlank()) {
                                message = "Escribe la dirección de tu lista."
                            } else if (
                                !playlistUrl.trim().startsWith("http://") &&
                                !playlistUrl.trim().startsWith("https://")
                            ) {
                                message = "La dirección debe comenzar por http:// o https://"
                            } else {
                                scope.launch {
                                    loading = true
                                    message = "Cargando lista..."
                                    channels = emptyList()

                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            val connection =
                                                URL(playlistUrl.trim()).openConnection()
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
                                        message = "No se pudo cargar la lista. Comprueba la conexión."
                                    } finally {
                                        loading = false
                                    }
                                }
                            }
                        },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = green
                        )
                    ) {
                        Text(if (loading) "CARGANDO..." else "AÑADIR LISTA")
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(message, color = Color.White)

                    Spacer(Modifier.height(20.dp))
                    Text("TV EN DIRECTO", color = Color.White, fontSize = 22.sp)
                    Spacer(Modifier.height(12.dp))

                    Text(
                        "PELÍCULAS • SERIES • FAVORITOS • EPG",
                        color = Color.LightGray
                    )
                    Spacer(Modifier.height(12.dp))
                }

                items(channels) { channel ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable {
                                selectedName = channel.name
                                selectedAddress = channel.address
                            }
                    ) {
                        Text(
                            channel.name,
                            color = Color.Black,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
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
            color = Color.White,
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
            Text("VOLVER A CANALES", color = Color.White)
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
            (value.startsWith("http://") ||
                value.startsWith("https://"))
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
