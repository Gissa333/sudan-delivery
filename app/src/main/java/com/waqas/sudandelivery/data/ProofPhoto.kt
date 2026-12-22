package com.waqas.sudandelivery.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * منطق نقي لصور إثبات الاستلام والتسليم، قابل للاختبار دون
 * كاميرا أو شبكة: أي مرحلة تشترط صورة، وأسماء حقولها في
 * مستند الطلب، وحدود تصغيرها وضغطها حتى تبقى بعيدة تمامًا
 * عن حد حجم مستند Firestore البالغ 1MB حتى مع صورتين معًا
 * (استلام وتسليم) وبقية حقول الطلب.
 */
object ProofPhotoLogic {

    /** أقصى بعد للصورة (العرض أو الارتفاع) بالبكسل. */
    const val MAX_DIMENSION_PX: Int = 1024

    /** جودة JPEG الابتدائية عند الضغط. */
    const val JPEG_QUALITY: Int = 60

    /**
     * أقصى حجم مقبول لنص Base64 للصورة الواحدة بالبايت
     * (نحو 300KB): صورتان بهذا الحد معًا نحو 600KB، فيبقى
     * المستند كله دون حد 1MB بهامش مريح.
     */
    const val MAX_BASE64_BYTES: Int = 300 * 1024

    /** محاولة ضغط واحدة: أقصى بعد وجودة JPEG. */
    data class EncodeAttempt(val maxDimensionPx: Int, val jpegQuality: Int)

    /**
     * محاولات الضغط بالترتيب: تبدأ بـ1024 بكسل وجودة 60،
     * وإن تجاوز Base64 الحد تنخفض الجودة ثم الأبعاد تدريجيًا
     * حتى يقع الحجم تحت الحد.
     */
    val encodeAttempts: List<EncodeAttempt> = listOf(
        EncodeAttempt(1024, 60),
        EncodeAttempt(1024, 45),
        EncodeAttempt(768, 45),
        EncodeAttempt(640, 40),
        EncodeAttempt(512, 35),
        EncodeAttempt(384, 30)
    )

    /**
     * مراحل الاستلام والتسليم لا تتم إلا بصورة إثبات: استلام
     * الطلب وتسليمه، واستلام الطالب ووصوله للمدرسة وإتمام
     * رحلته بعد العودة. بدء العودة وحده بلا صورة.
     */
    fun requiresProofPhoto(action: CourierAction?): Boolean =
        action == CourierAction.PICKED_UP ||
            action == CourierAction.DELIVERED ||
            action == CourierAction.TRIP_PICKED_UP ||
            action == CourierAction.TRIP_DELIVERED ||
            action == CourierAction.TRIP_COMPLETED

    /** حقل صورة الإثبات (Base64) في مستند الطلب لهذه المرحلة. */
    fun photoField(action: CourierAction): String = when (action) {
        CourierAction.PICKED_UP,
        CourierAction.TRIP_PICKED_UP -> "pickupPhoto"
        CourierAction.DELIVERED,
        CourierAction.TRIP_DELIVERED,
        CourierAction.TRIP_COMPLETED -> "deliveryPhoto"
        CourierAction.ARRIVED, CourierAction.ON_THE_WAY,
        CourierAction.RETURNING ->
            throw IllegalArgumentException("هذه المرحلة لا تشترط صورة إثبات: $action")
    }

    /** حقل طابع وقت صورة الإثبات (millis) في مستند الطلب. */
    fun photoAtField(action: CourierAction): String = when (action) {
        CourierAction.PICKED_UP,
        CourierAction.TRIP_PICKED_UP -> "pickupPhotoAt"
        CourierAction.DELIVERED,
        CourierAction.TRIP_DELIVERED,
        CourierAction.TRIP_COMPLETED -> "deliveryPhotoAt"
        CourierAction.ARRIVED, CourierAction.ON_THE_WAY,
        CourierAction.RETURNING ->
            throw IllegalArgumentException("هذه المرحلة لا تشترط صورة إثبات: $action")
    }

    /**
     * أبعاد الصورة بعد التصغير بحيث لا يتجاوز أطول بعد
     * [maxDimensionPx] مع حفظ نسبة العرض للارتفاع، ودون
     * تكبير صورة أصغر أصلًا. الأبعاد غير الصالحة تعود كما هي.
     */
    fun scaledDimensions(
        width: Int,
        height: Int,
        maxDimensionPx: Int = MAX_DIMENSION_PX
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return width to height
        val longest = maxOf(width, height)
        if (longest <= maxDimensionPx) return width to height
        val scale = maxDimensionPx.toDouble() / longest.toDouble()
        val scaledWidth = (width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).toInt().coerceAtLeast(1)
        return scaledWidth to scaledHeight
    }

    /** حجم نص Base64 بالبايت لعدد بايتات خام معطى (بلا فواصل أسطر). */
    fun base64SizeBytes(rawBytes: Int): Int =
        if (rawBytes <= 0) 0 else ((rawBytes + 2) / 3) * 4

    /** هل يقع حجم Base64 هذا تحت الحد الآمن للمستند؟ */
    fun fitsDocument(base64Length: Int): Boolean =
        base64Length in 1..MAX_BASE64_BYTES
}
