package com.waqas.sudandelivery.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * أقسام الخدمة المنفصلة في تطبيق التوصيل: لكل قسم طلباته
 * ومراحل بروتوكوله فقط في الجاهزة وتوصيلي وسجلي. القيمة
 * المكتوبة على الخادم في serviceType (وتوافقًا providerType)
 * هي [serverValue] حرفيًا بالنموذج الموحد.
 */
enum class CourierServiceSection(
    val serverValue: String,
    val label: String,
    /** اسم قصير لشريحة اختيار القسم. */
    val shortLabel: String
) {
    RESTAURANT("restaurant", "مطاعم", "مطاعم"),
    GROCERY("grocery", "بقالة", "بقالة"),
    PHARMACY("pharmacy", "صيدلية", "صيدلية"),
    SCHOOL_TRANSPORT("school_transport", "ترحيل مدارس", "مدارس"),
    OTHER("other", "خدمات أخرى", "أخرى");

    companion object {
        /** الأقسام الأربعة الرئيسة بترتيب عرضها. */
        val mainSections: List<CourierServiceSection> = listOf(
            RESTAURANT, GROCERY, PHARMACY, SCHOOL_TRANSPORT
        )

        fun fromServer(value: String?): CourierServiceSection? =
            values().firstOrNull {
                it.serverValue == value?.trim()?.lowercase()
            }
    }
}

/**
 * منطق نقي لبروتوكول كل خدمة داخل تطبيق التوصيل، قابل
 * للاختبار: قسم الطلب، ومرحلة بروتوكوله الفعلية، ومراحل
 * كل خدمة بترتيبها وأسمائها العربية، ورحلات مدارس اليوم.
 *
 * مراحل protocolStage الموحدة حرفيًا: requested,
 * agreement_offered, agreement_active, trip_ready,
 * trip_picked_up, trip_delivered, returning, completed,
 * cancelled, availability_check, price_confirmed,
 * substitution_offered, substitution_approved, preparing,
 * ready, picked_up, on_the_way, delivered.
 */
object ServiceProtocolLogic {

    /** كل مراحل البروتوكول الموحدة كما تُكتب على الخادم. */
    val allStages: Set<String> = setOf(
        "requested", "agreement_offered", "agreement_active",
        "trip_ready", "trip_picked_up", "trip_delivered",
        "returning", "completed", "cancelled",
        "availability_check", "price_confirmed",
        "substitution_offered", "substitution_approved",
        "preparing", "ready", "picked_up", "on_the_way",
        "delivered"
    )

    /** أنواع اتفاق ترحيل المدارس الموحدة. */
    val agreementTypes: Set<String> = setOf("daily", "weekly", "monthly")

    fun agreementTypeLabel(value: String): String = when (
        value.trim().lowercase()
    ) {
        "daily" -> "يومي"
        "weekly" -> "أسبوعي"
        "monthly" -> "شهري"
        else -> value
    }

    /** الاسم العربي لمرحلة بروتوكول واحدة. */
    fun stageLabel(stage: String): String = when (stage) {
        "requested" -> "تم الطلب"
        "agreement_offered" -> "عُرض الاتفاق"
        "agreement_active" -> "الاتفاق مفعّل"
        "trip_ready" -> "رحلة اليوم جاهزة"
        "trip_picked_up" -> "استلم السائق الطالب"
        "trip_delivered" -> "وصل الطالب للمدرسة"
        "returning" -> "رحلة العودة"
        "completed" -> "اكتملت الرحلة"
        "cancelled" -> "ملغي"
        "availability_check" -> "التحقق من التوفر"
        "price_confirmed" -> "تأكيد السعر"
        "substitution_offered" -> "عُرض بديل"
        "substitution_approved" -> "اعتُمد البديل"
        "preparing" -> "قيد التحضير"
        "ready" -> "جاهز للاستلام"
        "picked_up" -> "استلمه المندوب"
        "on_the_way" -> "في الطريق"
        "delivered" -> "تم التسليم"
        else -> stage
    }

    /**
     * قسم الطلب: serviceType أولًا، فإن غاب أو لم يكن معروفًا
     * فـproviderType، فإن غاب فمن نوع الطلب القديم، وإلا أخرى.
     * هكذا لا يختفي طلب قديم من الأقسام ولا يختلط بغير قسمه.
     */
    fun sectionOf(order: Order): CourierServiceSection =
        CourierServiceSection.fromServer(order.serviceType)
            ?: CourierServiceSection.fromServer(order.providerType)
            ?: when (order.type) {
                ServiceType.RESTAURANT -> CourierServiceSection.RESTAURANT
                ServiceType.GROCERY -> CourierServiceSection.GROCERY
                ServiceType.PHARMACY -> CourierServiceSection.PHARMACY
                else -> CourierServiceSection.OTHER
            }

