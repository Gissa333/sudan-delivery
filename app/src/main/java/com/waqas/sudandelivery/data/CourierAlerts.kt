package com.waqas.sudandelivery.data

import java.util.Calendar
import java.util.TimeZone

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * رصيد المندوب المنجز: مجموع رسوم توصيل طلباته المسلمة
 * وعددها، وإجمالي اليوم وعدده. منطق نقي قابل للاختبار،
 * لا يعتمد على الواجهة ولا على الخادم.
 */
data class CourierEarnings(
    /** مجموع رسوم توصيل كل الطلبات المسلمة بالجنيه السوداني. */
    val totalFees: Long = 0L,
    /** عدد التوصيلات المنجزة كلها. */
    val deliveredCount: Int = 0,
    /** مجموع رسوم توصيلات اليوم وحده. */
    val todayFees: Long = 0L,
    /** عدد توصيلات اليوم وحده. */
    val todayCount: Int = 0
)

object CourierEarningsLogic {

    /**
     * يحسب الرصيد من طلبات المندوب: المسلمة إليه هو فقط
     * (delivered وcourierId هو معرّفه)، دون تكرار الطلب
     * الواحد إن ظهر مرتين في القائمة، ورسوم سالبة شاذة
     * تُعامل صفرًا حتى لا تنقص الرصيد. «اليوم» هو نافذة
     * [dayStartMillis, dayEndMillis) بطابع التسليم deliveredAt؛
     * طلب مسلم بلا طابع تسليم يدخل الإجمالي ولا يدخل اليوم.
     */
    fun compute(
        orders: List<Order>,
        uid: String,
        dayStartMillis: Long,
        dayEndMillis: Long
    ): CourierEarnings {
        if (uid.isBlank()) return CourierEarnings()
        var totalFees = 0L
        var deliveredCount = 0
        var todayFees = 0L
        var todayCount = 0
        val seen = mutableSetOf<String>()
        for (order in orders) {
            if (!CourierLogic.isDelivered(order)) continue
            if (!CourierLogic.isMine(order, uid)) continue
            val key = orderKey(order)
            if (key.isNotBlank() && !seen.add(key)) continue
            val fee = order.deliveryFee.coerceAtLeast(0L)
            totalFees += fee
            deliveredCount++
            if (order.deliveredAt in dayStartMillis until dayEndMillis) {
                todayFees += fee
                todayCount++
            }
        }
        return CourierEarnings(
            totalFees = totalFees,
            deliveredCount = deliveredCount,
            todayFees = todayFees,
            todayCount = todayCount
        )
    }

    /** رصيد اللحظة [nowMillis] بتوقيت الجهاز المحلي افتراضيًا. */
    fun computeNow(
        orders: List<Order>,
        uid: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): CourierEarnings {
        val (start, end) = dayWindow(nowMillis, timeZone)
        return compute(orders, uid, start, end)
    }

    /** نافذة اليوم المحلي الذي تقع فيه اللحظة: [منتصف الليل، منتصف الليل التالي). */
    fun dayWindow(nowMillis: Long, timeZone: TimeZone): Pair<Long, Long> {
        val calendar = Calendar.getInstance(timeZone)
        calendar.timeInMillis = nowMillis
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val start = calendar.timeInMillis
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        return start to calendar.timeInMillis
    }

    /** مفتاح الطلب الثابت للمقارنة ومنع التكرار. */
    fun orderKey(order: Order): String =
        order.serverId.ifBlank { order.id }
}

/** نوع حدث يستحق تنبيه المندوب فورًا. */
enum class CourierEventKind {
    /** طلب جاهز جديد لم يقبله مندوب بعد. */
    NEW_READY,

    /** تغيرت حالة توصيلة مسندة إليّ، أو أُسندت إليّ توصيلة نشطة جديدة. */
    MY_STATUS_CHANGED
}

/**
 * حدث واحد مكتشف من التحديث الحي، ببصمة ثابتة تمنع تكرار
 * التنبيه نفسه مهما تكررت نبضات التحديث.
 */
