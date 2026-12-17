package com.andxyz.logbook.sessions

import com.andxyz.logbook.testing.redisUrl
import com.andxyz.logbook.testing.testRedis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class RedisSessionStorageTest {
  companion object {
    @Container @JvmStatic val redis = testRedis()
  }

  private fun withStorage(ttlSeconds: Int, block: suspend (RedisSessionStorage) -> Unit) {
    val (storage, close) = RedisSessionStorage.connect(redis.redisUrl(), ttlSeconds.seconds)
    try {
      runBlocking { block(storage) }
    } finally {
      close()
    }
  }

  @Test
  fun `a session that is always in use still ends`() =
    withStorage(ttlSeconds = 2) { storage ->
      storage.write("busy", "value")
      assertEquals("value", storage.read("busy"))
      withTimeout(10.seconds) {
        assertFailsWith<NoSuchElementException> {
          while (true) {
            storage.read("busy")
            delay(100.milliseconds)
          }
        }
      }
    }

  @Test
  fun `a session that was deleted is not found`() =
    withStorage(ttlSeconds = 60) { storage ->
      storage.write("gone", "value")
      storage.invalidate("gone")
      assertFailsWith<NoSuchElementException> { storage.read("gone") }
    }
}
