package com.waqas.sudandelivery

import com.waqas.sudandelivery.data.Courier
import com.waqas.sudandelivery.data.CourierAction
import com.waqas.sudandelivery.data.CourierEventKind
import com.waqas.sudandelivery.data.CourierEventLogic
import com.waqas.sudandelivery.data.CourierLogic
import com.waqas.sudandelivery.data.CourierServiceSection
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.ServiceProtocolLogic
import com.waqas.sudandelivery.data.ServiceType
import com.waqas.sudandelivery.net.FirestoreJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات أقسام الخدمة المنفصلة وبروتوكول كل خدمة في
 * التوصيل: القسم والمرحلة الفعلية ورحلات مدارس اليوم
 * ومراحل السائق بصورها وملاحظات البديل والسعر والتنبيه.
 */
class ServiceProtocolTest {

    private fun order(
        serviceType: String = "restaurant",
        protocolStage: String = "ready",
        status: OrderStatus = OrderStatus.READY,
        courierId: String = "",
        returnTime: String = ""
    ) = Order(
        id = "o-$serviceType-$protocolStage",
        type = ServiceType.OTHER,
        title = "طلب",
        lines = emptyList(),
        subtotal = 0L,
        deliveryFee = 1_000L,
        total = 1_000L,
        address = "الرياض، شارع 1",
        phone = "0911111111",
        notes = "",
        createdAt = 1_000L,
        status = status,
        serverId = "srv-$serviceType-$protocolStage",
        providerName = "مقدم",
        customerName = "عميل",
        customerDistrict = "الرياض",
        courierId = courierId,
        serviceType = serviceType,
        protocolStage = protocolStage,
        agreementType = "monthly",
        agreementPrice = 50_000L,
        agreementStart = 2_000L,
        agreementEnd = 3_000L,
        pickupTime = "07:30",
        returnTime = returnTime,
        studentName = "أحمد",
        schoolName = "مدرسة النيل",
        confirmedPrice = 4_500L,
        substituteNote = "بديل متوفر",
        availabilityNote = "متوفر"
    )

    @Test
    fun sectionsAreSeparateAndLegacyOrdersKeepTheirSection() {
        val orders = listOf(
            order("restaurant"),
            order("grocery"),
            order("pharmacy"),
            order("school_transport", "trip_ready"),
            order("", "", providerTypeOrder = true)
        )
        for (section in CourierServiceSection.mainSections) {
            val inSection = ServiceProtocolLogic.inSection(orders, section)
            // الصيدلية فيها طلبها وطلب قديم بلا serviceType قسمه
            // من providerType، وبقية الأقسام طلب واحد لكل قسم.
            assertEquals(
                if (section == CourierServiceSection.PHARMACY) 2 else 1,
                inSection.size
            )
            assertEquals(section, ServiceProtocolLogic.sectionOf(inSection[0]))
        }
        // طلب قديم بلا serviceType يقع في قسم providerType.
        assertEquals(
            CourierServiceSection.PHARMACY,
            ServiceProtocolLogic.sectionOf(orders.last())
        )
    }

    private fun order(
        serviceType: String,
        protocolStage: String,
        providerTypeOrder: Boolean
    ): Order {
        val base = order(serviceType, protocolStage)
        return if (providerTypeOrder) {
            base.copy(providerType = "pharmacy")
        } else {
            base
        }
    }

