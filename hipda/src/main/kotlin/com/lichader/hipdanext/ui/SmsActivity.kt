package com.lichader.hipdanext.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.messages.ConversationsChanged
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.ui.conversation.ConversationActions
import com.lichader.hipdanext.ui.conversation.ConversationScreen
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.widget.HiProgressDialog
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * A private message conversation with one user, drawn in Compose. It opens on top once: a link or notification for
 * another user's conversation shows that one here instead, as before.
 */
@AndroidEntryPoint
class SmsActivity : AppCompatActivity() {

    // 字体大小 takes the place of the system's text size.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    @Inject lateinit var settings: HiSettingsHelper
    @Inject lateinit var endpoints: HiPdaEndpoints
    @Inject lateinit var conversationsChanged: ConversationsChanged

    private var uid by mutableStateOf("")
    private var author by mutableStateOf("")
    private var clearing: HiProgressDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        UIUtils.applyScreenOrientation(this, settings)
        show(intent)
        val appearance = readAppearance(settings)
        val actions = ConversationActions(
            onBack = ::finish,
            onUser = { uid, name -> FragmentUtils.showUserInfoActivity(this, false, uid, name) },
            onLink = ::openLink,
            onClear = { clearing = HiProgressDialog.show(this, "正在处理...") },
            onCleared = ::cleared,
        )
        setContent {
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                // Each user's conversation has its own view model, so another one starts afresh.
                key(uid) {
                    val viewModel: ConversationViewModel = viewModel(key = "conversation-$uid")
                    viewModel.setUser(uid)
                    ConversationScreen(
                        viewModel, uid, author, settings,
                        avatars = if (settings.isLoadAvatar) AvatarSource(endpoints::avatar) else null,
                        actions = actions,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent)
    }

    override fun onDestroy() {
        // The progress is a View dialog, which would leak its window.
        clearing?.dismiss()
        super.onDestroy()
    }

    private fun show(intent: Intent) {
        uid = intent.getStringExtra(ARG_UID).orEmpty()
        author = intent.getStringExtra(ARG_AUTHOR).orEmpty()
    }

    /** As the old message text did: a forum address opens in the app, anything else in the in-app browser. */
    private fun openLink(url: String) {
        val link = FragmentUtils.parseUrl(url)
        if (link != null) FragmentUtils.show(this, link) else UIUtils.openUrlInApp(this, url)
    }

    /** 清空短消息 finished: the result, then the message list loads again and this screen closes, as before. */
    private fun cleared(message: String, failed: Boolean) {
        clearing?.let { if (failed) it.dismissError(message) else it.dismiss(message) }
        conversationsChanged.send(Unit)
        finish()
    }

    companion object {
        const val ARG_AUTHOR = "AUTHOR"
        const val ARG_UID = "UID"
    }
}
