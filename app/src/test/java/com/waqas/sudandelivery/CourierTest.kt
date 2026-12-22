package com.waqas.sudandelivery

import com.waqas.sudandelivery.data.Courier
import com.waqas.sudandelivery.data.CourierAction
import com.waqas.sudandelivery.data.CourierLogic
import com.waqas.sudandelivery.data.GeoMath
import com.waqas.sudandelivery.data.GeoPoint
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.ServiceType
import com.waqas.sudandelivery.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** اختبارات المندوب: الترميز، القبول، الانتقالات، المسافة، الاستعلام. */
class CourierTest {

    private fun courier() = Courier(
        id = "courier-1",
        ownerId = "courier-1",
        name = "محمد المندوب",
        phone = "0912345678",
        vehicle = "موتر",
        available = true,
        lat = 15.5007,
        lng = 32.5599,
        createdAt = 1_000L,
        updatedAt = 2_000L
    )

    private fun order(
        status: OrderStatus = OrderStatus.READY,
        courierId: String = "courier-1",
        arrivedAt: Long = 0L
    ) = Order(
        id = "o1",
        type = ServiceType.RESTAURANT,
        title = "مطعم النيل",
        lines = emptyList(),
        subtotal = 10_000L,
        deliveryFee = 3_000L,
        total = 13_000L,
        address = "الرياض",
        phone = "0911111111",
        notes = "",
        createdAt = 1_000L,
        status = status,
        serverId = "srv1",
        providerId = "provider-1",
        providerName = "مطعم النيل",
        courierId = courierId,
        courierArrivedAt = arrivedAt
    )

    @Test
    fun courierFieldsRoundTrip() {
        val fields = FirestoreJson.courierToFields(courier())
        assertEquals(
            setOf(
                "ownerId", "name", "phone", "vehicle", "available",
                "lat", "lng", "createdAt", "updatedAt"
            ),
            fields.keys
        )
        val back = FirestoreJson.courierFromFields(fields, "courier-1")
        assertEquals(courier(), back)
        assertTrue(back.hasLocation)
    }

    @Test
    fun acceptPatchWritesOnlyCourierFields() {
        val patch = FirestoreJson.courierAcceptPatch(
            courier(), GeoPoint(15.51, 32.56), now = 5_000L
        )
        assertEquals(
            setOf(
                "courierId", "courierName", "courierPhone", "driverName",
                "courierLat", "courierLng", "courierUpdatedAt", "updatedAt"
            ),
            patch.keys
        )
        assertEquals("courier-1", patch["courierId"])
        assertEquals(15.51, patch["courierLat"] as Double, 0.0001)
        assertEquals(5_000L, patch["courierUpdatedAt"])
        assertFalse(patch.containsKey("status"))
    }

    @Test
    fun stagePatchesWriteOnlyStageAndLocationFields() {
        val allowed = setOf(
            "status", "protocolStage", "pickedUpAt", "onTheWayAt",
            "deliveredAt",
            "courierLat", "courierLng", "courierUpdatedAt",
            "courierArrivedAt", "updatedAt",
            "pickupPhoto", "pickupPhotoAt",
            "deliveryPhoto", "deliveryPhotoAt"
        )
        val point = GeoPoint(15.51, 32.56)

        val arrived = FirestoreJson.courierStagePatch(
            CourierAction.ARRIVED, OrderStatus.READY, point, 6_000L
        )
        assertEquals("ready", arrived["status"])
        assertEquals("ready", arrived["protocolStage"])
        assertEquals(6_000L, arrived["courierArrivedAt"])
        assertTrue(allowed.containsAll(arrived.keys))

        val picked = FirestoreJson.courierStagePatch(
            CourierAction.PICKED_UP, OrderStatus.READY, point, 7_000L,
            proofPhotoBase64 = "pickup-base64"
        )
        assertEquals("picked_up", picked["status"])
        assertEquals("picked_up", picked["protocolStage"])
        assertEquals(7_000L, picked["pickedUpAt"])
        assertEquals("pickup-base64", picked["pickupPhoto"])
        assertEquals(7_000L, picked["pickupPhotoAt"])
        assertFalse(picked.containsKey("deliveryPhoto"))
        assertTrue(allowed.containsAll(picked.keys))

        val onWay = FirestoreJson.courierStagePatch(
            CourierAction.ON_THE_WAY, OrderStatus.PICKED_UP, point, 8_000L
        )
        assertEquals("on_the_way", onWay["status"])
        assertEquals(8_000L, onWay["onTheWayAt"])

        val delivered = FirestoreJson.courierStagePatch(
            CourierAction.DELIVERED, OrderStatus.ON_THE_WAY, point, 9_000L,
            proofPhotoBase64 = "delivery-base64"
        )
        assertEquals("delivered", delivered["status"])
        assertEquals("delivered", delivered["protocolStage"])
        assertEquals(9_000L, delivered["deliveredAt"])
        assertEquals("delivery-base64", delivered["deliveryPhoto"])
        assertEquals(9_000L, delivered["deliveryPhotoAt"])
        assertFalse(delivered.containsKey("pickupPhoto"))
        assertTrue(allowed.containsAll(delivered.keys))

        val locationOnly = FirestoreJson.courierStagePatch(
            null, OrderStatus.ON_THE_WAY, point, 10_000L
        )
        assertEquals("on_the_way", locationOnly["status"])
        // تحديث الموقع وحده لا يكتب مرحلة بروتوكول.
        assertFalse(locationOnly.containsKey("protocolStage"))
        assertEquals(15.51, locationOnly["courierLat"] as Double, 0.0001)
        assertTrue(allowed.containsAll(locationOnly.keys))
    }

