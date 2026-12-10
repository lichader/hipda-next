package com.lichader.hipdanext.ui.setting

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/** 屏蔽, the blocked users and keywords, opened from the drawer and drawn in Compose by [BlacklistScreen]. */
@AndroidEntryPoint
class BlacklistActivity : AppCompatActivity() {

    @Inject lateinit var settings: HiSettingsHelper

    private val viewModel: BlacklistViewModel by viewModels()

    // The app's 字体大小, in place of the system's when the user chose one.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appearance = readAppearance(settings)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                BlacklistScreen(state, ::onAction)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.messages.collect(UIUtils::toast)
            }
        }
    }

    private fun onAction(action: BlacklistAction) {
        when (action) {
            BlacklistAction.Close -> finish()
            BlacklistAction.Refresh -> viewModel.refresh()
            is BlacklistAction.Remove -> viewModel.remove(action.username)
            is BlacklistAction.FoldPosts -> viewModel.setFoldPosts(action.fold)
            is BlacklistAction.AddKeyword -> viewModel.addKeyword(action.word)
            is BlacklistAction.RemoveKeyword -> viewModel.removeKeyword(action.word)
        }
    }
}
