package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.post.POLL_ADD_TAG
import com.lichader.hipdanext.ui.post.POLL_OPTION_TAG
import com.lichader.hipdanext.ui.post.POLL_SWITCH_TAG
import com.lichader.hipdanext.ui.post.PostTextBox
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpCookie
import java.net.URI
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.sin
import kotlin.random.Random
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A phone, 1080 × 2400 pixels. */
private const val PHONE = "w432dp-h960dp-400dpi"

/** The phone in dark mode. */
private const val PHONE_DARK = "w432dp-h960dp-night-400dpi"

/** A tablet on its side, 1920 × 1200 pixels: the list and the thread side by side. */
private const val TABLET = "w1280dp-h800dp-hdpi"

/**
 * The README's screenshots: the app's real screens against a made-up forum. Every user, thread, post, message and
 * picture here is invented, and the pictures and avatars are drawn by this test; nothing comes from the real forum or
 * its captured pages. It runs only when asked, and writes the PNGs under `hipda/build/readme-screenshots/`.
 *
 * To make them again, run from the repository root:
 *
 *     scripts/readme-screenshots.sh
 *
 * It runs this class (`./gradlew :hipda:testDebugUnitTest --tests '*ReadmeScreenshots*' -Dreadme.screenshots=true`)
 * and shrinks the PNGs into `docs/images/readme/`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class ReadmeScreenshots {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val server = MockWebServer()
    private var started = false

    private val base get() = server.url("/").toString().trimEnd('/')

    @Before
    fun setUp() {
        assumeTrue("only when asked, with -Dreadme.screenshots=true", System.getProperty("readme.screenshots") == "true")
        TestSetup.initWorkManager()
        server.dispatcher = FakeForum()
        server.start()
        started = true
        // The pages, pictures and avatars all come from this server.
        TestSetup.useForum(base)
        settings.setBlacklistSyncTime()
        settings.maxPostsInPage = 10
        settings.username = ME.name
        settings.uid = ME.uid
        settings.saveCurrentProfile()
        val helper = entry.okHttpHelper()
        val store = helper.javaClass.getDeclaredField("mCookiestore").apply { isAccessible = true }.get(helper) as java.net.CookieStore
        store.add(URI.create("$base/"), HttpCookie("cdb_auth", "readme").apply { path = "/" })
    }

    @After
    fun tearDown() {
        if (started) server.shutdown()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    // The screens.

    @Test
    fun threadList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor(THREADS[0].title)
            settle()
            capture("01-thread-list")
        }
    }

    @Test
    fun threadWithPictures() {
        // Read before up to the first floor: the replies after it are new.
        remember(CAMPING, floor = 1, seen = 1)
        openThread(CAMPING) {
            waitFor("以下未读")
            settle()
            capture("02-thread")
        }
    }

    @Test
    fun quickReply() {
        remember(CAMPING, floor = 2, seen = 10)
        openThread(CAMPING, floor = 2) { scenario ->
            waitFor("#3")
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
            compose.onNodeWithText("#3").performTouchInput { longClick() }
            waitFor("回复")
            compose.onAllNodesWithText("回复").onFirst().performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复 #3", substring = true).fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity {
                val box = textBox(it.window.decorView)!!
                box.setText("应该是手机吧，现在手机拍风景很能打 :)")
                box.setSelection(box.length())
            }
            settle()
            capture("03-quick-reply")
        }
    }

    @Test
    fun newThreadWithAPoll() {
        val intent = Intent(context, PostActivity::class.java)
            .putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
            .putExtra(PostActivity.ARG_FID_KEY, 2)
            .putExtra(PostActivity.ARG_PARENT_ID, "readme")
        ActivityScenario.launch<PostActivity>(intent).use { scenario ->
            fun state(): EditorState {
                var state: EditorState? = null
                scenario.onActivity { state = ViewModelProvider(it)[PostViewModel::class.java].state.value }
                return state!!
            }
            compose.waitUntil(10_000) { !state().loading }
            scenario.onActivity {
                ViewModelProvider(it)[PostViewModel::class.java].setSubject("降温了，冬天大家更爱火锅还是烧烤？")
                textBox(it.window.decorView)!!.setText("周末想约几个朋友聚一聚，大家投个票吧，少数服从多数 :)")
            }
            compose.onNodeWithTag(POLL_SWITCH_TAG).performClick()
            compose.waitUntil(10_000) { state().pollFields != null && !state().loading }
            listOf("火锅，越辣越好", "烧烤，配冰汽水", "都要！").forEachIndexed { i, option ->
                if (i >= 2) compose.onNodeWithTag(POLL_ADD_TAG).performScrollTo().performClick()
                compose.onNodeWithTag(POLL_OPTION_TAG + i).performScrollTo().performTextInput(option)
            }
            settle()
            capture("04-new-thread-poll")
        }
    }

    @Test
    fun messages() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor(THREADS[0].title)
            compose.onNode(hasText("消息") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            waitFor(MESSAGES[0].second)
            settle()
            capture("05-messages")
        }
    }

    @Test
    @Config(qualifiers = PHONE_DARK)
    fun darkThreadWithALongPicture() {
        remember(CAMPING, floor = 6, seen = 10)
        openThread(CAMPING, floor = 6) {
            waitFor("长图 · 点击查看全图")
            settle()
            // Down to the foot of the picture's top, where its label is.
            compose.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1250f) }
            settle()
            capture("06-dark-long-picture")
        }
    }

    @Test
    fun appearance() {
        // 字体大小 自定义, at 100%, so its slider shows.
        settings.fontScale = 100
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use {
            waitFor("外观与字号")
            compose.onNodeWithText("外观与字号").performClick()
            waitFor("字体大小")
            settle()
            capture("07-appearance")
        }
    }

    @Test
    @Config(qualifiers = TABLET)
    fun twoPanesOnATablet() {
        remember(CAMPING, floor = 2, seen = 3)
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor(CAMPING.title)
            compose.onNodeWithText(CAMPING.title).performClick()
            waitFor("#4")
            settle()
            capture("08-tablet-two-panes")
        }
    }

    // Helpers.

    /** Waits for [text] on the screen; if it doesn't come, keeps the screen as it is, to see why. */
    private fun waitFor(text: String) {
        try {
            compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            capture("failed-waiting-for-$text")
            throw e
        }
    }

    /** Lets the pictures and avatars load and the screen come to rest. */
    private fun settle() {
        repeat(15) {
            compose.waitForIdle()
            Thread.sleep(200)
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
    }

    /** Records that the reader was at floor [floor] of [thread] and had seen up to floor [seen]. */
    private fun remember(thread: FakeThread, floor: Int, seen: Int) {
        val history = entry.historyDao()
        history.saveHistoryInBackground(thread.tid, "2", thread.title, thread.author.uid, thread.author.name, "").get(5, TimeUnit.SECONDS)
        history.saveReadFloorInBackground(thread.tid, floor, seen).get(5, TimeUnit.SECONDS)
    }

    /** Opens [thread], and waits until floor [floor], where it opens, shows. */
    private fun openThread(thread: FakeThread, floor: Int = 1, block: (ActivityScenario<ThreadScreenActivity>) -> Unit) {
        val intent = ThreadScreenActivity.intent(context, thread.tid, thread.title, 0, "", false)
        ActivityScenario.launch<ThreadScreenActivity>(intent).use { scenario ->
            waitFor("#$floor")
            block(scenario)
        }
    }

    /** The post's text box, a View in the Compose screen. */
    private fun textBox(view: View): PostTextBox? = when (view) {
        is PostTextBox -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { textBox(view.getChildAt(it)) }
        else -> null
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/readme-screenshots/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // The made-up forum.

    private inner class FakeForum : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
                "/uc_server/data/avatar/" in path -> picture(path) { avatar(avatarUid(path)) }
                "/attachments/readme/" in path -> picture(path) { scene(path.substringAfterLast('/').substringBefore('.')) }
                "forumdisplay.php" in path -> html(forumPage())
                "viewthread.php" in path || "redirect.php" in path -> {
                    val page = Regex("[?&]page=(\\d+)").find(path)?.groupValues?.get(1)?.toInt() ?: 1
                    html(threadPage(CAMPING, page.coerceIn(1, CAMPING_PAGES)))
                }
                // The first two messages are new.
                "pm.php?filter=newpm" in path -> html(messagesPage(MESSAGES.take(2)))
                "pm.php?filter=privatepm" in path -> html(messagesPage(MESSAGES))
                "notice.php" in path -> html(noticesPage())
                "post.php?action=newthread" in path -> html(editorPage(poll = "special=1" in path))
                else -> MockResponse().setResponseCode(404)
            }
        }
    }

    private val pictures = ConcurrentHashMap<String, ByteArray>()

    private fun picture(path: String, draw: () -> Bitmap): MockResponse {
        val bytes = pictures.getOrPut(path) {
            val bitmap = draw()
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        }
        return MockResponse().setHeader("Content-Type", "image/jpeg").setBody(Buffer().write(bytes))
    }

    private fun html(text: String): MockResponse = MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
        .setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))

    /** `.../990/00/01/01_avatar_middle.jpg` is uid 990000101. */
    private fun avatarUid(path: String): String =
        path.substringAfter("/uc_server/data/avatar/").substringBefore("_avatar").replace("/", "")

    private fun header() =
        "<div id=\"umenu\"><cite><a href=\"space.php?uid=${ME.uid}\" class=\"noborder\">${ME.name}</a></cite>" +
            "<a href=\"logging.php?action=logout&amp;formhash=0readme0\">退出</a></div>"

    private fun forumPage(): String {
        val rows = THREADS.joinToString("") { t ->
            val folder = if (t.isNew) "folder_new.gif" else "folder_common.gif"
            val icon = if (t.poll) "<img src=\"images/default/poll.gif\" />" else ""
            val attach = if (t.pictures) " <img src=\"images/attachicons/image_s.gif\" class=\"attach\" alt=\"图片附件\" />" else ""
            val pages = if (t.pages > 1) {
                " <span class=\"threadpages\">" + (2..t.pages).joinToString(" ") { "<a href=\"viewthread.php?tid=${t.tid}&amp;extra=page%3D1&amp;page=$it\">$it</a>" } + "</span>"
            } else {
                ""
            }
            "<tbody id=\"normalthread_${t.tid}\"><tr>" +
                "<td class=\"folder\"><a href=\"viewthread.php?tid=${t.tid}\"><img src=\"images/default/$folder\" /></a></td>" +
                "<td class=\"icon\">$icon</td>" +
                "<th class=\"subject\"><span id=\"thread_${t.tid}\"><a href=\"viewthread.php?tid=${t.tid}&amp;extra=page%3D1\">${t.title}</a></span>$attach$pages</th>" +
                "<td class=\"author\"><cite><a href=\"space.php?uid=${t.author.uid}\">${t.author.name}</a></cite><em>${day()}</em></td>" +
                "<td class=\"nums\"><strong>${t.replies}</strong>/<em>${t.views}</em></td>" +
                "<td class=\"lastpost\"><cite><a href=\"space.php?username=x\">${t.last.name}</a></cite>" +
                "<em><a href=\"redirect.php?tid=${t.tid}&amp;goto=lastpost#lastpost\">${time(t.minutesAgo)}</a></em></td>" +
                "</tr></tbody>"
        }
        return "<html><head><title>Discovery - 4D4Y</title></head><body>${header()}" +
            "<div id=\"wrap\"><form><table>$rows</table></form></div></body></html>"
    }

    private fun threadPage(thread: FakeThread, page: Int): String {
        val links = (1..CAMPING_PAGES).joinToString("") {
            if (it == page) "<strong>$it</strong>" else "<a href=\"viewthread.php?tid=${thread.tid}&amp;page=$it\">$it</a>"
        }
        val posts = campingPosts(page).joinToString("") { post(thread, it) }
        return "<html><head><title>${thread.title} - Discovery - 4D4Y</title></head><body>${header()}" +
            "<div id=\"wrap\"><div class=\"forumcontrol\"><div class=\"pages\">$links</div></div>" +
            "<div id=\"nav\"><a href=\"index.php\">4D4Y</a> &raquo; <a href=\"forumdisplay.php?fid=2\">Discovery</a> &raquo; ${thread.title}</div>" +
            "<div id=\"postlist\" class=\"mainbox viewthread\">$posts</div></div>" +
            "<script type=\"text/javascript\">var tid = parseInt('${thread.tid}');</script></body></html>"
    }

    private fun post(thread: FakeThread, post: FakePost): String {
        val pid = 88000000 + post.floor
        return "<div id=\"post_$pid\"><table><tbody><tr>" +
            "<td class=\"postauthor\"><div class=\"postinfo\"><a href=\"space.php?uid=${post.author.uid}\" target=\"_blank\">${post.author.name}</a></div></td>" +
            "<td class=\"postcontent\"><div class=\"postinfo\"><strong><a href=\"redirect.php?goto=findpost&amp;pid=$pid&amp;ptid=${thread.tid}\" id=\"postnum$pid\">" +
            "<em>${post.floor}</em><sup>#</sup></a></strong><div class=\"posterinfo\"><div class=\"authorinfo\"><em>发表于 ${time(post.minutesAgo)}</em></div></div></div>" +
            "<div class=\"defaultpost\"><div class=\"postmessage\"><div class=\"t_msgfontfix\"><table><tbody><tr>" +
            "<td class=\"t_msgfont\" id=\"postmessage_$pid\">${post.body}</td></tr></tbody></table></div></div></div></td></tr>" +
            "<tr><td class=\"postbottom\"></td></tr></tbody></table></div>"
    }

    private fun img(name: String) = "<img src=\"$base/forum/attachments/readme/$name.jpg\" />"

    private fun quote(author: FakeUser, floor: Int, minutesAgo: Int, text: String) =
        "<div class=\"quote\"><blockquote><font size=\"2\"><a href=\"space.php?uid=${author.uid}\" target=\"_blank\">${author.name}</a> " +
            "发表于 ${time(minutesAgo)}</font> <a href=\"redirect.php?goto=findpost&amp;pid=${88000000 + floor}&amp;ptid=${CAMPING.tid}\" target=\"_blank\">" +
            "<img src=\"images/common/back.gif\" border=\"0\" /></a><br />$text</blockquote></div><br />"

    /** The forum's smiley, which the app draws from its own copy. */
    private val smile = "<img src=\"https://www.4d4y.com/forum/images/smilies/default/smile.gif\" smilieid=\"1\" border=\"0\" alt=\"\" />"

    private fun campingPosts(page: Int): List<FakePost> {
        if (page > 1) {
            val first = (page - 1) * 10 + 1
            return (first until first + 10).map { floor ->
                val u = USERS[floor % USERS.size]
                FakePost(floor, u, 60 - floor, REPLIES[floor % REPLIES.size])
            }
        }
        return listOf(
            FakePost(1, USERS[0], 300, "上周末和几个朋友去湖边露营，天气出奇地好，早上起来湖面一点风都没有。随手拍了几张，分享给大家。<br />" + img("lake")),
            FakePost(2, USERS[1], 280, "拍得真好！请问是哪个湖？周末想带家人去转转。"),
            FakePost(3, USERS[2], 270, "照片好有层次感 $smile 用的什么相机？"),
            FakePost(4, USERS[0], 250, quote(USERS[2], 3, 270, "照片好有层次感 用的什么相机？") + "就是手机拍的，没怎么修图。再补一张傍晚的山，颜色一层一层的：<br />" + img("hills")),
            FakePost(5, USERS[3], 220, "看完也想去露营了，求一份装备清单！帐篷、睡袋、防潮垫都需要准备吗？"),
            FakePost(6, USERS[4], 200, "上个月徒步拍的，一张长图，从山顶的云海一路拍到山脚的树林，大家感受一下：<br />" + img("trail")),
            FakePost(7, USERS[5], 150, "长图太震撼了，山顶那段云海绝了 $smile"),
            FakePost(8, USERS[7], 120, "收藏了，明年春天去。"),
            FakePost(9, USERS[9], 90, quote(USERS[3], 5, 220, "看完也想去露营了，求一份装备清单！") + "睡袋一定要带，晚上比想象中冷很多。"),
            FakePost(10, USERS[6], 60, "楼主的帐篷是什么牌子的？看着挺结实。"),
        )
    }

    private fun messagesPage(messages: List<Triple<FakeUser, String, Int>>): String {
        val items = messages.mapIndexed { i, (who, text, minutesAgo) ->
            val newMark = if (i < 2) " <img src=\"images/default/notice_newpm.gif\" />" else ""
            "<li><a href=\"space.php?uid=${who.uid}\" class=\"avatar\"><img src=\"${avatarUrl(who.uid)}\" /></a>" +
                "<p class=\"cite\"><cite><a href=\"space.php?uid=${who.uid}\">${who.name}</a></cite>${time(minutesAgo)}$newMark</p>" +
                "<div class=\"summary\">$text</div></li>"
        }.joinToString("")
        return "<html><body>${header()}<ul class=\"pm_list\">$items</ul></body></html>"
    }

    private fun noticesPage(): String {
        val items = listOf(USERS[1] to 280, USERS[2] to 270).joinToString("") { (who, minutesAgo) ->
            "<li><div class=\"f_thread\"><a href=\"space.php?uid=${who.uid}\">${who.name}</a> 回复了您的主题 " +
                "<a href=\"redirect.php?from=notice&amp;goto=findpost&amp;pid=88000002&amp;ptid=${CAMPING.tid}\">${CAMPING.title}</a> <em>${time(minutesAgo)}</em></div></li>"
        }
        return "<html><body>${header()}<ul class=\"feed\">$items</ul></body></html>"
    }

    private fun avatarUrl(uid: String): String {
        val digits = uid.padStart(9, '0')
        return "$base/forum/uc_server/data/avatar/${digits.substring(0, 3)}/${digits.substring(3, 5)}/${digits.substring(5, 7)}/${digits.substring(7, 9)}_avatar_middle.jpg"
    }

    private fun editorPage(poll: Boolean): String {
        val pollFields = if (poll) {
            "<input type=\"hidden\" name=\"special\" value=\"1\" /><input type=\"hidden\" name=\"polls\" value=\"yes\" />" +
                "<p>最多可填写 20 个选项</p>" +
                (1..3).joinToString("") { "<input type=\"text\" name=\"polloption[]\" maxlength=\"80\" />" } +
                "<input type=\"checkbox\" name=\"multiplepoll\" value=\"1\" /><input type=\"text\" name=\"maxchoices\" />" +
                "<input type=\"checkbox\" name=\"expirationchecked\" value=\"1\" /><input type=\"text\" name=\"expiration\" />" +
                "<input type=\"checkbox\" name=\"visibilitypoll\" value=\"1\" /><input type=\"checkbox\" name=\"overt\" value=\"1\" />"
        } else {
            ""
        }
        return "<html><head><title>发新话题 - Discovery - 4D4Y</title>" +
            "<script type=\"text/javascript\">var discuz_uid = ${ME.uid}, discuz_user = '${ME.name}';</script></head><body>${header()}" +
            "<form method=\"post\" action=\"post.php?action=newthread&amp;fid=2&amp;topicsubmit=yes\">" +
            "<input type=\"hidden\" name=\"formhash\" id=\"formhash\" value=\"0readme0\" />" +
            "<input name=\"subject\" id=\"subject\" value=\"\" />$pollFields" +
            "<textarea name=\"message\" id=\"e_textarea\"></textarea>" +
            "<div class=\"notice uploadinfo\">文件尺寸: <strong>小于 8MB</strong></div>" +
            "<input type=\"hidden\" name=\"hash\" value=\"00000000000000000000000000000000\">" +
            "</form></body></html>"
    }

    // The pictures, drawn here.

    /** A made-up avatar: shapes on a colour, chosen by the uid. */
    private fun avatar(uid: String): Bitmap {
        val random = Random(uid.hashCode())
        val size = 200
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val palette = AVATAR_PALETTES[uid.takeLast(2).toInt() % AVATAR_PALETTES.size]
        canvas.drawColor(palette[0])
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = palette[1]
        canvas.drawCircle(size * (0.2f + random.nextFloat() * 0.6f), size * (0.2f + random.nextFloat() * 0.5f), size * (0.25f + random.nextFloat() * 0.15f), paint)
        paint.color = palette[2]
        canvas.save()
        canvas.rotate(random.nextFloat() * 90f, size / 2f, size / 2f)
        val s = size * (0.25f + random.nextFloat() * 0.15f)
        canvas.drawRect(size * 0.55f - s / 2, size * 0.7f - s / 2, size * 0.55f + s / 2, size * 0.7f + s / 2, paint)
        canvas.restore()
        paint.color = palette[3]
        val path = Path().apply {
            val x = size * (0.1f + random.nextFloat() * 0.3f)
            moveTo(x, size * 0.95f)
            lineTo(x + size * 0.3f, size * 0.95f)
            lineTo(x + size * 0.15f, size * 0.6f)
            close()
        }
        canvas.drawPath(path, paint)
        return bitmap
    }

    /** A made-up photo: a landscape of gradients and ridges, or a tall walk up a hill for [name] `trail`. */
    private fun scene(name: String): Bitmap = when (name) {
        "lake" -> landscape(960, 720, 7, intArrayOf(0xFF9CC9F0.toInt(), 0xFFF3D9E6.toInt()), 0xFFFFF4D6.toInt(),
            intArrayOf(0xFF9DB4D3.toInt(), 0xFF6F8FB8.toInt(), 0xFF3F5F86.toInt()), water = true)
        "hills" -> landscape(960, 640, 11, intArrayOf(0xFFF6B37F.toInt(), 0xFFFBE3C2.toInt()), 0xFFFFE7A8.toInt(),
            intArrayOf(0xFFC98FA8.toInt(), 0xFF8E6A9A.toInt(), 0xFF4E4470.toInt()), water = false)
        else -> trail()
    }

    private fun landscape(w: Int, h: Int, seed: Int, sky: IntArray, sun: Int, ridges: IntArray, water: Boolean): Bitmap {
        val random = Random(seed)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val horizon = if (water) h * 0.62f else h.toFloat()
        drawLandscape(canvas, random, 0f, w.toFloat(), horizon, sky, sun, ridges)
        if (water) {
            val paint = Paint()
            paint.shader = LinearGradient(0f, horizon, 0f, h.toFloat(), ridges[2], sky[0], Shader.TileMode.CLAMP)
            canvas.drawRect(0f, horizon, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
            paint.color = 0x55FFFFFF
            repeat(14) {
                val y = horizon + 12 + random.nextFloat() * (h - horizon - 20)
                val x = random.nextFloat() * w * 0.8f
                canvas.drawRect(x, y, x + w * (0.05f + random.nextFloat() * 0.15f), y + 3, paint)
            }
            // A tent on the shore.
            paint.color = 0xFFE8743B.toInt()
            canvas.drawPath(Path().apply {
                moveTo(w * 0.68f, horizon + 4)
                lineTo(w * 0.80f, horizon + 4)
                lineTo(w * 0.74f, horizon - h * 0.09f)
                close()
            }, paint)
        }
        return bitmap
    }

    /** Sky, sun and three ridges between [top] and [bottom], the full width [w]. */
    private fun drawLandscape(canvas: Canvas, random: Random, top: Float, w: Float, bottom: Float, sky: IntArray, sun: Int, ridges: IntArray) {
        val height = bottom - top
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, top, 0f, bottom, sky[0], sky[1], Shader.TileMode.CLAMP)
        canvas.drawRect(0f, top, w, bottom, paint)
        paint.shader = null
        paint.color = sun
        canvas.drawCircle(w * (0.2f + random.nextFloat() * 0.5f), top + height * 0.3f, height * 0.09f, paint)
        ridges.forEachIndexed { i, color ->
            val baseline = top + height * (0.5f + i * 0.14f)
            val amplitude = height * (0.16f - i * 0.03f)
            val phases = FloatArray(3) { random.nextFloat() * 6.28f }
            val path = Path()
            path.moveTo(0f, bottom)
            val steps = 80
            for (s in 0..steps) {
                val x = s / steps.toFloat()
                val y = baseline - amplitude * (0.6f * sin(x * 4.2f + phases[0]) + 0.3f * sin(x * 9.5f + phases[1]) + 0.1f * sin(x * 23f + phases[2]))
                path.lineTo(x * w, y)
            }
            path.lineTo(w, bottom)
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
        }
    }

    /** A long picture: four views up a hill, from the woods at dawn to the clouds at the top, one above the other. */
    private fun trail(): Bitmap {
        val w = 900
        val panel = 1300
        val bitmap = Bitmap.createBitmap(w, panel * 4, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val random = Random(23)
        val views = listOf(
            Triple(intArrayOf(0xFFB9D7EA.toInt(), 0xFFF7F3E3.toInt()), 0xFFFFFFFF.toInt(), intArrayOf(0xFFD7E3EC.toInt(), 0xFFB8CCDB.toInt(), 0xFFFFFFFF.toInt())),
            Triple(intArrayOf(0xFF7FB2E5.toInt(), 0xFFD6ECF7.toInt()), 0xFFFFF8E1.toInt(), intArrayOf(0xFF8EA9C7.toInt(), 0xFF6E8DB0.toInt(), 0xFF4D6E92.toInt())),
            Triple(intArrayOf(0xFF9ED2C6.toInt(), 0xFFE8F5E9.toInt()), 0xFFFFF59D.toInt(), intArrayOf(0xFF7FB77E.toInt(), 0xFF4E9A61.toInt(), 0xFF2E7044.toInt())),
            Triple(intArrayOf(0xFFF8C8A0.toInt(), 0xFFFFF1E0.toInt()), 0xFFFFE0B2.toInt(), intArrayOf(0xFF6FA06B.toInt(), 0xFF3F7A4A.toInt(), 0xFF1F4D33.toInt())),
        )
        views.forEachIndexed { i, (sky, sun, ridges) ->
            drawLandscape(canvas, random, (i * panel).toFloat(), w.toFloat(), ((i + 1) * panel).toFloat(), sky, sun, ridges)
            if (i > 0) {
                val paint = Paint().apply { color = Color.WHITE }
                canvas.drawRect(0f, i * panel - 6f, w.toFloat(), i * panel + 6f, paint)
            }
        }
        return bitmap
    }

    private fun day(): String = SimpleDateFormat("yyyy-M-d", Locale.US).format(Date())

    /** Today at 20:30, less [minutesAgo], as the forum writes it: the times are the same whenever this runs. */
    private fun time(minutesAgo: Int): String {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 20)
        calendar.set(Calendar.MINUTE, 30)
        calendar.add(Calendar.MINUTE, -minutesAgo)
        return SimpleDateFormat("yyyy-M-d HH:mm", Locale.US).format(calendar.time)
    }

    private data class FakeUser(val name: String, val uid: String)

    private data class FakeThread(
        val tid: String,
        val title: String,
        val author: FakeUser,
        val replies: Int,
        val views: Int,
        val last: FakeUser,
        val minutesAgo: Int,
        val pictures: Boolean = false,
        val pages: Int = 1,
        val isNew: Boolean = false,
        val poll: Boolean = false,
    )

    private data class FakePost(val floor: Int, val author: FakeUser, val minutesAgo: Int, val body: String)

    private companion object {
        val ME = FakeUser("番茄炒蛋饭", "990000006")
        val USERS = listOf(
            FakeUser("晚风拂柳", "990000101"),
            FakeUser("咖啡不加糖", "990000102"),
            FakeUser("山间小径", "990000103"),
            FakeUser("猫爪拿铁", "990000104"),
            FakeUser("周末去爬山", "990000105"),
            FakeUser("北纬三十度", "990000106"),
            FakeUser("老王修单车", "990000107"),
            FakeUser("豆浆油条", "990000108"),
            FakeUser("南瓜小馆", "990000109"),
            FakeUser("数星星的人", "990000110"),
            FakeUser("海边的风", "990000111"),
            FakeUser("慢慢走", "990000112"),
        )

        const val CAMPING_PAGES = 3
        val CAMPING = FakeThread("9100001", "周末去湖边露营，拍了几张风景（多图）", USERS[0], 26, 1832, USERS[6], 8, pictures = true, pages = 3, isNew = true)

        val THREADS = listOf(
            FakeThread("9100009", "降温了，冬天大家更爱火锅还是烧烤？", USERS[8], 41, 2210, USERS[3], 3, isNew = true, poll = true),
            CAMPING,
            FakeThread("9100002", "自己烤的第一个戚风蛋糕，居然没塌", USERS[3], 18, 960, USERS[1], 15, pictures = true, isNew = true),
            FakeThread("9100003", "晨跑坚持了一百天，说说身体的变化", USERS[4], 57, 3405, USERS[10], 24, pages = 2),
            FakeThread("9100004", "楼下新开的面馆，牛肉面分量很足", USERS[7], 12, 640, USERS[7], 41),
            FakeThread("9100005", "阳台种番茄的一点经验，附今年的收成", USERS[11], 33, 1520, USERS[2], 55, pictures = true),
            FakeThread("9100006", "有没有适合通勤路上听的播客推荐？", USERS[9], 64, 2890, USERS[5], 72, pages = 2),
            FakeThread("9100007", "第一次自己换自行车内胎，记录一下步骤", USERS[6], 9, 410, USERS[0], 96),
            FakeThread("9100008", "收拾书柜翻出了小学的作文本", USERS[10], 21, 1130, USERS[8], 130),
            FakeThread("9100010", "家里的老空调要不要换？说说你们的选择", USERS[5], 28, 1404, USERS[11], 160),
            FakeThread("9100011", "周末去海边看日落，风很大但很值得", USERS[2], 15, 870, USERS[4], 210, pictures = true),
        )

        val REPLIES = listOf(
            "顶一下，风景真好。",
            "求坐标！",
            "这天气出门太舒服了。",
            "照片构图很棒。",
            "下次组织的话叫上我。",
        )

        val MESSAGES = listOf(
            Triple(USERS[0], "露营的装备清单整理好了，发你看看，帐篷那项我又补了两个牌子。", 12),
            Triple(USERS[8], "周六的聚餐改到晚上六点半了，记得提前十分钟到哈。", 45),
            Triple(USERS[1], "上次说的那家咖啡店我去了，确实不错，拿铁很顺口。", 180),
            Triple(USERS[6], "车胎已经补好了，你有空过来取就行。", 600),
            Triple(USERS[4], "下个月一起去爬山吗？路线我来定。", 1500),
            Triple(USERS[11], "谢谢你的番茄种子，已经发芽啦！", 3000),
        )

        val AVATAR_PALETTES = listOf(
            intArrayOf(0xFFFFCC80.toInt(), 0xFFFF7043.toInt(), 0xFF5C6BC0.toInt(), 0xFF26A69A.toInt()),
            intArrayOf(0xFF81D4FA.toInt(), 0xFF0288D1.toInt(), 0xFFFFB74D.toInt(), 0xFF7E57C2.toInt()),
            intArrayOf(0xFFA5D6A7.toInt(), 0xFF388E3C.toInt(), 0xFFFFD54F.toInt(), 0xFF8D6E63.toInt()),
            intArrayOf(0xFFCE93D8.toInt(), 0xFF8E24AA.toInt(), 0xFF4DD0E1.toInt(), 0xFFFF7043.toInt()),
            intArrayOf(0xFFFFE082.toInt(), 0xFFFFA000.toInt(), 0xFFEF5350.toInt(), 0xFF42A5F5.toInt()),
            intArrayOf(0xFFB0BEC5.toInt(), 0xFF546E7A.toInt(), 0xFFFFAB91.toInt(), 0xFF9CCC65.toInt()),
        )
    }
}
