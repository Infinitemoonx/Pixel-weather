package com.pixel.meteo.ui.map

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.data.city.MapTileConfig
import com.pixel.meteo.domain.model.MapTileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Collections
import java.util.concurrent.TimeUnit

class MapTileManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val tileHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val cache = object : LruCache<String, ImageBitmap>(112) {}
    private val inFlight = Collections.synchronizedSet(mutableSetOf<String>())

    private val _tileRevision = MutableStateFlow(0L)
    val tileRevision: StateFlow<Long> = _tileRevision.asStateFlow()

    fun getOrRequestTile(source: MapTileSource, z: Int, x: Int, y: Int): ImageBitmap? {
        val key = "${source.code}/$z/$x/$y"
        cache.get(key)?.let { return it }
        if (!inFlight.add(key)) return null

        scope.launch {
            try {
                val primaryCfg = BuiltinCities.MAP_TILE_CONFIGS[source]
                    ?: BuiltinCities.MAP_TILE_CONFIGS.getValue(MapTileSource.AMAP)
                var bitmap = downloadTile(primaryCfg, z, x, y)
                if (bitmap == null) {
                    val fallbackSource = if (source == MapTileSource.AMAP) {
                        MapTileSource.ESRI
                    } else {
                        MapTileSource.AMAP
                    }
                    val fbCfg = BuiltinCities.MAP_TILE_CONFIGS[fallbackSource]
                    if (fbCfg != null) {
                        bitmap = downloadTile(fbCfg, z, x, y)
                    }
                }
                if (bitmap != null) {
                    cache.put(key, bitmap)
                    _tileRevision.value = _tileRevision.value + 1L
                }
            } finally {
                inFlight.remove(key)
            }
        }
        return null
    }

    private fun downloadTile(cfg: MapTileConfig, z: Int, x: Int, y: Int): ImageBitmap? {
        val url = buildTileUrl(cfg, z, x, y)
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "PixelMeteoApp/1.0 (Android)")
                .build()
            tileHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                bmp.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildTileUrl(cfg: MapTileConfig, z: Int, x: Int, y: Int): String {
        var url = cfg.urlTemplate
            .replace("{z}", z.toString())
            .replace("{x}", x.toString())
            .replace("{y}", y.toString())
        if (cfg.subdomains.isNotEmpty()) {
            val idx = ((x + y) and 0x7FFFFFFF) % cfg.subdomains.size
            url = url.replace("{s}", cfg.subdomains[idx])
        }
        return url
    }

    fun clearCache() {
        cache.evictAll()
    }
}
