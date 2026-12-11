@Composable
private fun PlayerScreen(channel: TVChannel?) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var showExitButton by rememberSaveable { mutableStateOf(true) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                exoPlayer.pause()
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    LaunchedEffect(channel?.address) {
        if (channel != null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(channel.address))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
    }

    LaunchedEffect(fullscreen, showExitButton) {
        if (fullscreen && showExitButton) {
            delay(3000)
            showExitButton = false
        }
    }

    if (fullscreen && channel != null) {
        Dialog(
            onDismissRequest = {
                fullscreen = false
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val view = androidx.compose.ui.platform.LocalView.current

            DisposableEffect(view) {
                val window = (view.parent as? DialogWindowProvider)?.window
                val decorView = window?.decorView
                val oldFlags = decorView?.systemUiVisibility ?: 0

                decorView?.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

                onDispose {
                    decorView?.systemUiVisibility = oldFlags
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(fullscreen) {
                        detectTapGestures {
                            showExitButton = true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            player = exoPlayer
                            useController = true
                            resizeMode =
                                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                        }
                    },
                    update = { playerView ->
                        playerView.player = exoPlayer
                        playerView.resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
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
                            }
                            .padding(horizontal = 13.dp, vertical = 7.dp)
                    )
                }
            }
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        player = exoPlayer
                        useController = true
                        resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                    }
                },
                update = { playerView ->
                    playerView.player = exoPlayer
                    playerView.resizeMode =
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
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
                        .clickable {
                            showExitButton = true
                            fullscreen = true
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
