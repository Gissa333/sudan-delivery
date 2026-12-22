# خدماتنا — التوصيل

تطبيق مندوب التوصيل القائم بذاته في منظومة «خدماتنا» السودانية الثلاثية، متصل بالخادم نفسه الذي يعمل عليه تطبيقا العميل ومقدم الخدمة. يقبل المندوب الطلب الجاهز من المطعم أو البقالة، ويستلمه، ويوصله إلى العميل مع تتبع موقعه الحي على الخريطة من لحظة قبوله حتى التسليم.

© 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.
المالك: وقاص عباس جاويش التوم — wjaweesh@gmail.com — +966545237041

## الشاشات

- **الجاهزة**: الطلبات الجاهزة للاستلام عند مقدمي الخدمة ولم يقبلها مندوب بعد (`status=ready` و`courierId` فارغ معًا)، ببيانات المقدم وعنوانه والعميل وعنوانه ورسوم التوصيل والإجمالي والمسافة التقريبية من موقعي للمقدم ومن المقدم للعميل. زر القبول يسند الطلب إليّ وحده بكتابة بياناتي وموقعي فقط، والحالة باقية `ready` كما تفرض قواعد الأمان فلا يقبله مندوبان.
- **توصيلي**: توصيلاتي النشطة المسندة إليّ بحالات `ready` و`picked_up` و`on_the_way`، بمراحلها: وصلت للمقدم، استلمت الطلب، في الطريق للعميل، تم التسليم، وكل مرحلة تكتب حقولها وطابعها وموقعي فقط.
- شاشتا **الجاهزة** و**توصيلي** تتحدثان تلقائيًا كل 15 ثانية ما دامت الواجهة ظاهرة (تبدأ النبضة عند فتح الشاشة وتتوقف عند مغادرتها)، دون تحميلين متزامنين، ولا تُعاد رسم الشاشة إلا عند تغير البيانات فعليًا؛ تحديثات موقعي الحي وحدها لا تعيد الرسم. مشاركة الموقع الحي مستقلة عن هذه النبضة ولا تتضاعف بسببها.
- **تفاصيل الطلب**: المقدم والعميل وهاتفاهما وعنواناهما وملاحظات العميل والأصناف والمبالغ، وخريطة مرسومة داخل التطبيق بالمقدم وموقعي والعميل وخط المسار، وخط مراحل الطلب بأوقاته، وزرا اتجاهات للمقدم وللعميل يفتحان تطبيق خرائط خارجيًا (`geo:`) إن وجد، وتحديث تلقائي كل 15 ثانية أثناء فتح الشاشة.
- **سجلي**: توصيلاتي المسلمة ومجموع رسوم توصيلها.
- **ملفي**: اسم المندوب وهاتفه ونوع مركبته (موتر، عجلة، عربية، ركشة، أخرى) وإتاحته لقبول الطلبات وموقعه الحالي (التقاط موقع الجهاز بإذن الموقع وقت الاستعمال أو إحداثيات يدوية) مع معاينة خريطة، يُحفظ في `couriers/{uid}`.
- **حسابي**: إنشاء حساب مندوب أو تسجيل الدخول بالبريد على الخادم المدمج نفسه، وبياناتي الشخصية، وحول التطبيق وحقوق الملكية.

## المشاركة الحية للموقع

أثناء توصيل نشط مسند إليّ، وبإذن الموقع، يحدّث التطبيق موقعي الحي كل 10 ثوانٍ في مستند الطلب (`courierLat`/`courierLng`/`courierUpdatedAt`) وفي ملفي `couriers/{uid}`، فيراه العميل على خريطته وهو يقترب منه. تتوقف المشاركة عند التسليم أو تسجيل الخروج أو إغلاق شاشة التطبيق، وتعود عند فتحه ما دام التوصيل نشطًا. بدون إذن الموقع يعمل التوصيل بالعناوين المكتوبة دون خريطة حية.

## الخادم الخاص المدمج

