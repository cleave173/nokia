package kz.nokia.shell.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

data class PhotoItem(
    val id: Long,
    val uriString: String,
    val dateAddedSec: Long,
    val formattedDate: String
)

sealed interface PhotosLoadState {
    data object Loading : PhotosLoadState
    data object PermissionDenied : PhotosLoadState
    data class Loaded(val photos: List<PhotoItem>) : PhotosLoadState
}

object PhotosProcessor {

    fun calculateSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return 1
        var inSampleSize = 1
        while ((width / inSampleSize) > maxDimensionPx || (height / inSampleSize) > maxDimensionPx) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    fun calculateTargetDimensions(width: Int, height: Int, maxDimensionPx: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return width to height
        val maxSide = maxOf(width, height)
        if (maxSide <= maxDimensionPx) return width to height
        val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetW = (width * scale).toInt().coerceAtLeast(1)
        val targetH = (height * scale).toInt().coerceAtLeast(1)
        return targetW to targetH
    }

    fun formatPhotoDate(
        dateAddedSec: Long,
        now: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (dateAddedSec <= 0L) return ""
        return CallLogFormatter.formatCallLogTimestamp(dateAddedSec * 1000L, now, zoneId)
    }
}

/**
 * Читает до 100 свежих фото из `MediaStore.Images`, кэширует миниатюры в `LruCache` и безопасно декодирует 50 МП снимки.
 */
class AndroidPhotosRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val asyncLock = Any()
    private var activeRefreshJob: Job? = null

    private val previewCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(calculateCacheSizeKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val _state = MutableStateFlow<PhotosLoadState>(PhotosLoadState.Loading)
    val state: StateFlow<PhotosLoadState> = _state.asStateFlow()

    fun refreshAsync() {
        synchronized(asyncLock) {
            if (activeRefreshJob?.isActive == true) return
            activeRefreshJob = scope.launch {
                refreshBlocking()
            }
        }
    }

    suspend fun refreshBlocking(): PhotosLoadState = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!hasPhotosPermission()) {
                val denied = PhotosLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            val items = mutableListOf<PhotoItem>()
            val now = LocalDateTime.now()
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED
            )

            try {
                appContext.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.Images.Media._ID)
                    val dateCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)

                    while (cursor.moveToNext() && items.size < MAX_PHOTOS) {
                        if (idCol < 0) continue
                        val id = cursor.getLong(idCol)
                        val dateAdded = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        items += PhotoItem(
                            id = id,
                            uriString = contentUri.toString(),
                            dateAddedSec = dateAdded,
                            formattedDate = PhotosProcessor.formatPhotoDate(dateAdded, now)
                        )
                    }
                }
            } catch (_: SecurityException) {
                val denied = PhotosLoadState.PermissionDenied
                _state.value = denied
                return@withContext denied
            }

            val loaded = PhotosLoadState.Loaded(items)
            _state.value = loaded
            loaded
        }
    }

    fun getCachedPreviewBitmap(uriString: String, maxDimensionPx: Int = DEFAULT_PREVIEW_MAX_PX): Bitmap? {
        val cacheKey = buildCacheKey(uriString, maxDimensionPx)
        val cached = previewCache.get(cacheKey) ?: return null
        if (cached.isRecycled) {
            previewCache.remove(cacheKey)
            return null
        }
        return cached
    }

    suspend fun loadPreviewBitmap(
        uriString: String,
        maxDimensionPx: Int = DEFAULT_PREVIEW_MAX_PX
    ): Bitmap? {
        getCachedPreviewBitmap(uriString, maxDimensionPx)?.let { return it }

        return withContext(Dispatchers.IO) {
            val cacheKey = buildCacheKey(uriString, maxDimensionPx)
            getCachedPreviewBitmap(uriString, maxDimensionPx)?.let { return@withContext it }

            val uri = try {
                Uri.parse(uriString)
            } catch (_: Exception) {
                return@withContext null
            }

            val decoded = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val source = ImageDecoder.createSource(appContext.contentResolver, uri)
                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val (targetW, targetH) = PhotosProcessor.calculateTargetDimensions(
                            width = info.size.width,
                            height = info.size.height,
                            maxDimensionPx = maxDimensionPx
                        )
                        decoder.setTargetSize(targetW, targetH)
                    }
                } else {
                    decodeSampledLegacy(uri, maxDimensionPx)
                }
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                previewCache.evictAll()
                null
            }

            if (decoded != null && !decoded.isRecycled) {
                previewCache.put(cacheKey, decoded)
            }
            decoded
        }
    }

    private fun buildCacheKey(uriString: String, maxDimensionPx: Int): String =
        "$uriString@$maxDimensionPx"

    private fun calculateCacheSizeKb(): Int {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        return (maxMemoryKb / 8).coerceIn(MIN_CACHE_KB, MAX_CACHE_KB)
    }

    private fun decodeSampledLegacy(uri: Uri, maxDimensionPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val sample = PhotosProcessor.calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    private fun hasPhotosPermission(): Boolean {
        val resolver = appContext
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                isGranted(resolver, Manifest.permission.READ_MEDIA_IMAGES) ||
                    isGranted(resolver, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                isGranted(resolver, Manifest.permission.READ_MEDIA_IMAGES)
            }
            else -> {
                isGranted(resolver, Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }
    }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MAX_PHOTOS = 100
        const val DEFAULT_PREVIEW_MAX_PX = 960
        const val MIN_CACHE_KB = 4 * 1024
        const val MAX_CACHE_KB = 24 * 1024
    }
}
