package com.waqas.sudandelivery

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.ExifInterface
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.waqas.sudandelivery.data.Catalog
import com.waqas.sudandelivery.data.Courier
import com.waqas.sudandelivery.data.CourierAction
import com.waqas.sudandelivery.data.CourierEarningsLogic
import com.waqas.sudandelivery.data.CourierEvent
import com.waqas.sudandelivery.data.CourierEventKind
import com.waqas.sudandelivery.data.CourierEventLogic
import com.waqas.sudandelivery.data.CourierLogic
import com.waqas.sudandelivery.data.CourierServiceSection
import com.waqas.sudandelivery.data.CourierSnapshot
import com.waqas.sudandelivery.data.GeoMath
import com.waqas.sudandelivery.data.GeoPoint
import com.waqas.sudandelivery.data.LocalStore
import com.waqas.sudandelivery.data.MemberLogic
import com.waqas.sudandelivery.data.MemberStatus
import com.waqas.sudandelivery.data.Order
import com.waqas.sudandelivery.data.OrderLogic
import com.waqas.sudandelivery.data.OrderStatus
import com.waqas.sudandelivery.data.Pricing
import com.waqas.sudandelivery.data.Profile
import com.waqas.sudandelivery.data.ProofPhotoLogic
import com.waqas.sudandelivery.data.TrackingStage
import com.waqas.sudandelivery.data.ServerSettings
import com.waqas.sudandelivery.data.ServiceProtocolLogic
import com.waqas.sudandelivery.net.FirebaseClient
import com.waqas.sudandelivery.net.FirebaseException
import com.waqas.sudandelivery.ui.Design
import com.waqas.sudandelivery.ui.DrawnMapView
import com.waqas.sudandelivery.ui.IconDrawable
import com.waqas.sudandelivery.ui.IconType
import com.waqas.sudandelivery.ui.MapMarker
import com.waqas.sudandelivery.ui.MapMarkerKind
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.
// المالك: وقاص عباس جاويش التوم — wjaweesh@gmail.com — +966545237041

/**
 * «خدماتنا — التوصيل»: تطبيق مندوب التوصيل القائم بذاته في
 * منظومة خدماتنا الثلاثية، متصل بالخادم نفسه الذي يعمل عليه
 * تطبيقا العميل ومقدم الخدمة. يقبل المندوب الطلب الجاهز من
 * المقدم، ويحرّك مراحله من الوصول للمقدم والاستلام إلى الطريق
 * والتسليم، ومرحلتا الاستلام والتسليم لا تتمّان إلا بعد
 * تصوير الطلب بالكاميرا إثباتًا ومعاينة الصورة وتأكيدها،
 * ويشارك موقعه الحي كل 10 ثوانٍ أثناء توصيله النشط
 * فيراه العميل على الخريطة حتى يصل إليه. الجاهزة وتوصيلي
 * وسجلي تتحدث كل 3 ثوانٍ ما دام التطبيق مفتوحًا، والطلب
 * الجاهز الجديد وتغير حالة توصيلته ينبّهانه إلزاميًا بصوت
 * عالٍ داخل التطبيق وعلى ستار الهاتف، ورصيده المنجز من
 * رسوم توصيلاته المسلمة ظاهر في أعلى حسابه وملفه. الخادم
 * خاص ومدمج داخليًا، ولا يظهر ولا يُعدَّل من الواجهة.
 */
class MainActivity : Activity() {

    private enum class Tab { READY, CURRENT, HISTORY, PROFILE, ACCOUNT }

    private lateinit var local: LocalStore
    private lateinit var profile: Profile
    private lateinit var settings: ServerSettings

    /** ملفي كمندوب من الخادم؛ null قبل إكماله أو قبل الدخول. */
    private var myCourier: Courier? = null
    private var readyOrders: MutableList<Order> = mutableListOf()
    private var myDeliveries: MutableList<Order> = mutableListOf()

    /**
     * قسم الخدمة المعروض الآن في الجاهزة وتوصيلي وسجلي:
     * مطاعم أو بقالة أو صيدلية أو ترحيل مدارس، كل قسم
     * بطلباته ومراحل بروتوكوله فقط دون خلط بغيره.
     */
    private var selectedSection: CourierServiceSection =
        CourierServiceSection.RESTAURANT
    private var dataLoadAttempted: Boolean = false

    /** تحميل بيانات واحد جارٍ الآن؛ لا يبدأ تحميل ثانٍ فوقه أبدًا. */
    private var dataLoadInFlight: Boolean = false

    /** طلب تحميل قسري وصل أثناء تحميل جارٍ؛ يُدمج في تحميل لاحق واحد. */
    private var pendingDataLoadForce: Boolean = false
    private val pendingLoadCallbacks = mutableListOf<() -> Unit>()

    /** بصمة آخر بيانات محملة، حتى لا تُعاد رسم الشاشة بلا تغيير فعلي. */
    private var lastDataFingerprint: String? = null
    private var screenKind: String = "ready"
    private var trackingRunnable: Runnable? = null

    /** نبضة التحديث التلقائي كل 3 ثوانٍ أثناء ظهور الواجهة. */
    private var keepAliveRunnable: Runnable? = null

    /** الواجهة ظاهرة الآن؛ الحوار المنبثق لا يُعرض إلا وهي ظاهرة. */
    private var activityResumed: Boolean = false

    /** تحميل طلب واحد (تفاصيله) جارٍ؛ لا يجري مع تحميل القوائم معًا. */
    private var singleOrderLoadInFlight: Boolean = false

    /**
     * لقطة آخر تحميل ناجح لكشف الأحداث، ومعرّف صاحبها.
     * null قبل أول تحميل، فلا تنبيه عند أول تحميل أبدًا.
     */
    private var lastCourierSnapshot: CourierSnapshot? = null
    private var snapshotUid: String = ""

    /** بصمات أحداث نُبّه عنها، حتى لا يتكرر التنبيه نفسه. */
    private val notifiedEventFingerprints = mutableSetOf<String>()

    /**
     * طلبات حرّكتها أنا للتو (قبول أو مرحلة) ووقت تحريكها:
     * إن التقط التحديث الحي تغيرها قبل تحميلي اليدوي فلا
     * أنبّه نفسي عن فعلي، وبصمة الحدث تُحفظ فلا يتكرر.
     */
    private val recentSelfActionAt = mutableMapOf<String, Long>()

    private fun markSelfAction(serverId: String) {
        if (serverId.isNotBlank()) {
            recentSelfActionAt[serverId] = System.currentTimeMillis()
        }
    }

    private fun isRecentSelfAction(orderKey: String): Boolean {
        val at = recentSelfActionAt[orderKey] ?: return false
        return System.currentTimeMillis() - at < 30_000L
    }

    /** حوار التنبيه المنبثق الحالي ودفعات بانتظار إغلاقه. */
    private var alertDialog: AlertDialog? = null
    private val pendingAlertBatches = mutableListOf<List<CourierEvent>>()

    /** مشغّل نغمة التنبيه داخل التطبيق. */
    private var tonePlayer: MediaPlayer? = null

    /** حوار شرح إذن الإشعارات عند أول دخول، حتى لا يتكرر عرضه. */
    private var notificationPermissionDialog: AlertDialog? = null

    /**
     * نصوص بطاقة «رصيدي المنجز» الظاهرة الآن، تُحدَّث في
     * مكانها مع التحديث الحي دون إعادة رسم شاشة حسابي/ملفي
     * حتى لا تضيع مدخلات المندوب أثناء تحريرها.
     */
    private var balanceTotalText: TextView? = null
    private var balanceCountText: TextView? = null
    private var balanceTodayText: TextView? = null

    /** تنبيه رفض إذن الإشعارات الثابت الظاهر الآن، يُخفى عند تفعيله. */
    private var notificationWarningView: View? = null
    private var pendingLocationFill: ((GeoPoint?) -> Unit)? = null
    private var oneShotListener: LocationListener? = null
    private var oneShotTimeoutRunnable: Runnable? = null

    /** آخر موقع معروف للجهاز، للمشاركة الحية وحساب المسافات. */
    private var lastKnownPoint: GeoPoint? = null
    private var liveListener: LocationListener? = null
    private var liveRunnable: Runnable? = null
    private var lastLiveSentAt: Long = 0L
    private var liveSharing: Boolean = false

    /**
     * مرحلة بانتظار صورة إثباتها من الكاميرا: الطلب ومرحلته
     * وحالته قبلها واسم ملف الصورة المؤقت. تُحفظ في حالة
     * الشاشة حتى لا تضيع إن أعاد النظام بناءها أثناء التصوير.
     */
    private data class PendingProof(
        val serverId: String,
        val action: CourierAction,
        val status: OrderStatus,
        val fileName: String
    )

    private var pendingProof: PendingProof? = null

