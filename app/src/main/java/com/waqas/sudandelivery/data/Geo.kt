package com.waqas.sudandelivery.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/** نقطة جغرافية بإحداثيات عشرية (خط عرض، خط طول). */
data class GeoPoint(val lat: Double, val lng: Double) {
    /**
     * صالحة للعرض على الخريطة: داخل حدود الأرض وليست (0,0)
     * التي تعني في نموذجنا «غير معروف».
     */
    val isValid: Boolean
        get() = lat in -90.0..90.0 && lng in -180.0..180.0 &&
            !(lat == 0.0 && lng == 0.0) && !lat.isNaN() && !lng.isNaN()

    companion object {
        /** وسط الخرطوم: موقع العميل الافتراضي عند غياب أي موقع. */
        val KHARTOUM = GeoPoint(15.5007, 32.5599)
    }
}

/** نقطة مسقطة على سطح رسم، بالبكسل من الزاوية العليا اليسرى. */
data class ProjectedPoint(val x: Float, val y: Float)

/**
 * إسقاط إحداثيات جغرافية على مستطيل رسم دون أي مكتبة خرائط:
 * خط الطول أفقيًا وخط العرض عموديًا (الشمال أعلى)، مع تصحيح
 * انكماش خطوط الطول بجيب تمام خط العرض، وحشو حول النقاط،
 * وحفاظ على نسبة الأبعاد حتى لا تتشوه المسافات.
 * منطق نقي قابل للاختبار دون واجهة.
 */
object MapProjection {

    /** أقل امتداد جغرافي معروض بالدرجات (~1.1 كم) حتى لا تلتصق النقاط. */
    const val MIN_SPAN_DEGREES = 0.01

    /**
     * يسقط [points] داخل مستطيل [width]×[height] مع حشو [padding]
     * من كل جهة. نقطة واحدة أو نقاط متطابقة تظهر في المنتصف.
     * يعيد قائمة بنفس ترتيب الإدخال؛ الإدخال الفارغ يعيد فارغًا.
     */
    fun project(
        points: List<GeoPoint>,
        width: Float,
        height: Float,
        padding: Float
    ): List<ProjectedPoint> {
        if (points.isEmpty() || width <= 0f || height <= 0f) return emptyList()
        val pad = padding.coerceIn(0f, min(width, height) / 2f)
        val availW = max(1f, width - pad * 2f)
        val availH = max(1f, height - pad * 2f)

        val minLat = points.minOf { it.lat }
        val maxLat = points.maxOf { it.lat }
        val minLng = points.minOf { it.lng }
        val maxLng = points.maxOf { it.lng }
        val centerLat = (minLat + maxLat) / 2.0
        val centerLng = (minLng + maxLng) / 2.0

        // تصحيح خط الطول: الدرجة تقصر كلما ابتعدنا عن خط الاستواء.
        val lngScale = cos(Math.toRadians(centerLat)).let {
            if (abs(it) < 0.01) 0.01 else it
        }
        val latSpan = max(maxLat - minLat, MIN_SPAN_DEGREES)
        val lngSpan = max((maxLng - minLng) * lngScale, MIN_SPAN_DEGREES)

        // مقياس واحد للجهتين حفاظًا على نسبة الأبعاد.
        val scale = min(availW / lngSpan, availH / latSpan).toFloat()
        val centerX = width / 2f
        val centerY = height / 2f

        return points.map { point ->
            val dx = ((point.lng - centerLng) * lngScale).toFloat() * scale
            val dy = ((point.lat - centerLat)).toFloat() * scale
            ProjectedPoint(
                x = (centerX + dx).coerceIn(pad, width - pad),
                // الشمال أعلى: خط العرض الأكبر يعني y أصغر.
                y = (centerY - dy).coerceIn(pad, height - pad)
            )
        }
    }
}

/** حسابات مسافة تقريبية على سطح الأرض، منطق نقي قابل للاختبار. */
object GeoMath {

    private const val EARTH_RADIUS_KM = 6371.0

    /**
     * المسافة المستقيمة التقريبية بالكيلومتر بين نقطتين
     * (هافرساين). صفر إن كانت إحدى النقطتين غير صالحة.
     */
    fun distanceKm(from: GeoPoint, to: GeoPoint): Double {
        if (!from.isValid || !to.isValid) return 0.0
        val dLat = Math.toRadians(to.lat - from.lat)
        val dLng = Math.toRadians(to.lng - from.lng)
        val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(Math.toRadians(from.lat)) *
            kotlin.math.cos(Math.toRadians(to.lat)) *
            kotlin.math.sin(dLng / 2) * kotlin.math.sin(dLng / 2)
        val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }

    /** نص عربي قصير للمسافة: أمتار تحت الكيلومتر، وكيلومترات فوقه. */
    fun formatDistance(km: Double): String = when {
        km <= 0.0 -> "مسافة غير معروفة"
        km < 1.0 -> "نحو ${(km * 1000).toInt()} متر"
        km < 10.0 -> "نحو %.1f كم".format(java.util.Locale.US, km)
        else -> "نحو ${km.toInt()} كم"
    }
}
