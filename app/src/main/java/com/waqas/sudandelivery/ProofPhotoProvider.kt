package com.waqas.sudandelivery

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * مزوّد محتوى داخلي صغير يسلّم تطبيق الكاميرا ملفًا مؤقتًا
 * في ذاكرة التطبيق المؤقتة (cacheDir/proof_photos) يكتب فيه
 * صورة إثبات الاستلام أو التسليم كاملة عبر EXTRA_OUTPUT،
 * دون مكتبة خارجية ودون إذن كاميرا أو تخزين: التصوير نفسه
 * يقوم به تطبيق الكاميرا، ونحن نقرأ الملف بعده فقط.
 *
 * المزوّد غير مفتوح للخارج (exported=false في الـmanifest)
 * ولا يصل إليه تطبيق الكاميرا إلا بمنحة مؤقتة على هذا
 * الـURI بعينه (FLAG_GRANT_WRITE_URI_PERMISSION). أسماء
 * الملفات مقيدة بنمط صارم فلا خروج عن مجلد الصور المؤقتة.
 */
class ProofPhotoProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = fileFor(uri) ?: throw FileNotFoundException(uri.toString())
        file.parentFile?.mkdirs()
        val parcelMode = when (mode) {
            "r" -> ParcelFileDescriptor.MODE_READ_ONLY
            "w", "wt" -> ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE
            "wa" -> ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_APPEND
            "rw" -> ParcelFileDescriptor.MODE_READ_WRITE or
                ParcelFileDescriptor.MODE_CREATE
            "rwt" -> ParcelFileDescriptor.MODE_READ_WRITE or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE
            else -> throw IllegalArgumentException("وضع فتح غير مدعوم: $mode")
        }
        return ParcelFileDescriptor.open(file, parcelMode)
    }

    /** ملف الصورة المؤقت لهذا الـURI، أو null إن خالف الاسم النمط. */
    private fun fileFor(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (!FILE_NAME.matches(name)) return null
        val base = context?.cacheDir ?: return null
        return File(File(base, DIRECTORY), name)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        /** سلطة المزوّد كما في AndroidManifest.xml حرفيًا. */
        const val AUTHORITY: String = "com.waqas.sudandelivery.proofphoto"

        /** مجلد الصور المؤقتة داخل cacheDir. */
        const val DIRECTORY: String = "proof_photos"

        private val FILE_NAME = Regex("""proof_[A-Za-z0-9_-]+\.jpg""")

        /** URI ملف صورة مؤقت يمرَّر لتطبيق الكاميرا في EXTRA_OUTPUT. */
        fun uriFor(fileName: String): Uri =
            Uri.parse("content://$AUTHORITY/$fileName")
    }
}
