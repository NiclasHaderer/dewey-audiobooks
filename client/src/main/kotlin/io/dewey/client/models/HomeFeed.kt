package io.dewey.client.models

import kotlinx.serialization.Serializable

@Serializable
data class HomeFeed(
    val nextInSeries: List<Book>,
    val recentAuthors: List<Author>,
    val recentBooks: List<Book>,
    val recentSeries: List<Series>,
)
