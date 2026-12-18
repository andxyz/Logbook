package com.andxyz.logbook.slices.demo

import com.andxyz.logbook.db.PublicId
import com.andxyz.logbook.slices.txs.Money
import com.andxyz.logbook.slices.txs.TxEntryType
import com.andxyz.logbook.slices.txs.providers.TxProvider
import com.andxyz.logbook.slices.txs.providers.TxProviders
import com.andxyz.logbook.slices.txs.traits.CabinAirFilter
import com.andxyz.logbook.slices.txs.traits.EngineAirFilter
import com.andxyz.logbook.slices.txs.traits.NextService
import com.andxyz.logbook.slices.txs.traits.NextServiceData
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
import java.util.Locale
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

private fun nextService(km: Int? = null, date: LocalDate? = null) = NextService of NextServiceData(km, date)

/** The demo users and all of their rows, as of [seededAt]. See `docs/demo-users.md`. */
fun demoCast(seededAt: Instant): List<DemoUser> =
  with(DemoClock(seededAt)) { listOf(user("first-logbook"), familyMan(), retired(), vanlife(), biker(), homeOffice(), pilot()) }

/** Guile Says: "Go home and be a family man!" */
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

private fun DemoClock.retired(): DemoUser {
  val septicPumped = monthsAgo(30)
  val winterized = last(Month.OCTOBER, 19)

  val cottage =
    DemoLogbook(
      name = "Lake cottage",
      tags = listOf("Cottage"),
      isDefault = true,
      txs =
        listOf(
          tx("Septic tank pumped", septicPumped, spend("425.00"), nextService(date = septicPumped.plusYears(3))),
          tx("Roof shingles replaced", last(Month.JULY, 8, yearsBefore = 1), spend("9600.00"), receipt("RF-2207"), warranty(180)),
          tx("Water system opened", last(Month.MAY, 16), spend("0.00"), body = "Primed the pump. No leaks."),
          tx("Dock sections installed", last(Month.MAY, 17), spend("380.00")),
          tx("Water system closed for winter", last(Month.OCTOBER, 18), spend("160.00")),
        ),
    )

  val boat =
    DemoLogbook(
      name = "Fishing boat",
      tags = listOf("Boat"),
      txs =
        listOf(
          tx("Outboard oil and filter change", last(Month.MAY, 20), spend("145.00"), oilChange("10W-30")),
          tx("Water pump impeller replaced", last(Month.MAY, 21), spend("210.00")),
          tx("Propeller, bought in the US", last(Month.JULY, 11), spend("189.00", "USD"), receipt("MM-88213")),
          tx("Old trolling motor sold", last(Month.AUGUST, 9), fund("350.00")),
          tx("Outboard winterized", winterized, spend("240.00"), nextService(date = LocalDate.of(winterized.year + 1, Month.MAY, 15))),
        ),
    )

  val trailer =
    DemoLogbook(
      name = "Boat trailer",
      tags = listOf("Boat", "Trailer"),
      txs =
        listOf(
          tx(
            "Two new trailer tires",
            last(Month.MAY, 6, yearsBefore = 1),
            spend("318.00"),
            tirePurchase("ST205/75R14", 2),
            receipt("TT-4410"),
          ),
          tx("Wheel bearings repacked", last(Month.MAY, 13), spend("165.00")),
        ),
    )

  return user("retired", ownTags = listOf(DemoTag("Trailer")), logbooks = listOf(cottage, boat, trailer))
}

