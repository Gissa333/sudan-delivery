package com.waqas.sudandelivery

import com.waqas.sudandelivery.data.CourierAction
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.ProofPhotoLogic
import com.waqas.sudandelivery.data.ServiceType
import com.waqas.sudandelivery.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * اختبارات صور إثبات الاستلام والتسليم: أي مرحلة تشترطها،
 * وحقولها في مستند الطلب، وحدود التصغير والضغط الآمنة
 * لحجم المستند، ورفض إتمام المرحلة بلا صورة أو بصورة كبيرة.
 */
class ProofPhotoTest {

    @Test
    fun onlyPickupAndDeliveryRequireProofPhoto() {
        assertTrue(ProofPhotoLogic.requiresProofPhoto(CourierAction.PICKED_UP))
        assertTrue(ProofPhotoLogic.requiresProofPhoto(CourierAction.DELIVERED))
        assertFalse(ProofPhotoLogic.requiresProofPhoto(CourierAction.ARRIVED))
        assertFalse(ProofPhotoLogic.requiresProofPhoto(CourierAction.ON_THE_WAY))
        // رحلة المدرسة: استلام الطالب ووصوله وإتمامها بصور،
        // وبدء العودة وحده بلا صورة.
        assertTrue(
            ProofPhotoLogic.requiresProofPhoto(CourierAction.TRIP_PICKED_UP)
        )
        assertTrue(
            ProofPhotoLogic.requiresProofPhoto(CourierAction.TRIP_DELIVERED)
        )
        assertTrue(
            ProofPhotoLogic.requiresProofPhoto(CourierAction.TRIP_COMPLETED)
        )
        assertFalse(ProofPhotoLogic.requiresProofPhoto(CourierAction.RETURNING))
        assertEquals(
            "pickupPhoto",
            ProofPhotoLogic.photoField(CourierAction.TRIP_PICKED_UP)
        )
        assertEquals(
            "deliveryPhoto",
            ProofPhotoLogic.photoField(CourierAction.TRIP_DELIVERED)
        )
        assertFalse(ProofPhotoLogic.requiresProofPhoto(null))
        assertEquals("pickupPhoto", ProofPhotoLogic.photoField(CourierAction.PICKED_UP))
        assertEquals("pickupPhotoAt", ProofPhotoLogic.photoAtField(CourierAction.PICKED_UP))
        assertEquals(
            "deliveryPhoto", ProofPhotoLogic.photoField(CourierAction.DELIVERED)
        )
        assertEquals(
            "deliveryPhotoAt", ProofPhotoLogic.photoAtField(CourierAction.DELIVERED)
        )
    }

    @Test
    fun scaledDimensionsCapLongestSideAndKeepAspect() {
        assertEquals(1024 to 768, ProofPhotoLogic.scaledDimensions(4000, 3000))
        assertEquals(768 to 1024, ProofPhotoLogic.scaledDimensions(3000, 4000))
        assertEquals(1024 to 1024, ProofPhotoLogic.scaledDimensions(2048, 2048))
        // صورة أصغر من الحد تبقى كما هي دون تكبير.
        assertEquals(800 to 600, ProofPhotoLogic.scaledDimensions(800, 600))
        assertEquals(1024 to 512, ProofPhotoLogic.scaledDimensions(1024, 512))
        // محاولة أضيق عند تجاوز حجم Base64.
        assertEquals(
            512 to 384,
            ProofPhotoLogic.scaledDimensions(4000, 3000, maxDimensionPx = 512)
        )
        // أبعاد غير صالحة تعود كما هي.
        assertEquals(0 to 600, ProofPhotoLogic.scaledDimensions(0, 600))
    }

    @Test
    fun base64SizeAndDocumentLimitKeepTwoPhotosUnderOneMegabyte() {
        assertEquals(0, ProofPhotoLogic.base64SizeBytes(0))
        assertEquals(4, ProofPhotoLogic.base64SizeBytes(3))
        assertEquals(8, ProofPhotoLogic.base64SizeBytes(4))
        assertTrue(ProofPhotoLogic.fitsDocument(1))
        assertTrue(ProofPhotoLogic.fitsDocument(ProofPhotoLogic.MAX_BASE64_BYTES))
        assertFalse(ProofPhotoLogic.fitsDocument(0))
        assertFalse(
            ProofPhotoLogic.fitsDocument(ProofPhotoLogic.MAX_BASE64_BYTES + 1)
        )
        // صورتان بالحد الأقصى معًا تبقيان دون حد مستند 1MB بهامش.
        assertTrue(2 * ProofPhotoLogic.MAX_BASE64_BYTES < 1024 * 1024)
        assertEquals(1024, ProofPhotoLogic.MAX_DIMENSION_PX)
        assertEquals(60, ProofPhotoLogic.JPEG_QUALITY)
    }

