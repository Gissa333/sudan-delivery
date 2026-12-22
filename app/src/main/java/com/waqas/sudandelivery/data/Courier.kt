package com.waqas.sudandelivery.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * مندوب التوصيل: مستند couriers/{uid} كما يكتبه المندوب من
 * تطبيق التوصيل. الأزمنة millis والإحداثيات Double، بالنموذج
 * الموحد حرفيًا بين تطبيقات العميل ومقدم الخدمة والتوصيل.
 */
data class Courier(
    /** معرّف مستند المندوب، وهو معرّف حسابه نفسه. */
    val id: String,
    val ownerId: String,
    val name: String,
    val phone: String,
    /** نوع المركبة: موتر، عجلة، عربية، أو غيرها كما يكتبها المندوب. */
    val vehicle: String = "",
    val available: Boolean = true,
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val location: GeoPoint get() = GeoPoint(lat, lng)
    val hasLocation: Boolean get() = location.isValid
}

/** مرحلة المندوب التالية في طلب مسند إليه. */
enum class CourierAction(val label: String) {
    ARRIVED("وصلت للمقدم"),
    PICKED_UP("استلمت الطلب"),
    ON_THE_WAY("في الطريق للعميل"),
    DELIVERED("تم التسليم"),

    // مراحل رحلة ترحيل المدارس عند السائق، ببروتوكولها الخاص:
    // استلام الطالب بصورة، ووصوله للمدرسة بصورة، ثم العودة
    // وإتمام الرحلة بصورة إن كان للرحلة وقت عودة.
    TRIP_PICKED_UP("استلمت الطالب"),
    TRIP_DELIVERED("وصلت الطالب للمدرسة"),
    RETURNING("بدء رحلة العودة"),
    TRIP_COMPLETED("إتمام الرحلة")
}

/**
 * منطق نقي لانتقالات المندوب، مطابق لقواعد الأمان حرفيًا:
 * يقبل طلبًا جاهزًا غير مسند والحالة باقية ready، ثم يحدّث
 * المراحل ready ثم picked_up ثم on_the_way ثم delivered،
 * مع إمكان تحديث موقعه الحي والحالة ثابتة. قابل للاختبار.
 */
object CourierLogic {

    /** حالات التوصيل النشط عند المندوب. */
    val activeStatuses: List<OrderStatus> = listOf(
        OrderStatus.READY, OrderStatus.PICKED_UP, OrderStatus.ON_THE_WAY
    )

    /**
     * توصيل نشط عند المندوب: طلب عادي بحالة نشطة، أو رحلة
     * مدرسة بمرحلة نشطة من بروتوكولها (جاهزة مسندة، استلام
     * الطالب، وصوله للمدرسة، العودة) ولو اختلفت status
     * المرآة عنها.
     */
    fun isActive(order: Order): Boolean =
        if (ServiceProtocolLogic.isSchool(order)) {
            ServiceProtocolLogic.isActiveTrip(order) &&
                order.status != OrderStatus.CANCELLED
        } else {
            order.status in activeStatuses
        }

    /** منجز: مسلم عادي، أو رحلة مدرسة مكتملة. */
    fun isDelivered(order: Order): Boolean =
        order.status == OrderStatus.DELIVERED ||
            ServiceProtocolLogic.isCompletedTrip(order)

    /**
     * طلب جاهز لم يقبله مندوب بعد، يظهر في قائمة الجاهزة في
     * قسمه: عادي بحالة ready، أو رحلة مدرسة trip_ready في
     * «رحلات اليوم» ولو لم تكن status عندها ready.
     */
    fun isReadyUnassigned(order: Order): Boolean =
        order.courierId.isBlank() &&
            (ServiceProtocolLogic.isTripReadyUnassigned(order) ||
                (!ServiceProtocolLogic.isSchool(order) &&
                    order.status == OrderStatus.READY))

