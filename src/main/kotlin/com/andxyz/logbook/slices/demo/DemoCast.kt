package com.andxyz.logbook.slices.demo

import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.txs.Money
import com.andxyz.logbook.slices.txs.TxEntryType
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.EngineAirFilter
import com.andxyz.logbook.slices.txs.traits.Odometer
import com.andxyz.logbook.slices.txs.traits.OdometerData
import com.andxyz.logbook.slices.txs.traits.OilChange
import com.andxyz.logbook.slices.txs.traits.OilChangeData
import com.andxyz.logbook.slices.txs.traits.Receipt
import com.andxyz.logbook.slices.txs.traits.ReceiptData
import com.andxyz.logbook.slices.txs.traits.TireChange
import com.andxyz.logbook.slices.txs.traits.TireChangeData
import com.andxyz.logbook.slices.txs.traits.TirePressure
import com.andxyz.logbook.slices.txs.traits.TirePressureData
import com.andxyz.logbook.slices.txs.traits.TirePurchase
import com.andxyz.logbook.slices.txs.traits.TirePurchaseData
import com.andxyz.logbook.slices.txs.traits.TireSeason
import com.andxyz.logbook.slices.txs.traits.TraitBag
import com.andxyz.logbook.slices.txs.traits.TraitParseResult
import com.andxyz.logbook.slices.txs.traits.TransmissionFluidChange
import com.andxyz.logbook.slices.txs.traits.TransmissionFluidChangeData
import com.andxyz.logbook.slices.txs.traits.TxTrait
import com.andxyz.logbook.slices.txs.traits.Warranty
import com.andxyz.logbook.slices.txs.traits.WarrantyData
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

const val DEMO_SUBJECT_PREFIX = "demo:"
private const val DEMO_EMAIL_DOMAIN = "demo.logbook.test"

val DEMO_ZONE: ZoneId = ZoneId.of("America/Toronto")

data class DemoUser(val name: String, val createdAt: Instant, val ownTags: List<DemoTag>, val logbooks: List<DemoLogbook>) {
  val googleSubject = DEMO_SUBJECT_PREFIX + name
  val email = "$name@$DEMO_EMAIL_DOMAIN"
  val displayName = name.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
}

data class DemoTag(val name: String, val publicId: PublicId? = null)

data class DemoLogbook(
  val name: String,
  val tags: List<String>,
  val txs: List<DemoTx>,
  val isDefault: Boolean = false,
  val publicId: PublicId? = null,
) {
  val createdAt: Instant = txs.minOf { it.createdAt }.minus(Duration.ofMinutes(5))
}

data class DemoTx(
  val title: String,
  val occurredAt: Instant,
  val money: Money,
  val origin: TxProvider,
  val provider: TxProvider,
  val traits: TraitBag,
  val externalId: String?,
  val body: String?,
  val meta: Map<String, String>,
  val createdAt: Instant,
  val updatedAt: Instant,
  val publicId: PublicId?,
)

class TraitValue<D : Any>(private val trait: TxTrait<D>, private val data: D) {
  fun addTo(bag: TraitBag): TraitBag = bag.with(trait, data)
}

infix fun <D : Any> TxTrait<D>.of(data: D) = TraitValue(this, data)

/**
 * A reading that grows by a fixed amount each day. Two txs can change order from one seed day to the next, and it still never goes down.
 */
class Reading(private val anchorDay: LocalDate, private val anchorValue: Double, private val perDay: Double) {
  fun on(day: LocalDate): Double = anchorValue + perDay * ChronoUnit.DAYS.between(anchorDay, day)

  fun km(day: LocalDate): Int = on(day).roundToInt()
}

/** Makes each date of the cast from the moment of the seed, so the newest txs are recent and the seasonal txs are in season. */
class DemoClock(val seededAt: Instant) {
  val seedDay: LocalDate = seededAt.atZone(DEMO_ZONE).toLocalDate()