    @Test
    fun encodeAttemptsStartAt1024Quality60AndOnlyShrink() {
        val attempts = ProofPhotoLogic.encodeAttempts
        assertEquals(
            ProofPhotoLogic.EncodeAttempt(1024, 60), attempts.first()
        )
        for (i in 1 until attempts.size) {
            assertTrue(
                attempts[i].maxDimensionPx <= attempts[i - 1].maxDimensionPx
            )
            assertTrue(attempts[i].jpegQuality <= attempts[i - 1].jpegQuality)
        }
        assertTrue(attempts.last().maxDimensionPx < 1024)
        assertTrue(attempts.last().jpegQuality < 60)
    }

    @Test
    fun stagePatchRefusesPickupAndDeliveryWithoutPhoto() {
        for (action in listOf(
            CourierAction.PICKED_UP, CourierAction.DELIVERED,
            CourierAction.TRIP_PICKED_UP, CourierAction.TRIP_DELIVERED,
            CourierAction.TRIP_COMPLETED
        )) {
            for (photo in listOf<String?>(null, "", "   ")) {
                try {
                    FirestoreJson.courierStagePatch(
                        action, OrderStatus.READY, null, 1_000L,
                        proofPhotoBase64 = photo
                    )
                    fail("المرحلة $action بلا صورة يجب أن تُرفض")
                } catch (expected: IllegalArgumentException) {
                    // متوقع: لا مرحلة استلام أو تسليم بلا صورة إثبات.
                }
            }
        }
    }

    @Test
    fun stagePatchRefusesOversizedPhoto() {
        val oversized = "A".repeat(ProofPhotoLogic.MAX_BASE64_BYTES + 1)
        try {
            FirestoreJson.courierStagePatch(
                CourierAction.DELIVERED, OrderStatus.ON_THE_WAY, null, 1_000L,
                proofPhotoBase64 = oversized
            )
            fail("صورة تتجاوز الحد الآمن يجب أن تُرفض")
        } catch (expected: IllegalArgumentException) {
            // متوقع.
        }
    }

    @Test
    fun otherStagesWriteNoPhotoFields() {
        val arrived = FirestoreJson.courierStagePatch(
            CourierAction.ARRIVED, OrderStatus.READY, null, 1_000L
        )
        val onWay = FirestoreJson.courierStagePatch(
            CourierAction.ON_THE_WAY, OrderStatus.PICKED_UP, null, 2_000L
        )
        val locationOnly = FirestoreJson.courierStagePatch(
            null, OrderStatus.ON_THE_WAY, null, 3_000L
        )
        for (patch in listOf(arrived, onWay, locationOnly)) {
            assertFalse(patch.containsKey("pickupPhoto"))
            assertFalse(patch.containsKey("pickupPhotoAt"))
            assertFalse(patch.containsKey("deliveryPhoto"))
            assertFalse(patch.containsKey("deliveryPhotoAt"))
        }
    }

    @Test
    fun orderFieldsRoundTripProofPhotos() {
        val order = Order(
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
            status = OrderStatus.DELIVERED,
            serverId = "srv1",
            pickupPhoto = "pickup-base64",
            pickupPhotoAt = 7_000L,
            deliveryPhoto = "delivery-base64",
            deliveryPhotoAt = 9_000L
        )
        val fields = FirestoreJson.orderToFields(order, "customer-1")
        assertEquals("pickup-base64", fields["pickupPhoto"])
        assertEquals(7_000L, fields["pickupPhotoAt"])
        assertEquals("delivery-base64", fields["deliveryPhoto"])
        assertEquals(9_000L, fields["deliveryPhotoAt"])

        val restored = FirestoreJson.orderFromFields(
            FirestoreJson.decodeFields(FirestoreJson.encodeFields(fields)),
            "srv1"
        )
        assertEquals("pickup-base64", restored.pickupPhoto)
        assertEquals(7_000L, restored.pickupPhotoAt)
        assertEquals("delivery-base64", restored.deliveryPhoto)
        assertEquals(9_000L, restored.deliveryPhotoAt)
        assertTrue(restored.hasPickupPhoto)
        assertTrue(restored.hasDeliveryPhoto)

        // طلب قديم بلا الحقول الأربعة يقرأ فارغًا وصفرًا.
        val legacy = FirestoreJson.orderFromFields(
            mapOf("status" to "ready"), "srv-old"
        )
        assertEquals("", legacy.pickupPhoto)
        assertEquals(0L, legacy.pickupPhotoAt)
        assertEquals("", legacy.deliveryPhoto)
        assertEquals(0L, legacy.deliveryPhotoAt)
        assertFalse(legacy.hasPickupPhoto)
        assertFalse(legacy.hasDeliveryPhoto)
    }
}