    fun isSchool(order: Order): Boolean =
        sectionOf(order) == CourierServiceSection.SCHOOL_TRANSPORT

    /**
     * مرحلة البروتوكول الفعلية: المكتوبة في protocolStage إن
     * كانت مرحلة موحدة معروفة، وإلا مشتقة من status القديمة
     * حتى تبقى الطلبات السابقة للبروتوكول في قسمها ومرحلتها:
     * طلب مدرسة جاهز قديم مرحلته trip_ready، ومستلم
     * trip_picked_up، ومسلم completed.
     */
    fun effectiveStage(order: Order): String {
        val written = order.protocolStage.trim().lowercase()
        if (written in allStages) return written
        val school = isSchool(order)
        return when (order.status) {
            OrderStatus.PENDING -> "requested"
            OrderStatus.ACCEPTED ->
                if (school) "agreement_active" else "availability_check"
            OrderStatus.PREPARING -> "preparing"
            OrderStatus.READY -> if (school) "trip_ready" else "ready"
            OrderStatus.PICKED_UP ->
                if (school) "trip_picked_up" else "picked_up"
            OrderStatus.ON_THE_WAY ->
                if (school) "trip_picked_up" else "on_the_way"
            OrderStatus.DELIVERED -> if (school) "completed" else "delivered"
            OrderStatus.CANCELLED -> "cancelled"
        }
    }

    /**
     * مراحل قسم واحد بترتيب بروتوكوله الخاص وحده:
     * - مدارس: طلب، عرض اتفاق، تفعيله، رحلة جاهزة، استلام
     *   الطالب، وصوله للمدرسة، العودة، الاكتمال.
     * - صيدلية وبقالة: طلب، تحقق توفر، تأكيد سعر، عرض بديل
     *   واعتماده، تحضير، جاهز، استلام، طريق، تسليم.
     * - مطاعم: طلب، تحضير، جاهز، استلام، طريق، تسليم.
     */
    fun stagesFor(section: CourierServiceSection): List<String> =
        when (section) {
            CourierServiceSection.SCHOOL_TRANSPORT -> listOf(
                "requested", "agreement_offered", "agreement_active",
                "trip_ready", "trip_picked_up", "trip_delivered",
                "returning", "completed"
            )
            CourierServiceSection.PHARMACY,
            CourierServiceSection.GROCERY -> listOf(
                "requested", "availability_check", "price_confirmed",
                "substitution_offered", "substitution_approved",
                "preparing", "ready", "picked_up", "on_the_way",
                "delivered"
            )
            CourierServiceSection.RESTAURANT,
            CourierServiceSection.OTHER -> listOf(
                "requested", "preparing", "ready", "picked_up",
                "on_the_way", "delivered"
            )
        }

    /** طلبات قسم واحد فقط من قائمة، بترتيبها كما هي. */
    fun inSection(
        orders: List<Order>,
        section: CourierServiceSection
    ): List<Order> = orders.filter { sectionOf(it) == section }

    /**
     * رحلة مدرسة من «رحلات اليوم» الجاهزة لقبول سائق:
     * serviceType=school_transport وprotocolStage=trip_ready
     * (أو ما يعادلها في طلب قديم جاهز بلا مرحلة مكتوبة)
     * ولم يقبلها سائق بعد.
     */
    fun isTripReadyUnassigned(order: Order): Boolean =
        isSchool(order) &&
            effectiveStage(order) == "trip_ready" &&
            order.courierId.isBlank()

    /** مراحل رحلة مدرسة نشطة عند سائقها. */
    val activeTripStages: Set<String> = setOf(
        "trip_ready", "trip_picked_up", "trip_delivered", "returning"
    )

    fun isActiveTrip(order: Order): Boolean =
        isSchool(order) && effectiveStage(order) in activeTripStages

    fun isCompletedTrip(order: Order): Boolean =
        isSchool(order) && effectiveStage(order) == "completed"

    /**
     * هل عند الطلب ملاحظات بروتوكول تهم المندوب قبل الاستلام:
     * سعر مؤكد، أو ملاحظة بديل، أو ملاحظة توفر، أو وصفة؟
     */
    fun hasProtocolNotes(order: Order): Boolean =
        order.confirmedPrice > 0L ||
            order.substituteNote.isNotBlank() ||
            order.availabilityNote.isNotBlank() ||
            order.hasPrescriptionPhoto
}
