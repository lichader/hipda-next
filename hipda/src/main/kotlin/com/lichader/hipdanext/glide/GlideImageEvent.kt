package com.lichader.hipdanext.glide

/**
 * Image loading event
 */
class GlideImageEvent @JvmOverloads constructor(
    val imageUrl: String?,
    val progress: Int,
    val status: Int,
    val message: String? = null,
)