    @Test
    fun stagesForEachSectionFollowItsOwnProtocol() {
        assertEquals(
            listOf(
                "requested", "agreement_offered", "agreement_active",
                "trip_ready", "trip_picked_up", "trip_delivered",
                "returning", "completed"
            ),
            ServiceProtocolLogic.stagesFor(
                CourierServiceSection.SCHOOL_TRANSPORT
            )
        )
        assertTrue(
            "substitution_approved" in ServiceProtocolLogic.stagesFor(
                CourierServiceSection.PHARMACY
            )
        )
        assertTrue(
            "price_confirmed" in ServiceProtocolLogic.stagesFor(
                CourierServiceSection.GROCERY
            )
        )
        assertFalse(
            "trip_ready" in ServiceProtocolLogic.stagesFor(
                CourierServiceSection.RESTAURANT
            )
        )
        // كل المراحل الموحدة معروفة ولها اسم عربي.
        for (stage in ServiceProtocolLogic.allStages) {
            assertTrue(ServiceProtocolLogic.stageLabel(stage).isNotBlank())
        }
        assertEquals(18, ServiceProtocolLogic.allStages.size)
    }

    @Test
    fun effectiveStageDerivesLegacySchoolAndRegularOrders() {
        assertEquals(
            "trip_ready",
            ServiceProtocolLogic.effectiveStage(
                order("school_transport", "", OrderStatus.READY)
            )
        )
        assertEquals(
            "completed",
            ServiceProtocolLogic.effectiveStage(
                order("school_transport", "", OrderStatus.DELIVERED)
            )
        )
        assertEquals(
            "ready",
            ServiceProtocolLogic.effectiveStage(
                order("grocery", "", OrderStatus.READY)
            )
        )
        // مرحلة مكتوبة معروفة تتقدم على اشتقاق الحالة.
        assertEquals(
            "substitution_offered",
            ServiceProtocolLogic.effectiveStage(
                order("pharmacy", "substitution_offered", OrderStatus.READY)
            )
        )
    }

    @Test
    fun todayTripsAreOnlyTripReadyUnassignedSchoolOrders() {
        val trip = order(
            "school_transport", "trip_ready", OrderStatus.ACCEPTED
        )
        assertTrue(ServiceProtocolLogic.isTripReadyUnassigned(trip))
        assertTrue(CourierLogic.isReadyUnassigned(trip))
        assertFalse(
            ServiceProtocolLogic.isTripReadyUnassigned(
                trip.copy(courierId = "driver-1")
            )
        )
        assertFalse(
            ServiceProtocolLogic.isTripReadyUnassigned(
                order("school_transport", "agreement_active")
            )
        )
        assertFalse(
            ServiceProtocolLogic.isTripReadyUnassigned(order("restaurant"))
        )
    }

    @Test
    fun schoolNextActionsFollowTripProtocolWithReturn() {
        val uid = "driver-1"
        fun mine(stage: String, returnTime: String = "14:00") = order(
            "school_transport", stage, OrderStatus.READY,
            courierId = uid, returnTime = returnTime
        )
        assertEquals(
            CourierAction.TRIP_PICKED_UP,
            CourierLogic.nextAction(mine("trip_ready"), uid)
        )
        assertEquals(
            CourierAction.TRIP_DELIVERED,
            CourierLogic.nextAction(mine("trip_picked_up"), uid)
        )
        assertEquals(
            CourierAction.RETURNING,
            CourierLogic.nextAction(mine("trip_delivered"), uid)
        )
        assertEquals(
            CourierAction.TRIP_COMPLETED,
            CourierLogic.nextAction(mine("returning"), uid)
        )
        assertEquals(
            CourierAction.TRIP_COMPLETED,
            CourierLogic.nextAction(
                mine("trip_delivered", returnTime = ""), uid
            )
        )
        assertNull(CourierLogic.nextAction(mine("completed"), uid))
        assertTrue(CourierLogic.isActive(mine("returning")))
        assertTrue(CourierLogic.isDelivered(mine("completed")))
    }