    /** هل هذا الطلب مسند إليّ أنا؟ */
    fun isMine(order: Order, uid: String): Boolean =
        uid.isNotBlank() && order.courierId == uid

    /**
     * الإجراء التالي للمندوب في طلبه، أو null إن انتهى الطلب
     * أو لم يكن مسندًا إليه. الوصول للمقدم خطوة قبل الاستلام
     * تثبت courierArrivedAt والحالة باقية ready.
     */
    fun nextAction(order: Order, uid: String): CourierAction? {
        if (!isMine(order, uid)) return null
        if (ServiceProtocolLogic.isSchool(order)) {
            return when (ServiceProtocolLogic.effectiveStage(order)) {
                "trip_ready" -> CourierAction.TRIP_PICKED_UP
                "trip_picked_up" -> CourierAction.TRIP_DELIVERED
                // وصل الطالب للمدرسة وبقيت عودة: يبدأها السائق،
                // وإن لم يكن للرحلة وقت عودة أتمّها بصورة.
                "trip_delivered" ->
                    if (order.returnTime.isNotBlank()) {
                        CourierAction.RETURNING
                    } else {
                        CourierAction.TRIP_COMPLETED
                    }
                "returning" -> CourierAction.TRIP_COMPLETED
                else -> null
            }
        }
        return when (order.status) {
            OrderStatus.READY ->
                if (order.courierArrivedAt <= 0L) CourierAction.ARRIVED
                else CourierAction.PICKED_UP
            OrderStatus.PICKED_UP -> CourierAction.ON_THE_WAY
            OrderStatus.ON_THE_WAY -> CourierAction.DELIVERED
            else -> null
        }
    }

    /**
     * الحالة المرآة التي يكتبها الإجراء؛ الوصول يبقي الحالة
     * ready. رحلة المدرسة: استلام الطالب picked_up، ووصوله
     * للمدرسة والعودة on_the_way (الرحلة لم تنتهِ بعد)،
     * وإتمامها delivered. وصول بلا عودة يُكتب completed
     * وdelivered معًا في رقعة المرحلة نفسها.
     */
    fun statusFor(action: CourierAction): OrderStatus = when (action) {
        CourierAction.ARRIVED -> OrderStatus.READY
        CourierAction.PICKED_UP,
        CourierAction.TRIP_PICKED_UP -> OrderStatus.PICKED_UP
        CourierAction.ON_THE_WAY,
        CourierAction.TRIP_DELIVERED,
        CourierAction.RETURNING -> OrderStatus.ON_THE_WAY
        CourierAction.DELIVERED,
        CourierAction.TRIP_COMPLETED -> OrderStatus.DELIVERED
    }

    /** مرحلة البروتوكول التي يكتبها إجراء المندوب/السائق. */
    fun protocolStageFor(action: CourierAction): String = when (action) {
        CourierAction.ARRIVED -> "ready"
        CourierAction.PICKED_UP -> "picked_up"
        CourierAction.ON_THE_WAY -> "on_the_way"
        CourierAction.DELIVERED -> "delivered"
        CourierAction.TRIP_PICKED_UP -> "trip_picked_up"
        CourierAction.TRIP_DELIVERED -> "trip_delivered"
        CourierAction.RETURNING -> "returning"
        CourierAction.TRIP_COMPLETED -> "completed"
    }

    /**
     * هل الانتقال مسموح في قواعد الأمان؟ القبول أولًا والحالة
     * ready، ثم مراحل متتابعة دون قفز للخلف أو تخطي التسليم،
     * وتحديث الموقع والحالة ثابتة في المراحل النشطة.
     */
    fun canTransition(from: OrderStatus, to: OrderStatus): Boolean =
        (from == to && from in activeStatuses) ||
            (from == OrderStatus.READY && to == OrderStatus.PICKED_UP) ||
            (from == OrderStatus.PICKED_UP && to == OrderStatus.ON_THE_WAY) ||
            (from == OrderStatus.ON_THE_WAY && to == OrderStatus.DELIVERED)
}
