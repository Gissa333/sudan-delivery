package com.waqas.sudandelivery.net

import com.waqas.sudandelivery.data.Courier
import com.waqas.sudandelivery.data.CourierAction
import com.waqas.sudandelivery.data.GeoPoint
import com.waqas.sudandelivery.data.Member
import com.waqas.sudandelivery.data.MemberStatus
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderLine
import com.waqas.sudandelivery.data.OrderLogic
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.ProofPhotoLogic
import com.waqas.sudandelivery.data.Provider
import com.waqas.sudandelivery.data.ProviderProduct
import com.waqas.sudandelivery.data.ProviderType
import com.waqas.sudandelivery.data.SchoolBooking
import com.waqas.sudandelivery.data.SchoolPlan
import com.waqas.sudandelivery.data.ServiceType
import com.waqas.sudandelivery.data.TripDirection
import org.json.JSONArray
import org.json.JSONObject

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * ترميز وفك ترميز مستندات Cloud Firestore بصيغة REST الرسمية:
 * كل قيمة تُغلّف بنوعها مثل {"stringValue": "..."} و{"integerValue": "5"}.
 * منطق نقي قابل للاختبار دون شبكة.
 *
 * نموذج البيانات موحد بين تطبيقات العميل ومقدم الخدمة والتوصيل:
 * الأزمنة millis Long، الأسعار Long، الإحداثيات Double.
 */
object FirestoreJson {

    /** يحوّل قيمة Kotlin إلى قيمة Firestore مغلفة بالنوع. */
    fun encodeValue(value: Any?): JSONObject = when (value) {
        null -> JSONObject().put("nullValue", JSONObject.NULL)
        is String -> JSONObject().put("stringValue", value)
        is Boolean -> JSONObject().put("booleanValue", value)
        is Int -> JSONObject().put("integerValue", value.toString())
        is Long -> JSONObject().put("integerValue", value.toString())
        is Double -> JSONObject().put("doubleValue", value)
        is Float -> JSONObject().put("doubleValue", value.toDouble())
        is List<*> -> {
            val array = JSONArray()
            value.forEach { array.put(encodeValue(it)) }
            JSONObject().put("arrayValue", JSONObject().put("values", array))
        }
        is Map<*, *> -> {
            val fields = JSONObject()
            value.forEach { (k, v) -> fields.put(k.toString(), encodeValue(v)) }
            JSONObject().put("mapValue", JSONObject().put("fields", fields))
        }
        else -> JSONObject().put("stringValue", value.toString())
    }

    /** يفك قيمة Firestore مغلفة بالنوع إلى قيمة Kotlin. */
    fun decodeValue(json: JSONObject): Any? = when {
        json.has("stringValue") -> json.optString("stringValue")
        json.has("booleanValue") -> json.optBoolean("booleanValue")
        json.has("integerValue") -> json.optString("integerValue").toLongOrNull() ?: 0L
        json.has("doubleValue") -> json.optDouble("doubleValue", 0.0)
        json.has("timestampValue") -> json.optString("timestampValue")
        json.has("arrayValue") -> {
            val values = json.optJSONObject("arrayValue")?.optJSONArray("values") ?: JSONArray()
            val list = mutableListOf<Any?>()
            for (i in 0 until values.length()) {
                list.add(decodeValue(values.getJSONObject(i)))
            }
            list
        }
        json.has("mapValue") -> {
            val fields = json.optJSONObject("mapValue")?.optJSONObject("fields") ?: JSONObject()
            decodeFields(fields)
        }
        else -> null
    }

    /** يرمّز خريطة حقول كاملة إلى كائن fields الخاص بـ Firestore. */
    fun encodeFields(fields: Map<String, Any?>): JSONObject {
        val result = JSONObject()
        fields.forEach { (k, v) -> result.put(k, encodeValue(v)) }
        return result
    }

