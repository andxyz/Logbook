package com.andxyz.logbook.slices.users

import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class UserRepositoryTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
  }

  private val users by lazy { SqlDelightUserRepository(db.database) }

  private fun googleUser(subject: String, email: String, name: String = "Sam Stevens") = NewUser(subject, email, name)

  private suspend fun signedIn(user: NewUser): User = assertNotNull(users.signIn(user))

  @Test
  fun `the first login creates the user, and the next one updates it`() = runBlocking {
    val first = signedIn(googleUser("1001", "sam@andxyz.com"))
    val second = signedIn(googleUser("1001", "sam.stevens@andxyz.com", "Sam S."))
    assertEquals(first.id, second.id)
    assertEquals(first.publicUrlSlug, second.publicUrlSlug)
    assertEquals("sam.stevens@andxyz.com" to "Sam S.", second.email to second.displayName)
    assertTrue(second.updatedAt > first.updatedAt, "${first.updatedAt} then ${second.updatedAt}")
  }

  @Test
  fun `a known user whose new email belongs to another user signs in and keeps the stored email`() = runBlocking {
    val lee = signedIn(googleUser("2001", "lee@andxyz.com"))
    signedIn(googleUser("2002", "kim@andxyz.com"))
    val again = signedIn(googleUser("2001", "KIM@andxyz.com"))
    assertEquals(lee.id, again.id)
    assertEquals("lee@andxyz.com", again.email)
  }

  @Test
  fun `a new user whose email belongs to another user is refused, and the other user stays the same`() = runBlocking {
    val old = signedIn(googleUser("3001", "pat@andxyz.com"))
    assertNull(users.signIn(googleUser("3002", "pat@andxyz.com", "New Pat")))
    assertEquals(old, users.findByGoogleSubject("3001"))
    assertNull(users.findByGoogleSubject("3002"))
  }

  @Test
  fun `first logins at the same moment make one user`() = runBlocking {
    repeat(20) { round ->
      val ids = List(3) { async { signedIn(googleUser("4${round}00", "race$round@andxyz.com")).id } }.awaitAll()
      assertEquals(1, ids.toSet().size, "round $round: $ids")
    }
    assertNotEquals(signedIn(googleUser("5001", "a@andxyz.com")).id, signedIn(googleUser("5002", "b@andxyz.com")).id)
  }
}
