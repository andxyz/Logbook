package com.andxyz.logbook.slices.tags

import java.time.Instant

data class Tag(val id: Long, val name: String, val createdAt: Instant, val updatedAt: Instant)