  fun daysAgo(days: Long): LocalDate = seedDay.minusDays(days)

  fun monthsAgo(months: Long): LocalDate = seedDay.minusMonths(months)

  /** The most recent day with this month and day before the seed day, or the same day [yearsBefore] years earlier. */
  fun last(month: Month, day: Int, yearsBefore: Long = 0): LocalDate {
    val thisYear = LocalDate.of(seedDay.year, month, day)
    return (if (thisYear < seedDay) thisYear else thisYear.minusYears(1)).minusYears(yearsBefore)
  }

  fun tx(
    title: String,
    day: LocalDate,
    money: Money,
    vararg traits: TraitValue<*>,
    by: TxProvider = TxProviders.Manual,
    editedBy: TxProvider? = null,
    externalId: String? = null,
    body: String? = null,
    meta: Map<String, String> = emptyMap(),
    time: LocalTime = LocalTime.of(10, 30),
    loggedAfter: Duration = Duration.ofHours(2),
    publicId: PublicId? = null,
  ): DemoTx {
    val occurredAt = day.atTime(time).atZone(DEMO_ZONE).toInstant()
    val createdAt = minOf(occurredAt + loggedAfter, seededAt)
    val bag = traits.fold(TraitBag.EMPTY) { bag, value -> value.addTo(bag) }
    val canonical =
      when (val parsed = TraitBag.parseRequest(bag.json, by)) {
        is TraitParseResult.Valid -> parsed.traits
        is TraitParseResult.Invalid -> error("The demo tx '$title' has traits that ${by.key} cannot write: ${parsed.errors}")
      }
    return DemoTx(
      title = title,
      occurredAt = occurredAt,
      money = money,
      origin = by,
      provider = editedBy ?: by,
      traits = canonical,
      externalId = externalId,
      body = body,
      meta = meta,
      createdAt = createdAt,
      updatedAt = if (editedBy == null) createdAt else minOf(createdAt + Duration.ofDays(2), seededAt),
      publicId = publicId,
    )
  }

  fun user(name: String, ownTags: List<DemoTag> = emptyList(), logbooks: List<DemoLogbook> = emptyList()): DemoUser {
    val signedUp = logbooks.minOfOrNull { it.createdAt }?.minus(Duration.ofMinutes(10)) ?: seededAt.minus(Duration.ofDays(2))
    return DemoUser(name, signedUp, ownTags, logbooks)
  }
}

private fun spend(amount: String, currency: String = "CAD") = Money(TxEntryType.SPEND, BigDecimal(amount), currency)

private fun fund(amount: String, currency: String = "CAD") = Money(TxEntryType.FUND, BigDecimal(amount), currency)

private fun odometer(km: Int) = Odometer of OdometerData(km)

private fun receipt(invoiceNumber: String) = Receipt of ReceiptData(invoiceNumber)

private fun warranty(months: Int) = Warranty of WarrantyData(months)

private fun oilChange(viscosity: String) = OilChange of OilChangeData(viscosity, filterReplaced = true)

private fun tirePurchase(size: String, quantity: Int) = TirePurchase of TirePurchaseData(size, quantity)

/** The demo users and all of their rows, as of [seededAt]. See `docs/demo-users.md`. */
fun demoCast(seededAt: Instant): List<DemoUser> = with(DemoClock(seededAt)) { listOf(user("first-logbook"), familyMan()) }

