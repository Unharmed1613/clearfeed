package eu.clearfeed.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import eu.clearfeed.app.net.forImages

class ClearfeedApp : Application(), SingletonImageLoader.Factory {
    val graph by lazy { Graph(this) }

    /** Pictures take the same way as feeds: https only, no cookies, the same name and limits. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.client.forImages(graph.userAgent) })) }
        .build()
}

val Context.graph: Graph get() = (applicationContext as ClearfeedApp).graph