data class CourierEvent(
    val kind: CourierEventKind,
    val orderKey: String,
    val providerName: String,
    val customerName: String,
    val deliveryFee: Long,
    val status: OrderStatus,
    /** الحالة السابقة؛ null إن أُسند الطلب إليّ للتو. */
    val previousStatus: OrderStatus?,
    val fingerprint: String,
    /** قسم الخدمة، حتى يفتح التنبيه قسمه وحده. */
    val section: CourierServiceSection = CourierServiceSection.OTHER,
    /** مرحلة البروتوكول الحالية والسابقة، لانتقالات لا تغيّر status. */
    val protocolStage: String = "",
    val previousProtocolStage: String = "",
    val studentName: String = "",
    val schoolName: String = "",
    val pickupTime: String = ""
) {
    val isSchoolTrip: Boolean
        get() = section == CourierServiceSection.SCHOOL_TRANSPORT

    val title: String
        get() = when {
            kind == CourierEventKind.NEW_READY && isSchoolTrip ->
                "رحلة مدرسة جاهزة اليوم بانتظار سائق"
            kind == CourierEventKind.NEW_READY ->
                "طلب ${section.label} جاهز جديد بانتظار مندوب"
            previousStatus == null && isSchoolTrip ->
                "أُسندت إليك رحلة مدرسة"
            previousStatus == null -> "أُسند إليك طلب توصيل"
            status == OrderStatus.CANCELLED ||
                protocolStage == "cancelled" -> "أُلغي طلب توصيلك"
            status == OrderStatus.DELIVERED ||
                protocolStage == "completed" ->
                if (isSchoolTrip) "اكتملت رحلتك" else "تم تسليم طلبك"
            isSchoolTrip -> "تغيرت مرحلة رحلتك"
            else -> "تغيرت حالة توصيلك"
        }

    val body: String
        get() {
            val provider = providerName.ifBlank { "مقدم خدمة" }
            val customer = customerName.ifBlank { "العميل" }
            val fee = Pricing.formatSdg(deliveryFee.coerceAtLeast(0L))
            val student = studentName.ifBlank { customer }
            val school = schoolName.ifBlank { provider }
            val stageNow = ServiceProtocolLogic.stageLabel(
                protocolStage.ifBlank { status.serverValue }
            )
            val stageBefore = ServiceProtocolLogic.stageLabel(
                previousProtocolStage.ifBlank {
                    previousStatus?.serverValue ?: ""
                }
            )
            return when {
                kind == CourierEventKind.NEW_READY && isSchoolTrip ->
                    "رحلة الطالب $student إلى $school جاهزة اليوم" +
                        (if (pickupTime.isNotBlank()) {
                            "، وقت الذهاب $pickupTime"
                        } else {
                            ""
                        }) +
                        ". اقبلها قبل أن يسبقك سائق آخر."
                kind == CourierEventKind.NEW_READY ->
                    "طلب $provider جاهز للاستلام والتوصيل إلى $customer، " +
                        "رسوم التوصيل $fee. اقبله قبل أن يسبقك مندوب آخر."
                previousStatus == null && isSchoolTrip ->
                    "رحلة الطالب $student إلى $school مسندة إليك " +
                        "الآن ($stageNow)."
                previousStatus == null ->
                    "طلب $provider مسند إليك الآن (${status.label})، " +
                        "التوصيل إلى $customer ورسومه $fee."
                isSchoolTrip ->
                    "رحلة الطالب $student إلى $school: " +
                        "من «$stageBefore» إلى «$stageNow»."
                else ->
                    "طلب $provider إلى $customer: " +
                        "من «$stageBefore» إلى «$stageNow»، " +
                        "رسوم التوصيل $fee."
            }
        }
}

/** لقطة خفيفة لطلب واحد للمقارنة بين تحديثين، بلا حقول كبيرة. */
data class CourierOrderSnapshot(
    val key: String,
    val status: OrderStatus,
    val courierId: String,
    val providerName: String,
    val customerName: String,
    val deliveryFee: Long,
    /** طابع بلوغ الحالة الحالية، يدخل بصمة الحدث. */
    val stageAt: Long,
    val section: CourierServiceSection = CourierServiceSection.OTHER,
    /** مرحلة البروتوكول الفعلية، انتقالها وحده حدث منبّه. */
    val protocolStage: String = "",
    val studentName: String = "",
    val schoolName: String = "",
    val pickupTime: String = ""
)

/** لقطة الجاهزة وتوصيلاتي معًا في لحظة تحميل واحدة. */
data class CourierSnapshot(
    val ready: List<CourierOrderSnapshot>,
    val mine: List<CourierOrderSnapshot>
)

/**
 * منطق نقي لكشف أحداث التنبيه من التحديث الحي، قابل للاختبار:
 * طلب جاهز جديد، أو تغير حالة توصيلة مسندة إليّ.
 *
 * قواعد منع الإزعاج والتكرار:
 * - أول تحميل ([previous] تساوي null) لا ينبّه أبدًا، بل يؤسس اللقطة.
 * - طلب كان جاهزًا ثم صار مسندًا إليّ هو قبولي أنا غالبًا، فلا تنبيه.
 * - توصيلة نشطة تظهر مسندة إليّ من العدم تنبّه؛ أما مسلمة أو ملغية
 *   تظهر فجأة (حد قائمة أو جهاز آخر) فلا تنبّه.
 * - كل حدث ببصمة، وما في [alreadyNotified] لا يتكرر.
 */
object CourierEventLogic {

    fun snapshotOf(order: Order): CourierOrderSnapshot = CourierOrderSnapshot(
        key = CourierEarningsLogic.orderKey(order),
        status = order.status,
        courierId = order.courierId,
        providerName = order.providerName,
        customerName = order.customerName,
        deliveryFee = order.deliveryFee,
        stageAt = stageTime(order),
        section = ServiceProtocolLogic.sectionOf(order),
        protocolStage = ServiceProtocolLogic.effectiveStage(order),
        studentName = order.studentName,
        schoolName = order.schoolName,
        pickupTime = order.pickupTime
    )

