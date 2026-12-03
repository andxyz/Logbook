package com.andxyz.logbook.txs

import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.db.retryOnPublicIdCollision
import com.andxyz.logbook.db.toUtc
import com.andxyz.logbook.txs.providers.TxProviders
import com.andxyz.logbook.txs.traits.TraitBag
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertReturning
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction

interface TxRepository {
    suspend fun create(tx: NewTx): Tx
    suspend fun find(publicId: PublicId): Tx?
    suspend fun listForLogbook(logbookId: Long): List<Tx>
}

class ExposedTxRepository : TxRepository {
    override suspend fun create(tx: NewTx): Tx {
        val provider = TxProviders[tx.providedBy]
        val unknown = tx.traits.keys - provider.traitKeys
        require(unknown.isEmpty()) { "${tx.providedBy} may not write traits $unknown" }
        return retryOnPublicIdCollision("txs_public_id_key") {
            suspendTransaction {
                Txs.insertReturning {
                    it[logbookId] = tx.logbookId
                    it[providedBy] = tx.providedBy
                    it[entryType] = tx.money.entryType
                    it[totalAmount] = tx.money.totalAmount
                    it[currencyCode] = tx.money.currencyCode
                    it[payload] = tx.traits.json
                    it[occurredAt] = tx.occurredAt.toUtc()
                }.single().let(::toTx)
            }
        }
    }

    override suspend fun find(publicId: PublicId): Tx? = suspendTransaction {
        Txs.selectAll().where { Txs.publicId eq publicId.value }.singleOrNull()?.let(::toTx)
    }

    override suspend fun listForLogbook(logbookId: Long): List<Tx> = suspendTransaction {
        Txs.selectAll().where { Txs.logbookId eq logbookId }.orderBy(Txs.occurredAt, SortOrder.DESC).map(::toTx)
    }

    private fun toTx(row: ResultRow) = Tx(
        id = row[Txs.id].value,
        publicId = PublicId(row[Txs.publicId]),
        logbookId = row[Txs.logbookId].value,
        provider = TxProviders[row[Txs.providedBy]],
        money = Money(row[Txs.entryType], row[Txs.totalAmount], row[Txs.currencyCode]),
        traits = TraitBag.of(row[Txs.payload]),
        occurredAt = row[Txs.occurredAt].toInstant(),
        createdAt = row[Txs.createdAt].toInstant(),
        updatedAt = row[Txs.updatedAt].toInstant(),
    )
}
