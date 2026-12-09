package com.andxyz.logbook

import app.cash.sqldelight.driver.jdbc.asJdbcDriver
import com.andxyz.logbook.config.KtorEnv
import com.andxyz.logbook.db.AppDatabase
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.postgresql.ds.PGSimpleDataSource
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.MountableFile

@Testcontainers(disabledWithoutDocker = true)
class SchemaDumpTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
    private val dumpFile = File("db/${KtorEnv.current.id}_schema.sql")
    private const val REGENERATE = "Run `mise run app_db_dump_schema test`"

    private fun inContainer(vararg command: String): String {
      val result = postgres.execInContainer(*command)
      check(result.exitCode == 0) { "${command.first()} failed: ${result.stderr}" }
      return result.stdout
    }

    private val freshDump by lazy {
      db
      inContainer(
          "pg_dump",
          "--username=${postgres.username}",
          "--dbname=${postgres.databaseName}",
          "--schema-only",
          "--no-owner",
          "--no-privileges",
          "--exclude-table=flyway_schema_history",
          "--restrict-key=logbook",
        )
        .also { if (System.getProperty("writeSchemaDump") == "true") dumpFile.writeText(it) }
    }
  }

  private fun String.withoutVersions() = lines().filterNot { it.startsWith("-- Dumped ") }.joinToString("\n")

  private fun dataSource(database: String, schemas: String = "public") =
    PGSimpleDataSource().apply {
      setUrl("jdbc:postgresql://${postgres.host}:${postgres.firstMappedPort}/$database")
      user = postgres.username
      password = postgres.password
      currentSchema = schemas
    }

  private fun PGSimpleDataSource.query(sql: String): List<String> = connection.use { connection ->
    connection.createStatement().use { statement ->
      statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
    }
  }

  @Test
  fun `the schema dump matches a fresh flyway migration`() {
    val committed = if (dumpFile.exists()) dumpFile.readText() else ""
    assertEquals(freshDump.withoutVersions(), committed.withoutVersions(), "$dumpFile is out of date. $REGENERATE")
  }

  @Test
  fun `the final schema sqm gives the same columns and enums as the schema dump`() {
    freshDump
    check(dumpFile.exists()) { "$dumpFile is missing. $REGENERATE" }
    db.execute("DROP DATABASE IF EXISTS from_dump")
    db.execute("CREATE DATABASE from_dump")
    postgres.copyFileToContainer(MountableFile.forHostPath(dumpFile.absolutePath), "/tmp/schema.sql")
    inContainer("psql", "--username=${postgres.username}", "--dbname=from_dump", "--set=ON_ERROR_STOP=1", "--file=/tmp/schema.sql")

    val fromDump = dataSource("from_dump")
    fromDump.connection.use { it.createStatement().use { statement -> statement.execute("CREATE SCHEMA sqm") } }
    AppDatabase.Schema.create(dataSource("from_dump", "sqm,public").asJdbcDriver()) // functions and extensions come from public

    fun columns(schema: String) =
      fromDump.query(
        """
        SELECT concat_ws(' ', table_name || '.' || column_name, udt_name, 'nullable=' || is_nullable,
          'default=' || (column_default IS NOT NULL), 'identity=' || is_identity,
          character_maximum_length, numeric_precision, numeric_scale)
        FROM information_schema.columns
        WHERE table_schema = '$schema'
        ORDER BY table_name, ordinal_position
        """,
      )
    fun enums(schema: String) =
      fromDump.query(
        """
        SELECT t.typname || ' ' || string_agg(e.enumlabel, ',' ORDER BY e.enumsortorder)
        FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid JOIN pg_namespace n ON n.oid = t.typnamespace
        WHERE n.nspname = '$schema'
        GROUP BY t.typname ORDER BY t.typname
        """,
      )

    val fix = "Change V1__sqldelight_final_schema.sqm to match $dumpFile"
    assertEquals(columns("public"), columns("sqm"), fix)
    assertEquals(enums("public"), enums("sqm"), fix)
  }
}
