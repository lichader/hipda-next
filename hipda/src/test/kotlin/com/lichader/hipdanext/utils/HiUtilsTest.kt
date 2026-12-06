package com.lichader.hipdanext.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.cache.SmallImages
import com.lichader.hipdanext.di.SingletonEntryPoint
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The forum's constants, its forums and the addresses built from the settings. Saved settings hold forum ids, so the
 * list's ids and order must not change.
 */
@RunWith(AndroidJUnit4::class)
class HiUtilsTest {

    private val settings = SingletonEntryPoint.get().settings()

    private fun useHosts(server: String, imageHost: String) {
        settings.setForumServer(server)
        settings.setImageHost(imageHost)
        HiUtils.updateBaseUrls(settings)
    }

    @Test
    fun theConstantsKeepTheirValues() {
        assertEquals("hipda-next", HiUtils.UserAgentPrefix)
        assertEquals("hipda-next", HiUtils.getUserAgent())
        assertEquals("https://www.4d4y.com", HiUtils.ForumServer)
        assertEquals("https://img02.4d4y.com", HiUtils.ImageHost)
        assertEquals("uc_server/data/avatar/", HiUtils.AvatarPath)
        assertEquals("4d4y.com", HiUtils.CookieDomain)
        assertEquals("_avatar_middle.jpg", HiUtils.AvatarSuffix)
        assertEquals("images/default/notice_newpm.gif", HiUtils.NewPMImage)
        assertEquals(".4d4y.com/forum/", HiUtils.ForumUrlPattern)
        assertEquals(8 * 1024 * 1024, HiUtils.DEFAULT_MAX_UPLOAD_FILE_SIZE)
        assertEquals(6, HiUtils.FID_BS)
        assertEquals(2, HiUtils.FID_DISCOVERY)
    }

    @Test
    fun theForumsKeepTheirIdsNamesAndOrder() {
        assertEquals(
            listOf(
                2 to "Discovery",
                6 to "Buy & Sell",
                7 to "Geek Talks",
                12 to "PalmOS",
                57 to "疑似机器人",
                63 to "已完成交易",
                62 to "Joggler",
                5 to "站务与公告",
                9 to "Smartphone",
                56 to "iPhone, iPod Touch，iPad",
                60 to "Android, Chrome, & Google",
                14 to "Windows Mobile，PocketPC，HPC",
                22 to "麦客爱苹果",
                50 to "DC,NB,MP3,Gadgets",
                24 to "意欲蔓延",
                23 to "随笔与个人文集",
                25 to "吃喝玩乐",
                51 to "La Femme",
                65 to "改版建议",
                64 to "只讨论2.0",
            ),
            HiUtils.FORUMS.map { it.id to it.name },
        )
        assertArrayEquals(intArrayOf(2, 6, 7), HiUtils.DEFAULT_FORUMS)
    }

    @Test
    fun aForumIsLookedUpByItsId() {
        for (forum in HiUtils.FORUMS) {
            assertEquals(forum, HiUtils.getForumByFid(forum.id))
            assertEquals(forum.name, HiUtils.getForumNameByFid(forum.id))
            assertTrue(HiUtils.isForumValid(forum.id))
        }
        for (fid in listOf(0, -1, 1, 999)) {
            assertNull(HiUtils.getForumByFid(fid))
            assertEquals("", HiUtils.getForumNameByFid(fid))
            assertFalse(HiUtils.isForumValid(fid))
        }
    }

    @Test
    fun anIdIsAPositiveNumber() {
        assertTrue(HiUtils.isValidId("1"))
        assertTrue(HiUtils.isValidId("2147483647"))
        assertTrue(HiUtils.isValidId(" 7 "))
        assertFalse(HiUtils.isValidId(null))
        assertFalse(HiUtils.isValidId(""))
        assertFalse(HiUtils.isValidId("0"))
        assertFalse(HiUtils.isValidId("-3"))
        assertFalse(HiUtils.isValidId("abc"))
        assertFalse(HiUtils.isValidId("12a"))
        assertFalse(HiUtils.isValidId("2147483648"))
    }

