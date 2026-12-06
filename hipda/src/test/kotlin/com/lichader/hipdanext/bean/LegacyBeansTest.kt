package com.lichader.hipdanext.bean

import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The legacy beans: a picture through a parcel, the notification counts, a post and its editor, the forums. */
@RunWith(AndroidJUnit4::class)
class LegacyBeansTest {

    private fun roundTrip(picture: ContentImg): ContentImg {
        val parcel = Parcel.obtain()
        try {
            picture.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return ContentImg.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun aPictureCrossesAParcelWhole() {
        val sent = ContentImg("https://img.invalid/a.jpg", 5_000_000_000L, "https://img.invalid/a.thumb.jpg").apply {
            author = "作者甲"
            floor = 5
            indexInPage = 3
        }

        val received = roundTrip(sent)

        assertEquals(
            listOf("https://img.invalid/a.jpg", "https://img.invalid/a.thumb.jpg", "作者甲", 5, 3, 5_000_000_000L),
            listOf(received.content, received.thumbUrl, received.author, received.floor, received.indexInPage, received.fileSize),
        )
    }

    @Test
    fun aPictureWithoutAnAuthorHasAnEmptyOneAfterAParcel() {
        val sent = ContentImg("https://img.invalid/a.jpg", 0, "")

        assertNull(sent.author)
        assertEquals(0, sent.floor)
        assertEquals(0, sent.indexInPage)
        assertEquals("", roundTrip(sent).author)
    }

    @Test
    fun aPictureDescribesItselfByItsHashCode() {
        val picture = ContentImg("https://img.invalid/a.jpg", 0, "")

        assertEquals(picture.hashCode(), picture.describeContents())
        val array = ContentImg.CREATOR.newArray(3)
        assertEquals(3, array.size)
        assertTrue(array.all { it == null })
    }

    @Test
    fun noNotificationAtFirst() {
        val bean = NotificationBean()

        assertEquals(listOf(0, 0, null, null, null), listOf(bean.smsCount, bean.threadCount, bean.username, bean.uid, bean.content))
        assertFalse(bean.hasNew())
    }

    @Test
    fun clearingTheMessagesForgetsTheirSenderAndClearingTheNoticesTheirCount() {
        val bean = NotificationBean().apply {
            smsCount = 2
            threadCount = 3
            username = "作者甲"
            uid = "200001"
            content = "你好"
        }
        assertTrue(bean.hasNew())
        assertEquals("SMS=2, THREAD=3", bean.toString())

        bean.clearSmsCount()
        assertEquals(listOf(0, 3, "", "", ""), listOf(bean.smsCount, bean.threadCount, bean.username, bean.uid, bean.content))
        assertTrue(bean.hasNew())

        bean.clearThreadCount()
        assertEquals(0, bean.threadCount)
        assertFalse(bean.hasNew())
    }

    @Test
    fun aPostStartsEmpty() {
        val post = PostBean()

        assertEquals(
            listOf(null, null, 0, 0, 0, null, null, null, 0, null, false, null),
            listOf(post.tid, post.pid, post.fid, post.floor, post.page, post.subject, post.content, post.typeid, post.status, post.message, post.isDelete, post.pollAnswers),
        )
    }

    @Test
    fun anEditorStartsWithEmptyTextAndNothingElse() {
        val info = PrePostInfoBean()

        assertEquals(listOf("", ""), listOf(info.text, info.quoteText))
        assertEquals(
            listOf(null, null, null, null, null, null, null, null),
            listOf(info.formhash, info.uid, info.hash, info.subject, info.typeId, info.noticeAuthor, info.noticeAuthorMsg, info.noticeTrimStr),
        )
        assertTrue(info.attaches.isEmpty() && info.newAttaches.isEmpty() && info.deleteAttaches.isEmpty() && info.allImages.isEmpty())
        assertTrue(info.typeValues.isEmpty())
        assertFalse(info.isDeleteable)
    }

    @Test
    fun eachAttachmentAndImageIsListedOnceInTheOrderAdded() {
        val info = PrePostInfoBean()
        for (id in listOf("9000002", "9000001", "9000002")) {
            info.addAttach(id)
            info.addNewAttach(id)
            info.addDeleteAttach(id)
            info.addImage(id)
        }

        for (list in listOf(info.attaches, info.newAttaches, info.deleteAttaches, info.allImages)) {
            assertEquals(listOf("9000002", "9000001"), list)
        }
    }

    @Test
    fun theForumsAreKnownByTheirIds() {
        val forum = HiUtils.getForumByFid(HiUtils.FID_DISCOVERY)!!

        assertEquals(HiUtils.FID_DISCOVERY, forum.id)
        assertEquals("Discovery", forum.name)
        val renamed = Forum(7, "Geek Talks").apply {
            id = 8
            name = "改了"
        }
        assertEquals(listOf(8, "改了"), listOf(renamed.id, renamed.name))
    }
}
