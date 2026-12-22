package dev.queuepilot.bench.rn

import android.app.Application
import com.facebook.common.internal.Supplier
import com.facebook.imagepipeline.cache.MemoryCacheParams
import com.facebook.imagepipeline.core.ImagePipelineConfig
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.common.assets.ReactFontManager
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost
import com.facebook.react.shell.MainPackageConfig
import com.facebook.react.shell.MainReactPackage
import dev.queuepilot.bench.shared.PosterLoader

class MainApplication : Application(), ReactApplication {
    override val reactHost: ReactHost by lazy {
        getDefaultReactHost(
            context = applicationContext,
            packageList = listOf(MainReactPackage(MainPackageConfig(pictures())))
        )
    }

    override fun onCreate() {
        super.onCreate()
        loadReactNative(this)
        ReactFontManager.getInstance().addCustomFont(this, "Outfit", R.font.outfit)
    }

    /** React Native's own image library, with the 32 MB decoded-picture cache of the other apps. */
    private fun pictures(): ImagePipelineConfig {
        val limit = PosterLoader.CACHE_BYTES
        val cache = MemoryCacheParams(limit, Int.MAX_VALUE, limit, Int.MAX_VALUE, Int.MAX_VALUE)
        return ImagePipelineConfig.newBuilder(this)
            .setBitmapMemoryCacheParamsSupplier(Supplier { cache })
            .build()
    }
}