    fun snapshot(ready: List<Order>, mine: List<Order>): CourierSnapshot =
        CourierSnapshot(
            ready = ready.map { snapshotOf(it) },
            mine = mine.map { snapshotOf(it) }
        )

    private fun stageTime(order: Order): Long = when (order.status) {
        OrderStatus.READY -> order.readyAt
        OrderStatus.PICKED_UP -> order.pickedUpAt
        OrderStatus.ON_THE_WAY -> order.onTheWayAt
        OrderStatus.DELIVERED -> order.deliveredAt
        OrderStatus.CANCELLED -> order.cancelledAt
        OrderStatus.ACCEPTED -> order.acceptedAt
        OrderStatus.PREPARING -> order.preparingAt
        OrderStatus.PENDING -> order.createdAt
    }.takeIf { it > 0L } ?: order.updatedAt

    fun detect(
        previous: CourierSnapshot?,
        current: CourierSnapshot,
        uid: String,
        alreadyNotified: Set<String> = emptySet()
    ): List<CourierEvent> {
        if (previous == null || uid.isBlank()) return emptyList()
        val previousReadyKeys = previous.ready.map { it.key }.toSet()
        val previousMineByKey = previous.mine.associateBy { it.key }
        val events = mutableListOf<CourierEvent>()
        val seenFingerprints = alreadyNotified.toMutableSet()

        fun add(event: CourierEvent) {
            if (seenFingerprints.add(event.fingerprint)) events.add(event)
        }

        // طلبات جاهزة جديدة لم تكن في قائمة الجاهزة السابقة.
        val seenReadyKeys = mutableSetOf<String>()
        for (order in current.ready) {
            if (order.key.isBlank() || !seenReadyKeys.add(order.key)) continue
            // جاهز عادي ready، أو رحلة مدرسة trip_ready ولو
            // لم تكن status عندها ready.
            val readyNow = order.status == OrderStatus.READY ||
                order.protocolStage == "trip_ready"
            if (!readyNow) continue
            if (order.courierId.isNotBlank()) continue
            if (order.key in previousReadyKeys) continue
            add(
                CourierEvent(
                    kind = CourierEventKind.NEW_READY,
                    orderKey = order.key,
                    providerName = order.providerName,
                    customerName = order.customerName,
                    deliveryFee = order.deliveryFee,
                    status = order.status,
                    previousStatus = null,
                    fingerprint = "ready:${order.key}:${order.stageAt}",
                    section = order.section,
                    protocolStage = order.protocolStage,
                    studentName = order.studentName,
                    schoolName = order.schoolName,
                    pickupTime = order.pickupTime
                )
            )
        }

        // تغير حالة توصيلاتي، أو إسناد توصيلة نشطة جديدة إليّ.
        val seenMineKeys = mutableSetOf<String>()
        for (order in current.mine) {
            if (order.key.isBlank() || !seenMineKeys.add(order.key)) continue
            if (order.courierId != uid) continue
            val before = previousMineByKey[order.key]
            when {
                before != null -> {
                    // انتقال مرحلة البروتوكول وحده (كالعودة
                    // returning) حدث ولو بقيت status كما هي.
                    if (before.status == order.status &&
                        before.protocolStage == order.protocolStage
                    ) {
                        continue
                    }
                    add(
                        CourierEvent(
                            kind = CourierEventKind.MY_STATUS_CHANGED,
                            orderKey = order.key,
                            providerName = order.providerName,
                            customerName = order.customerName,
                            deliveryFee = order.deliveryFee,
                            status = order.status,
                            previousStatus = before.status,
                            fingerprint = "mine:${order.key}:" +
                                "${before.status.serverValue}->" +
                                "${order.status.serverValue}:" +
                                "${before.protocolStage}->" +
                                "${order.protocolStage}:${order.stageAt}",
                            section = order.section,
                            protocolStage = order.protocolStage,
                            previousProtocolStage = before.protocolStage,
                            studentName = order.studentName,
                            schoolName = order.schoolName,
                            pickupTime = order.pickupTime
                        )
                    )
                }
                order.key in previousReadyKeys -> {
                    // كان جاهزًا وصار لي: قبولي أنا، لا تنبيه لنفسي.
                    continue
                }
                order.status in CourierLogic.activeStatuses ||
                    order.protocolStage in
                    ServiceProtocolLogic.activeTripStages -> {
                    add(
                        CourierEvent(
                            kind = CourierEventKind.MY_STATUS_CHANGED,
                            orderKey = order.key,
                            providerName = order.providerName,
                            customerName = order.customerName,
                            deliveryFee = order.deliveryFee,
                            status = order.status,
                            previousStatus = null,
                            fingerprint = "mine:${order.key}:new->" +
                                "${order.status.serverValue}:" +
                                "${order.protocolStage}:${order.stageAt}",
                            section = order.section,
                            protocolStage = order.protocolStage,
                            studentName = order.studentName,
                            schoolName = order.schoolName,
                            pickupTime = order.pickupTime
                        )
                    )
                }
                else -> continue
            }
        }
        return events
    }
}
