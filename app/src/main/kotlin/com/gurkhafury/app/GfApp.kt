package com.gurkhafury.app

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder

/** App-wide image loader that animates GIFs (profile pictures, chat GIFs, stickers). */
class GfApp : Application(), ImageLoaderFactory {
  override fun onCreate() { super.onCreate(); CrashLog.install(this) }

  override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
    .components { if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory()) else add(GifDecoder.Factory()) }
    .crossfade(true).build()
}
