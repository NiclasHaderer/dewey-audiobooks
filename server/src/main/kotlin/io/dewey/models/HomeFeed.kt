package io.dewey.models

import kotlinx.serialization.Serializable

@Serializable
data class HomeFeed(
    val nextInSeries: List<Book>,
    val recentBooks: List<Book>,
    val recentSeries: List<Series>,
    val recentAuthors: List<Author>,
)