private fun DemoClock.vanlife(): DemoUser {
  val oilChangeDay = daysAgo(21)
  val km = Reading(oilChangeDay, 148_200.0, perDay = 110.0)

  fun odometerOn(day: LocalDate) = odometer(km.km(day))

  val van =
    DemoLogbook(
      name = "Ford Transit van",
      tags = listOf("RV", "Camper van"),
      isDefault = true,
      txs =
        listOf(
          last(Month.JANUARY, 14).let { day ->
            tx("Oil change in Arizona", day, spend("96.00", "USD"), oilChange("5W-30"), odometerOn(day))
          },
          last(Month.MARCH, 9).let { day ->
            tx(
              "Two front tires in Utah",
              day,
              spend("438.00", "USD"),
              tirePurchase("235/65R16C", 2),
              receipt("UT-55102"),
              odometerOn(day),
            )
          },
          last(Month.JUNE, 12).let { day ->
            tx(
              "Engine and cabin air filters in Colorado",
              day,
              spend("164.00", "USD"),
              EngineAirFilter of Unit,
              CabinAirFilter of Unit,
              odometerOn(day),
            )
          },
          last(Month.OCTOBER, 6).let { day ->
            tx("Front brake pads in Maine", day, spend("389.00", "USD"), odometerOn(day), receipt("ME-20931"), warranty(12))
          },
          tx(
            "Oil change",
            oilChangeDay,
            spend("112.00"),
            oilChange("5W-30"),
            odometerOn(oilChangeDay),
            receipt("ML-51907"),
            nextService(km = km.km(oilChangeDay) + 8_000, date = oilChangeDay.plusMonths(6)),
            by = TxProviders.MrLube,
            editedBy = TxProviders.Manual, // the owner corrected the odometer
            externalId = "ML-51907",
            loggedAfter = Duration.ofMinutes(5),
          ),
          tx("Tire pressure check", daysAgo(4), spend("0.00"), TirePressure of TirePressureData(49, 49, 72, 72)),
        ),
    )

  val livingSpace =
    DemoLogbook(
      name = "Van living space",
      tags = listOf("RV", "Camper van"),
      txs =
        listOf(
          tx("Insulation, floor and wall panels", monthsAgo(26), spend("2900.00"), receipt("BLD-1042")),
          tx("Solar panels and lithium battery", monthsAgo(25), spend("4200.00"), receipt("SOL-7731"), warranty(60)),
          tx("Cabin heater installed", monthsAgo(25).plusDays(9), spend("1150.00"), receipt("HT-3120"), warranty(24)),
          tx("Roof vent fan installed", monthsAgo(24), spend("420.00"), warranty(24)),
          tx("Water pump replaced in California", last(Month.FEBRUARY, 17), spend("89.00", "USD")),
          tx("Fridge compressor repaired in Montana", last(Month.JULY, 23), spend("310.00", "USD"), receipt("MT-0611")),
        ),
    )

  return user("vanlife", ownTags = listOf(DemoTag("Camper van")), logbooks = listOf(van, livingSpace))
}

private fun DemoClock.biker(): DemoUser {
  val valveCheck = last(Month.SEPTEMBER, 12)
  val km = Reading(valveCheck, 24_000.0, perDay = 16.0)

  fun odometerOn(day: LocalDate) = odometer(km.km(day))

  val motorcycle =
    DemoLogbook(
      name = "Honda CB500X",
      tags = listOf("Motorcycle"),
      isDefault = true,
      txs =
        listOf(
          tx("New battery", last(Month.APRIL, 10), spend("139.00"), warranty(24)),
          last(Month.APRIL, 18).let { day -> tx("Oil and filter change", day, spend("96.00"), oilChange("10W-40"), odometerOn(day)) },
          tx("Front and rear tires", last(Month.MAY, 9), spend("520.00"), tirePurchase("110/80R19 and 160/60R17", 2), receipt("MC-7704")),
          last(Month.JULY, 15).let { day -> tx("Chain and sprockets replaced", day, spend("385.00"), odometerOn(day)) },
          tx("Brake fluid flushed", last(Month.AUGUST, 22), spend("120.00")),
          tx("Valve clearance check", valveCheck, spend("410.00"), odometerOn(valveCheck), nextService(km = 48_000)),
          tx("Stock exhaust sold", last(Month.OCTOBER, 3), fund("180.00")),
          tx("Stored for winter", last(Month.NOVEMBER, 2), spend("25.00"), body = "Fuel stabilizer added. The battery is on a tender."),
        ),
    )

  return user("biker", logbooks = listOf(motorcycle))
}

private fun DemoClock.homeOffice(): DemoUser {
  val monitorBought = seedDay.plusWeeks(3).minusMonths(36) // its 36-month warranty ends 3 weeks after the seed day
  val bestBuy = TxProviders.BestBuy
  val apple = TxProviders.Apple

  val office =
    DemoLogbook(
      name = "Home office",
      tags = listOf("Work equipment"),
      isDefault = true,
      txs =
        listOf(
          tx(
            "27-inch monitor",
            monitorBought,
            spend("749.99"),
            receipt("BB-6120447"),
            warranty(36),
            by = bestBuy,
            externalId = "BB-6120447",
          ),
          tx(
            "MacBook Pro 14",
            monthsAgo(20),
            spend("2899.00"),
            receipt("AP-40377120"),
            warranty(12),
            by = apple,
            externalId = "AP-40377120",
          ),
          tx("Standing desk", monthsAgo(16), spend("680.00"), warranty(60)),
          tx("Office chair", monthsAgo(16).plusDays(3), spend("540.00"), warranty(120)),
          tx("Laser printer", monthsAgo(10), spend("329.99"), receipt("BB-7340981"), warranty(12), by = bestBuy, externalId = "BB-7340981"),
          tx(
            "Battery replaced",
            monthsAgo(2),
            spend("249.00"),
            receipt("AP-52011846"),
            warranty(3),
            by = apple,
            externalId = "AP-52011846",
          ),
          tx("Mechanical keyboard", daysAgo(42), spend("189.99"), receipt("BB-7811200"), by = bestBuy, externalId = "BB-7811200"),
          tx("Refund for the keyboard", daysAgo(35), fund("189.99"), receipt("BB-7811377"), by = bestBuy, externalId = "BB-7811377"),
          tx("Printer drum replaced", daysAgo(14), spend("119.00")),
        ),
    )

  return user("home-office", ownTags = listOf(DemoTag("Work equipment")), logbooks = listOf(office))
}

