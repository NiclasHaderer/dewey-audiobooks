package io.dewey.server.common.extensions

import me.xdrop.fuzzywuzzy.FuzzySearch

private const val MATCH_THRESHOLD = 80

// The time a comparison takes grows with the query, and it is made for every book, author and series
private const val MAX_QUERY_LENGTH = 100

// The fuzzy ratio penalizes a query that is much shorter than the value, so "ali" never reaches the threshold against
// "Alice's Adventures in Wonderland". A literal substring therefore always matches, ranked above every fuzzy match and
// prefixes first.
private fun score(
    query: String,
    value: String,
): Int =
    when {
        value.startsWith(query, ignoreCase = true) -> 102
        value.contains(query, ignoreCase = true) -> 101
        else -> FuzzySearch.weightedRatio(query, value)
    }

fun <T> Iterable<T>.fuzzy(
    query: String,
    getValues: (T) -> List<String>,
): List<T> {
    val needle = query.trim().take(MAX_QUERY_LENGTH)
    if (needle.isEmpty()) return emptyList()
    return this
        .map { item -> item to getValues(item).maxOfOrNull { score(needle, it) } }
        .filter { (_, match) -> match != null && match > MATCH_THRESHOLD }
        .sortedByDescending { (_, match) -> match }
        .map { (item, _) -> item }
}