    @Test
    fun protocolFieldsRoundTripThroughOrderFields() {
        val original = order(
            "school_transport", "trip_ready", OrderStatus.ACCEPTED
        ).copy(
            prescriptionPhoto = "rx-base64",
            driverName = "محمد السائق"
        )
        val fields = FirestoreJson.orderToFields(original, "owner-1")
        assertEquals("school_transport", fields["serviceType"])
        assertEquals("trip_ready", fields["protocolStage"])
        assertEquals("monthly", fields["agreementType"])
        assertEquals(50_000L, fields["agreementPrice"])
        assertEquals(2_000L, fields["agreementStart"])
        assertEquals(3_000L, fields["agreementEnd"])
        assertEquals("07:30", fields["pickupTime"])
        assertEquals("أحمد", fields["studentName"])
        assertEquals("مدرسة النيل", fields["schoolName"])
        assertEquals("rx-base64", fields["prescriptionPhoto"])
        assertEquals(4_500L, fields["confirmedPrice"])
        assertEquals("بديل متوفر", fields["substituteNote"])
        assertEquals("متوفر", fields["availabilityNote"])
        assertEquals("محمد السائق", fields["driverName"])

        val back = FirestoreJson.orderFromFields(fields, original.serverId)
        assertEquals(original.serviceType, back.serviceType)
        assertEquals(original.protocolStage, back.protocolStage)
        assertEquals(original.agreementPrice, back.agreementPrice)
        assertEquals(original.studentName, back.studentName)
        assertEquals(original.prescriptionPhoto, back.prescriptionPhoto)
        assertEquals(original.confirmedPrice, back.confirmedPrice)
        assertEquals(original.driverName, back.driverName)
    }

    @Test
    fun acceptTripPatchWritesDriverNameOnlyAndKeepsStage() {
        val courier = Courier(
            id = "driver-1", ownerId = "driver-1",
            name = "محمد السائق", phone = "0912345678"
        )
        val trip = order(
            "school_transport", "trip_ready", OrderStatus.ACCEPTED
        )
        val patch = FirestoreJson.courierAcceptPatch(
            courier, null, now = 5_000L, order = trip
        )
        assertEquals("محمد السائق", patch["driverName"])
        assertEquals("driver-1", patch["courierId"])
        assertFalse(patch.containsKey("status"))
        assertFalse(patch.containsKey("protocolStage"))
        assertFalse(patch.containsKey("agreementPrice"))
        assertFalse(patch.containsKey("studentName"))

        // رحلة قديمة بلا مرحلة تُثبَّت trip_ready عند قبولها.
        val legacy = FirestoreJson.courierAcceptPatch(
            courier, null, now = 5_000L,
            order = order("school_transport", "", OrderStatus.READY)
        )
        assertEquals("trip_ready", legacy["protocolStage"])
    }

    @Test
    fun schoolStagePatchesWriteProtocolStageAndProofPhotos() {
        val withReturn = order(
            "school_transport", "trip_picked_up", OrderStatus.PICKED_UP,
            courierId = "driver-1", returnTime = "14:00"
        )
        val picked = FirestoreJson.courierStagePatch(
            CourierAction.TRIP_PICKED_UP, OrderStatus.READY, null, 6_000L,
            proofPhotoBase64 = "student-pickup", order = withReturn
        )
        assertEquals("picked_up", picked["status"])
        assertEquals("trip_picked_up", picked["protocolStage"])
        assertEquals("student-pickup", picked["pickupPhoto"])

        val atSchool = FirestoreJson.courierStagePatch(
            CourierAction.TRIP_DELIVERED, OrderStatus.PICKED_UP, null,
            7_000L, proofPhotoBase64 = "at-school", order = withReturn
        )
        assertEquals("on_the_way", atSchool["status"])
        assertEquals("trip_delivered", atSchool["protocolStage"])
        assertEquals("at-school", atSchool["deliveryPhoto"])
        assertFalse(atSchool.containsKey("deliveredAt"))

        val returning = FirestoreJson.courierStagePatch(
            CourierAction.RETURNING, OrderStatus.ON_THE_WAY, null, 8_000L,
            order = withReturn
        )
        assertEquals("on_the_way", returning["status"])
        assertEquals("returning", returning["protocolStage"])
        assertFalse(returning.containsKey("deliveryPhoto"))

        val completed = FirestoreJson.courierStagePatch(
            CourierAction.TRIP_COMPLETED, OrderStatus.ON_THE_WAY, null,
            9_000L, proofPhotoBase64 = "home", order = withReturn
        )
        assertEquals("delivered", completed["status"])
        assertEquals("completed", completed["protocolStage"])
        assertEquals(9_000L, completed["deliveredAt"])

        // بلا وقت عودة: وصول المدرسة ينهي الرحلة في الكتابة نفسها.
        val noReturn = withReturn.copy(returnTime = "")
        val finished = FirestoreJson.courierStagePatch(
            CourierAction.TRIP_DELIVERED, OrderStatus.PICKED_UP, null,
            10_000L, proofPhotoBase64 = "at-school", order = noReturn
        )
        assertEquals("delivered", finished["status"])
        assertEquals("completed", finished["protocolStage"])
        assertEquals(10_000L, finished["deliveredAt"])
    }