    @Test
    fun nextActionFollowsStagesInOrder() {
        assertEquals(
            CourierAction.ARRIVED,
            CourierLogic.nextAction(order(), "courier-1")
        )
        assertEquals(
            CourierAction.PICKED_UP,
            CourierLogic.nextAction(order(arrivedAt = 3_000L), "courier-1")
        )
        assertEquals(
            CourierAction.ON_THE_WAY,
            CourierLogic.nextAction(
                order(OrderStatus.PICKED_UP), "courier-1"
            )
        )
        assertEquals(
            CourierAction.DELIVERED,
            CourierLogic.nextAction(
                order(OrderStatus.ON_THE_WAY), "courier-1"
            )
        )
        assertNull(
            CourierLogic.nextAction(
                order(OrderStatus.DELIVERED), "courier-1"
            )
        )
        assertNull(CourierLogic.nextAction(order(), "courier-2"))
        assertNull(CourierLogic.nextAction(order(courierId = ""), "courier-1"))
    }

    @Test
    fun transitionsAreSequentialWithoutSkipping() {
        assertTrue(CourierLogic.canTransition(OrderStatus.READY, OrderStatus.READY))
        assertTrue(
            CourierLogic.canTransition(OrderStatus.READY, OrderStatus.PICKED_UP)
        )
        assertTrue(
            CourierLogic.canTransition(
                OrderStatus.PICKED_UP, OrderStatus.ON_THE_WAY
            )
        )
        assertTrue(
            CourierLogic.canTransition(
                OrderStatus.ON_THE_WAY, OrderStatus.DELIVERED
            )
        )
        assertFalse(
            CourierLogic.canTransition(OrderStatus.READY, OrderStatus.DELIVERED)
        )
        assertFalse(
            CourierLogic.canTransition(
                OrderStatus.ON_THE_WAY, OrderStatus.PICKED_UP
            )
        )
        assertFalse(
            CourierLogic.canTransition(
                OrderStatus.DELIVERED, OrderStatus.DELIVERED
            )
        )
        assertTrue(CourierLogic.isReadyUnassigned(order(courierId = "")))
        assertFalse(CourierLogic.isReadyUnassigned(order()))
        assertTrue(CourierLogic.isActive(order(OrderStatus.ON_THE_WAY)))
        assertFalse(CourierLogic.isActive(order(OrderStatus.DELIVERED)))
    }

    @Test
    fun distanceKmIsApproximateAndSafe() {
        val khartoum = GeoPoint(15.5007, 32.5599)
        val omdurman = GeoPoint(15.6445, 32.4777)
        val km = GeoMath.distanceKm(khartoum, omdurman)
        assertTrue("الخرطوم–أم درمان نحو 18 كم، حصلنا $km", km in 15.0..22.0)
        assertEquals(0.0, GeoMath.distanceKm(khartoum, khartoum), 0.001)
        assertEquals(0.0, GeoMath.distanceKm(GeoPoint(0.0, 0.0), khartoum), 0.001)
        assertTrue(GeoMath.formatDistance(0.5).contains("متر"))
        assertTrue(GeoMath.formatDistance(3.25).contains("كم"))
        assertEquals("مسافة غير معروفة", GeoMath.formatDistance(0.0))
    }

    @Test
    fun readyOrdersQueryRequiresReadyAndUnassignedTogether() {
        val body = FirestoreJson.readyOrdersQueryBody(limit = 50)
        val structured = body.getJSONObject("structuredQuery")
        assertEquals(50, structured.getInt("limit"))
        val composite = structured.getJSONObject("where")
            .getJSONObject("compositeFilter")
        assertEquals("AND", composite.getString("op"))
        val filters = composite.getJSONArray("filters")
        assertEquals(2, filters.length())
        val fields = (0 until filters.length()).map { i ->
            val filter = filters.getJSONObject(i).getJSONObject("fieldFilter")
            filter.getJSONObject("field").getString("fieldPath") to
                filter.getJSONObject("value").getString("stringValue")
        }.toMap()
        assertEquals("ready", fields["status"])
        assertEquals("", fields["courierId"])
    }
}