    private lateinit var content: FrameLayout
    private val navItems = mutableMapOf<Tab, LinearLayout>()
    private var currentTab: Tab = Tab.READY
    private val stack = mutableListOf<() -> View>()
    private var memberStatus: MemberStatus = MemberStatus.UNKNOWN
    private var memberDeleted: Boolean = false
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        local = LocalStore(this)
        profile = local.loadProfile()
        settings = local.loadSettings()
        memberStatus = settings.memberStatus
        // استعادة مرحلة كانت بانتظار صورة إثباتها قبل إعادة بناء الشاشة.
        if (savedInstanceState != null) {
            val serverId = savedInstanceState.getString(STATE_PROOF_SERVER_ID)
            val action = CourierAction.values().firstOrNull {
                it.name == savedInstanceState.getString(STATE_PROOF_ACTION)
            }
            val fileName = savedInstanceState.getString(STATE_PROOF_FILE)
            if (!serverId.isNullOrBlank() && action != null &&
                ProofPhotoLogic.requiresProofPhoto(action) && !fileName.isNullOrBlank()
            ) {
                pendingProof = PendingProof(
                    serverId = serverId,
                    action = action,
                    status = OrderStatus.fromServer(
                        savedInstanceState.getString(STATE_PROOF_STATUS)
                    ),
                    fileName = fileName
                )
            }
        }
        myDeliveries = local.loadOrders()
        if (profile.hasLocation) {
            lastKnownPoint = GeoPoint(profile.latitude, profile.longitude)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.BG)
        }
        content = FrameLayout(this)
        root.addView(
            content,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(bottomNav())
        setContentView(root)
        ensureNotificationChannel()
        if (settings.isSignedIn) {
            replaceRoot(Tab.READY) { readyScreen() }
            checkMemberStatus()
            loadAll()
            // إذن الإشعارات لازم لاستقبال الطلبات؛ يُطلب بإلحاح
            // واضح عند أول دخول بعد أن تستقر الشاشة.
            mainHandler.post { maybeRequestNotificationPermission() }
        } else {
            replaceRoot(Tab.ACCOUNT) { accountScreen() }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        // الضغط على إشعار ستار الهاتف يفتح التطبيق ويحدّث بياناته.
        if (settings.isSignedIn) loadAll(force = true)
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        if (notificationsEnabled()) {
            notificationWarningView?.visibility = View.GONE
        }
        if (screenKind == "orderDetail") refresh()
        startKeepAlive()
        startLiveSharingIfNeeded()
        showPendingAlerts()
        maybeRequestNotificationPermission()
    }

    override fun onPause() {
        super.onPause()
        activityResumed = false
        stopKeepAlive()
        stopTrackingAutoRefresh()
        stopOneShotLocation()
        stopLiveSharing()
    }

    override fun onDestroy() {
        stopKeepAlive()
        stopTrackingAutoRefresh()
        stopOneShotLocation()
        stopLiveSharing()
        alertDialog?.dismiss()
        alertDialog = null
        notificationPermissionDialog?.dismiss()
        notificationPermissionDialog = null
        stopNotificationTone()
        // لا يبقى أي callback معلّق على الـHandler يمسك هذه الشاشة بعد موتها.
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingProof?.let { pending ->
            outState.putString(STATE_PROOF_SERVER_ID, pending.serverId)
            outState.putString(STATE_PROOF_ACTION, pending.action.name)
            outState.putString(STATE_PROOF_STATUS, pending.status.serverValue)
            outState.putString(STATE_PROOF_FILE, pending.fileName)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
            render()
        } else if (currentTab != Tab.READY) {
            replaceRoot(Tab.READY) { readyScreen() }
        } else {
            super.onBackPressed()
        }
    }

    // ---------- التنقل ----------

    private fun replaceRoot(tab: Tab, builder: () -> View) {
        currentTab = tab
        stack.clear()
        stack.add(builder)
        render()
    }

    private fun go(builder: () -> View) {
        stack.add(builder)
        render()
    }

    private fun refresh() = render()

    private fun render() {
        stopTrackingAutoRefresh()
        if (memberDeleted || MemberLogic.isFrozen(memberStatus)) {
            stopLiveSharing()
            content.removeAllViews()
            content.addView(
                frozenScreen(),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            updateNavHighlight()
            return
        }
        val builder = stack.lastOrNull() ?: return
        content.removeAllViews()
        content.addView(
            builder(),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        updateNavHighlight()
    }

    private fun bottomNav(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Design.GREEN_DEEP)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val tabs = listOf(
            Tab.READY to (IconType.BOX to "الجاهزة"),
            Tab.CURRENT to (IconType.TRUCK to "توصيلي"),
            Tab.HISTORY to (IconType.RECEIPT to "سجلي"),
            Tab.PROFILE to (IconType.PIN to "ملفي"),
            Tab.ACCOUNT to (IconType.USER to "حسابي")
        )
        tabs.forEach { (tab, iconAndLabel) ->
            val (icon, label) = iconAndLabel
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(4))
                tag = label
            }
            val image = ImageView(this).apply {
                setImageDrawable(IconDrawable(icon, Color.WHITE, Design.GOLD))
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
            }
            val text = tv(label, 12f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
            }
            item.addView(image)
            item.addView(text)
            Design.pressable(item)
            item.setOnClickListener {
                when (tab) {
                    Tab.READY -> replaceRoot(Tab.READY) { readyScreen() }
                    Tab.CURRENT -> replaceRoot(Tab.CURRENT) { currentScreen() }
                    Tab.HISTORY -> replaceRoot(Tab.HISTORY) { historyScreen() }
                    Tab.PROFILE -> replaceRoot(Tab.PROFILE) { profileScreen() }
                    Tab.ACCOUNT -> replaceRoot(Tab.ACCOUNT) { accountScreen() }
                }
            }
            navItems[tab] = item
            bar.addView(
                item,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        return bar
    }

    private fun updateNavHighlight() {
        navItems.forEach { (tab, item) ->
            val selected = tab == currentTab
            item.background = if (selected) {
                Design.pill(this, Design.withAlpha(Design.GOLD, 46))
            } else {
                null
            }
            item.alpha = if (selected) 1f else 0.72f
        }
    }

    // ---------- مساعدات بناء الواجهة ----------

    private fun dp(value: Int): Int = Design.dp(this, value)

    private fun tv(
        text: String,
        sizeSp: Float = 15f,
        color: Int = Design.INK,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun btn(
        text: String,
        style: Design.BtnStyle = Design.BtnStyle.PRIMARY,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        this.text = text
        textSize = 15f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(style.textColor)
        background = Design.glowButton(this@MainActivity, style)
        setPadding(dp(18), dp(12), dp(18), dp(12))
        Design.pressable(this)
        setOnClickListener { onClick() }
    }

    private fun iconBadge(
        type: IconType,
        bg: Int,
        fg: Int,
        sizeDp: Int = 54,
        accent: Int = Design.GOLD
    ): FrameLayout {
        val frame = FrameLayout(this).apply {
            background = Design.circle(bg)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
        val image = ImageView(this).apply {
            setImageDrawable(IconDrawable(type, fg, accent))
            val pad = dp(sizeDp / 4)
            setPadding(pad, pad, pad, pad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(image)
        return frame
    }

    private fun cardBox(fill: Int = Design.CARD): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = Design.card(this@MainActivity, 20, fill)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(2).toFloat()
    }

    private fun sectionTitle(text: String, actionLabel: String? = null, action: (() -> Unit)? = null): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(14), dp(4), dp(8))
        }
        row.addView(
            tv(text, 18f, Design.GREEN_DEEP, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (actionLabel != null && action != null) {
            val link = tv(actionLabel, 13f, Design.GREEN, bold = true).apply {
                setPadding(dp(8), dp(6), dp(8), dp(6))
                Design.pressable(this)
                setOnClickListener { action() }
            }
            row.addView(link)
        }
        return row
    }

    private fun input(
        hint: String,
        initial: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        singleLine: Boolean = true
    ): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        textSize = 15f
        setTextColor(Design.INK)
        setHintTextColor(Design.MUTED)
        background = Design.inputBackground(this@MainActivity)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        this.inputType = inputType
        isSingleLine = singleLine
        if (!singleLine) minLines = 2
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }

    private fun spinner(options: List<String>, selectedIndex: Int = 0): Spinner {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, options)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return Spinner(this).apply {
            this.adapter = adapter
            setSelection(selectedIndex.coerceIn(0, options.lastIndex.coerceAtLeast(0)))
            background = Design.inputBackground(this@MainActivity)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
    }

    /** مجموعة شرائح اختيار واحدة تحدّث مظهرها دون إعادة بناء الشاشة. */
    private fun chipGroup(
        options: List<String>,
        initial: Int,
        onSelect: (Int) -> Unit
    ): LinearLayout {
        var selected = initial
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val chips = mutableListOf<TextView>()
        fun paint() {
            chips.forEachIndexed { index, chip ->
                val isSelected = index == selected
                chip.background = Design.pill(
                    this@MainActivity,
                    if (isSelected) Design.GREEN else Design.CARD,
                    if (isSelected) Design.GOLD else Design.LINE
                )
                chip.setTextColor(if (isSelected) Color.WHITE else Design.INK)
            }
        }
        options.forEachIndexed { index, label ->
            val chip = tv(label, 14f, Design.INK, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                Design.pressable(this)
                setOnClickListener {
                    selected = index
                    paint()
                    onSelect(index)
                }
            }
            chips.add(chip)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.marginStart = if (index == 0) 0 else dp(8)
            row.addView(chip, params)
        }
        paint()
        return row
    }

    private fun scrollPage(contentLayout: LinearLayout): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        addView(
            contentLayout,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun pageColumn(paddingDp: Int = 16): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(paddingDp), dp(12), dp(paddingDp), dp(24))
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)
        )
    }

    private fun fullWidth(view: View, topMarginDp: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun confirm(title: String, message: String, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("نعم") { _, _ -> onYes() }
            .setNegativeButton("تراجع", null)
            .show()
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("yyyy/MM/dd — HH:mm", Locale.US).format(Date(millis))

    /** ينفّذ عمل شبكة في خيط خلفي؛ يعيد رسالة خطأ عربية أو null عند النجاح. */
    private fun runAsync(work: () -> String?, done: (String?) -> Unit) {
        executor.execute {
            val error = try {
                work()
            } catch (e: FirebaseException) {
                e.message ?: "حدث خطأ، حاول مجددًا."
            } catch (e: Exception) {
                "حدث خطأ غير متوقع، حاول مجددًا."
            }
            mainHandler.post { done(error) }
        }
    }

    private fun fieldLabel(text: String): View =
        tv(text, 13f, Design.MUTED, bold = true).apply {
            setPadding(dp(2), dp(10), dp(2), dp(4))
        }

    private fun tabHeader(title: String, subtitle: String = ""): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(18), dp(20), dp(18), dp(22))
        }
        header.addView(tv(title, 24f, Color.WHITE, bold = true))
        if (subtitle.isNotBlank()) {
            header.addView(tv(subtitle, 13f, Design.GOLD))
        }
        return header
    }

    private fun backHeader(title: String, subtitle: String = ""): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            background = Design.headerBackground(this@MainActivity)
            setPadding(dp(14), dp(16), dp(18), dp(20))
        }
        val back = tv("›", 30f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = Design.circle(Design.withAlpha(Color.WHITE, 40))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            Design.pressable(this)
            setOnClickListener { onBackPressed() }
        }
        header.addView(back)
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(tv(title, 20f, Color.WHITE, bold = true))
        if (subtitle.isNotBlank()) {
            texts.addView(tv(subtitle, 13f, Design.GOLD))
        }
        header.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        return header
    }

    /** بطاقة دعوة لتسجيل الدخول في التبويبات التي تتطلبه. */
    private fun signInPrompt(message: String): View {
        val card = cardBox()
        card.addView(iconBadge(IconType.USER, Design.GREEN_SOFT, Design.GREEN, 64).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        })
        card.addView(spacer(10))
        card.addView(tv(message, 15f, Design.MUTED).apply { gravity = Gravity.CENTER })
        val button = btn("تسجيل الدخول كمندوب توصيل") {
            replaceRoot(Tab.ACCOUNT) { accountScreen() }
        }
        card.addView(button, fullWidth(button, topMarginDp = 14))
        return card
    }

    /** يحوّل الأرقام العربية المشرقية إلى لاتينية. */
    private fun normalizeDigits(text: String): String =
        text.map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0' + (ch - '٠'))
                in '۰'..'۹' -> ('0' + (ch - '۰'))
                else -> ch
            }
        }.joinToString("")

    private fun parseCoordinate(text: String): Double? =
        normalizeDigits(text).replace("،", ".").trim().toDoubleOrNull()

    // ---------- تحميل بياناتي من الخادم ----------

    /**
     * يقرأ ملفي والطلبات الجاهزة وتوصيلاتي بعد تسجيل الدخول.
     *
     * تحميل واحد فقط في كل مرة: نبضة التحديث التلقائي تُتخطى إن كان
     * تحميل جارٍ (والنبضة التالية بعد 3 ثوانٍ تعيد المحاولة)، أما
     * الطلب القسري اليدوي فيُدمج مع غيره في تحميل لاحق واحد بعد
     * انتهاء الجاري حتى لا يضيع تحديث أو تنقّل بعده. التحديث
     * التلقائي ([autoRefresh]) لا يعيد رسم الشاشة إلا إذا تغيرت
     * بصمة البيانات فعليًا، ولا يطلب إذن الموقع من نفسه، وهو
     * وحده ما يكشف أحداث التنبيه (طلب جاهز جديد أو تغير حالة
     * توصيلة) حتى لا ينبّه المندوب عن أفعاله هو؛ أما التحميلات
     * اليدوية فتحدّث لقطة المقارنة بصمت. أول تحميل لا ينبّه.
     */
    private fun loadAll(
        force: Boolean = false,
        autoRefresh: Boolean = false,
        afterLoad: (() -> Unit)? = null
    ) {
        if (!settings.isSignedIn) return
        if (dataLoadInFlight) {
            if (autoRefresh) return
            if (force) pendingDataLoadForce = true
            if (afterLoad != null) pendingLoadCallbacks.add(afterLoad)
            return
        }
        // نبضة التحديث الحي لا تزاحم تحميل تفاصيل طلب جارٍ؛
        // النبضة التالية بعد 3 ثوانٍ تعيد المحاولة.
        if (autoRefresh && singleOrderLoadInFlight) return
        if (dataLoadAttempted && !force) {
            afterLoad?.invoke()
            return
        }
        dataLoadAttempted = true
        dataLoadInFlight = true
        val loadUid = settings.uid
        // لقطة ما قبل التحميل لكشف الأحداث؛ لقطة مستخدم آخر
        // أو غيابها يعني أول تحميل، فلا تنبيه.
        val previousSnapshot =
            if (snapshotUid == loadUid) lastCourierSnapshot else null
        var fetchedFingerprint: String? = null
        var fetchedSnapshot: CourierSnapshot? = null
        runAsync({
            val client = FirebaseClient(settings)
            val courier = client.fetchMyCourier()
            val ready = client.fetchReadyOrders()
            val mine = client.fetchMyDeliveries()
            fetchedFingerprint = dataFingerprint(courier, ready, mine)
            fetchedSnapshot = CourierEventLogic.snapshot(ready, mine)
            // إن سجّل المستخدم خروجه أثناء التحميل لا نعيد بياناته للواجهة.
            if (settings.uid == loadUid) {
                myCourier = courier
                readyOrders = ready.toMutableList()
                myDeliveries = mine.toMutableList()
                local.saveOrders(myDeliveries)
            }
            local.saveSettings(settings)
            null
        }) { error ->
            dataLoadInFlight = false
            val sameUser = settings.isSignedIn && settings.uid == loadUid
            var alertEvents: List<CourierEvent> = emptyList()
            if (error == null && sameUser) {
                val changed = fetchedFingerprint != lastDataFingerprint
                lastDataFingerprint = fetchedFingerprint
                // كشف الأحداث من التحديث الحي وحده، وبصماتها
                // تمنع التكرار؛ اللقطة تتحدث في كل تحميل ناجح.
                val currentSnapshot = fetchedSnapshot
                if (currentSnapshot != null) {
                    if (autoRefresh) {
                        alertEvents = CourierEventLogic.detect(
                            previousSnapshot, currentSnapshot, loadUid,
                            notifiedEventFingerprints
                        )
                        notifiedEventFingerprints.addAll(
                            alertEvents.map { it.fingerprint }
                        )
                        alertEvents = alertEvents.filterNot {
                            isRecentSelfAction(it.orderKey)
                        }
                    }
                    lastCourierSnapshot = currentSnapshot
                    snapshotUid = loadUid
                }
                updateBalanceViews()
                // المشاركة الحية مستقلة تمامًا: إن كانت تعمل فبدءها
                // هنا لا يضاعفها (حارس liveSharing)، وإن انتهى آخر
                // توصيل نشط توقفت بدل أن تبقى نبضتها تدور بلا عمل.
                if (activeDeliveries().isEmpty()) {
                    stopLiveSharing()
                } else if (!autoRefresh || hasLocationPermission()) {
                    startLiveSharingIfNeeded()
                }
                // التحديث الحي يعيد رسم الجاهزة وتوصيلي وسجلي عند
                // تغير فعلي فقط؛ حسابي وملفي يحدّثان بطاقة الرصيد
                // في مكانها أعلاه دون مساس بمدخلاتهما، وتفاصيل
                // الطلب لها تحديثها الخاص كل 3 ثوانٍ.
                val shouldRefresh = if (autoRefresh) {
                    changed && screenKind in listOf(
                        "ready", "current", "history"
                    )
                } else {
                    screenKind in listOf(
                        "ready", "current", "history", "profile", "orderDetail"
                    )
                }
                if (shouldRefresh) refresh()
            }
            if (alertEvents.isNotEmpty()) showCourierAlerts(alertEvents)
            if (settings.uid == loadUid) afterLoad?.invoke()
            val followUp = pendingDataLoadForce
            val callbacks = pendingLoadCallbacks.toList()
            pendingDataLoadForce = false
            pendingLoadCallbacks.clear()
            if (followUp && settings.isSignedIn) {
                loadAll(force = true) { callbacks.forEach { it() } }
            } else {
                callbacks.forEach { it() }
            }
        }
    }

    /**
     * بصمة البيانات المعروضة في الجاهزة وتوصيلي وملفي. تُستبعد
     * حقول الموقع الحي وطوابع تحديثها عمدًا: مشاركة الموقع تكتبها
     * كل 10 ثوانٍ، ولو دخلت البصمة لأُعيد رسم الشاشة كل 3 ثوانٍ
     * أثناء كل توصيل نشط دون أي تغيير يهم المندوب.
     */
    private fun dataFingerprint(
        courier: Courier?,
        ready: List<Order>,
        mine: List<Order>
    ): String {
        val sb = StringBuilder()
        if (courier == null) {
            sb.append("no-courier")
        } else {
            listOf<Any>(
                courier.id, courier.ownerId, courier.name, courier.phone,
                courier.vehicle, courier.available, courier.createdAt
            ).forEach { sb.append(it).append('\u001F') }
        }
        sb.append('\u001E')
        ready.forEach { appendOrderFingerprint(sb, it) }
        sb.append('\u001E')
        mine.forEach { appendOrderFingerprint(sb, it) }
        return sb.toString()
    }

    private fun appendOrderFingerprint(sb: StringBuilder, order: Order) {
        listOf<Any>(
            order.serverId, order.id, order.type, order.title,
            order.subtotal, order.deliveryFee, order.total,
            order.address, order.phone, order.notes, order.createdAt,
            order.status, order.customerName, order.customerDistrict,
            order.customerLat, order.customerLng,
            order.providerId, order.providerName, order.providerType,
            order.providerDistrict, order.providerAddress,
            order.providerPhone, order.providerLat, order.providerLng,
            order.itemsText,
            order.acceptedAt, order.preparingAt, order.readyAt,
            order.pickedUpAt, order.onTheWayAt, order.deliveredAt,
            order.cancelledAt, order.cancelReason,
            order.courierId, order.courierName, order.courierPhone,
            order.courierArrivedAt,
            // طابعا صورتي الإثبات وطولاهما فقط، دون نص Base64
            // الكبير نفسه في بصمة تُحسب كل 3 ثوانٍ.
            order.pickupPhotoAt, order.pickupPhoto.length,
            order.deliveryPhotoAt, order.deliveryPhoto.length,
            // حقول البروتوكول المعروضة، وطول صورة الوصفة فقط
            order.serviceType, order.protocolStage,
            order.agreementType, order.agreementPrice,
            order.agreementStart, order.agreementEnd,
            order.pickupTime, order.returnTime,
            order.studentName, order.schoolName,
            order.prescriptionPhoto.length,
            order.confirmedPrice, order.substituteNote,
            order.availabilityNote, order.driverName
        ).forEach { sb.append(it).append('\u001F') }
        order.lines.forEach { line ->
            sb.append(line.name).append('\u001F')
                .append(line.quantity).append('\u001F')
                .append(line.unitPrice).append('\u001F')
        }
        sb.append('\u001E')
    }

    /**
     * تحديث تلقائي كل 3 ثوانٍ ما دامت الواجهة ظاهرة: يبدأ في
     * onResume ويتوقف في onPause/onDestroy. نبضة واحدة فقط مهما
     * تكرر onResume، وتحميل واحد لكل نبضة لا يتزامن مع تحميل
     * جارٍ ولا مع تحميل تفاصيل طلب، ولا إعادة رسم إلا عند تغير
     * بصمة البيانات فعليًا فلا وميض. الجاهزة وتوصيلي وسجلي
     * تُعاد رسمها عند التغير، وحسابي وملفي يحدّثان بطاقة
     * الرصيد في مكانها دون مقاطعة تحريرهما، وأحداث التنبيه
     * تُكشف على أي شاشة. شاشة تفاصيل الطلب لها تحديثها الخاص
     * كل 3 ثوانٍ فلا تزاحمها النبضة. مشاركة الموقع الحي كل
     * 10 ثوانٍ مستقلة تمامًا ولا تتضاعف بسبب هذه النبضة.
     */
    private fun startKeepAlive() {
        if (keepAliveRunnable != null) return
        val tick = object : Runnable {
            override fun run() {
                if (keepAliveRunnable !== this) return
                pollLiveData()
                if (keepAliveRunnable === this) {
                    mainHandler.postDelayed(this, KEEP_ALIVE_INTERVAL_MILLIS)
                }
            }
        }
        keepAliveRunnable = tick
        mainHandler.postDelayed(tick, KEEP_ALIVE_INTERVAL_MILLIS)
    }

    private fun stopKeepAlive() {
        keepAliveRunnable?.let { mainHandler.removeCallbacks(it) }
        keepAliveRunnable = null
    }

    private fun pollLiveData() {
        if (!settings.isSignedIn || memberDeleted ||
            MemberLogic.isFrozen(memberStatus)
        ) {
            return
        }
        // تفاصيل الطلب تحدّث طلبها وحده كل 3 ثوانٍ؛ نبضة
        // القوائم تتوقف أثناءها حتى لا يجري تحميلان معًا.
        if (screenKind == "orderDetail") return
        loadAll(force = true, autoRefresh = true)
    }

    // ---------- رصيدي المنجز ----------

    /**
     * بطاقة بارزة في أعلى حسابي وملفي: «رصيدي المنجز» مجموع
     * رسوم توصيل طلباتي المسلمة وعددها، ورصيد اليوم وعدده.
     * نصوصها محفوظة لتتحدث في مكانها مع التحديث الحي كل
     * 3 ثوانٍ دون إعادة رسم الشاشة أو ضياع مدخلاتها.
     */
    private fun balanceCard(): View {
        val earnings = CourierEarningsLogic.computeNow(
            myDeliveries, settings.uid
        )
        val card = cardBox(Design.GREEN_DEEP)
        card.addView(tv("رصيدي المنجز", 15f, Design.GOLD, bold = true))
        val total = tv(
            Pricing.formatSdg(earnings.totalFees), 30f, Color.WHITE,
            bold = true
        )
        balanceTotalText = total
        card.addView(total)
        val count = tv(
            "عدد التوصيلات المنجزة: ${earnings.deliveredCount}",
            14f, Design.GOLD_SOFT, bold = true
        )
        balanceCountText = count
        card.addView(count)
        val today = tv(
            "رصيد اليوم: ${Pricing.formatSdg(earnings.todayFees)}" +
                " • توصيلات اليوم: ${earnings.todayCount}",
            14f, Color.WHITE, bold = true
        )
        balanceTodayText = today
        card.addView(today)
        card.addView(
            tv(
                "مجموع رسوم توصيل طلباتك المسلمة، يتحدث تلقائيًا " +
                    "مع كل تحديث حي.",
                12f, Design.GOLD_SOFT
            )
        )
        return card
    }

    /** يحدّث نصوص بطاقة الرصيد الظاهرة في مكانها، بلا وميض. */
    private fun updateBalanceViews() {
        if (balanceTotalText == null && balanceCountText == null &&
            balanceTodayText == null
        ) {
            return
        }
        val earnings = CourierEarningsLogic.computeNow(
            myDeliveries, settings.uid
        )
        balanceTotalText?.text = Pricing.formatSdg(earnings.totalFees)
        balanceCountText?.text =
            "عدد التوصيلات المنجزة: ${earnings.deliveredCount}"
        balanceTodayText?.text =
            "رصيد اليوم: ${Pricing.formatSdg(earnings.todayFees)}" +
                " • توصيلات اليوم: ${earnings.todayCount}"
    }

    // ---------- إشعارات إلزامية بصوت عالٍ ----------

    /**
     * قناة إشعارات بأهمية عالية (أندرويد 8+) صوتها نغمة
     * التطبيق res/raw/notification_tone عبر مجرى المنبه
     * بأقصى مستوى يسمح به النظام، مع اهتزاز وأضواء. لا
     * مفتاح إيقاف في التطبيق: التنبيه لازم لاستقبال الطلبات.
     * إعدادات القناة تثبت عند أول إنشاء، لذا معرّفها مخصص.
     */
    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        if (manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID) != null) {
            return
        }
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "طلبات التوصيل العاجلة",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "طلب جاهز جديد وتغير حالة توصيلتك، بصوت عالٍ"
            val soundUri = Uri.parse(
                "android.resource://$packageName/${R.raw.notification_tone}"
            )
            setSound(
                soundUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 400L, 200L, 400L)
            enableLights(true)
            lightColor = Design.GOLD
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    /** هل إشعارات التطبيق مفعلة فعلًا على هذا الجهاز؟ */
    private fun notificationsEnabled(): Boolean {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                manager.getNotificationChannel(NOTIFICATION_CHANNEL_ID)
            if (channel != null &&
                channel.importance == NotificationManager.IMPORTANCE_NONE
            ) {
                return false
            }
        }
        return true
    }

    /**
     * عند أول دخول بحساب مندوب: شرح واضح أن الإشعارات لازمة
     * لاستقبال الطلبات، ثم طلب إذن POST_NOTIFICATIONS
     * (أندرويد 13+). لا يتكرر الحوار بعد أول طلب؛ إن رفض
     * بقي التنبيه الثابت في الشاشات حتى يفعّلها.
     */
    private fun maybeRequestNotificationPermission() {
        if (!activityResumed || !settings.isSignedIn) return
        if (memberDeleted || MemberLogic.isFrozen(memberStatus)) return
        if (notificationsEnabled()) return
        if (Build.VERSION.SDK_INT < 33) return
        if (local.wasNotificationPermissionAsked()) return
        if (notificationPermissionDialog?.isShowing == true) return
        notificationPermissionDialog = AlertDialog.Builder(this)
            .setTitle("فعّل الإشعارات لاستقبال الطلبات")
            .setMessage(
                "إشعارات التطبيق إلزامية للمندوب: بها يصلك تنبيه " +
                    "بصوت عالٍ فور جهوز طلب جديد أو تغير حالة " +
                    "توصيلتك، حتى لا يسبقك مندوب آخر إلى الطلب. " +
                    "بدونها قد تفوتك طلبات ورسوم توصيلها."
            )
            .setCancelable(false)
            .setPositiveButton("تفعيل الإشعارات الآن") { _, _ ->
                local.markNotificationPermissionAsked()
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_REQUEST_CODE
                )
            }
            .show()
    }

    /**
     * تنبيه ثابت أعلى الشاشة إن كانت الإشعارات مرفوضة أو
     * معطلة، بزر يفعّلها: طلب الإذن إن أمكن، وإلا إعدادات
     * إشعارات التطبيق في النظام. null إن كانت مفعلة.
     */
    private fun notificationWarningBanner(): View? {
        if (!settings.isSignedIn || notificationsEnabled()) {
            notificationWarningView = null
            return null
        }
        val banner = cardBox(Design.RED_SOFT)
        banner.addView(
            tv(
                "الإشعارات معطلة! لن يصلك تنبيه بصوت عالٍ عند " +
                    "جهوز طلب جديد أو تغير حالة توصيلتك، وقد " +
                    "تفوتك طلبات. فعّلها الآن، فهي لازمة " +
                    "لاستقبال الطلبات.",
                14f, Design.RED, bold = true
            )
        )
        val enableButton = btn("تفعيل الإشعارات الآن") {
            enableNotifications()
        }
        banner.addView(enableButton, fullWidth(enableButton, topMarginDp = 10))
        notificationWarningView = banner
        return banner
    }

    /** يطلب إذن الإشعارات إن أمكن، وإلا يفتح إعداداتها في النظام. */
    private fun enableNotifications() {
        val canRequest = Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            (!local.wasNotificationPermissionAsked() ||
                shouldShowRequestPermissionRationale(
                    Manifest.permission.POST_NOTIFICATIONS
                ))
        if (canRequest) {
            local.markNotificationPermissionAsked()
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_REQUEST_CODE
            )
            return
        }
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            }
            startActivity(intent)
        } catch (e: Exception) {
            toast("فعّل إشعارات التطبيق من إعدادات الهاتف، فهي لازمة لاستقبال الطلبات.")
        }
    }

    /**
     * ينبّه عن أحداث التحديث الحي إلزاميًا وبلا مفتاح إيقاف:
     * إشعار على ستار الهاتف لكل حدث، ونغمة عالية داخل
     * التطبيق مع اهتزاز، وحوار منبثق داخل التطبيق. إن لم
     * تكن الواجهة ظاهرة انتظر الحوار عودتها، وبقي إشعار
     * الستار ونغمته.
     */
    private fun showCourierAlerts(events: List<CourierEvent>) {
        if (events.isEmpty()) return
        ensureNotificationChannel()
        events.forEach { postSystemNotification(it) }
        playNotificationTone()
        vibrateForAlert()
        pendingAlertBatches.add(events)
        showPendingAlerts()
    }

    /** يعرض دفعات الحوار المنبثق تباعًا ما دامت الواجهة ظاهرة. */
    private fun showPendingAlerts() {
        if (!activityResumed || isFinishing) return
        if (alertDialog?.isShowing == true) return
        if (pendingAlertBatches.isEmpty()) return
        val events = pendingAlertBatches.removeAt(0)
        val first = events.first()
        val message = events.joinToString("\n\n") { it.body }
        val targetTab = if (first.kind == CourierEventKind.NEW_READY) {
            Tab.READY
        } else {
            Tab.CURRENT
        }
        alertDialog = AlertDialog.Builder(this)
            .setTitle(
                if (events.size == 1) first.title
                else "تنبيهات توصيل جديدة (${events.size})"
            )
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton(
                if (targetTab == Tab.READY) "عرض الطلبات الجاهزة"
                else "عرض توصيلي"
            ) { _, _ ->
                alertDialog = null
                // التنبيه يفتح قسم خدمته وحده لا قسمًا آخر.
                selectedSection = first.section
                when (targetTab) {
                    Tab.READY -> replaceRoot(Tab.READY) { readyScreen() }
                    else -> replaceRoot(Tab.CURRENT) { currentScreen() }
                }
                showPendingAlerts()
            }
            .setNegativeButton("حسنًا") { _, _ ->
                alertDialog = null
                showPendingAlerts()
            }
            .show()
    }

    /** إشعار ستار الهاتف: أهمية عالية، نغمة التطبيق، أيقونته، والضغط يفتحه. */
    private fun postSystemNotification(event: CourierEvent) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE)
            as? NotificationManager ?: return
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            event.fingerprint.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = Uri.parse(
            "android.resource://$packageName/${R.raw.notification_tone}"
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, NOTIFICATION_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setPriority(Notification.PRIORITY_HIGH)
                .setSound(
                    soundUri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .build()
                )
                .setVibrate(longArrayOf(0L, 400L, 200L, 400L))
                .setLights(Design.GOLD, 500, 500)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_launcher)
            .setLargeIcon(appIconBitmap())
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setStyle(Notification.BigTextStyle().bigText(event.body))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_ALARM)
            .build()
        try {
            manager.notify(
                event.fingerprint.hashCode() and 0x7fffffff,
                notification
            )
        } catch (e: Exception) {
            // بلا إذن إشعارات يبقى الحوار المنبثق والنغمة داخل التطبيق.
        }
    }

    /** أيقونة التطبيق مرسومة صورة كبيرة للإشعار. */
    private fun appIconBitmap(): Bitmap? = try {
        val drawable = getDrawable(R.drawable.ic_launcher)
        if (drawable == null) {
            null
        } else {
            val size = dp(72).coerceAtLeast(72)
            val bitmap = Bitmap.createBitmap(
                size, size, Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            bitmap
        }
    } catch (e: Exception) {
        null
    }

    /** يشغّل نغمة التنبيه داخل التطبيق بأعلى مستوى على مجرى المنبه. */
    private fun playNotificationTone() {
        try {
            stopNotificationTone()
            val player = MediaPlayer()
            tonePlayer = player
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            val soundUri = Uri.parse(
                "android.resource://$packageName/${R.raw.notification_tone}"
            )
            player.setDataSource(this, soundUri)
            player.setVolume(1f, 1f)
            player.setOnCompletionListener {
                if (tonePlayer === it) tonePlayer = null
                it.release()
            }
            player.setOnErrorListener { mp, _, _ ->
                if (tonePlayer === mp) tonePlayer = null
                mp.release()
                true
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            stopNotificationTone()
        }
    }

    private fun stopNotificationTone() {
        val player = tonePlayer ?: return
        tonePlayer = null
        try {
            if (player.isPlaying) player.stop()
        } catch (e: Exception) {
            // المشغّل انتهى؛ نحرره فقط.
        }
        try {
            player.release()
        } catch (e: Exception) {
            // لا شيء يلزم.
        }
    }

    private fun vibrateForAlert() {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE)
                as? Vibrator ?: return
            if (!vibrator.hasVibrator()) return
            val pattern = longArrayOf(0L, 400L, 200L, 400L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(pattern, -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, -1)
            }
        } catch (e: Exception) {
            // الاهتزاز مساعد؛ النغمة والحوار والإشعار قائمة بدونه.
        }
    }

    /** توصيلاتي النشطة الآن، الأحدث أولًا. */
    private fun activeDeliveries(): List<Order> =
        myDeliveries.filter { CourierLogic.isActive(it) }

    private fun findOrder(serverId: String): Order? =
        myDeliveries.firstOrNull { it.serverId == serverId }
            ?: readyOrders.firstOrNull { it.serverId == serverId }

    // ---------- الموقع: التقاط واحد ومشاركة حية ----------

    private fun hasLocationPermission(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestDeviceLocation(fill: (GeoPoint?) -> Unit) {
        if (hasLocationPermission()) {
            fillDeviceLocation(fill)
        } else {
            pendingLocationFill = fill
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQUEST_CODE
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_REQUEST_CODE) {
            val granted = grantResults.any {
                it == PackageManager.PERMISSION_GRANTED
            }
            if (granted) {
                toast("تم تفعيل الإشعارات، سيصلك تنبيه بصوت عالٍ عند كل طلب جاهز جديد.")
                notificationWarningView?.visibility = View.GONE
            } else {
                toast(
                    "رفضت الإشعارات! هي لازمة لاستقبال الطلبات، " +
                        "وسيبقى التنبيه ثابتًا في الشاشات حتى تفعّلها."
                )
            }
            // إعادة رسم الشاشات الخفيفة لتظهر/تختفي لافتة التنبيه؛
            // حسابي وملفي لا يُعاد رسمهما حتى لا تضيع مدخلاتهما.
            if (screenKind in listOf("ready", "current", "history")) {
                refresh()
            }
            return
        }
        if (requestCode != LOCATION_REQUEST_CODE) return
        val fill = pendingLocationFill
        pendingLocationFill = null
        val granted = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        if (granted) {
            if (fill != null) fillDeviceLocation(fill)
            startLiveSharingIfNeeded()
        } else {
            toast("بدون إذن الموقع لا يراك العميل على الخريطة، ويمكنك كتابة إحداثياتك يدويًا في ملفك.")
            fill?.invoke(null)
        }
    }

    /** آخر موقع معروف من أي مزود، الأحدث زمنًا. */
    private fun lastKnownLocation(): Location? {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        var best: Location? = null
        for (name in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )) {
            val last = try {
                manager.getLastKnownLocation(name)
            } catch (e: Exception) {
                null
            }
            val currentBest = best
            if (last != null && (currentBest == null || last.time > currentBest.time)) {
                best = last
            }
        }
        return best
    }

    private fun fillDeviceLocation(fill: (GeoPoint?) -> Unit) {
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            fill(null)
            return
        }
        try {
            val best = lastKnownLocation()
            val fresh = best?.takeIf {
                System.currentTimeMillis() - it.time < 10 * 60_000L
            }
            if (fresh != null) {
                val point = GeoPoint(fresh.latitude, fresh.longitude)
                lastKnownPoint = point
                fill(point)
                return
            }
            toast("جارٍ التقاط موقعك…")
            var answered = false
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (answered) return
                    answered = true
                    stopOneShotLocation()
                    val point = GeoPoint(location.latitude, location.longitude)
                    lastKnownPoint = point
                    fill(point)
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }
            oneShotListener = listener
            var requested = false
            for (name in listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )) {
                try {
                    if (manager.isProviderEnabled(name)) {
                        manager.requestLocationUpdates(name, 0L, 0f, listener, Looper.getMainLooper())
                        requested = true
                    }
                } catch (e: Exception) {
                    // مزود غير متاح؛ نجرب غيره.
                }
            }
            if (!requested) {
                oneShotListener = null
                fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                return
            }
            val timeout = Runnable {
                if (!answered) {
                    answered = true
                    stopOneShotLocation()
                    fill(best?.let { GeoPoint(it.latitude, it.longitude) })
                }
            }
            oneShotTimeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 8_000L)
        } catch (e: SecurityException) {
            fill(null)
        } catch (e: Exception) {
            fill(null)
        }
    }

    private fun stopOneShotLocation() {
        oneShotTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        oneShotTimeoutRunnable = null
        val listener = oneShotListener ?: return
        oneShotListener = null
        try {
            val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            manager?.removeUpdates(listener)
        } catch (e: Exception) {
            // لا شيء يلزم عند التعذر.
        }
    }

    /**
     * مشاركة موقعي الحي كل 10 ثوانٍ أثناء توصيل نشط مسند إليّ:
     * يحدّث موقعي في الطلب وفي ملفي فيراه العميل على الخريطة.
     * تتوقف عند التسليم أو تسجيل الخروج أو إغلاق الشاشة، وتعود
     * عند فتح التطبيق ما دام التوصيل نشطًا.
     */
    private fun startLiveSharingIfNeeded() {
        if (liveSharing) return
        if (!settings.isSignedIn || memberDeleted ||
            MemberLogic.isFrozen(memberStatus)
        ) {
            return
        }
        if (activeDeliveries().isEmpty()) return
        if (!hasLocationPermission()) {
            requestDeviceLocation { }
            return
        }
        val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return
        liveSharing = true
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val point = GeoPoint(location.latitude, location.longitude)
                if (point.isValid) {
                    lastKnownPoint = point
                    sendLiveLocation(point)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        liveListener = listener
        try {
            for (name in listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER
            )) {
                try {
                    if (manager.isProviderEnabled(name)) {
                        manager.requestLocationUpdates(
                            name, LIVE_INTERVAL_MILLIS, 5f, listener,
                            Looper.getMainLooper()
                        )
                    }
                } catch (e: Exception) {
                    // مزود غير متاح؛ غيره يكفي.
                }
            }
        } catch (e: SecurityException) {
            liveSharing = false
            liveListener = null
            return
        }
        // نبضة دورية ترسل آخر موقع معروف حتى لو لم يتحرك الجهاز.
        val tick = object : Runnable {
            override fun run() {
                if (!liveSharing) return
                val point = lastKnownLocation()?.let {
                    GeoPoint(it.latitude, it.longitude)
                } ?: lastKnownPoint
                if (point != null && point.isValid) {
                    lastKnownPoint = point
                    sendLiveLocation(point)
                }
                mainHandler.postDelayed(this, LIVE_INTERVAL_MILLIS)
            }
        }
        liveRunnable = tick
        mainHandler.postDelayed(tick, LIVE_INTERVAL_MILLIS)
        lastKnownLocation()?.let {
            val point = GeoPoint(it.latitude, it.longitude)
            if (point.isValid) {
                lastKnownPoint = point
                sendLiveLocation(point, force = true)
            }
        }
    }

    private fun stopLiveSharing() {
        liveSharing = false
        liveRunnable?.let { mainHandler.removeCallbacks(it) }
        liveRunnable = null
        val listener = liveListener
        liveListener = null
        if (listener != null) {
            try {
                val manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                manager?.removeUpdates(listener)
            } catch (e: Exception) {
                // لا شيء يلزم عند التعذر.
            }
        }
    }

    /** يرسل موقعي الحي إلى توصيلاتي النشطة وملفي، مرة كل 10 ثوانٍ على الأكثر. */
    private fun sendLiveLocation(point: GeoPoint, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastLiveSentAt < LIVE_INTERVAL_MILLIS - 1_000L) return
        val active = activeDeliveries()
        if (active.isEmpty() || !settings.isSignedIn) {
            stopLiveSharing()
            return
        }
        lastLiveSentAt = now
        runAsync({
            val client = FirebaseClient(settings)
            active.forEach { order ->
                client.updateDeliveryStage(
                    order.serverId, null, order.status, point,
                    order = order
                )
                order.courierLat = point.lat
                order.courierLng = point.lng
                order.courierUpdatedAt = now
            }
            if (myCourier != null) {
                client.updateMyCourierLocation(point)
                myCourier = myCourier?.copy(
                    lat = point.lat, lng = point.lng, updatedAt = now
                )
            }
            local.saveSettings(settings)
            null
        }) { /* تعذر الإرسال مرة لا يوقف المشاركة؛ النبضة التالية تحاول */ }
    }

    /** يفتح الاتجاهات إلى نقطة في تطبيق خرائط خارجي إن وجد. */
    private fun openDirections(point: GeoPoint, label: String) {
        if (!point.isValid) {
            toast("موقع $label غير معروف على الخريطة، اعتمد على العنوان المكتوب.")
            return
        }
        val uri = Uri.parse(
            "geo:${point.lat},${point.lng}?q=${point.lat},${point.lng}" +
                "(${Uri.encode(label)})"
        )
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            toast("لا يوجد تطبيق خرائط على هذا الجهاز لفتح الاتجاهات.")
        }
    }

    private companion object {
        const val LOCATION_REQUEST_CODE = 42
        const val PROOF_PHOTO_REQUEST_CODE = 43
        const val NOTIFICATION_REQUEST_CODE = 44
        const val NOTIFICATION_CHANNEL_ID = "courier_alerts_v1"
        const val STATE_PROOF_SERVER_ID = "proofServerId"
        const val STATE_PROOF_ACTION = "proofAction"
        const val STATE_PROOF_STATUS = "proofStatus"
        const val STATE_PROOF_FILE = "proofFile"
        const val TRACKING_REFRESH_MILLIS = 3_000L
        const val KEEP_ALIVE_INTERVAL_MILLIS = 3_000L
        const val LIVE_INTERVAL_MILLIS = 10_000L
    }


    // ---------- أقسام الخدمة المنفصلة وبروتوكول كل قسم ----------

    /**
     * شرائح أقسام الخدمة بعدّاد كل قسم: مطاعم، بقالة،
     * صيدلية، ترحيل مدارس (و«أخرى» إن وُجدت طلباتها حتى
     * لا تختفي). اختيار قسم يعرض طلباته ومراحله فقط.
     */
    private fun sectionChips(orders: List<Order>): View {
        val sections = CourierServiceSection.mainSections +
            if (orders.any {
                    ServiceProtocolLogic.sectionOf(it) ==
                        CourierServiceSection.OTHER
                } ||
                selectedSection == CourierServiceSection.OTHER
            ) {
                listOf(CourierServiceSection.OTHER)
            } else {
                emptyList()
            }
        val labels = sections.map { section ->
            val count = ServiceProtocolLogic.inSection(orders, section).size
            "${section.shortLabel} ($count)"
        }
        val initial = sections.indexOf(selectedSection)
            .takeIf { it >= 0 } ?: 0
        return chipGroup(labels, initial) { index ->
            selectedSection = sections[index]
            refresh()
        }
    }

    /** شريحة مرحلة بروتوكول الطلب في قسمه. */
    private fun protocolStageChip(order: Order): TextView {
        val stage = ServiceProtocolLogic.effectiveStage(order)
        val (bg, fg) = when (stage) {
            "trip_ready", "ready" -> Design.GOLD_SOFT to Design.GOLD_DEEP
            "trip_picked_up", "picked_up", "on_the_way", "returning" ->
                Design.VIOLET_SOFT to Design.VIOLET
            "completed", "delivered", "trip_delivered" ->
                Design.GREEN_SOFT to Design.GREEN
            "cancelled" -> Design.RED_SOFT to Design.RED
            else -> Design.SKY_SOFT to Design.SKY
        }
        return tv(
            ServiceProtocolLogic.stageLabel(stage), 12f, fg, bold = true
        ).apply {
            background = Design.pill(this@MainActivity, bg)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            gravity = Gravity.CENTER
        }
    }

    /**
     * سطور ملاحظات البروتوكول التي تهم المندوب في قسمه:
     * السعر المؤكد وملاحظة البديل وملاحظة التوفر وصورة
     * الوصفة في الصيدلية والبقالة والمطاعم.
     */
    private fun protocolNoteLines(order: Order): List<String> {
        val lines = mutableListOf<String>()
        if (order.confirmedPrice > 0L) {
            lines.add(
                "السعر المؤكد: ${Pricing.formatSdg(order.confirmedPrice)}"
            )
        }
        if (order.substituteNote.isNotBlank()) {
            lines.add("البديل: ${order.substituteNote}")
        }
        if (order.availabilityNote.isNotBlank()) {
            lines.add("التوفر: ${order.availabilityNote}")
        }
        if (order.hasPrescriptionPhoto) {
            lines.add("مرفقة صورة وصفة طبية، راجعها في تفاصيل الطلب.")
        }
        return lines
    }

    /** سطور رحلة مدرسة: الطالب والمدرسة والوقتان والعنوان والاتفاق. */
    private fun schoolTripLines(order: Order): List<String> {
        val lines = mutableListOf<String>()
        lines.add(
            "الطالب: ${order.studentName.ifBlank { "طالب" }}" +
                if (order.schoolName.isNotBlank()) {
                    " — المدرسة: ${order.schoolName}"
                } else {
                    ""
                }
        )
        val times = mutableListOf<String>()
        if (order.pickupTime.isNotBlank()) {
            times.add("الذهاب ${order.pickupTime}")
        }
        if (order.returnTime.isNotBlank()) {
            times.add("العودة ${order.returnTime}")
        }
        if (times.isNotEmpty()) lines.add("الوقت: " + times.joinToString(" • "))
        val address = listOf(order.customerDistrict, order.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (address.isNotBlank()) lines.add("العنوان: $address")
        if (order.agreementType.isNotBlank() || order.agreementPrice > 0L) {
            var agreement = "الاتفاق: " +
                ServiceProtocolLogic.agreementTypeLabel(order.agreementType)
            if (order.agreementPrice > 0L) {
                agreement += " — ${Pricing.formatSdg(order.agreementPrice)}"
            }
            if (order.agreementStart > 0L && order.agreementEnd > 0L) {
                agreement += " (${formatDate(order.agreementStart)}" +
                    " إلى ${formatDate(order.agreementEnd)})"
            }
            lines.add(agreement)
        }
        if (order.driverName.isNotBlank()) {
            lines.add("السائق: ${order.driverName}")
        }
        return lines
    }

    // ---------- الطلبات الجاهزة للاستلام ----------

    private fun readyScreen(): View {
        screenKind = "ready"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        // قسم واحد فقط: رحلات مدارس اليوم trip_ready في قسم
        // المدارس، والجاهزة ready في أقسامها، بلا خلط.
        val sectionReady = readyOrders.filter { order ->
            ServiceProtocolLogic.sectionOf(order) == selectedSection &&
                CourierLogic.isReadyUnassigned(order)
        }
        val isSchoolSection =
            selectedSection == CourierServiceSection.SCHOOL_TRANSPORT
        page.addView(
            tabHeader(
                if (isSchoolSection) {
                    "رحلات اليوم — ترحيل مدارس"
                } else {
                    "طلبات ${selectedSection.label} الجاهزة"
                },
                when {
                    !settings.isSignedIn ->
                        "سجّل الدخول كمندوب توصيل لترى الطلبات الجاهزة"
                    myCourier == null ->
                        "أكمل ملفك كمندوب أولًا حتى تستطيع قبول الطلبات"
                    sectionReady.isNotEmpty() && isSchoolSection ->
                        "في ${sectionReady.size} رحلة جاهزة اليوم بانتظار سائق"
                    sectionReady.isNotEmpty() ->
                        "في ${sectionReady.size} طلب ${selectedSection.label} " +
                            "جاهز بانتظار مندوب"
                    isSchoolSection ->
                        "رحلات المدارس الجاهزة اليوم تظهر هنا أول ما تجهز"
                    else ->
                        "طلبات ${selectedSection.label} الجاهزة تظهر هنا " +
                            "أول ما تجهز"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt(
                "ادخل بحساب مندوب التوصيل لترى الطلبات الجاهزة عند المطاعم والبقالات وتقبلها وتوصلها للعملاء."
            )
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
        } else {
            notificationWarningBanner()?.let { banner ->
                body.addView(banner, fullWidth(banner, topMarginDp = 4))
            }
            val refreshButton = btn("تحديث الطلبات الجاهزة", Design.BtnStyle.SOFT) {
                loadAll(force = true)
                toast("جارٍ تحديث الطلبات الجاهزة…")
            }
            body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 4))
            val chips = sectionChips(readyOrders)
            body.addView(chips, fullWidth(chips, topMarginDp = 10))
            if (myCourier == null) {
                val setupCard = cardBox(Design.GOLD_SOFT)
                setupCard.addView(
                    tv(
                        "قبل قبول أي طلب أكمل ملفك: اسمك وهاتفك ونوع مركبتك " +
                            "وموقعك، حتى يعرفك العميل والمقدم.",
                        14f, Design.GOLD_DEEP, bold = true
                    )
                )
                val setupButton = btn("إكمال ملفي كمندوب") {
                    replaceRoot(Tab.PROFILE) { profileScreen() }
                }
                setupCard.addView(setupButton, fullWidth(setupButton, topMarginDp = 12))
                body.addView(setupCard, fullWidth(setupCard, topMarginDp = 10))
            }
            val active = activeDeliveries()
            if (active.isNotEmpty()) {
                val activeCard = cardBox(Design.VIOLET_SOFT)
                activeCard.addView(
                    tv(
                        "عندك توصيل نشط الآن: ${active.first().providerName} " +
                            "إلى ${active.first().customerName.ifBlank { "العميل" }}",
                        14f, Design.VIOLET, bold = true
                    )
                )
                val goButton = btn("فتح توصيلي الحالي", Design.BtnStyle.ACCENT) {
                    replaceRoot(Tab.CURRENT) { currentScreen() }
                }
                activeCard.addView(goButton, fullWidth(goButton, topMarginDp = 12))
                body.addView(activeCard, fullWidth(activeCard, topMarginDp = 10))
            }
            if (sectionReady.isEmpty()) {
                body.addView(spacer(28))
                body.addView(iconBadge(IconType.BOX, Design.SAND, Design.GOLD_DEEP, 84).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                })
                body.addView(spacer(12))
                body.addView(
                    tv(
                        if (isSchoolSection) {
                            "ما في رحلات مدارس جاهزة اليوم الآن. أول ما تجهز " +
                                "رحلة تظهر هنا بالطالب والمدرسة ووقتي الذهاب والعودة."
                        } else {
                            "ما في طلبات ${selectedSection.label} جاهزة الآن. " +
                                "أول ما يجهز طلب يظهر هنا برسوم توصيله ومسافته."
                        },
                        15f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
            } else {
                if (isSchoolSection) {
                    body.addView(sectionTitle("رحلات اليوم"))
                }
                sectionReady.forEach { order ->
                    val card = orderCard(order, ready = true)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    /** بطاقة طلب في الجاهزة أو توصيلي أو السجل. */
    private fun orderCard(order: Order, ready: Boolean = false): View {
        val isSchool = ServiceProtocolLogic.isSchool(order)
        val card = cardBox()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            iconBadge(
                if (ready) IconType.BOX else IconType.TRUCK,
                if (ready) Design.GOLD_SOFT else Design.VIOLET_SOFT,
                if (ready) Design.GOLD_DEEP else Design.VIOLET,
                52
            )
        )
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(
            tv(
                if (isSchool) {
                    "الطالب: ${order.studentName.ifBlank { "طالب" }}"
                } else {
                    order.providerName.ifBlank { "مقدم خدمة" } +
                        if (order.providerDistrict.isNotBlank()) {
                            " — ${order.providerDistrict}"
                        } else {
                            ""
                        }
                },
                16f, Design.INK, bold = true
            )
        )
        texts.addView(
            tv(
                if (isSchool) {
                    "المدرسة: " +
                        order.schoolName.ifBlank {
                            order.providerName.ifBlank { "مدرسة" }
                        }
                } else {
                    "إلى: ${order.customerName.ifBlank { "عميل" }}" +
                        if (order.customerDistrict.isNotBlank()) {
                            " — ${order.customerDistrict}"
                        } else {
                            ""
                        }
                },
                13f, Design.MUTED
            )
        )
        // بيانات قسم الطلب وحده: رحلة المدرسة بوقتيها وعنوانها
        // واتفاقها، وغيرها بملاحظات بروتوكوله (بديل/سعر مؤكد).
        val sectionLines = if (isSchool) {
            schoolTripLines(order).drop(1)
        } else {
            protocolNoteLines(order)
        }
        sectionLines.forEach { line ->
            texts.addView(tv(line, 13f, Design.GOLD_DEEP, bold = true))
        }
        val distanceText = routeDistanceText(order)
        if (distanceText.isNotBlank()) {
            texts.addView(tv(distanceText, 12f, Design.SKY, bold = true))
        }
        if (!isSchool || order.deliveryFee > 0L || order.total > 0L) {
            texts.addView(
                tv(
                    "رسوم التوصيل: ${Pricing.formatSdg(order.deliveryFee)}" +
                        " • الإجمالي: ${Pricing.formatSdg(order.total)}",
                    14f, Design.GREEN, bold = true
                )
            )
        }
        texts.addView(tv(formatDate(order.createdAt), 12f, Design.MUTED))
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(protocolStageChip(order))
        card.addView(row)
        if (ready) {
            val acceptButton = btn(
                if (isSchool) "قبول هذه الرحلة" else "قبول هذا الطلب"
            ) { acceptOrder(order) }
            card.addView(acceptButton, fullWidth(acceptButton, topMarginDp = 12))
        } else {
            val next = CourierLogic.nextAction(order, settings.uid)
            if (next != null) {
                val actionButton = btn(actionButtonLabel(next)) {
                    advanceDelivery(order, next)
                }
                card.addView(actionButton, fullWidth(actionButton, topMarginDp = 12))
            }
        }
        Design.pressable(card)
        val serverId = order.serverId
        card.setOnClickListener { go { orderDetailScreen(serverId) } }
        return card
    }

    /** نص مسافة تقريبية: من موقعي للمقدم، ومن المقدم للعميل. */
    private fun routeDistanceText(order: Order): String {
        val parts = mutableListOf<String>()
        val mine = lastKnownPoint ?: myCourier?.location
        if (mine != null && mine.isValid && order.hasProviderLocation) {
            val km = GeoMath.distanceKm(
                mine, GeoPoint(order.providerLat, order.providerLng)
            )
            if (km > 0.0) parts.add("المقدم ${GeoMath.formatDistance(km)} منك")
        }
        if (order.hasProviderLocation && order.hasCustomerLocation) {
            val km = GeoMath.distanceKm(
                GeoPoint(order.providerLat, order.providerLng),
                GeoPoint(order.customerLat, order.customerLng)
            )
            if (km > 0.0) {
                parts.add("المسار للعميل ${GeoMath.formatDistance(km)}")
            }
        }
        return parts.joinToString(" • ")
    }

    /** يقبل طلبًا جاهزًا ويسنده إليّ، ثم يفتح توصيلي الحالي. */
    private fun acceptOrder(order: Order) {
        if (!canActOrWarn()) return
        val courier = myCourier
        if (courier == null || courier.name.isBlank() || courier.phone.isBlank()) {
            toast("أكمل ملفك كمندوب أولًا: الاسم والهاتف ونوع المركبة.")
            replaceRoot(Tab.PROFILE) { profileScreen() }
            return
        }
        if (!courier.available) {
            toast("أنت غير متاح الآن في ملفك، فعّل إتاحتي أولًا لقبول الطلبات.")
            replaceRoot(Tab.PROFILE) { profileScreen() }
            return
        }
        val isSchool = ServiceProtocolLogic.isSchool(order)
        confirm(
            if (isSchool) "قبول الرحلة" else "قبول الطلب",
            if (isSchool) {
                "ستكون سائق رحلة الطالب " +
                    "${order.studentName.ifBlank { "الطالب" }} إلى " +
                    "${order.schoolName.ifBlank { "المدرسة" }}" +
                    (if (order.pickupTime.isNotBlank()) {
                        "، الذهاب ${order.pickupTime}"
                    } else {
                        ""
                    }) +
                    (if (order.returnTime.isNotBlank()) {
                        " والعودة ${order.returnTime}"
                    } else {
                        ""
                    }) + ". متأكد؟"
            } else {
                "ستستلم طلب ${order.providerName} وتوصله إلى " +
                    "${order.customerName.ifBlank { "العميل" }} " +
                    "برسوم توصيل ${Pricing.formatSdg(order.deliveryFee)}. متأكد؟"
            }
        ) {
            toast(if (isSchool) "جارٍ قبول الرحلة…" else "جارٍ قبول الطلب…")
            markSelfAction(order.serverId)
            requestDeviceLocation { point ->
                runAsync({
                    FirebaseClient(settings).acceptOrder(
                        order.serverId, courier, point ?: lastKnownPoint,
                        order
                    )
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        toast(
                            if (isSchool) {
                                "قبلت الرحلة، توجه لاستلام الطالب في وقته."
                            } else {
                                "قبلت الطلب، توجه للمقدم لاستلامه."
                            }
                        )
                        selectedSection =
                            ServiceProtocolLogic.sectionOf(order)
                        loadAll(force = true) {
                            replaceRoot(Tab.CURRENT) { currentScreen() }
                        }
                    } else {
                        toast(error)
                        loadAll(force = true)
                    }
                }
            }
        }
    }

    /** نص زر المرحلة؛ مرحلتا الصورة تسمّيان التصوير صراحة. */
    private fun actionButtonLabel(action: CourierAction): String = when (action) {
        CourierAction.PICKED_UP -> "تصوير الطلب وإثبات الاستلام"
        CourierAction.DELIVERED -> "تصوير الطلب وإثبات التسليم"
        CourierAction.TRIP_PICKED_UP -> "تصوير وإثبات استلام الطالب"
        CourierAction.TRIP_DELIVERED -> "تصوير وإثبات وصول الطالب للمدرسة"
        CourierAction.TRIP_COMPLETED -> "تصوير وإثبات إتمام الرحلة"
        CourierAction.ARRIVED, CourierAction.ON_THE_WAY,
        CourierAction.RETURNING -> action.label
    }

    /**
     * ينقل توصيلي إلى مرحلته التالية على الخادم. الاستلام
     * والتسليم لا يبدآن إلا بتصوير الطلب بالكاميرا: صوّر،
     * عاين، أكّد، فتُرفع الصورة مع تحديث المرحلة نفسه.
     * إلغاء التصوير أو المعاينة يبقي المرحلة كما هي.
     */
    private fun advanceDelivery(order: Order, action: CourierAction) {
        if (!canActOrWarn()) return
        if (ProofPhotoLogic.requiresProofPhoto(action)) {
            captureProofPhoto(order.serverId, action, order.status)
        } else {
            doAdvanceDelivery(order.serverId, action, order.status, null)
        }
    }

    /** يفتح تطبيق الكاميرا لتصوير الطلب في ملف مؤقت عندنا. */
    private fun captureProofPhoto(
        serverId: String,
        action: CourierAction,
        status: OrderStatus
    ) {
        val fileName = "proof_${action.name.lowercase()}_" +
            "${System.currentTimeMillis()}.jpg"
        val photoUri = ProofPhotoProvider.uriFor(fileName)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
            addFlags(
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        // غياب أي تطبيق كاميرا: رسالة واضحة والمرحلة باقية.
        if (intent.resolveActivity(packageManager) == null) {
            toast(
                "لا يوجد تطبيق كاميرا على هذا الجهاز، وتصوير الطلب " +
                    "شرط لإتمام هذه المرحلة. ثبّت تطبيق كاميرا أو " +
                    "فعّله ثم حاول مجددًا."
            )
            return
        }
        // منحة صريحة لكل تطبيق كاميرا مرشح، للأجهزة القديمة
        // التي لا تكتفي بأعلام الـIntent.
        try {
            packageManager.queryIntentActivities(intent, 0).forEach { info ->
                grantUriPermission(
                    info.activityInfo.packageName, photoUri,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        } catch (e: Exception) {
            // أعلام الـIntent تكفي عادة؛ لا نوقف التصوير لهذا.
        }
        pendingProof = PendingProof(serverId, action, status, fileName)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, PROOF_PHOTO_REQUEST_CODE)
        } catch (e: ActivityNotFoundException) {
            pendingProof = null
            toast(
                "لا يوجد تطبيق كاميرا على هذا الجهاز، وتصوير الطلب " +
                    "شرط لإتمام هذه المرحلة. ثبّت تطبيق كاميرا أو " +
                    "فعّله ثم حاول مجددًا."
            )
        } catch (e: Exception) {
            pendingProof = null
            toast("تعذر فتح الكاميرا الآن، حاول مجددًا.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PROOF_PHOTO_REQUEST_CODE) return
        val pending = pendingProof ?: return
        if (resultCode != Activity.RESULT_OK) {
            // إلغاء التصوير يبقي المرحلة كما هي دون أي كتابة.
            pendingProof = null
            deleteProofFile(pending.fileName)
            toast("أُلغي التصوير، فبقيت المرحلة كما هي دون تغيير.")
            return
        }
        toast("جارٍ تجهيز صورة الإثبات…")
        executor.execute {
            val prepared = try {
                prepareProofPhoto(pending.fileName, data)
            } catch (e: Exception) {
                null
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (prepared == null) {
                    pendingProof = null
                    deleteProofFile(pending.fileName)
                    toast(
                        "تعذر قراءة الصورة أو تصغيرها تحت الحد الآمن، " +
                            "فبقيت المرحلة كما هي. صوّر الطلب مجددًا."
                    )
                } else {
                    showProofPreview(pending, prepared.first, prepared.second)
                }
            }
        }
    }

    /**
     * معاينة الصورة قبل التأكيد: تأكيد المرحلة بالصورة، أو
     * إعادة التصوير، أو إلغاء يبقي المرحلة كما هي.
     */
    private fun showProofPreview(
        pending: PendingProof,
        bitmap: Bitmap,
        base64: String
    ) {
        val isPickup = pending.action == CourierAction.PICKED_UP ||
            pending.action == CourierAction.TRIP_PICKED_UP
        val image = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(16), dp(8), dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340)
            )
        }
        AlertDialog.Builder(this)
            .setTitle(
                when (pending.action) {
                    CourierAction.TRIP_PICKED_UP -> "صورة إثبات استلام الطالب"
                    CourierAction.TRIP_DELIVERED ->
                        "صورة إثبات وصول الطالب للمدرسة"
                    CourierAction.TRIP_COMPLETED -> "صورة إثبات إتمام الرحلة"
                    else ->
                        if (isPickup) "صورة إثبات الاستلام"
                        else "صورة إثبات التسليم"
                }
            )
            .setMessage(
                when (pending.action) {
                    CourierAction.TRIP_PICKED_UP ->
                        "هذه صورة إثبات استلام الطالب. أكّد الاستلام بها، " +
                            "أو أعد التصوير إن لم تكن واضحة."
                    CourierAction.TRIP_DELIVERED ->
                        "هذه صورة إثبات وصول الطالب للمدرسة. أكّد الوصول " +
                            "بها، أو أعد التصوير إن لم تكن واضحة."
                    CourierAction.TRIP_COMPLETED ->
                        "هذه صورة إثبات إتمام الرحلة. أكّد الإتمام بها، " +
                            "أو أعد التصوير إن لم تكن واضحة."
                    else -> if (isPickup) {
                        "هذه صورة الطلب عند المقدم. أكّد الاستلام بها، " +
                            "أو أعد التصوير إن لم تكن واضحة."
                    } else {
                        "هذه صورة الطلب عند العميل. أكّد التسليم بها، " +
                            "أو أعد التصوير إن لم تكن واضحة."
                    }
                }
            )
            .setView(image)
            .setPositiveButton(
                when (pending.action) {
                    CourierAction.TRIP_PICKED_UP -> "تأكيد استلام الطالب"
                    CourierAction.TRIP_DELIVERED -> "تأكيد الوصول للمدرسة"
                    CourierAction.TRIP_COMPLETED -> "تأكيد إتمام الرحلة"
                    else ->
                        if (isPickup) "تأكيد الاستلام" else "تأكيد التسليم"
                }
            ) { _, _ ->
                pendingProof = null
                deleteProofFile(pending.fileName)
                doAdvanceDelivery(
                    pending.serverId, pending.action, pending.status, base64
                )
            }
            .setNeutralButton("إعادة التصوير") { _, _ ->
                deleteProofFile(pending.fileName)
                captureProofPhoto(pending.serverId, pending.action, pending.status)
            }
            .setNegativeButton("إلغاء") { _, _ ->
                pendingProof = null
                deleteProofFile(pending.fileName)
                toast("أُلغي التأكيد، فبقيت المرحلة كما هي دون تغيير.")
            }
            .setOnCancelListener {
                pendingProof = null
                deleteProofFile(pending.fileName)
                toast("أُلغي التأكيد، فبقيت المرحلة كما هي دون تغيير.")
            }
            .show()
    }

    /**
     * يقرأ صورة الكاميرا ويصغّرها ويضغطها حتى يقع Base64 تحت
     * الحد الآمن: أقصى 1024 بكسل وJPEG جودة 60 أولًا، وإن
     * تجاوز الحجم نحو 300KB تنخفض الجودة والأبعاد تلقائيًا
     * بمحاولات ProofPhotoLogic. يعيد الصورة للمعاينة ونص
     * Base64 للرفع، أو null إن تعذرت القراءة أو بقيت كبيرة.
     * يُستدعى في خيط خلفي.
     */
    private fun prepareProofPhoto(
        fileName: String,
        data: Intent?
    ): Pair<Bitmap, String>? {
        val source = decodeProofSource(fileName, data) ?: return null
        for (attempt in ProofPhotoLogic.encodeAttempts) {
            val (width, height) = ProofPhotoLogic.scaledDimensions(
                source.width, source.height, attempt.maxDimensionPx
            )
            val scaled = if (width == source.width && height == source.height) {
                source
            } else {
                Bitmap.createScaledBitmap(source, width, height, true)
            }
            val output = ByteArrayOutputStream()
            val compressed = scaled.compress(
                Bitmap.CompressFormat.JPEG, attempt.jpegQuality, output
            )
            if (!compressed) continue
            val base64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            if (ProofPhotoLogic.fitsDocument(base64.length)) {
                return scaled to base64
            }
        }
        return null
    }

    /**
     * يفك صورة الكاميرا من ملفها المؤقت مصغّرة العينة قرب
     * 1024 بكسل ومدوّرة حسب اتجاهها المسجل، وإن أهمل تطبيق
     * الكاميرا الملف ورجع بصورة مصغرة في الـIntent اعتمدها.
     */
    private fun decodeProofSource(fileName: String, data: Intent?): Bitmap? {
        val file = proofFile(fileName)
        if (file.exists() && file.length() > 0L) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                var sample = 1
                while (bounds.outWidth / (sample * 2) >=
                    ProofPhotoLogic.MAX_DIMENSION_PX &&
                    bounds.outHeight / (sample * 2) >=
                    ProofPhotoLogic.MAX_DIMENSION_PX
                ) {
                    sample *= 2
                }
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                }
                val decoded = BitmapFactory.decodeFile(file.absolutePath, options)
                if (decoded != null) return rotateByExif(decoded, file)
            }
        }
        @Suppress("DEPRECATION")
        return data?.extras?.get("data") as? Bitmap
    }

    /** يدير الصورة حسب وسم الاتجاه الذي سجّلته الكاميرا. */
    private fun rotateByExif(bitmap: Bitmap, file: File): Bitmap {
        val degrees = try {
            when (
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            ) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (e: Exception) {
            bitmap
        }
    }

    private fun proofFile(fileName: String): File =
        File(File(cacheDir, ProofPhotoProvider.DIRECTORY), fileName)

    /** يفك صورة إثبات محفوظة في الطلب (Base64) للعرض في تفاصيله. */
    private fun proofPhotoBitmap(base64: String): Bitmap? = try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (e: Exception) {
        null
    }

    private fun deleteProofFile(fileName: String) {
        try {
            proofFile(fileName).delete()
        } catch (e: Exception) {
            // ملف مؤقت في الذاكرة المؤقتة؛ بقاؤه لا يضر.
        }
    }

    private fun doAdvanceDelivery(
        serverId: String,
        action: CourierAction,
        status: OrderStatus,
        proofPhotoBase64: String?
    ) {
        toast("جارٍ تحديث مرحلة التوصيل…")
        markSelfAction(serverId)
        val order = findOrder(serverId)
        requestDeviceLocation { point ->
            runAsync({
                FirebaseClient(settings).updateDeliveryStage(
                    serverId, action, status, point ?: lastKnownPoint,
                    proofPhotoBase64, order
                )
                local.saveSettings(settings)
                null
            }) { error ->
                if (error == null) {
                    toast(
                        when (action) {
                            CourierAction.ARRIVED -> "سجّلت وصولك للمقدم، استلم الطلب."
                            CourierAction.PICKED_UP -> "استلمت الطلب، توجه للعميل."
                            CourierAction.ON_THE_WAY -> "أنت في الطريق، العميل يراك على الخريطة."
                            CourierAction.DELIVERED -> "تم التسليم، يعطيك العافية."
                            CourierAction.TRIP_PICKED_UP ->
                                "استلمت الطالب، توجه به إلى المدرسة."
                            CourierAction.TRIP_DELIVERED ->
                                if (order != null &&
                                    order.returnTime.isNotBlank()
                                ) {
                                    "وصل الطالب للمدرسة، وبقيت رحلة العودة."
                                } else {
                                    "وصل الطالب للمدرسة واكتملت الرحلة، يعطيك العافية."
                                }
                            CourierAction.RETURNING -> "بدأت رحلة العودة."
                            CourierAction.TRIP_COMPLETED ->
                                "اكتملت الرحلة، يعطيك العافية."
                        }
                    )
                    val finished = action == CourierAction.DELIVERED ||
                        action == CourierAction.TRIP_COMPLETED ||
                        (action == CourierAction.TRIP_DELIVERED &&
                            (order == null || order.returnTime.isBlank()))
                    if (finished) {
                        stopLiveSharing()
                    } else {
                        startLiveSharingIfNeeded()
                    }
                    loadAll(force = true)
                } else {
                    toast(error)
                }
            }
        }
    }

    // ---------- توصيلي الحالي وسجلي ----------

    private fun currentScreen(): View {
        screenKind = "current"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val active = activeDeliveries()
        val sectionActive = ServiceProtocolLogic.inSection(
            active, selectedSection
        )
        val isSchoolSection =
            selectedSection == CourierServiceSection.SCHOOL_TRANSPORT
        page.addView(
            tabHeader(
                if (isSchoolSection) {
                    "رحلاتي اليوم — ترحيل مدارس"
                } else {
                    "توصيلي الحالي — ${selectedSection.label}"
                },
                when {
                    !settings.isSignedIn -> "سجّل الدخول كمندوب لترى توصيلك الحالي"
                    sectionActive.isEmpty() && isSchoolSection ->
                        "ما عندك رحلة مدرسة نشطة الآن"
                    sectionActive.isEmpty() ->
                        "ما عندك توصيل ${selectedSection.label} نشط الآن"
                    liveSharing -> "موقعك الحي يُشارك مع العميل كل 10 ثوانٍ"
                    else -> "افتح إذن الموقع حتى يراك العميل على الخريطة"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مندوب التوصيل لترى توصيلك الحالي ومراحله وخريطته.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
        } else {
            notificationWarningBanner()?.let { banner ->
                body.addView(banner, fullWidth(banner, topMarginDp = 4))
            }
            val refreshButton = btn("تحديث توصيلي", Design.BtnStyle.SOFT) {
                loadAll(force = true)
                toast("جارٍ تحديث توصيلك…")
            }
            body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 4))
            val chips = sectionChips(active)
            body.addView(chips, fullWidth(chips, topMarginDp = 10))
            if (sectionActive.isEmpty()) {
                body.addView(spacer(28))
                body.addView(iconBadge(IconType.TRUCK, Design.SAND, Design.GOLD_DEEP, 84).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                    }
                })
                body.addView(spacer(12))
                body.addView(
                    tv(
                        if (isSchoolSection) {
                            "اقبل رحلة من «رحلات اليوم» في تبويب الجاهزة، " +
                                "وستظهر هنا بمراحلها: استلام الطالب بصورة، " +
                                "ووصوله للمدرسة بصورة، والعودة."
                        } else {
                            "اقبل طلب ${selectedSection.label} جاهزًا من " +
                                "تبويب الجاهزة، وسيظهر هنا بمراحله " +
                                "وخريطته وموقعك الحي."
                        },
                        15f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
                val readyButton = btn("الطلبات الجاهزة") {
                    replaceRoot(Tab.READY) { readyScreen() }
                }
                body.addView(readyButton, fullWidth(readyButton, topMarginDp = 16))
            } else {
                sectionActive.forEach { order ->
                    val card = orderCard(order)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    private fun historyScreen(): View {
        screenKind = "history"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val delivered = myDeliveries.filter { CourierLogic.isDelivered(it) }
        val sectionDelivered = ServiceProtocolLogic.inSection(
            delivered, selectedSection
        )
        val isSchoolSection =
            selectedSection == CourierServiceSection.SCHOOL_TRANSPORT
        val feesTotal = CourierEarningsLogic.computeNow(
            myDeliveries, settings.uid
        ).totalFees
        page.addView(
            tabHeader(
                "سجلي — ${selectedSection.label}",
                when {
                    !settings.isSignedIn -> "سجّل الدخول كمندوب لترى سجل توصيلاتك"
                    sectionDelivered.isEmpty() && isSchoolSection ->
                        "رحلاتك المكتملة تظهر هنا"
                    sectionDelivered.isEmpty() ->
                        "توصيلات ${selectedSection.label} المسلمة تظهر هنا"
                    isSchoolSection ->
                        "أكملت ${sectionDelivered.size} رحلة مدرسة"
                    else ->
                        "سلّمت ${sectionDelivered.size} طلب " +
                            "${selectedSection.label}، ورصيدك المنجز كله " +
                            Pricing.formatSdg(feesTotal)
                }
            )
        )
        val body = pageColumn()
        notificationWarningBanner()?.let { banner ->
            body.addView(banner, fullWidth(banner, topMarginDp = 4))
        }
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مندوب التوصيل لترى سجل توصيلاتك المسلمة ورسومها.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
        } else {
            val chips = sectionChips(delivered)
            body.addView(chips, fullWidth(chips, topMarginDp = 4))
            if (sectionDelivered.isEmpty()) {
                body.addView(spacer(28))
                body.addView(
                    iconBadge(
                        IconType.RECEIPT, Design.SAND, Design.GOLD_DEEP, 84
                    ).apply {
                        layoutParams =
                            LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                                gravity = Gravity.CENTER_HORIZONTAL
                            }
                    }
                )
                body.addView(spacer(12))
                body.addView(
                    tv(
                        if (isSchoolSection) {
                            "لسه ما أكملت رحلات مدارس. أول رحلة تكملها " +
                                "تظهر هنا بتفاصيلها وصور إثباتها."
                        } else {
                            "لسه ما سلّمت طلبات ${selectedSection.label}. " +
                                "أول توصيل تكمله يظهر هنا بتفاصيله."
                        },
                        15f, Design.MUTED
                    ).apply { gravity = Gravity.CENTER }
                )
            } else {
                sectionDelivered.forEach { order ->
                    val card = orderCard(order)
                    body.addView(card, fullWidth(card, topMarginDp = 10))
                }
            }
        }
        page.addView(scrollPage(body))
        return page
    }

    private fun stopTrackingAutoRefresh() {
        trackingRunnable?.let { mainHandler.removeCallbacks(it) }
        trackingRunnable = null
    }

    /** تحديث تلقائي كل 3 ثوانٍ أثناء فتح شاشة طلب لم ينتهِ بعد. */
    private fun startTrackingAutoRefresh(order: Order) {
        stopTrackingAutoRefresh()
        if (!settings.isSignedIn || order.serverId.isBlank()) return
        if (CourierLogic.isDelivered(order) ||
            order.status == OrderStatus.CANCELLED ||
            ServiceProtocolLogic.effectiveStage(order) == "cancelled"
        ) {
            return
        }
        val serverId = order.serverId
        val runnable = Runnable { refreshSingleOrder(serverId) }
        trackingRunnable = runnable
        mainHandler.postDelayed(runnable, TRACKING_REFRESH_MILLIS)
    }

    /**
     * يحدّث طلبًا واحدًا من شاشة تفاصيله كل 3 ثوانٍ أو يدويًا:
     * تحميل واحد لا يتزامن مع نبضة القوائم، ولا إعادة رسم إلا
     * عند تغير بصمة البيانات فعليًا فلا وميض، وتغير حالة
     * توصيلتي المكتشف هنا ينبّه كأي حدث تحديث حي وبالبصمات
     * نفسها حتى لا يتكرر من النبضة التالية.
     */
    private fun refreshSingleOrder(serverId: String) {
        if (!settings.isSignedIn || serverId.isBlank()) return
        if (singleOrderLoadInFlight) return
        if (dataLoadInFlight) {
            // تحميل قوائم جارٍ؛ أعد جدولة نبضة التفاصيل بدل مزاحمته.
            if (screenKind == "orderDetail") {
                findOrder(serverId)?.let { startTrackingAutoRefresh(it) }
            }
            return
        }
        singleOrderLoadInFlight = true
        val loadUid = settings.uid
        val previousSnapshot =
            if (snapshotUid == loadUid) lastCourierSnapshot else null
        val fingerprintBefore =
            dataFingerprint(myCourier, readyOrders, myDeliveries)
        runAsync({
            val fresh = FirebaseClient(settings).fetchOrder(serverId)
            local.saveSettings(settings)
            if (settings.uid == loadUid) {
                val mineIndex =
                    myDeliveries.indexOfFirst { it.serverId == serverId }
                if (mineIndex >= 0) {
                    myDeliveries[mineIndex] = fresh
                    local.saveOrders(myDeliveries)
                }
                val readyIndex =
                    readyOrders.indexOfFirst { it.serverId == serverId }
                if (readyIndex >= 0) readyOrders[readyIndex] = fresh
            }
            null
        }) { error ->
            singleOrderLoadInFlight = false
            val sameUser = settings.isSignedIn && settings.uid == loadUid
            if (error == null && sameUser) {
                val fingerprintAfter =
                    dataFingerprint(myCourier, readyOrders, myDeliveries)
                // حدّث البصمة واللقطة حتى لا تعيد نبضة القوائم
                // رسم الشاشة أو التنبيه عن تغيير عُرض فعلًا هنا.
                lastDataFingerprint = fingerprintAfter
                val currentSnapshot =
                    CourierEventLogic.snapshot(readyOrders, myDeliveries)
                val alertEvents = CourierEventLogic.detect(
                    previousSnapshot, currentSnapshot, loadUid,
                    notifiedEventFingerprints
                )
                notifiedEventFingerprints.addAll(
                    alertEvents.map { it.fingerprint }
                )
                val shownEvents = alertEvents.filterNot {
                    isRecentSelfAction(it.orderKey)
                }
                lastCourierSnapshot = currentSnapshot
                snapshotUid = loadUid
                updateBalanceViews()
                if (screenKind == "orderDetail") {
                    if (fingerprintAfter != fingerprintBefore) {
                        // إعادة الرسم تجدول النبضة التالية من الشاشة.
                        refresh()
                    } else {
                        findOrder(serverId)?.let {
                            startTrackingAutoRefresh(it)
                        }
                    }
                }
                if (shownEvents.isNotEmpty()) {
                    showCourierAlerts(shownEvents)
                }
            } else if (screenKind == "orderDetail" && sameUser) {
                val current = findOrder(serverId)
                if (current != null) startTrackingAutoRefresh(current)
            }
        }
    }

    /** تفاصيل طلب: المقدم والعميل والأصناف والخريطة والمراحل والأزرار. */
    private fun orderDetailScreen(serverId: String): View {
        screenKind = "orderDetail"
        val order = findOrder(serverId)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            backHeader(
                if (order != null && ServiceProtocolLogic.isSchool(order)) {
                    "تفاصيل الرحلة"
                } else {
                    "تفاصيل الطلب"
                },
                order?.let {
                    ServiceProtocolLogic.sectionOf(it).label + " — " +
                        ServiceProtocolLogic.stageLabel(
                            ServiceProtocolLogic.effectiveStage(it)
                        )
                } ?: ""
            )
        )
        val body = pageColumn()
        if (order == null) {
            body.addView(spacer(24))
            body.addView(
                tv("الطلب غير موجود الآن، حدّث قائمة الطلبات.", 15f, Design.MUTED)
                    .apply { gravity = Gravity.CENTER }
            )
            page.addView(scrollPage(body))
            return page
        }
        startTrackingAutoRefresh(order)
        val mine = CourierLogic.isMine(order, settings.uid)
        val readyUnassigned = CourierLogic.isReadyUnassigned(order)
        val isSchool = ServiceProtocolLogic.isSchool(order)
        val section = ServiceProtocolLogic.sectionOf(order)

        val providerCard = cardBox()
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(
            tv(
                if (isSchool) {
                    "الطالب: ${order.studentName.ifBlank { "طالب" }}"
                } else {
                    order.providerName.ifBlank { "مقدم خدمة" }
                },
                18f, Design.INK, bold = true
            ),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(protocolStageChip(order))
        providerCard.addView(titleRow)
        providerCard.addView(
            tv(section.label, 13f, Design.GOLD_DEEP, bold = true)
        )
        // بيانات بروتوكول القسم وحده في أعلى التفاصيل.
        val protocolLines = if (isSchool) {
            schoolTripLines(order)
        } else {
            protocolNoteLines(order)
        }
        protocolLines.forEach { line ->
            providerCard.addView(
                tv(line, 14f, Design.GOLD_DEEP, bold = true)
            )
        }
        val providerAddress = listOf(order.providerDistrict, order.providerAddress)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (providerAddress.isNotBlank()) {
            providerCard.addView(tv("الاستلام من: $providerAddress", 14f, Design.INK))
        }
        if (order.providerPhone.isNotBlank()) {
            providerCard.addView(tv("هاتف المقدم: ${order.providerPhone}", 14f, Design.INK))
        }
        providerCard.addView(spacer(8))
        providerCard.addView(
            tv(
                "التسليم إلى: ${order.customerName.ifBlank { "عميل" }}",
                16f, Design.INK, bold = true
            )
        )
        val customerAddress = listOf(order.customerDistrict, order.address)
            .filter { it.isNotBlank() }.joinToString(" — ")
        if (customerAddress.isNotBlank()) {
            providerCard.addView(tv("عنوان العميل: $customerAddress", 14f, Design.INK))
        }
        if (order.phone.isNotBlank()) {
            providerCard.addView(tv("هاتف العميل: ${order.phone}", 14f, Design.INK))
        }
        if (order.notes.isNotBlank()) {
            providerCard.addView(tv("ملاحظات العميل: ${order.notes}", 14f, Design.GOLD_DEEP))
        }
        val distanceText = routeDistanceText(order)
        if (distanceText.isNotBlank()) {
            providerCard.addView(tv(distanceText, 13f, Design.SKY, bold = true))
        }
        providerCard.addView(tv(formatDate(order.createdAt), 12f, Design.MUTED))
        body.addView(providerCard, fullWidth(providerCard, topMarginDp = 4))

        body.addView(
            sectionTitle(
                if (isSchool) "بيانات الرحلة والاتفاق" else "الأصناف المطلوبة"
            )
        )
        val itemsCard = cardBox()
        val lines = order.lines.ifEmpty { OrderLogic.parseItemsText(order.itemsText) }
        if (lines.isEmpty()) {
            itemsCard.addView(tv(order.itemsText.ifBlank { "بدون تفاصيل أصناف" }, 14f, Design.INK))
        } else {
            lines.forEach { line ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                }
                row.addView(
                    tv("${line.quantity} × ${line.name}", 15f, Design.INK),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(tv(Pricing.formatSdg(line.lineTotal), 14f, Design.MUTED))
                itemsCard.addView(row)
            }
        }
        itemsCard.addView(spacer(8))
        itemsCard.addView(tv("المجموع الفرعي: ${Pricing.formatSdg(order.subtotal)}", 14f, Design.MUTED))
        itemsCard.addView(
            tv(
                "رسوم التوصيل: ${Pricing.formatSdg(order.deliveryFee)}",
                15f, Design.GREEN, bold = true
            )
        )
        itemsCard.addView(
            tv("الإجمالي عند العميل: ${Pricing.formatSdg(order.total)}", 16f, Design.GREEN, bold = true)
        )
        body.addView(itemsCard, fullWidth(itemsCard))

        // خريطة مرسومة: المقدم وموقعي والعميل وخط المسار.
        val markers = mutableListOf<MapMarker>()
        val route = mutableListOf<GeoPoint>()
        if (order.hasProviderLocation) {
            val point = GeoPoint(order.providerLat, order.providerLng)
            markers.add(MapMarker(point, "المقدم", MapMarkerKind.PROVIDER))
            route.add(point)
        }
        val myPoint = if (mine && order.hasCourierLocation) {
            GeoPoint(order.courierLat, order.courierLng)
        } else {
            lastKnownPoint ?: myCourier?.location
        }
        if (myPoint != null && myPoint.isValid) {
            markers.add(MapMarker(myPoint, "موقعي", MapMarkerKind.COURIER))
            route.add(myPoint)
        }
        if (order.hasCustomerLocation) {
            val point = GeoPoint(order.customerLat, order.customerLng)
            markers.add(MapMarker(point, "العميل", MapMarkerKind.CUSTOMER))
            route.add(point)
        }
        if (markers.isNotEmpty()) {
            body.addView(sectionTitle("الموقع والمسار"))
            val map = DrawnMapView(this, markers, route)
            body.addView(map, fullWidth(map))
            if (mine && CourierLogic.isActive(order)) {
                body.addView(
                    tv(
                        if (liveSharing) {
                            "موقعك الحي يُشارك مع العميل كل 10 ثوانٍ حتى التسليم."
                        } else {
                            "مشاركة موقعك الحي متوقفة الآن، افتح إذن الموقع وابقَ في التطبيق."
                        },
                        13f, Design.VIOLET, bold = true
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(8), 0, 0)
                    }
                )
            }
        }

        // أزرار الاتجاهات الخارجية للمقدم والعميل.
        val directionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val toProvider = btn("اتجاهات للمقدم", Design.BtnStyle.SOFT) {
            openDirections(
                GeoPoint(order.providerLat, order.providerLng),
                order.providerName.ifBlank { "المقدم" }
            )
        }
        val toCustomer = btn("اتجاهات للعميل", Design.BtnStyle.SOFT) {
            openDirections(
                GeoPoint(order.customerLat, order.customerLng),
                order.customerName.ifBlank { "العميل" }
            )
        }
        directionsRow.addView(
            toProvider,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val customerParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )
        customerParams.marginStart = dp(10)
        directionsRow.addView(toCustomer, customerParams)
        body.addView(directionsRow, fullWidth(directionsRow, topMarginDp = 12))

        body.addView(
            sectionTitle(
                if (isSchool) "مراحل الرحلة" else "مراحل ${section.label}"
            )
        )
        val stagesCard = cardBox()
        if (order.status == OrderStatus.CANCELLED ||
            ServiceProtocolLogic.effectiveStage(order) == "cancelled"
        ) {
            stagesCard.addView(
                tv(
                    "أُلغي الطلب" +
                        if (order.cancelReason.isNotBlank()) ": ${order.cancelReason}" else ".",
                    15f, Design.RED, bold = true
                )
            )
        } else {
            // مراحل بروتوكول هذا القسم فقط بترتيبها، والمرحلة
            // الحالية وما قبلها مبلّغة.
            val sectionStages = ServiceProtocolLogic.stagesFor(section)
                .filter { stageName ->
                    // العودة تظهر فقط إن كان للرحلة وقت عودة
                    // أو بلغتها فعلًا.
                    stageName != "returning" ||
                        order.returnTime.isNotBlank() ||
                        ServiceProtocolLogic.effectiveStage(order) ==
                        "returning"
                }
            val currentStageIndex = sectionStages.indexOf(
                ServiceProtocolLogic.effectiveStage(order)
            )
            val displayStages = sectionStages.mapIndexed { index, stageName ->
                TrackingStage(
                    status = order.status,
                    label = ServiceProtocolLogic.stageLabel(stageName),
                    reached = currentStageIndex >= 0 &&
                        index <= currentStageIndex,
                    current = index == currentStageIndex,
                    atMillis = when (stageName) {
                        "requested" -> order.createdAt
                        "preparing" -> order.preparingAt
                        "ready", "trip_ready" -> order.readyAt
                        "picked_up", "trip_picked_up" -> order.pickedUpAt
                        "on_the_way", "returning" -> order.onTheWayAt
                        "delivered", "completed" -> order.deliveredAt
                        "trip_delivered" -> order.deliveryPhotoAt
                        else -> 0L
                    }
                )
            }
            displayStages.forEach { stage ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                row.addView(
                    iconBadge(
                        if (stage.reached) IconType.CHECK else IconType.CLOCK,
                        if (stage.current) Design.GOLD_SOFT
                        else if (stage.reached) Design.GREEN_SOFT else Design.SAND,
                        if (stage.current) Design.GOLD_DEEP
                        else if (stage.reached) Design.GREEN else Design.MUTED,
                        36
                    )
                )
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(dp(10), 0, 0, 0)
                }
                texts.addView(
                    tv(
                        stage.label, 15f,
                        if (stage.reached) Design.INK else Design.MUTED,
                        bold = stage.current
                    )
                )
                if (stage.atMillis > 0L) {
                    texts.addView(tv(formatDate(stage.atMillis), 12f, Design.MUTED))
                }
                if (stage.label ==
                    ServiceProtocolLogic.stageLabel("ready") &&
                    order.courierArrivedAt > 0L
                ) {
                    texts.addView(
                        tv(
                            "وصل المندوب للمقدم: ${formatDate(order.courierArrivedAt)}",
                            12f, Design.VIOLET
                        )
                    )
                }
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                stagesCard.addView(row)
            }
        }
        body.addView(stagesCard, fullWidth(stagesCard))

        // صورتا إثبات الاستلام والتسليم كما صوّرهما المندوب،
        // وصورة وصفة الصيدلية إن أرفقها العميل.
        if (order.hasPickupPhoto || order.hasDeliveryPhoto ||
            order.hasPrescriptionPhoto
        ) {
            body.addView(sectionTitle("صور الإثبات"))
            val photosCard = cardBox()
            fun addProofPhoto(label: String, base64: String, atMillis: Long) {
                val bitmap = proofPhotoBitmap(base64) ?: return
                photosCard.addView(
                    tv(
                        label + if (atMillis > 0L) {
                            " — ${formatDate(atMillis)}"
                        } else {
                            ""
                        },
                        14f, Design.INK, bold = true
                    )
                )
                val image = ImageView(this).apply {
                    setImageBitmap(bitmap)
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                photosCard.addView(
                    image,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
                    ).apply { topMargin = dp(8); bottomMargin = dp(12) }
                )
            }
            if (order.hasPrescriptionPhoto) {
                addProofPhoto("صورة الوصفة الطبية", order.prescriptionPhoto, 0L)
            }
            if (order.hasPickupPhoto) {
                addProofPhoto(
                    if (isSchool) {
                        "إثبات استلام الطالب"
                    } else {
                        "إثبات الاستلام من المقدم"
                    },
                    order.pickupPhoto, order.pickupPhotoAt
                )
            }
            if (order.hasDeliveryPhoto) {
                addProofPhoto(
                    when {
                        isSchool &&
                            ServiceProtocolLogic.effectiveStage(order) ==
                            "completed" -> "إثبات إتمام الرحلة"
                        isSchool -> "إثبات وصول الطالب للمدرسة"
                        else -> "إثبات التسليم عند العميل"
                    },
                    order.deliveryPhoto, order.deliveryPhotoAt
                )
            }
            body.addView(photosCard, fullWidth(photosCard))
        }

        if (readyUnassigned) {
            val acceptButton = btn(
                if (isSchool) "قبول هذه الرحلة" else "قبول هذا الطلب"
            ) { acceptOrder(order) }
            body.addView(acceptButton, fullWidth(acceptButton, topMarginDp = 16))
        } else if (mine) {
            val next = CourierLogic.nextAction(order, settings.uid)
            if (next != null) {
                val actionButton = btn(actionButtonLabel(next)) {
                    advanceDelivery(order, next)
                }
                body.addView(actionButton, fullWidth(actionButton, topMarginDp = 16))
                if (ProofPhotoLogic.requiresProofPhoto(next)) {
                    body.addView(
                        tv(
                            when (next) {
                                CourierAction.TRIP_PICKED_UP ->
                                    "لن تتم مرحلة استلام الطالب إلا بعد " +
                                        "تصوير إثبات الاستلام وتأكيد الصورة."
                                CourierAction.TRIP_DELIVERED ->
                                    "لن تتم مرحلة وصول الطالب للمدرسة إلا " +
                                        "بعد تصوير إثبات الوصول وتأكيد الصورة."
                                CourierAction.TRIP_COMPLETED ->
                                    "لن تتم مرحلة إتمام الرحلة إلا بعد " +
                                        "تصوير إثبات الإتمام وتأكيد الصورة."
                                CourierAction.PICKED_UP ->
                                    "لن تتم مرحلة الاستلام إلا بعد تصوير الطلب " +
                                        "عند المقدم وتأكيد الصورة."
                                else ->
                                    "لن تتم مرحلة التسليم إلا بعد تصوير الطلب " +
                                        "عند العميل وتأكيد الصورة."
                            },
                            13f, Design.MUTED
                        ).apply {
                            gravity = Gravity.CENTER
                            setPadding(0, dp(8), 0, 0)
                        }
                    )
                }
            } else if (CourierLogic.isDelivered(order)) {
                body.addView(
                    tv(
                        if (isSchool) {
                            "اكتملت هذه الرحلة، وهي محفوظة في سجلك."
                        } else {
                            "سلّمت هذا الطلب، وهو محفوظ في سجل توصيلاتك."
                        },
                        14f, Design.GREEN, bold = true
                    ).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(16), 0, 0)
                    }
                )
            }
        } else if (order.hasCourier) {
            body.addView(
                tv(
                    "هذا الطلب مسند لمندوب آخر: ${order.courierName}",
                    14f, Design.MUTED, bold = true
                ).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(16), 0, 0)
                }
            )
        }
        val refreshButton = btn("تحديث الطلب", Design.BtnStyle.SOFT) {
            refreshSingleOrder(order.serverId)
            toast("جارٍ تحديث الطلب…")
        }
        body.addView(refreshButton, fullWidth(refreshButton, topMarginDp = 10))

        page.addView(scrollPage(body))
        return page
    }

    // ---------- ملفي كمندوب ----------

    private fun profileScreen(): View {
        screenKind = "profile"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            tabHeader(
                "ملفي كمندوب",
                if (myCourier == null) {
                    "سجّل اسمك وهاتفك ومركبتك وموقعك لقبول الطلبات"
                } else {
                    "هذه البيانات يراها العميل والمقدم عند قبولك طلبًا"
                }
            )
        )
        val body = pageColumn()
        if (!settings.isSignedIn) {
            val prompt = signInPrompt("ادخل بحساب مندوب التوصيل لتسجل ملفك ومركبتك وموقعك.")
            body.addView(prompt, fullWidth(prompt, topMarginDp = 8))
            page.addView(scrollPage(body))
            return page
        }

        val balance = balanceCard()
        body.addView(balance, fullWidth(balance, topMarginDp = 4))
        notificationWarningBanner()?.let { banner ->
            body.addView(banner, fullWidth(banner, topMarginDp = 10))
        }

        val existing = myCourier
        val card = cardBox()

        card.addView(fieldLabel("اسم المندوب"))
        val nameInput = input("اسمك كما سيظهر للعميل", existing?.name ?: profile.name)
        card.addView(nameInput, fullWidth(nameInput))

        card.addView(fieldLabel("رقم الهاتف"))
        val phoneInput = input(
            "رقم هاتفك للتواصل",
            existing?.phone ?: profile.phone,
            InputType.TYPE_CLASS_PHONE
        )
        card.addView(phoneInput, fullWidth(phoneInput))

        card.addView(fieldLabel("نوع المركبة"))
        val vehicles = listOf("موتر", "عجلة", "عربية", "ركشة", "أخرى")
        val vehicleIndex = vehicles.indexOf(existing?.vehicle ?: "موتر").coerceAtLeast(0)
        val vehicleSpinner = spinner(vehicles, vehicleIndex)
        card.addView(vehicleSpinner, fullWidth(vehicleSpinner))

        card.addView(fieldLabel("إتاحتي لقبول الطلبات"))
        var availableNow = existing?.available ?: true
        card.addView(
            chipGroup(listOf("متاح الآن", "غير متاح"), if (availableNow) 0 else 1) { index ->
                availableNow = index == 0
            }
        )

        card.addView(fieldLabel("موقعي الحالي على الخريطة"))
        val initialLat = existing?.lat?.takeIf { it != 0.0 } ?: profile.latitude
        val initialLng = existing?.lng?.takeIf { it != 0.0 } ?: profile.longitude
        val latInput = input(
            "خط العرض، مثال: 15.5007",
            if (initialLat != 0.0) initialLat.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        card.addView(latInput, fullWidth(latInput))
        val lngInput = input(
            "خط الطول، مثال: 32.5599",
            if (initialLng != 0.0) initialLng.toString() else "",
            InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
        )
        card.addView(lngInput, fullWidth(lngInput, topMarginDp = 10))
        val locationButton = btn("التقاط موقعي الحالي", Design.BtnStyle.SOFT) {
            requestDeviceLocation { point ->
                if (point != null && point.isValid) {
                    latInput.setText(point.lat.toString())
                    lngInput.setText(point.lng.toString())
                    toast("التُقط موقعك، احفظ ملفك لتثبيته.")
                } else {
                    toast("تعذر التقاط الموقع، اكتب الإحداثيات يدويًا إن عرفتها.")
                }
            }
        }
        card.addView(locationButton, fullWidth(locationButton, topMarginDp = 10))
        if (existing != null && existing.hasLocation) {
            card.addView(spacer(12))
            val map = DrawnMapView(
                this,
                listOf(MapMarker(existing.location, existing.name, MapMarkerKind.COURIER))
            )
            card.addView(map, fullWidth(map))
        }

        val saveButton = btn(
            if (existing == null) "حفظ ملفي وبدء قبول الطلبات" else "حفظ ملفي"
        ) {
            saveCourierProfile(
                name = nameInput.text.toString().trim(),
                phone = phoneInput.text.toString().trim(),
                vehicle = vehicles[vehicleSpinner.selectedItemPosition],
                available = availableNow,
                latText = latInput.text.toString(),
                lngText = lngInput.text.toString()
            )
        }
        card.addView(saveButton, fullWidth(saveButton, topMarginDp = 16))
        body.addView(card, fullWidth(card, topMarginDp = 12))

        if (existing != null) {
            val readyButton = btn("الطلبات الجاهزة للاستلام", Design.BtnStyle.ACCENT) {
                replaceRoot(Tab.READY) { readyScreen() }
            }
            body.addView(readyButton, fullWidth(readyButton, topMarginDp = 12))
        }

        page.addView(scrollPage(body))
        return page
    }

    private fun saveCourierProfile(
        name: String,
        phone: String,
        vehicle: String,
        available: Boolean,
        latText: String,
        lngText: String
    ) {
        if (!canActOrWarn()) return
        val lat = if (latText.isBlank()) 0.0 else parseCoordinate(latText)
        val lng = if (lngText.isBlank()) 0.0 else parseCoordinate(lngText)
        when {
            name.isBlank() -> toast("اكتب اسمك كما سيظهر للعميل.")
            phone.isBlank() -> toast("اكتب رقم هاتفك للتواصل.")
            lat == null || lng == null ->
                toast("الإحداثيات أرقام عشرية، أو اتركها فارغة والتقط موقعك.")
            (lat == 0.0) != (lng == 0.0) ->
                toast("اكتب خط العرض وخط الطول معًا، أو اتركهما فارغين.")
            lat != 0.0 && !GeoPoint(lat, lng).isValid ->
                toast("الإحداثيات خارج حدود الخريطة، راجعها.")
            else -> {
                val now = System.currentTimeMillis()
                val existing = myCourier
                val courier = Courier(
                    id = settings.uid,
                    ownerId = settings.uid,
                    name = name,
                    phone = phone,
                    vehicle = vehicle,
                    available = available,
                    lat = lat!!,
                    lng = lng!!,
                    createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now,
                    updatedAt = now
                )
                toast("جارٍ حفظ ملفك…")
                runAsync({
                    FirebaseClient(settings).saveMyCourier(
                        courier, isNew = existing == null
                    )
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        myCourier = courier
                        profile.name = name
                        profile.phone = phone
                        profile.latitude = lat
                        profile.longitude = lng
                        local.saveProfile(profile)
                        if (courier.hasLocation) lastKnownPoint = courier.location
                        toast("تم حفظ ملفك، تقدر تقبل الطلبات الجاهزة الآن.")
                        loadAll(force = true) {
                            replaceRoot(Tab.READY) { readyScreen() }
                        }
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }

    // ---------- حسابي ----------

    private fun accountScreen(): View {
        screenKind = "account"
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        page.addView(
            tabHeader(
                "حسابي",
                if (settings.isSignedIn) {
                    "مسجل الدخول كمندوب توصيل: ${settings.email}"
                } else {
                    "ادخل كمندوب توصيل واقبل الطلبات الجاهزة"
                }
            )
        )
        val body = pageColumn()

        if (settings.isSignedIn) {
            val balance = balanceCard()
            body.addView(balance, fullWidth(balance, topMarginDp = 4))
            notificationWarningBanner()?.let { banner ->
                body.addView(banner, fullWidth(banner, topMarginDp = 10))
            }
        }

        body.addView(sectionTitle("حسابك في خدماتنا — التوصيل"))
        val accountCard = cardBox()
        if (settings.isSignedIn) {
            accountCard.addView(
                tv("أهلًا بيك، أنت مسجل الدخول", 15f, Design.GREEN, bold = true)
            )
            accountCard.addView(
                tv(
                    "ملفك وتوصيلاتك وسجلك محفوظة في حسابك " +
                        "${settings.email}، وتظهر لك من أي جهاز تسجل منه.",
                    13f, Design.MUTED
                )
            )
            if (myCourier != null) {
                accountCard.addView(spacer(8))
                accountCard.addView(
                    tv(
                        "المندوب: ${myCourier?.name} — ${myCourier?.vehicle} — " +
                            if (myCourier?.available == true) "متاح الآن" else "غير متاح",
                        14f, Design.INK, bold = true
                    )
                )
            }
            val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
                signOut()
            }
            accountCard.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 12))
        } else {
            accountCard.addView(
                tv(
                    "أنشئ حساب مندوب توصيل أو سجّل الدخول لترى الطلبات " +
                        "الجاهزة عند المطاعم والبقالات، وتقبلها وتستلمها " +
                        "وتوصلها للعملاء مع تتبع موقعك على الخريطة.",
                    13f, Design.MUTED
                )
            )
            val emailInput = input(
                "البريد الإلكتروني", settings.email,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
            accountCard.addView(emailInput, fullWidth(emailInput, topMarginDp = 12))
            val passwordInput = input(
                "كلمة المرور (6 أحرف على الأقل)", "",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
            accountCard.addView(passwordInput, fullWidth(passwordInput, topMarginDp = 10))
            val authRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val signInButton = btn("تسجيل الدخول") {
                authenticate(emailInput, passwordInput, signUp = false)
            }
            val signUpButton = btn("إنشاء حساب", Design.BtnStyle.ACCENT) {
                authenticate(emailInput, passwordInput, signUp = true)
            }
            authRow.addView(
                signInButton,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val signUpParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
            signUpParams.marginStart = dp(10)
            authRow.addView(signUpButton, signUpParams)
            accountCard.addView(authRow, fullWidth(authRow, topMarginDp = 12))
        }
        body.addView(accountCard, fullWidth(accountCard))

        body.addView(sectionTitle("بياناتي الشخصية"))
        val profileCard = cardBox()
        val nameInput = input("الاسم الكامل", profile.name)
        profileCard.addView(nameInput, fullWidth(nameInput))
        val phoneInput = input("رقم الهاتف", profile.phone, InputType.TYPE_CLASS_PHONE)
        profileCard.addView(phoneInput, fullWidth(phoneInput, topMarginDp = 10))
        profileCard.addView(fieldLabel("الحي"))
        val areaIndex = Catalog.areas.indexOf(profile.area).coerceAtLeast(0)
        val areaSpinner = spinner(Catalog.areas, areaIndex)
        profileCard.addView(areaSpinner, fullWidth(areaSpinner))
        val saveProfileButton = btn("حفظ بياناتي") {
            profile.name = nameInput.text.toString().trim()
            profile.phone = phoneInput.text.toString().trim()
            profile.area = Catalog.areas[areaSpinner.selectedItemPosition]
            local.saveProfile(profile)
            if (settings.isSignedIn) {
                runAsync({
                    FirebaseClient(settings).updateMemberProfile(profile)
                    local.saveSettings(settings)
                    null
                }) { /* الحفظ المحلي تم؛ المزامنة تحاول مجددًا لاحقًا */ }
            }
            toast("تم حفظ بياناتك.")
        }
        profileCard.addView(saveProfileButton, fullWidth(saveProfileButton, topMarginDp = 14))
        body.addView(profileCard, fullWidth(profileCard))

        body.addView(sectionTitle("حول التطبيق"))
        val aboutCard = cardBox()
        val aboutRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        aboutRow.addView(iconBadge(IconType.TRUCK, Design.GREEN_SOFT, Design.GREEN, 52))
        val aboutTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(12), 0, 0, 0)
        }
        aboutTexts.addView(
            tv("خدماتنا — تطبيق التوصيل", 15f, Design.INK, bold = true)
        )
        aboutTexts.addView(tv("الإصدار 1.0.4", 12f, Design.MUTED))
        aboutRow.addView(
            aboutTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        aboutCard.addView(aboutRow)
        aboutCard.addView(spacer(10))
        aboutCard.addView(
            tv(
                "© 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.\n" +
                    "المالك: وقاص عباس جاويش التوم\n" +
                    "البريد: wjaweesh@gmail.com\n" +
                    "الهاتف: +966545237041",
                13f, Design.MUTED
            )
        )
        body.addView(aboutCard, fullWidth(aboutCard))

        page.addView(scrollPage(body))
        return page
    }

    /** شاشة التجميد/الحذف: تمنع العمل حتى قرار الإدارة. */
    private fun frozenScreen(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        page.addView(
            iconBadge(IconType.USER, Design.RED_SOFT, Design.RED, 84).apply {
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }
        )
        page.addView(spacer(18))
        page.addView(
            tv(
                if (memberDeleted) MemberLogic.DELETED_MESSAGE
                else MemberLogic.FROZEN_MESSAGE,
                18f, Design.INK, bold = true
            ).apply { gravity = Gravity.CENTER }
        )
        page.addView(spacer(10))
        page.addView(
            tv(
                "لا يمكن قبول طلبات أو إتمام توصيل الآن. " +
                    "ملفك وسجل توصيلاتك محفوظان كما هما.",
                14f, Design.MUTED
            ).apply { gravity = Gravity.CENTER }
        )
        val recheckButton = btn("تحقق مجددًا", Design.BtnStyle.SOFT) {
            checkMemberStatus(showResult = true)
        }
        page.addView(recheckButton, fullWidth(recheckButton, topMarginDp = 24))
        val signOutButton = btn("تسجيل الخروج", Design.BtnStyle.GHOST) {
            signOut()
        }
        page.addView(signOutButton, fullWidth(signOutButton, topMarginDp = 10))
        return page
    }

    private fun signOut() {
        stopLiveSharing()
        FirebaseClient(settings).signOut()
        local.saveSettings(settings)
        memberStatus = MemberStatus.UNKNOWN
        memberDeleted = false
        myCourier = null
        readyOrders = mutableListOf()
        myDeliveries = mutableListOf()
        dataLoadAttempted = false
        lastDataFingerprint = null
        // لقطة الأحداث وبصماتها لمستخدمها وحده؛ الخروج يصفّرها
        // حتى لا ينبّه دخول لاحق عن بيانات سابقة أو يكتم جديدًا.
        lastCourierSnapshot = null
        snapshotUid = ""
        notifiedEventFingerprints.clear()
        recentSelfActionAt.clear()
        pendingAlertBatches.clear()
        balanceTotalText = null
        balanceCountText = null
        balanceTodayText = null
        notificationWarningView = null
        pendingDataLoadForce = false
        pendingLoadCallbacks.clear()
        stopTrackingAutoRefresh()
        toast("تم تسجيل الخروج.")
        replaceRoot(Tab.ACCOUNT) { accountScreen() }
    }

    /** بوابة العمل: المجمّد والمحذوف لا يكملان، وغير المسجل يسجل أولًا. */
    private fun canActOrWarn(): Boolean {
        return when {
            !settings.isSignedIn -> {
                toast("سجّل الدخول كمندوب توصيل أولًا.")
                replaceRoot(Tab.ACCOUNT) { accountScreen() }
                false
            }
            memberDeleted -> {
                toast(MemberLogic.DELETED_MESSAGE)
                false
            }
            !MemberLogic.canPlaceOrders(memberStatus) -> {
                toast(MemberLogic.FROZEN_MESSAGE)
                refresh()
                false
            }
            else -> true
        }
    }

    /**
     * يزامن مستند العضو كنوع courier ويقرأ حالته من الإدارة.
     * تعذر الاتصال لا يحبس المندوب؛ تبقى آخر حالة معروفة.
     */
    private fun checkMemberStatus(showResult: Boolean = false) {
        if (!settings.isSignedIn) return
        runAsync({
            val member = FirebaseClient(settings).syncMember(
                profile, local.wasMemberRegistered(settings.uid)
            )
            if (member != null) {
                local.markMemberRegistered(settings.uid)
                memberStatus = member.status
                memberDeleted = false
            } else {
                memberDeleted = true
            }
            local.saveSettings(settings)
            null
        }) { error ->
            if (error == null) {
                if (showResult && !memberDeleted &&
                    !MemberLogic.isFrozen(memberStatus)
                ) {
                    toast("حسابك يعمل من جديد، أهلًا بيك.")
                }
                if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                    loadAll()
                }
                refresh()
            } else if (showResult) {
                toast(error)
            }
        }
    }

    private fun authenticate(emailInput: EditText, passwordInput: EditText, signUp: Boolean) {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        when {
            !email.contains("@") || !email.contains(".") ->
                toast("اكتب بريدًا إلكترونيًا صحيحًا.")
            password.length < 6 ->
                toast("كلمة المرور 6 أحرف على الأقل.")
            else -> {
                toast(if (signUp) "جارٍ إنشاء حساب مندوب التوصيل…" else "جارٍ تسجيل الدخول…")
                runAsync({
                    val client = FirebaseClient(settings)
                    if (signUp) client.signUp(email, password) else client.signIn(email, password)
                    val member = client.syncMember(
                        profile, local.wasMemberRegistered(settings.uid)
                    )
                    if (member != null) {
                        local.markMemberRegistered(settings.uid)
                        memberStatus = member.status
                        memberDeleted = false
                    } else {
                        memberDeleted = true
                    }
                    local.saveSettings(settings)
                    null
                }) { error ->
                    if (error == null) {
                        if (!memberDeleted && !MemberLogic.isFrozen(memberStatus)) {
                            toast("أهلًا بيك، تم تسجيل الدخول كمندوب توصيل.")
                            dataLoadAttempted = false
                            lastCourierSnapshot = null
                            snapshotUid = ""
                            notifiedEventFingerprints.clear()
                            // أول دخول: إذن الإشعارات لازم لاستقبال الطلبات.
                            maybeRequestNotificationPermission()
                            loadAll(force = true) {
                                if (myCourier == null) {
                                    toast("أكمل ملفك كمندوب حتى تقبل الطلبات الجاهزة.")
                                    replaceRoot(Tab.PROFILE) { profileScreen() }
                                } else if (activeDeliveries().isNotEmpty()) {
                                    replaceRoot(Tab.CURRENT) { currentScreen() }
                                } else {
                                    replaceRoot(Tab.READY) { readyScreen() }
                                }
                            }
                        }
                        refresh()
                    } else {
                        toast(error)
                    }
                }
            }
        }
    }
}
