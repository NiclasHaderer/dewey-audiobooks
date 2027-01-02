package io.dewey.server.file.analyzer

import io.dewey.server.file.analyzer.impl.parseNames
import kotlin.test.Test
import kotlin.test.assertEquals

class PersonNamesTest {
    @Test
    fun `several names are told apart`() =
        listOf(
            "Terry Pratchett" to listOf("Terry Pratchett"),
            "Terry Pratchett, Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett & Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett and Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Terry Pratchett; Neil Gaiman" to listOf("Terry Pratchett", "Neil Gaiman"),
            "Ann Leckie, Bo Li & Cy Orr" to listOf("Ann Leckie", "Bo Li", "Cy Orr"),
            "Plato, Homer" to listOf("Plato", "Homer"),
            "Ada Moss, Ada Moss," to listOf("Ada Moss"),
            "Kurt Vonnegut, Jr." to listOf("Kurt Vonnegut Jr."),
            "Brandon Sanderson" to listOf("Brandon Sanderson"),
            "Ada   Moss" to listOf("Ada Moss"),
            "Peter Attia, MD, Bill Gifford" to listOf("Peter Attia MD", "Bill Gifford"),
            "Matthew Walker, PhD" to listOf("Matthew Walker PhD"),
            "John Gottman, Ph.D., Nan Silver" to listOf("John Gottman Ph.D.", "Nan Silver"),
            "\u6751\u4e0a\u6625\u6a39, \u5ddd\u4e0a" to listOf("\u6751\u4e0a\u6625\u6a39", "\u5ddd\u4e0a"),
        ).forEach { (names, expected) -> assertEquals(expected, parseNames(names), names) }
}