    @Test
    fun theAddressesFollowTheSettings() {
        useHosts("https://forum.invalid", "https://img.invalid")

        assertEquals("https://forum.invalid/forum/", HiUtils.BaseUrl)
        assertEquals("https://img.invalid/forum/", HiUtils.ImageBaseUrl)
        assertEquals("https://img.invalid/forum/uc_server/data/avatar/", HiUtils.AvatarBaseUrl)
    }

    @Test
    fun newAddressesRebuildTheAppsOwnPictures() {
        val path = "attachments/day_140621/1406211752793e731a4fec8f7b.png"
        useHosts("https://forum.invalid", "https://img.invalid")
        assertTrue(SmallImages.contains("https://img.invalid/forum/$path"))

        useHosts("https://forum2.invalid", "https://img2.invalid")

        assertTrue(SmallImages.contains("https://img2.invalid/forum/$path"))
        assertTrue(SmallImages.contains("https://forum2.invalid/forum/$path"))
        assertEquals(R.drawable.win, SmallImages.getDrawable("https://img2.invalid/forum/$path"))
        assertFalse(SmallImages.contains("https://img.invalid/forum/$path"))
    }

    @Test
    fun anAvatarAddressSplitsTheUidPaddedToNineDigits() {
        useHosts("https://forum.invalid", "https://img.invalid")
        val base = "https://img.invalid/forum/uc_server/data/avatar/"

        assertEquals(base + "000/00/00/01_avatar_middle.jpg", HiUtils.getAvatarUrlByUid("1"))
        assertEquals(base + "000/64/12/39_avatar_middle.jpg", HiUtils.getAvatarUrlByUid("641239"))
        assertEquals(base + "123/45/67/89_avatar_middle.jpg", HiUtils.getAvatarUrlByUid("123456789"))
        assertEquals(base + "000/00/00/00_avatar_middle.jpg", HiUtils.getAvatarUrlByUid("0"))
    }

    @Test
    fun aUidThatIsNotUpToNineDigitsHasNoAvatar() {
        useHosts("https://forum.invalid", "https://img.invalid")

        for (uid in listOf(null, "", "1234567890", "12a", "-1", " 1")) {
            assertEquals(uid.toString(), "", HiUtils.getAvatarUrlByUid(uid))
        }
    }

    @Test
    fun theForumsSummaryNamesTheChosenForumsInOrder() {
        settings.setForums(listOf(7, 2, 64))
        assertEquals("Geek Talks, Discovery, 只讨论2.0", HiUtils.getForumsSummary(settings))

        // A forum the app does not know is left out; when it is last, the separator before it stays.
        settings.setForums(listOf(2, 999, 6))
        assertEquals("Discovery, Buy & Sell", HiUtils.getForumsSummary(settings))
        settings.setForums(listOf(2, 999))
        assertEquals("Discovery, ", HiUtils.getForumsSummary(settings))
    }

    @Test
    fun theOldDomainIsReplaced() {
        assertEquals("https://www.4d4y.com/forum/", HiUtils.replaceOldDomain("https://www.hi-pda.com/forum/"))
        assertEquals("a.4d4y.com b.4d4y.com", HiUtils.replaceOldDomain("a.hi-pda.com b.hi-pda.com"))
        assertEquals("https://hi-pda.com/forum/", HiUtils.replaceOldDomain("https://hi-pda.com/forum/"))
        assertEquals("", HiUtils.replaceOldDomain(""))
        assertNull(HiUtils.replaceOldDomain(null))
    }

    @Test
    fun aMissingAddressIsNotAnAttachment() {
        assertFalse(HiUtils.isForumAttachmentUrl(null))
        assertFalse(HiUtils.isForumAttachmentUrl("not a url"))
        assertTrue(HiUtils.isForumAttachmentUrl("https://img02.4d4y.com/forum/attachment.php?aid=1"))
    }
}
