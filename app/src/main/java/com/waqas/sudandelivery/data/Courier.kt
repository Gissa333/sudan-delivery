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
    DELIVERED("تم التسليم")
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

    fun isActive(order: Order): Boolean = order.status in activeStatuses

    fun isDelivered(order: Order): Boolean =
        order.status == OrderStatus.DELIVERED

    /** طلب جاهز لم يقبله مندوب بعد، يظهر في قائمة الجاهزة. */
    fun isReadyUnassigned(order: Order): Boolean =
        order.status == OrderStatus.READY && order.courierId.isBlank()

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
        return when (order.status) {
            OrderStatus.READY ->
                if (order.courierArrivedAt <= 0L) CourierAction.ARRIVED
                else CourierAction.PICKED_UP
            OrderStatus.PICKED_UP -> CourierAction.ON_THE_WAY
            OrderStatus.ON_THE_WAY -> CourierAction.DELIVERED
            else -> null
        }
    }

    /** الحالة التي يكتبها الإجراء؛ الوصول يبقي الحالة ready. */
    fun statusFor(action: CourierAction): OrderStatus = when (action) {
        CourierAction.ARRIVED -> OrderStatus.READY
        CourierAction.PICKED_UP -> OrderStatus.PICKED_UP
        CourierAction.ON_THE_WAY -> OrderStatus.ON_THE_WAY
        CourierAction.DELIVERED -> OrderStatus.DELIVERED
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