private fun DemoClock.familyMan(): DemoUser {
  val oilChangeDay = daysAgo(11)
  val tiresInstalled = last(Month.NOVEMBER, 15)
  val furnaceRebate = last(Month.NOVEMBER, 9)
  val km = Reading(oilChangeDay, 85_000.0, perDay = 49.0)
  val toyota = TxProviders.ToyotaDealership

  val sienna =
    DemoLogbook(
      name = "Toyota Sienna",
      tags = listOf("Car", "Family van"),
      isDefault = true,
      publicId = PublicId.decode("3ZK8M1QW7T4HC"), // the logbook ID of the OpenAPI examples
      txs =
        listOf(
          tx(
            "Transmission fluid change",
            monthsAgo(8),
            spend("289.00"),
            TransmissionFluidChange of TransmissionFluidChangeData("WS"),
            odometer(km.km(monthsAgo(8))),
            receipt("TD-18842"),
            by = toyota,
            externalId = "TD-18842",
          ),
          tx(
            "Winter tires purchased",
            tiresInstalled.minusDays(7),
            spend("1180.00"),
            tirePurchase("235/60R17", 4),
            receipt("TD-20931"),
            warranty(60),
            by = toyota,
            externalId = "TD-20931",
          ),
          tx(
            "Winter tires installed",
            tiresInstalled,
            spend("96.00"),
            TireChange of TireChangeData(TireSeason.WINTER),
            odometer(km.km(tiresInstalled)),
            by = toyota,
            externalId = "TD-20977",
          ),
          tx(
            "Oil change",
            oilChangeDay,
            spend("89.99"),
            oilChange("0W-20"),
            EngineAirFilter of Unit,
            odometer(km.km(oilChangeDay)),
            by = TxProviders.MrLube,
            externalId = "ML-44812",
            body = "Synthetic oil. Rear wiper blade is worn.",
            meta = mapOf("bay" to "3", "technician" to "T-118"),
            time = LocalTime.of(15, 30),
            loggedAfter = Duration.ofMinutes(5),
            publicId = PublicId.decode("7Q2M9X4K1B8ZP"), // the tx ID of the OpenAPI examples
          ),
          tx("Tire pressure check", daysAgo(3), spend("0.00"), TirePressure of TirePressureData(35, 35, 35, 35)),
        ),
    )

  val house =
    DemoLogbook(
      name = "House",
      tags = listOf("House"),
      txs =
        listOf(
          tx("Capacitor replaced on the AC", last(Month.JULY, 12, yearsBefore = 2), spend("185.00")),
          tx("Fan replaced on the AC", last(Month.JULY, 20, yearsBefore = 1), spend("420.00"), receipt("HV-3391")),
          tx(
            "Power-vented electric tank water heater",
            monthsAgo(18),
            spend("2350.00"),
            receipt("PL-10482"),
            warranty(96),
            body = "It replaced the rental water tank.",
          ),
          tx("New furnace", furnaceRebate.minusDays(21), spend("5400.00"), receipt("HV-5207"), warranty(120)),
          tx("Energy rebate for the furnace", furnaceRebate, fund("650.00")),
          tx("New windows, first and second floor", monthsAgo(5), spend("14800.00"), receipt("WD-0932"), warranty(240)),
        ),
    )

  val homeOffice =
    DemoLogbook(
      name = "Home office",
      tags = listOf("Office"),
      txs =
        listOf(
          tx(
            "Dell UltraSharp monitor",
            monthsAgo(14),
            spend("649.99"),
            receipt("BB-7719045"),
            warranty(36),
            by = TxProviders.BestBuy,
            externalId = "BB-7719045",
          ),
          tx(
            "MacBook Air M4, 16 GB",
            monthsAgo(9),
            spend("1499.00"),
            receipt("AP-48812093"),
            warranty(12),
            by = TxProviders.Apple,
            externalId = "AP-48812093",
          ),
          tx(
            "AirPods Pro 3",
            monthsAgo(2),
            spend("329.00"),
            receipt("AP-51200377"),
            warranty(12),
            by = TxProviders.Apple,
            externalId = "AP-51200377",
          ),
        ),
    )

  return user(
    "family-man",
    ownTags = listOf(DemoTag("Family van", PublicId.decode("3ZK8M1QW7T4HC")), DemoTag("Office")), // the tag ID of the OpenAPI examples
    logbooks = listOf(sienna, house, homeOffice),
  )
}
