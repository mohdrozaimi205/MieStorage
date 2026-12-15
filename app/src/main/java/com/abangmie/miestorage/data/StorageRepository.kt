package com.abangmie.miestorage.data

import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.usage.StorageStatsManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.Size

enum class Cat(val label: String, val color: Long, val desc: String) {
    APPS("Apps", 0xFF4B8EF5, "App yang dipasang dan datanya"),
    PHOTOS("Photos", 0xFFE5578F, "Gambar dan foto"),
    VIDEOS("Videos", 0xFF8F73F2, "Video dan rakaman skrin"),
    AUDIO("Audio", 0xFFF2A33A, "Lagu, rakaman suara dan audio"),
    DOWNLOADS("Downloads", 0xFF23B98F, "Fail lain dalam folder Download"),
    CACHE("Cache app", 0xFFF27A3D, "App akan bina semula bila perlu"),
    TRASH("Trash", 0xFFEA5350, "Fail yang dah dipadam"),
    SYSTEM("Sistem", 0xFF7D7D88, "Android dan fail sistem"),
}

data class FileItem(
    val uri: Uri,
    val name: String,
    val size: Long,
    val dateSec: Long,
    val folder: String,
    val isMedia: Boolean,
)

data class AppItem(
    val pkg: String,
    val label: String,
    val appBytes: Long,
    val cacheBytes: Long,
)

class StorageRepository(private val ctx: Context) {

    private val cr: ContentResolver get() = ctx.contentResolver
    private val ssm = ctx.getSystemService(StorageStatsManager::class.java)
    private val ext = MediaStore.VOLUME_EXTERNAL

    fun totalAndFree(): Pair<Long, Long> = try {
        ssm.getTotalBytes(StorageManager.UUID_DEFAULT) to ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
    } catch (e: Exception) {
        val f = ctx.filesDir
        f.totalSpace to f.usableSpace
    }

    fun hasUsageAccess(): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun collection(cat: Cat): Uri? = when (cat) {
        Cat.PHOTOS -> MediaStore.Images.Media.getContentUri(ext)
        Cat.VIDEOS -> MediaStore.Video.Media.getContentUri(ext)
        Cat.AUDIO -> MediaStore.Audio.Media.getContentUri(ext)
        Cat.DOWNLOADS, Cat.TRASH -> MediaStore.Files.getContentUri(ext)
        else -> null
    }

    private fun args(cat: Cat): Bundle = Bundle().apply {
        if (cat == Cat.TRASH) {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        if (cat == Cat.DOWNLOADS) {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND " +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE} NOT IN (1,2,3)",
            )
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("Download/%"))
        }
    }

    fun sizeOf(cat: Cat): Long {
        val uri = collection(cat) ?: return 0
        var sum = 0L
        try {
            cr.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), args(cat), null)?.use { c ->
                while (c.moveToNext()) sum += c.getLong(0)
            }
        } catch (_: Exception) {
        }
        return sum
    }

    /** Pulangkan (jumlahApps, jumlahCache, senaraiApp). Perlu akses penggunaan. */
    fun appStats(): Triple<Long, Long, List<AppItem>> {
        if (!hasUsageAccess()) return Triple(0, 0, emptyList())
        val pm = ctx.packageManager
        val user = Process.myUserHandle()
        var apps = 0L
        var cache = 0L
        val list = mutableListOf<AppItem>()
        val installed = try {
            pm.getInstalledApplications(0)
        } catch (_: Exception) {
            emptyList<ApplicationInfo>()
        }
        for (info in installed) {
            try {
                val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, info.packageName, user)
                val appPart = s.appBytes + s.dataBytes - s.cacheBytes
                apps += appPart
                cache += s.cacheBytes
                list += AppItem(
                    pkg = info.packageName,
                    label = pm.getApplicationLabel(info).toString(),
                    appBytes = appPart,
                    cacheBytes = s.cacheBytes,
                )
            } catch (_: Exception) {
            }
        }
        return Triple(apps, cache, list.sortedByDescending { it.cacheBytes })
    }

    fun largestFiles(cat: Cat, limit: Int = 40): List<FileItem> {
        val uri = collection(cat) ?: return emptyList()
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
        )
        val bundle = args(cat).apply {
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.SIZE))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
        }
        val out = mutableListOf<FileItem>()
        try {
            cr.query(uri, proj, bundle, null)?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val iDate = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                val iType = c.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                while (c.moveToNext()) {
                    val type = if (iType >= 0) c.getInt(iType) else 0
                    out += FileItem(
                        uri = ContentUris.withAppendedId(uri, c.getLong(iId)),
                        name = c.getString(iName) ?: "(tanpa nama)",
                        size = c.getLong(iSize),
                        dateSec = c.getLong(iDate),
                        folder = (c.getString(iPath) ?: "").trimEnd('/'),
                        isMedia = cat != Cat.DOWNLOADS && (cat != Cat.TRASH || type in 1..3),
                    )
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun thumbnail(uri: Uri): Bitmap? = try {
        cr.loadThumbnail(uri, Size(144, 144), null)
    } catch (_: Exception) {
        null
    }

    fun trashRequest(uris: Collection<Uri>): PendingIntent =
        MediaStore.createTrashRequest(cr, uris, true)

    fun deleteRequest(uris: Collection<Uri>): PendingIntent =
        MediaStore.createDeleteRequest(cr, uris)

    fun appIcon(pkg: String): Bitmap? = try {
        val d = ctx.packageManager.getApplicationIcon(pkg)
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        d.setBounds(0, 0, 96, 96)
        d.draw(canvas)
        bmp
    } catch (_: Exception) {
        null
    }
}
