package com.waqas.sudandelivery

import com.waqas.sudandelivery.data.CourierEarningsLogic
import com.waqas.sudandelivery.data.CourierEventKind
import com.waqas.sudandelivery.data.CourierEventLogic
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.ServiceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/**
 * اختبارات رصيد المندوب المنجز وكشف أحداث التنبيه من
 * التحديث الحي: لا تنبيه عند أول تحميل، ولا تكرار ببصمة،
 * ولا تنبيه المندوب عن قبوله هو.
 */
class CourierAlertsTest {

    private fun order(
        serverId: String,
        status: OrderStatus = OrderStatus.READY,
        courierId: String = "",
        deliveryFee: Long = 3_000L,
        readyAt: Long = 1_000L,
        deliveredAt: Long = 0L,
        cancelledAt: Long = 0L,
        providerName: String = "مطعم النيل",
        customerName: String = "أحمد"
    ) = Order(
        id = serverId,
        type = ServiceType.RESTAURANT,
        title = providerName,
        lines = emptyList(),
        subtotal = 10_000L,
        deliveryFee = deliveryFee,
        total = 10_000L + deliveryFee,
        address = "الرياض",
        phone = "0911111111",
        notes = "",
        createdAt = 500L,
        status = status,
        serverId = serverId,
        providerId = "provider-1",
        providerName = providerName,
        customerName = customerName,
        readyAt = readyAt,
        deliveredAt = deliveredAt,
        cancelledAt = cancelledAt,
        courierId = courierId
    )

    // ---------- رصيدي المنجز ----------

    @Test
    fun earningsSumOnlyMyDeliveredFees() {
        val dayStart = 100_000L
        val dayEnd = 200_000L
        val orders = listOf(
            // مسلمة لي اليوم
            order(
                "a", OrderStatus.DELIVERED, courierId = "me",
                deliveryFee = 3_000L, deliveredAt = 150_000L
            ),
            // مسلمة لي قبل اليوم
            order(
                "b", OrderStatus.DELIVERED, courierId = "me",
                deliveryFee = 2_500L, deliveredAt = 50_000L
            ),
            // مسلمة لي بلا طابع تسليم: إجمالي فقط
            order(
                "c", OrderStatus.DELIVERED, courierId = "me",
                deliveryFee = 1_000L, deliveredAt = 0L
            ),
            // نشطة لي: لا تدخل
            order(
                "d", OrderStatus.ON_THE_WAY, courierId = "me",
                deliveryFee = 9_000L
            ),
            // مسلمة لمندوب آخر: لا تدخل
            order(
                "e", OrderStatus.DELIVERED, courierId = "other",
                deliveryFee = 9_000L, deliveredAt = 150_000L
            ),
            // ملغية: لا تدخل
            order(
                "f", OrderStatus.CANCELLED, courierId = "me",
                deliveryFee = 9_000L, cancelledAt = 150_000L
            )
        )
        val earnings = CourierEarningsLogic.compute(
            orders, uid = "me", dayStartMillis = dayStart, dayEndMillis = dayEnd
        )
        assertEquals(6_500L, earnings.totalFees)
        assertEquals(3, earnings.deliveredCount)
        assertEquals(3_000L, earnings.todayFees)
        assertEquals(1, earnings.todayCount)
    }

    @Test
    fun earningsIgnoreDuplicatesNegativeFeesAndBlankUid() {
        val delivered = order(
            "a", OrderStatus.DELIVERED, courierId = "me",
            deliveryFee = 3_000L, deliveredAt = 150_000L
        )
        val negative = order(
            "b", OrderStatus.DELIVERED, courierId = "me",
            deliveryFee = -500L, deliveredAt = 150_000L
        )
        val earnings = CourierEarningsLogic.compute(
            listOf(delivered, delivered, negative),
            uid = "me", dayStartMillis = 100_000L, dayEndMillis = 200_000L
        )
        assertEquals(3_000L, earnings.totalFees)
        assertEquals(2, earnings.deliveredCount)
        assertEquals(3_000L, earnings.todayFees)
        assertEquals(2, earnings.todayCount)

        val blank = CourierEarningsLogic.compute(
            listOf(delivered), uid = "",
            dayStartMillis = 100_000L, dayEndMillis = 200_000L
        )
        assertEquals(0L, blank.totalFees)
        assertEquals(0, blank.deliveredCount)
    }

    @Test
    fun dayWindowIsLocalMidnightToMidnight() {
        val khartoum = TimeZone.getTimeZone("Africa/Khartoum")
        // لحظة في منتصف يوم بتوقيت الخرطوم.
        val noonUtc = 1_797_000_000_000L
        val (start, end) = CourierEarningsLogic.dayWindow(noonUtc, khartoum)
        assertEquals(24L * 60 * 60 * 1000, end - start)
        assertTrue(noonUtc in start until end)
        // بداية النافذة منتصف ليل محلي: قبلها بساعة يوم سابق.
        val before = CourierEarningsLogic.dayWindow(start - 1L, khartoum)
        assertEquals(start, before.second)
    }

    // ---------- كشف الأحداث ----------

