@Composable
private fun PlayerScreen(channel: TVChannel?) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var fullscreen by rememberSaveable {
        mutableStateOf(false)
    }

    var showExitButton by rememberSaveable {
        mutableStateOf(true)
    }

    val player = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                player.pause()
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
                    factory = {
                        PlayerView(it).apply {
                            this.player = player
                            useController = true
                            resizeMode =
                                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        }
                    },
                    update = {
                        it.player = player
                        it.resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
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
                            .padding(
                                horizontal = 14.dp,
                                vertical = 8.dp
                            )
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
                factory = {
                    PlayerView(it).apply {
                        this.player = player
                        useController = true
                        resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = {
                    it.player = player
                    it.resizeMode =
                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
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
                        .padding(
                            horizontal = 12.dp,
                            vertical = 5.dp
                        )
                )
            }
        }
    }
}