    /** يفك كائن fields إلى خريطة قيم Kotlin. */
    fun decodeFields(fields: JSONObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        val keys = fields.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = decodeValue(fields.getJSONObject(key))
        }
        return result
    }

    /** جسم طلب إنشاء مستند: {"fields": {...}} */
    fun documentBody(fields: Map<String, Any?>): JSONObject =
        JSONObject().put("fields", encodeFields(fields))

    private fun Map<String, Any?>.str(key: String): String =
        this[key]?.toString() ?: ""

    private fun Map<String, Any?>.long(key: String): Long =
        (this[key] as? Number)?.toLong() ?: 0L

    private fun Map<String, Any?>.double(key: String): Double =
        (this[key] as? Number)?.toDouble() ?: 0.0

    private fun Map<String, Any?>.bool(key: String, default: Boolean = false): Boolean =
        this[key] as? Boolean ?: default

    // ---------- الطلبات بالنموذج الموحد ----------

    /**
     * حقول طلب كاملة: نموذج الخادم الموحد حرفيًا (بيانات العميل
     * والمقدم والمندوب والمراحل) زائد حقول توافق قديمة
     * (localId/type/title/lines/address/phone/notes) حتى تبقى
     * الطلبات مقروءة في النسخ الأقدم. الحالة تُكتب بقيمتها
     * الموحدة مثل "pending" لا باسمها القديم.
     */
    fun orderToFields(order: Order, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "customerName" to order.customerName,
        "customerPhone" to order.phone,
        "customerDistrict" to order.customerDistrict,
        "customerAddress" to order.address,
        "customerLat" to order.customerLat,
        "customerLng" to order.customerLng,
        "providerId" to order.providerId,
        "providerName" to order.providerName.ifBlank { order.title },
        "providerType" to order.providerType,
        "providerDistrict" to order.providerDistrict,
        "providerAddress" to order.providerAddress,
        "providerPhone" to order.providerPhone,
        "providerLat" to order.providerLat,
        "providerLng" to order.providerLng,
        "itemsText" to order.itemsText.ifBlank { OrderLogic.itemsText(order.lines) },
        "subtotal" to order.subtotal,
        "deliveryFee" to order.deliveryFee,
        "total" to order.total,
        "status" to order.status.serverValue,
        "createdAt" to order.createdAt,
        "updatedAt" to if (order.updatedAt > 0L) order.updatedAt else order.createdAt,
        "acceptedAt" to order.acceptedAt,
        "preparingAt" to order.preparingAt,
        "readyAt" to order.readyAt,
        "pickedUpAt" to order.pickedUpAt,
        "onTheWayAt" to order.onTheWayAt,
        "deliveredAt" to order.deliveredAt,
        "cancelledAt" to order.cancelledAt,
        "cancelReason" to order.cancelReason,
        "courierId" to order.courierId,
        "courierName" to order.courierName,
        "courierPhone" to order.courierPhone,
        "courierLat" to order.courierLat,
        "courierLng" to order.courierLng,
        "courierUpdatedAt" to order.courierUpdatedAt,
        "courierArrivedAt" to order.courierArrivedAt,
        "pickupPhoto" to order.pickupPhoto,
        "pickupPhotoAt" to order.pickupPhotoAt,
        "deliveryPhoto" to order.deliveryPhoto,
        "deliveryPhotoAt" to order.deliveryPhotoAt,
        // توافق مع طلبات v1.1.0 والتجريبية
        "localId" to order.id,
        "type" to order.type.name,
        "title" to order.title,
        "lines" to order.lines.map {
            mapOf("name" to it.name, "quantity" to it.quantity, "unitPrice" to it.unitPrice)
        },
        "address" to order.address,
        "phone" to order.phone,
        "notes" to order.notes
    )

    /**
     * يفك طلبًا من الخادم بكل حقوله الجديدة، ويحوّل الحالات
     * القديمة (REVIEW/PREPARING/ON_WAY/DELIVERED/CANCELLED) إلى
     * الموحدة، ويستكمل العرض من الحقول القديمة أو itemsText
     * عند غياب lines.
     */
    fun orderFromFields(fields: Map<String, Any?>, serverId: String): Order {
        val rawLines = fields["lines"] as? List<*> ?: emptyList<Any?>()
        var lines = rawLines.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            OrderLine(
                name = map["name"]?.toString() ?: "",
                quantity = (map["quantity"] as? Number)?.toInt() ?: 1,
                unitPrice = (map["unitPrice"] as? Number)?.toLong() ?: 0L
            )
        }
        val itemsText = fields.str("itemsText")
        if (lines.isEmpty() && itemsText.isNotBlank()) {
            lines = OrderLogic.parseItemsText(itemsText)
        }
        val providerType = fields.str("providerType")
        val type = ServiceType.values().firstOrNull { it.name == fields.str("type") }
            ?: if (providerType.isNotBlank()) {
                ProviderType.fromServer(providerType).serviceType
            } else {
                ServiceType.GROCERY
            }
        return Order(
            id = fields.str("localId").ifBlank { serverId },
            type = type,
            title = fields.str("title").ifBlank { fields.str("providerName") },
            lines = lines,
            subtotal = fields.long("subtotal"),
            deliveryFee = fields.long("deliveryFee"),
            total = fields.long("total"),
            address = fields.str("customerAddress").ifBlank { fields.str("address") },
            phone = fields.str("customerPhone").ifBlank { fields.str("phone") },
            notes = fields.str("notes"),
            createdAt = fields.long("createdAt"),
            status = OrderStatus.fromServer(fields.str("status")),
            serverId = serverId,
            customerName = fields.str("customerName"),
            customerDistrict = fields.str("customerDistrict"),
            customerLat = fields.double("customerLat"),
            customerLng = fields.double("customerLng"),
            providerId = fields.str("providerId"),
            providerName = fields.str("providerName"),
            providerType = providerType,
            providerDistrict = fields.str("providerDistrict"),
            providerAddress = fields.str("providerAddress"),
            providerPhone = fields.str("providerPhone"),
            providerLat = fields.double("providerLat"),
            providerLng = fields.double("providerLng"),
            itemsText = itemsText,
            updatedAt = fields.long("updatedAt"),
            acceptedAt = fields.long("acceptedAt"),
            preparingAt = fields.long("preparingAt"),
            readyAt = fields.long("readyAt"),
            pickedUpAt = fields.long("pickedUpAt"),
            onTheWayAt = fields.long("onTheWayAt"),
            deliveredAt = fields.long("deliveredAt"),
            cancelledAt = fields.long("cancelledAt"),
            cancelReason = fields.str("cancelReason"),
            courierId = fields.str("courierId"),
            courierName = fields.str("courierName"),
            courierPhone = fields.str("courierPhone"),
            courierLat = fields.double("courierLat"),
            courierLng = fields.double("courierLng"),
            courierUpdatedAt = fields.long("courierUpdatedAt"),
            courierArrivedAt = fields.long("courierArrivedAt"),
            pickupPhoto = fields.str("pickupPhoto"),
            pickupPhotoAt = fields.long("pickupPhotoAt"),
            deliveryPhoto = fields.str("deliveryPhoto"),
            deliveryPhotoAt = fields.long("deliveryPhotoAt")
        )
    }

    /**
     * الحقول الوحيدة التي يكتبها العميل عند إلغاء طلبه في مرحلة
     * الانتظار، كما تسمح قواعد الأمان حرفيًا.
     */
    fun orderCancelPatch(now: Long, reason: String): Map<String, Any?> = linkedMapOf(
        "status" to OrderStatus.CANCELLED.serverValue,
        "cancelledAt" to now,
        "cancelReason" to reason,
        "updatedAt" to now
    )

    // ---------- مقدمو الخدمة وأصنافهم ----------

    /** يفك مستند providers/{providerUid} كما أضافه المقدم. */
    fun providerFromFields(fields: Map<String, Any?>, id: String): Provider = Provider(
        id = id,
        ownerId = fields.str("ownerId").ifBlank { id },
        name = fields.str("name"),
        type = ProviderType.fromServer(fields.str("type")),
        description = fields.str("description"),
        district = fields.str("district"),
        address = fields.str("address"),
        phone = fields.str("phone"),
        deliveryFee = fields.long("deliveryFee"),
        minOrder = fields.long("minOrder"),
        open = fields.bool("open", default = true),
        lat = fields.double("lat"),
        lng = fields.double("lng"),
        createdAt = fields.long("createdAt"),
        updatedAt = fields.long("updatedAt")
    )

    /** يفك مستند products/{autoId} من أصناف مقدم خدمة. */
    fun productFromFields(fields: Map<String, Any?>, id: String): ProviderProduct =
        ProviderProduct(
            id = id,
            providerId = fields.str("providerId"),
            providerName = fields.str("providerName"),
            providerType = fields.str("providerType"),
            category = fields.str("category"),
            name = fields.str("name"),
            description = fields.str("description"),
            price = fields.long("price"),
            available = fields.bool("available", default = true),
            createdAt = fields.long("createdAt"),
            updatedAt = fields.long("updatedAt")
        )

    // ---------- المندوب couriers/{uid} ومراحل التوصيل ----------

    /** حقول مستند couriers/{uid} كاملة كما يكتبها المندوب. */
    fun courierToFields(courier: Courier): Map<String, Any?> = linkedMapOf(
        "ownerId" to courier.ownerId,
        "name" to courier.name,
        "phone" to courier.phone,
        "vehicle" to courier.vehicle,
        "available" to courier.available,
        "lat" to courier.lat,
        "lng" to courier.lng,
        "createdAt" to courier.createdAt,
        "updatedAt" to courier.updatedAt
    )

    /** يفك مستند couriers/{uid}. */
    fun courierFromFields(fields: Map<String, Any?>, id: String): Courier = Courier(
        id = id,
        ownerId = fields.str("ownerId").ifBlank { id },
        name = fields.str("name"),
        phone = fields.str("phone"),
        vehicle = fields.str("vehicle"),
        available = fields.bool("available", default = true),
        lat = fields.double("lat"),
        lng = fields.double("lng"),
        createdAt = fields.long("createdAt"),
        updatedAt = fields.long("updatedAt")
    )

    /**
     * الحقول الوحيدة التي يكتبها المندوب عند قبول طلب جاهز غير
     * مسند: بياناته وموقعه وطابعه، والحالة باقية ready كما
     * تفرض قواعد الأمان حرفيًا، فلا يقبله مندوبان.
     */
    fun courierAcceptPatch(
        courier: Courier,
        location: GeoPoint?,
        now: Long
    ): Map<String, Any?> = linkedMapOf(
        "courierId" to courier.id,
        "courierName" to courier.name,
        "courierPhone" to courier.phone,
        "courierLat" to (location?.lat ?: courier.lat),
        "courierLng" to (location?.lng ?: courier.lng),
        "courierUpdatedAt" to now,
        "updatedAt" to now
    )

    /**
     * الحقول الوحيدة التي يكتبها المندوب المسند إليه عند مرحلة
     * توصيل أو تحديث موقع حي: الحالة وطابع مرحلتها وموقعه
     * وطوابعه فقط، كما تسمح قواعد الأمان حرفيًا.
     *
     * مرحلتا الاستلام والتسليم تشترطان صورة إثبات: تُكتب
     * الصورة (Base64) وطابعها في التحديث نفسه مع الحالة،
     * وغيابها أو تجاوزها حد الحجم الآمن يوقف بناء الرقعة
     * أصلًا فلا تتم المرحلة بلا صورة.
     */
    fun courierStagePatch(
        action: CourierAction?,
        currentStatus: OrderStatus,
        location: GeoPoint?,
        now: Long,
        proofPhotoBase64: String? = null
    ): Map<String, Any?> {
        if (ProofPhotoLogic.requiresProofPhoto(action)) {
            require(!proofPhotoBase64.isNullOrBlank()) {
                "مرحلة ${action?.label} لا تتم إلا بصورة إثبات للطلب."
            }
            require(ProofPhotoLogic.fitsDocument(proofPhotoBase64.length)) {
                "صورة الإثبات أكبر من الحد الآمن لحجم المستند."
            }
        }
        val patch = linkedMapOf<String, Any?>(
            "status" to when (action) {
                CourierAction.PICKED_UP -> OrderStatus.PICKED_UP.serverValue
                CourierAction.ON_THE_WAY -> OrderStatus.ON_THE_WAY.serverValue
                CourierAction.DELIVERED -> OrderStatus.DELIVERED.serverValue
                CourierAction.ARRIVED, null -> currentStatus.serverValue
            },
            "updatedAt" to now
        )
        when (action) {
            CourierAction.ARRIVED -> patch["courierArrivedAt"] = now
            CourierAction.PICKED_UP -> {
                patch["pickedUpAt"] = now
                patch[ProofPhotoLogic.photoField(action)] = proofPhotoBase64
                patch[ProofPhotoLogic.photoAtField(action)] = now
            }
            CourierAction.ON_THE_WAY -> patch["onTheWayAt"] = now
            CourierAction.DELIVERED -> {
                patch["deliveredAt"] = now
                patch[ProofPhotoLogic.photoField(action)] = proofPhotoBase64
                patch[ProofPhotoLogic.photoAtField(action)] = now
            }
            null -> Unit
        }
        if (location != null && location.isValid) {
            patch["courierLat"] = location.lat
            patch["courierLng"] = location.lng
            patch["courierUpdatedAt"] = now
        }
        return patch
    }

    /** حقول تحديث موقع المندوب في مستنده couriers/{uid} فقط. */
    fun courierLocationPatch(location: GeoPoint, now: Long): Map<String, Any?> =
        linkedMapOf(
            "lat" to location.lat,
            "lng" to location.lng,
            "updatedAt" to now
        )

    // ---------- حجوزات ترحيل المدارس ----------

    fun bookingToFields(booking: SchoolBooking, ownerId: String): Map<String, Any?> = linkedMapOf(
        "ownerId" to ownerId,
        "localId" to booking.id,
        "studentName" to booking.studentName,
        "school" to booking.school,
        "area" to booking.area,
        "pickupPoint" to booking.pickupPoint,
        "plan" to booking.plan.name,
        "direction" to booking.direction.name,
        "daysPerWeek" to booking.daysPerWeek,
        "price" to booking.price,
        "phone" to booking.phone,
        "notes" to booking.notes,
        "createdAt" to booking.createdAt,
        "confirmed" to booking.confirmed,
        "cancelled" to booking.cancelled
    )

    fun bookingFromFields(fields: Map<String, Any?>, serverId: String): SchoolBooking =
        SchoolBooking(
            id = fields.str("localId").ifBlank { serverId },
            studentName = fields.str("studentName"),
            school = fields.str("school"),
            area = fields.str("area"),
            pickupPoint = fields.str("pickupPoint"),
            plan = SchoolPlan.values().firstOrNull { it.name == fields.str("plan") }
                ?: SchoolPlan.MONTHLY,
            direction = TripDirection.values()
                .firstOrNull { it.name == fields.str("direction") }
                ?: TripDirection.BOTH,
            daysPerWeek = (fields["daysPerWeek"] as? Number)?.toInt() ?: 5,
            price = fields.long("price"),
            phone = fields.str("phone"),
            notes = fields.str("notes"),
            createdAt = fields.long("createdAt"),
            confirmed = fields.bool("confirmed"),
            cancelled = fields.bool("cancelled"),
            serverId = serverId
        )

    // ---------- مستند العضو users/{uid} ----------

    /**
     * حقول إنشاء مستند العضو عند أول دخول. الحالة والدور ثابتان
     * هنا (active/member) ونوع الحساب courier من تطبيق التوصيل،
     * ولا يملك المندوب تغيير status أو role بعد ذلك.
     */
    fun memberToFields(member: Member): Map<String, Any?> = linkedMapOf(
        "email" to member.email,
        "name" to member.name,
        "phone" to member.phone,
        "district" to member.district,
        "status" to MemberStatus.ACTIVE.serverValue,
        "role" to Member.ROLE_MEMBER,
        "accountType" to Member.ACCOUNT_COURIER,
        "createdAt" to member.createdAt,
        "lastLoginAt" to member.lastLoginAt
    )

    fun memberFromFields(fields: Map<String, Any?>, uid: String): Member = Member(
        uid = uid,
        email = fields.str("email"),
        name = fields.str("name"),
        phone = fields.str("phone"),
        district = fields.str("district"),
        status = MemberStatus.fromServer(fields.str("status")),
        role = fields.str("role").ifBlank { Member.ROLE_MEMBER },
        accountType = fields.str("accountType").ifBlank { Member.ACCOUNT_COURIER },
        createdAt = fields.long("createdAt"),
        lastLoginAt = fields.long("lastLoginAt")
    )

    /**
     * الحقول الوحيدة التي يحدّثها المندوب في مستنده عند المزامنة:
     * بياناته ووقت آخر دخول ونوع حسابه courier. لا status ولا
     * role ولا email إطلاقًا. القيم الفارغة لا تمسح بيانات محفوظة.
     */
    fun memberProfilePatch(
        name: String,
        phone: String,
        district: String,
        lastLoginAt: Long
    ): Map<String, Any?> {
        val patch = linkedMapOf<String, Any?>()
        if (name.isNotBlank()) patch["name"] = name
        if (phone.isNotBlank()) patch["phone"] = phone
        if (district.isNotBlank()) patch["district"] = district
        patch["accountType"] = Member.ACCOUNT_COURIER
        patch["lastLoginAt"] = lastLoginAt
        return patch
    }

    // ---------- استعلامات runQuery ----------

    /** جسم استعلام runQuery لجلب مستندات المستخدم وحده من مجموعة. */
    fun ownerQueryBody(collection: String, ownerId: String): JSONObject =
        equalityQueryBody(collection, "ownerId", ownerId, limit = 100)

    /** استعلام مساواة على حقل واحد، تثبته قواعد الأمان من الشرط نفسه. */
    fun equalityQueryBody(
        collection: String,
        field: String,
        value: String,
        limit: Int = 100
    ): JSONObject {
        val where = JSONObject().put(
            "fieldFilter",
            JSONObject()
                .put("field", JSONObject().put("fieldPath", field))
                .put("op", "EQUAL")
                .put("value", JSONObject().put("stringValue", value))
        )
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("where", where)
            .put("limit", limit)
        return JSONObject().put("structuredQuery", structured)
    }


    /**
     * استعلام الطلبات الجاهزة غير المسندة: status=ready و
     * courierId فارغ معًا بشرط مركّب، كما تثبته قواعد الأمان.
     */
    fun readyOrdersQueryBody(limit: Int = 100): JSONObject {
        fun equal(field: String, value: String): JSONObject = JSONObject().put(
            "fieldFilter",
            JSONObject()
                .put("field", JSONObject().put("fieldPath", field))
                .put("op", "EQUAL")
                .put("value", JSONObject().put("stringValue", value))
        )
        val where = JSONObject().put(
            "compositeFilter",
            JSONObject()
                .put("op", "AND")
                .put(
                    "filters",
                    JSONArray()
                        .put(equal("status", OrderStatus.READY.serverValue))
                        .put(equal("courierId", ""))
                )
        )
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", "orders")))
            .put("where", where)
            .put("limit", limit)
        return JSONObject().put("structuredQuery", structured)
    }

    /**
     * استعلام مجموعة كاملة بلا شرط، للمجموعات التي يقرأها كل
     * مسجل دخول (providers وproducts).
     */
    fun collectionQueryBody(collection: String, limit: Int = 100): JSONObject {
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("limit", limit)
        return JSONObject().put("structuredQuery", structured)
    }
}