    @Test
    fun firstLoadNeverNotifies() {
        val current = CourierEventLogic.snapshot(
            ready = listOf(order("r1")),
            mine = listOf(order("m1", courierId = "me"))
        )
        assertTrue(
            CourierEventLogic.detect(null, current, uid = "me").isEmpty()
        )
        assertTrue(
            CourierEventLogic.detect(current, current, uid = "").isEmpty()
        )
    }

    @Test
    fun newReadyOrderNotifiesOnceByFingerprint() {
        val previous = CourierEventLogic.snapshot(
            ready = listOf(order("r1")), mine = emptyList()
        )
        val current = CourierEventLogic.snapshot(
            ready = listOf(order("r2", readyAt = 2_000L), order("r1")),
            mine = emptyList()
        )
        val events = CourierEventLogic.detect(previous, current, uid = "me")
        assertEquals(1, events.size)
        assertEquals(CourierEventKind.NEW_READY, events[0].kind)
        assertEquals("r2", events[0].orderKey)
        assertTrue(events[0].title.contains("جاهز"))
        assertTrue(events[0].body.contains("مطعم النيل"))

        // النبضة التالية بالبيانات نفسها: لا تكرار.
        val again = CourierEventLogic.detect(
            current, current, uid = "me",
            alreadyNotified = events.map { it.fingerprint }.toSet()
        )
        assertTrue(again.isEmpty())
        // وحتى لو قورنت باللقطة الأقدم، البصمة تمنع التكرار.
        val replay = CourierEventLogic.detect(
            previous, current, uid = "me",
            alreadyNotified = events.map { it.fingerprint }.toSet()
        )
        assertTrue(replay.isEmpty())
    }

    @Test
    fun assignedReadyOrderIsNotNewReady() {
        val previous = CourierEventLogic.snapshot(
            ready = emptyList(), mine = emptyList()
        )
        // جاهز لكن مسند لمندوب آخر: ليس طلبًا جاهزًا لي.
        val current = CourierEventLogic.snapshot(
            ready = listOf(order("r1", courierId = "other")),
            mine = emptyList()
        )
        assertTrue(
            CourierEventLogic.detect(previous, current, uid = "me").isEmpty()
        )
    }

    @Test
    fun myStatusChangeNotifiesIncludingCancellation() {
        val previous = CourierEventLogic.snapshot(
            ready = emptyList(),
            mine = listOf(
                order("m1", OrderStatus.PICKED_UP, courierId = "me"),
                order("m2", OrderStatus.ON_THE_WAY, courierId = "me")
            )
        )
        val current = CourierEventLogic.snapshot(
            ready = emptyList(),
            mine = listOf(
                order("m1", OrderStatus.ON_THE_WAY, courierId = "me"),
                order(
                    "m2", OrderStatus.CANCELLED, courierId = "me",
                    cancelledAt = 9_000L
                )
            )
        )
        val events = CourierEventLogic.detect(previous, current, uid = "me")
        assertEquals(2, events.size)
        assertTrue(events.all { it.kind == CourierEventKind.MY_STATUS_CHANGED })
        assertEquals(OrderStatus.PICKED_UP, events[0].previousStatus)
        assertEquals(OrderStatus.ON_THE_WAY, events[0].status)
        assertEquals(OrderStatus.CANCELLED, events[1].status)
        assertTrue(events[1].title.contains("أُلغي"))
    }

    @Test
    fun myOwnAcceptDoesNotNotifyMe() {
        // كان جاهزًا ثم صار مسندًا إليّ: قبولي أنا.
        val previous = CourierEventLogic.snapshot(
            ready = listOf(order("r1")), mine = emptyList()
        )
        val current = CourierEventLogic.snapshot(
            ready = emptyList(),
            mine = listOf(order("r1", courierId = "me"))
        )
        assertTrue(
            CourierEventLogic.detect(previous, current, uid = "me").isEmpty()
        )
    }

    @Test
    fun newlyAssignedActiveNotifiesButOldDeliveredDoesNot() {
        val previous = CourierEventLogic.snapshot(
            ready = emptyList(), mine = emptyList()
        )
        val current = CourierEventLogic.snapshot(
            ready = emptyList(),
            mine = listOf(
                order("m1", OrderStatus.PICKED_UP, courierId = "me"),
                order(
                    "m2", OrderStatus.DELIVERED, courierId = "me",
                    deliveredAt = 8_000L
                ),
                order("m3", OrderStatus.ON_THE_WAY, courierId = "other")
            )
        )
        val events = CourierEventLogic.detect(previous, current, uid = "me")
        assertEquals(1, events.size)
        assertEquals("m1", events[0].orderKey)
        assertEquals(null, events[0].previousStatus)
        assertTrue(events[0].title.contains("أُسند"))
    }

    @Test
    fun duplicateOrdersInOneLoadNotifyOnce() {
        val previous = CourierEventLogic.snapshot(
            ready = emptyList(), mine = emptyList()
        )
        val fresh = order("r1", readyAt = 2_000L)
        val current = CourierEventLogic.snapshot(
            ready = listOf(fresh, fresh), mine = emptyList()
        )
        assertEquals(
            1, CourierEventLogic.detect(previous, current, uid = "me").size
        )
    }
}
