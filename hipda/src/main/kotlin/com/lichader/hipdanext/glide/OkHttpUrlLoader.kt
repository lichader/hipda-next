package com.lichader.hipdanext.glide

import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.signature.ObjectKey
import okhttp3.OkHttpClient
import java.io.InputStream

class OkHttpUrlLoader private constructor(private val client: OkHttpClient) : ModelLoader<GlideUrl, InputStream> {

    class Factory internal constructor(private val client: OkHttpClient) : ModelLoaderFactory<GlideUrl, InputStream> {

        override fun build(factories: MultiModelLoaderFactory): ModelLoader<GlideUrl, InputStream> {
            return OkHttpUrlLoader(client)
        }

        override fun teardown() {
        }
    }

    override fun buildLoadData(model: GlideUrl, width: Int, height: Int, options: Options): ModelLoader.LoadData<InputStream> {
        return ModelLoader.LoadData(ObjectKey(model), ImageStreamFetcher(client, model))
    }

    override fun handles(model: GlideUrl): Boolean {
        return true
    }
}
