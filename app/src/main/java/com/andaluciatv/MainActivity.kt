
package com.andaluciatv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class TVChannel(
    val name: String,
    val address: String
)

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
    var playlistUrl by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf(emptyList<TVChannel>()) }
    var loading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val green = Color(0xFF087A45)
    val dark = Color(0xFF101A18)

    MaterialTheme {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(dark)
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Spacer(modifier = Modifier.height(25.dp))

                Text(
                    text = "ANDALUCÍA TV",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "TU TELEVISIÓN, A TU MANERA",
                    color = Color(0xFFFFD54F),
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(25.dp))

                Text(
                    text = "Bienvenido",
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(18.dp))

                OutlinedTextField(
                    value = playlistUrl,
                    onValueChange = { playlistUrl = it },
                    label = {
                        Text("Dirección de tu lista M3U")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        if (playlistUrl.isBlank()) {
                            message = "Escribe la dirección de tu lista."
                        } else if (
                            !playlistUrl.startsWith("http://") &&
                            !playlistUrl.startsWith("https://")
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
                                            URL(playlistUrl.trim())
                                                .openConnection() as HttpURLConnection

                                        try {
                                            connection.connectTimeout = 15000
                                            connection.readTimeout = 20000
                                            connection.requestMethod = "GET"
                                            connection.setRequestProperty(
                                                "User-Agent",
                                                "AndaluciaTV/1.0"
                                            )

                                            val text = connection
                                                .inputStream
                                                .bufferedReader()
                                                .use { it.readText() }

                                            parseM3U(text)
                                        } finally {
                                            connection.disconnect()
                                        }
                                    }

                                    channels = result
                                    message = if (result.isEmpty()) {
                                        "No se encontraron canales en la lista."
                                    } else {
                                        "Lista cargada: ${result.size} canales."
                                    }
                                } catch (e: Exception) {
                                    message = "No se pudo cargar la lista. Comprueba la dirección y tu conexión."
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
                    Text(
                        if (loading) "CARGANDO..." else "AÑADIR LISTA"
                    )
                }

                if (message.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = message,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(25.dp))

                Text(
                    text = "TELEVISIÓN EN DIRECTO",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(10.dp))
            }

            items(channels) { channel ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF202D29)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = channel.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Canal disponible",
                            color = Color.LightGray,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(20.dp))

                val sections = listOf(
                    "PELÍCULAS",
                    "SERIES",
                    "FAVORITOS",
                    "GUÍA DE PROGRAMACIÓN",
                    "CONEXIÓN VPN"
                )

                sections.forEach { section ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFF202D29)
                        )
                    ) {
                        Text(
                            text = section,
                            color = Color.White,
                            modifier = Modifier.padding(18.dp),
                            fontSize = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text(
                    text = "ANDALUCÍA TV · VERSIÓN 1.0",
                    color = Color.LightGray,
                    fontSize = 11.sp
                )
            }
        }
    }
}

fun parseM3U(content: String): List<TVChannel> {
    val result = mutableListOf<TVChannel>()
    var channelName: String? = null

    content.removePrefix("\uFEFF")
        .lineSequence()
        .forEach { rawLine ->
            val line = rawLine.trim()

            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                channelName = line.substringAfterLast(",")
                    .trim()
                    .ifBlank { "Canal sin nombre" }
            } else if (
                line.isNotBlank() &&
                !line.startsWith("#") &&
                channelName != null
            ) {
                result.add(
                    TVChannel(
                        name = channelName!!,
                        address = line
                    )
                )
                channelName = null
            }
        }

    return result
}
