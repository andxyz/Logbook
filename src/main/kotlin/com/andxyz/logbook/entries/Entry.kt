package com.andxyz.logbook.entries

import kotlinx.serialization.Serializable
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.javatime.CurrentTimestamp
import org.jetbrains.exposed.v1.javatime.timestamp

object Entries : LongIdTable("entries") {
    val title = varchar("title", 200)
    val body = text("body")
    val createdAt = timestamp("created_at").defaultExpression(CurrentTimestamp)
}

@Serializable
data class Entry(val id: Long, val title: String, val body: String, val createdAt: String)

@Serializable
data class NewEntry(val title: String, val body: String)