الخادم خاص ومدمج داخليًا في التطبيق (ثوابت في `FirebaseConfig.kt`)، وهو الخادم نفسه لتطبيقي العميل ومقدم الخدمة، ولا تظهر إعداداته ولا تُعدَّل من الواجهة، ولا يُذكر اسم مزوده للعميل أو المندوب. الاتصال عبر واجهات REST الرسمية فقط (`HttpURLConnection` و`org.json`) دون أي مكتبة خارجية أو SDK.

عند الدخول يُزامَن مستند العضو `users/{uid}` مع `accountType=courier` دون مساس بـ`status` أو `role`؛ المجمّد من الإدارة يُمنع بشاشة واضحة، وآخر حالة معروفة تُطبق فور فتح التطبيق.

## نموذج البيانات الموحد

الأزمنة millis، الأسعار Long بالجنيه السوداني، الإحداثيات Double:

- `users/{uid}`: email, name, phone, district, status (active/frozen), role (member/admin), accountType (customer/provider/courier), createdAt, lastLoginAt
- `providers/{providerUid}`: ownerId, name, type, description, district, address, phone, deliveryFee, minOrder, open, lat, lng, createdAt, updatedAt
- `products/{autoId}`: providerId, providerName, providerType, category, name, description, price, available, createdAt, updatedAt
- `couriers/{uid}`: ownerId, name, phone, vehicle, available, lat, lng, createdAt, updatedAt
- `orders`: ownerId, customerName, customerPhone, customerDistrict, customerAddress, customerLat, customerLng, providerId, providerName, providerType, providerDistrict, providerAddress, providerPhone, providerLat, providerLng, itemsText, subtotal, deliveryFee, total, status, createdAt, updatedAt, acceptedAt, preparingAt, readyAt, pickedUpAt, onTheWayAt, deliveredAt, cancelledAt, cancelReason, courierId, courierName, courierPhone, courierLat, courierLng, courierUpdatedAt, courierArrivedAt
- حالات الطلب الموحدة: `pending`, `accepted`, `preparing`, `ready`, `picked_up`, `on_the_way`, `delivered`, `cancelled`

قواعد الأمان الكاملة في `firestore.rules`: المندوب يقرأ الجاهزة غير المسندة وطلباته المسندة، ويقبل بكتابة بياناته وموقعه فقط، ويحدّث مراحل التوصيل وموقعه الحي فقط دون تغيير الأصناف أو الأسعار أو صاحب الطلب أو مقدمه.

## البناء على GitHub

المشروع Kotlin أصلي، minSdk 24، target/compile 34، AGP 8.5.2، Kotlin 2.0.20، بلا مكتبات تشغيل خارجية، وواجهة عربية RTL برمجية بأيقونات مرسومة تتوهج عند الضغط.

ملف `.github/workflows/build-apk.yml` يبني على GitHub Actions بـJDK 17 وGradle 8.7: يشغّل `gradle testDebugUnitTest` ثم `gradle assembleDebug` وينشر `sudan-delivery.apk` في Release v1.0.1 وفي مرفقات التشغيل. تنبيه: ملف workflow يُنشأ عبر واجهة GitHub على الويب لأن موصل GitHub لا يملك صلاحية دفع ملفات workflow. ملف APK الناتج نسخة تصحيح للتثبيت المباشر والاختبار، لا نسخة متجر.

## بنية المشروع

- `MainActivity.kt` — شاشات المندوب الخمس وتفاصيل الطلب والمشاركة الحية للموقع
- `data/Courier.kt` — مستند المندوب ومنطق انتقالات مراحله النقي
- `data/Models.kt` و`data/Provider.kt` و`data/Member.kt` و`data/Geo.kt` — النموذج الموحد والخرائط والمسافات كما في تطبيق العميل
- `net/FirebaseClient.kt` و`net/FirestoreJson.kt` و`net/FirebaseConfig.kt` — عميل الخادم المدمج وترميز المستندات
- `ui/Design.kt` و`ui/IconDrawable.kt` و`ui/DrawnMapView.kt` — التصميم والأيقونات المرسومة والخريطة المرسومة
- اختبارات وحدة: النموذج الموحد، ترميز المستندات، العضو، والمندوب (الترميز والقبول والانتقالات والمسافة واستعلام الجاهزة)