    @Test
    fun tripReadyQueryRequiresSchoolStageAndUnassignedTogether() {
        val body = FirestoreJson.tripReadyOrdersQueryBody(limit = 50)
        val structured = body.getJSONObject("structuredQuery")
        val filters = structured.getJSONObject("where")
            .getJSONObject("compositeFilter").getJSONArray("filters")
        assertEquals(3, filters.length())
        val fields = (0 until filters.length()).map { i ->
            val filter = filters.getJSONObject(i).getJSONObject("fieldFilter")
            filter.getJSONObject("field").getString("fieldPath") to
                filter.getJSONObject("value").getString("stringValue")
        }.toMap()
        assertEquals("school_transport", fields["serviceType"])
        assertEquals("trip_ready", fields["protocolStage"])
        assertEquals("", fields["courierId"])
    }

    @Test
    fun newTripAndProtocolTransitionNotifyWithSection() {
        val uid = "driver-1"
        val trip = order(
            "school_transport", "trip_ready", OrderStatus.ACCEPTED
        )
        val empty = CourierEventLogic.snapshot(emptyList(), emptyList())
        val withTrip = CourierEventLogic.snapshot(listOf(trip), emptyList())
        val events = CourierEventLogic.detect(empty, withTrip, uid)
        assertEquals(1, events.size)
        assertEquals(CourierEventKind.NEW_READY, events[0].kind)
        assertEquals(
            CourierServiceSection.SCHOOL_TRANSPORT, events[0].section
        )
        assertTrue(events[0].title.contains("رحلة مدرسة"))
        assertTrue(events[0].body.contains("أحمد"))

        // انتقال returning وحده بلا تغير status ينبّه أيضًا.
        val mineBefore = CourierEventLogic.snapshot(
            emptyList(),
            listOf(
                order(
                    "school_transport", "trip_delivered",
                    OrderStatus.ON_THE_WAY, courierId = uid,
                    returnTime = "14:00"
                )
            )
        )
        val mineAfter = CourierEventLogic.snapshot(
            emptyList(),
            listOf(
                order(
                    "school_transport", "returning",
                    OrderStatus.ON_THE_WAY, courierId = uid,
                    returnTime = "14:00"
                )
            )
        )
        val transitions = CourierEventLogic.detect(
            mineBefore, mineAfter, uid
        )
        assertEquals(1, transitions.size)
        assertEquals("returning", transitions[0].protocolStage)
    }

    @Test
    fun protocolNotesDetectedForPharmacyAndGrocery() {
        assertTrue(
            ServiceProtocolLogic.hasProtocolNotes(order("pharmacy"))
        )
        val plain = order("restaurant").copy(
            confirmedPrice = 0L, substituteNote = "",
            availabilityNote = "", prescriptionPhoto = ""
        )
        assertFalse(ServiceProtocolLogic.hasProtocolNotes(plain))
    }
}
