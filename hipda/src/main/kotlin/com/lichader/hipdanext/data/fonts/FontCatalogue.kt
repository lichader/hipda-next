package com.lichader.hipdanext.data.fonts

import androidx.annotation.DrawableRes
import com.lichader.hipdanext.R

/**
 * A font of the 字体库: an open-source Chinese font downloaded on demand from its project on GitHub, never bundled in
 * the APK. Each is pinned to one release: [url] gives [size] bytes with SHA-256 [sha256]. The font is saved in the
 * fonts directory as [file], which is also what 自定义字体 saves; backups leave it out, as it can be downloaded again.
 */
data class LibraryFont(
    /** The font's Chinese name. */
    val name: String,
    /** 楷体, 宋体 or 仿宋. */
    val style: String,
    val file: String,
    /** The download: the font file itself, or a ZIP that holds it as [zipEntry]. */
    val url: String,
    val size: Long,
    val sha256: String,
    /** The release the download is pinned to. */
    val version: String,
    /** A sample sentence drawn in the font, the text's shape only (scripts/render-font-previews.py). */
    @param:DrawableRes val preview: Int,
    val author: String,
    val license: String,
    /** The project's page. */
    val project: String,
    val zipEntry: String? = null,
    /** The font file's size: [size], unless it comes out of a ZIP. */
    val fileSize: Long = size,
)

/** The fonts the 字体库 offers. */
object FontCatalogue {

    val fonts = listOf(
        LibraryFont(
            name = "霞鹜文楷 轻便版",
            style = "楷体",
            file = "LXGWWenKaiLite-Regular.ttf",
            url = "https://github.com/lxgw/LxgwWenKai-Lite/releases/download/v1.530/LXGWWenKaiLite-Regular.ttf",
            size = 13_949_472,
            sha256 = "f799a538a3355877e597a0ae04050e897932c9ae7689eb9227c2953c5dd549ea",
            version = "v1.530",
            preview = R.drawable.font_preview_lxgw_wenkai_lite,
            author = "落霞孤鹜",
            license = "SIL OFL 1.1",
            project = "https://github.com/lxgw/LxgwWenKai-Lite",
        ),
        // The release offers its fonts only in ZIPs of every weight (69 MB for the simplified Chinese ones), so this
        // is the Regular font from the release's tag.
        LibraryFont(
            name = "思源宋体",
            style = "宋体",
            file = "SourceHanSerifCN-Regular.otf",
            url = "https://github.com/adobe-fonts/source-han-serif/raw/2.003R/SubsetOTF/CN/SourceHanSerifCN-Regular.otf",
            size = 11_626_108,
            sha256 = "3754ea669c530e2473354f8f6d9f79680a44d7e26ec7d00eeabee4a7e0753c5d",
            version = "2.003R",
            preview = R.drawable.font_preview_source_han_serif,
            author = "Adobe",
            license = "SIL OFL 1.1",
            project = "https://github.com/adobe-fonts/source-han-serif",
        ),
        // The project's releases are technical previews, each a ZIP of the one font.
        LibraryFont(
            name = "朱雀仿宋",
            style = "仿宋",
            file = "ZhuqueFangsong-Regular.ttf",
            url = "https://github.com/TrionesType/zhuque/releases/download/v0.212/ZhuqueFangsong-v0.212.zip",
            size = 5_743_932,
            sha256 = "bb8b661a7643d2296a72d9d10530a00949419c4e527fb61783f73c2ba1a8c062",
            version = "v0.212 预览测试版",
            preview = R.drawable.font_preview_zhuque_fangsong,
            author = "璇玑造字",
            license = "SIL OFL 1.1",
            project = "https://github.com/TrionesType/zhuque",
            zipEntry = "ZhuqueFangsong-Regular.ttf",
            fileSize = 8_824_084,
        ),
    )
}
