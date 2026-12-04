package com.bbnss.purecrypto2

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.bbnss.purecrypto2.di.AppContainer

class PureCryptoApp : Application(), SingletonImageLoader.Factory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /** Coin icons: shared OkHttp client and a disk cache, so icons work offline once seen. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { container.okHttp })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coin_icons"))
                    .maxSizeBytes(30L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
}
