
package com.andaluciatv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
                    onValueChange = {
                        playlistUrl = it
                        message = ""
                    },
                    label = {
                        Text("Dirección de tu lista M3U")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = {
                        message = when {
                            playlistUrl.isBlank() ->
                                "Escribe la dirección de tu lista."

                            playlistUrl.startsWith("http://") ||
                            playlistUrl.startsWith("https://") ->
                                "Dirección introducida. Aún falta cargar la lista."

                            else ->
                                "La dirección debe comenzar por http:// o https://"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = green
                    )
                ) {
                    Text("AÑADIR LISTA")
                }

                if (message.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = message,
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }

                Spacer(modifier = Modifier.height(25.dp))
            }

            val sections = listOf(
                "📺  TELEVISIÓN EN DIRECTO",
                "🎬  PELÍCULAS",
                "📁  SERIES",
                "⭐  FAVORITOS",
                "📅  GUÍA DE PROGRAMACIÓN",
                "🔒  CONEXIÓN VPN"
            )

            items(sections.size) { index ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF202D29)
                    )
                ) {
                    Text(
                        text = sections[index],
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(20.dp)
                    )
                }
            }

            item {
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
