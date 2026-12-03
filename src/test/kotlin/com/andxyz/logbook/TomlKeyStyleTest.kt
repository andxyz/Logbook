package com.andxyz.logbook

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class TomlKeyStyleTest {
    private val snakeCase = Regex("""[a-z][a-z0-9_]*""")
    private val table = Regex("""^\s*\[+\s*([^\]]+?)\s*]+""")
    private val key = Regex("""^\s*([^\s=#\[]+)\s*=""")

    @Test
    fun `every table and key in application toml files is snake_case`() {
        val files = File("src/main/resources").listFiles { f -> f.name.matches(Regex("""application.*\.toml""")) }!!
        assertTrue(files.isNotEmpty(), "No application*.toml files found")
        val offenders = files.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line ->
                val name = table.find(line)?.groupValues?.get(1) ?: key.find(line)?.groupValues?.get(1)
                val bad = name?.split('.')?.filterNot { snakeCase.matches(it) }.orEmpty()
                if (bad.isEmpty()) null else "${file.name}:${i + 1} '$name'"
            }
        }
        assertTrue(offenders.isEmpty(), "Use snake_case for TOML tables and keys: $offenders")
    }
}