private fun DemoClock.pilot(): DemoUser {
  val newestInspection = daysAgo(9)
  val cessnaTach = Reading(newestInspection, 4312.6, perDay = 390.0 / 365)
  val overhaul = daysAgo(700)
  val piperTach = Reading(overhaul, 2003.4, perDay = 150.0 / 365)

  fun Reading.hoursOn(day: LocalDate) = mapOf("tach_hours" to "%.1f".format(Locale.ROOT, on(day)))

  val inspectionCosts = listOf("2140.00", "3650.00", "1985.00", "2260.00", "2075.00", "3400.00", "1950.00", "2300.00", "2010.00", "3900.00")
  val inspections = inspectionCosts.flatMapIndexed { index, cost ->
    val day = newestInspection.minusWeeks(13L * index)
    val oilDay = day.minusDays(45)
    val annual = index % 4 == 1 // each fourth inspection, and the newest one is a 100-hour inspection
    listOf(
      tx(
        if (annual) "Annual inspection" else "100-hour inspection",
        day,
        spend(cost),
        receipt("AMO-${5210 - 37 * index}"),
        nextService(date = day.plusWeeks(13)),
        meta = cessnaTach.hoursOn(day),
      ),
      tx("Oil and filter change (50 hours)", oilDay, spend("310.00"), oilChange("15W-50"), meta = cessnaTach.hoursOn(oilDay)),
    )
  }

  fun cessna(title: String, daysAgo: Long, money: Money, vararg traits: TraitValue<*>) =
    daysAgo(daysAgo).let { day -> tx(title, day, money, *traits, meta = cessnaTach.hoursOn(day)) }

  fun piper(title: String, daysAgo: Long, money: Money, vararg traits: TraitValue<*>) =
    daysAgo(daysAgo).let { day -> tx(title, day, money, *traits, meta = piperTach.hoursOn(day)) }

  val cessna =
    DemoLogbook(
      name = "Cessna 172 trainer",
      tags = listOf("Aircraft", "Training fleet"),
      isDefault = true,
      txs =
        inspections +
          listOf(
            cessna("Vacuum pump replaced", 610, spend("1150.00"), receipt("AMO-4630"), warranty(12)),
            cessna(
              "Transponder and altimeter check (24 months)",
              500,
              spend("380.00"),
              receipt("AVX-2291"),
              nextService(date = daysAgo(500).plusMonths(24)),
            ),
            cessna("ELT battery replaced", 400, spend("240.00"), nextService(date = daysAgo(400).plusYears(5))),
            cessna("Compass swing", 310, spend("220.00")),
            cessna("Two new main tires", 240, spend("760.00"), tirePurchase("6.00-6", 2), receipt("AMO-4982")),
            cessna("Brake linings replaced", 180, spend("340.00")),
            cessna("Wingtip repaired after hangar damage", 130, spend("2800.00"), receipt("AMO-5121")),
            tx("Insurance payout for the wingtip repair", daysAgo(95), fund("2300.00")),
          ),
    )

  val piper =
    DemoLogbook(
      name = "Piper Archer tourer",
      tags = listOf("Aircraft"),
      txs =
        listOf(
          piper("Engine overhaul at 2,000 hours", 700, spend("46800.00"), receipt("ENG-0417"), warranty(24)),
          piper("Annual inspection", 560, spend("2900.00"), receipt("AMO-4688"), nextService(date = daysAgo(560).plusYears(1))),
          piper("Oil and filter change", 380, spend("290.00"), oilChange("15W-50")),
          tx("New battery", daysAgo(260), spend("410.00"), warranty(24)),
          piper("Annual inspection", 195, spend("3100.00"), receipt("AMO-5055"), nextService(date = daysAgo(195).plusYears(1))),
          piper("Oil and filter change", 75, spend("290.00"), oilChange("15W-50")),
        ),
    )

  return user("pilot", ownTags = listOf(DemoTag("Aircraft"), DemoTag("Training fleet")), logbooks = listOf(cessna, piper))
}
