package com.lichader.hipdanext.glide

import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.signature.ObjectKey
import okhttp3.OkHttpClient
import java.io.InputStream

class AvatarLoader private constructor(private val client: OkHttpClient) : ModelLoader<AvatarModel, InputStream> {

    class Factory internal constructor(private val client: OkHttpClient) : ModelLoaderFactory<AvatarModel, InputStream> {

        override fun build(factories: MultiModelLoaderFactory): ModelLoader<AvatarModel, InputStream> {
            return AvatarLoader(client)
        }

        override fun teardown() {
        }
    }

    override fun buildLoadData(model: AvatarModel, width: Int, height: Int, options: Options): ModelLoader.LoadData<InputStream> {
        return ModelLoader.LoadData(ObjectKey(model), AvatarStreamFetcher(client, model))
    }

    override fun handles(model: AvatarModel): Boolean {
        return true
    }
}
