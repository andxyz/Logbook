package com.andxyz.logbook.db

data class PageCursor(val id: PublicId, val direction: Direction) {
  enum class Direction {
    STARTING_AFTER,
    ENDING_BEFORE,
  }
}

data class Page<T>(val items: List<T>, val hasMore: Boolean)
