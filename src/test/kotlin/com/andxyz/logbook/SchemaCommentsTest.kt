package com.andxyz.logbook

import com.andxyz.logbook.db.AppTables
import com.andxyz.logbook.db.columnCommentStatements
import com.andxyz.logbook.testing.migratedDatabase
import com.andxyz.logbook.testing.testPostgres
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@Testcontainers(disabledWithoutDocker = true)
class SchemaCommentsTest {
  companion object {
    @Container @JvmStatic val postgres = testPostgres()

    private val db by lazy { postgres.migratedDatabase() }
    private val migrationDir = File("src/main/resources/db/migration")
    private val devStatementsFile = File("build/column-comments.sql")
  }

  private fun String.unquoted() = replace(Regex(""""([a-z_][a-z0-9_]*)""""), "$1")

  private fun migrationThatAdds(statement: String): File {
    val (table, column) = Regex("""^COMMENT ON COLUMN (\w+)\.(\w+) IS """).find(statement)!!.destructured
    val createTable = Regex("""CREATE TABLE $table\s*\((.*?)\n\);""", RegexOption.DOT_MATCHES_ALL)
    val inCreate = Regex("""^\s*$column\s""", RegexOption.MULTILINE)
    val addColumn = Regex("""ALTER TABLE $table\s+ADD COLUMN (IF NOT EXISTS )?$column\b""")
    return migrationDir
      .listFiles { f -> f.name.matches(Regex("""^V\d+__.*\.sql$""")) }
      .orEmpty()
      .sortedBy { it.name.substringAfter('V').substringBefore("__").toInt() }
      .lastOrNull { file ->
        val sql = file.readText()
        createTable.find(sql)?.groupValues?.get(1)?.let(inCreate::containsMatchIn) == true || addColumn.containsMatchIn(sql)
      } ?: error("No migration adds $table.$column")
  }

  @Test
  fun `the flyway migrations have the comments of the exposed tables`() {
    val statements =
      columnCommentStatements(db.dataSource).map { it.substringBefore(" IS ").unquoted() + " IS " + it.substringAfter(" IS ") }
    if (System.getProperty("writeColumnComments") == "true") {
      statements.forEach { statement ->
        val file = migrationThatAdds(statement)
        val existing = Regex("""^${Regex.escape(statement.substringBefore(" IS "))} IS .*;$""", RegexOption.MULTILINE)
        val sql = file.readText()
        file.writeText(if (existing.containsMatchIn(sql)) existing.replace(sql) { "$statement;" } else "$sql\n$statement;\n")
      }
      devStatementsFile.parentFile.mkdirs()
      devStatementsFile.writeText(statements.joinToString("") { "$it;\n" })
      return
    }
    assertEquals(emptyList(), statements, "A .comment() differs from the migrations. Run `mise run app_db_comments`")
  }

  @Test
  fun `the exposed tables list every column of the database`() {
    val exposed = AppTables.flatMap { table -> table.columns.map { "${table.tableName}.${it.name}" } }.sorted()
    val database =
      db.query(
        """
        SELECT table_name || '.' || column_name FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
        ORDER BY 1
        """,
      )
    assertEquals(database, exposed, "Add each column to its Exposed table in the slice, with a .comment()")
  }
}
