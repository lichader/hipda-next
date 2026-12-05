package com.lichader.hipdanext.bean

import android.os.Parcel
import android.os.Parcelable
import com.lichader.hipdanext.utils.Utils

class ContentImg : ContentAbs, Parcelable {
    private val mUrl: String
    val thumbUrl: String
    var author: String? = null
    var floor = 0
    var indexInPage = 0
    val fileSize: Long

    constructor(url: String, fileSize: Long, thumbUrl: String) {
        mUrl = url
        this.fileSize = fileSize
        this.thumbUrl = thumbUrl
    }

    // Never null: writeToParcel writes empty text for a missing value.
    private constructor(parcel: Parcel) {
        mUrl = parcel.readString()!!
        thumbUrl = parcel.readString()!!
        author = parcel.readString()
        floor = parcel.readInt()
        indexInPage = parcel.readInt()
        fileSize = parcel.readLong()
    }

    override val content: String
        get() = mUrl

    override fun describeContents(): Int {
        return this.hashCode()
    }

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(Utils.nullToText(mUrl))
        parcel.writeString(Utils.nullToText(thumbUrl))
        parcel.writeString(Utils.nullToText(author))
        parcel.writeInt(floor)
        parcel.writeInt(indexInPage)
        parcel.writeLong(fileSize)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<ContentImg> = object : Parcelable.Creator<ContentImg> {
            override fun createFromParcel(parcel: Parcel): ContentImg {
                return ContentImg(parcel)
            }

            override fun newArray(size: Int): Array<ContentImg?> {
                return arrayOfNulls(size)
            }
        }
    }
}
