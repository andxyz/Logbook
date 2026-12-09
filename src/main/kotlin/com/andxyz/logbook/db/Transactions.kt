package com.andxyz.logbook.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun <T> AppDatabase.io(block: AppDatabase.() -> T): T = withContext(Dispatchers.IO) { block() } // JDBC blocks its thread

suspend fun <T> AppDatabase.inTransaction(block: AppDatabase.() -> T): T = io { transactionWithResult { block(this@inTransaction) } }
