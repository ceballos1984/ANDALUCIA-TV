package com.andaluciatv

/** Precomputed channel groups used by the Compose UI. */
data class ChannelCatalog(
    val all: List<TVChannel>,
    val movies: List<TVChannel>,
    val series: List<TVChannel>,
    val sports: List<TVChannel>,
    val live: List<TVChannel>
)
