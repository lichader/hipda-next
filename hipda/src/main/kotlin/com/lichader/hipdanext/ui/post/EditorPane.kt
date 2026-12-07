package com.lichader.hipdanext.ui.post

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.ui.smiley.SmileySpans
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.utils.UIUtils
import java.util.UUID

/** Where the editor goes when it opens over a thread instead of on its own screen. */
enum class EditorPlacement {
    /** Beside the thread, on an unfolded foldable or a tablet: the reader can read while writing. */
    Beside,

    /** Below the hinge of a half-folded phone, the thread above it. */
    Below,

    /** Over the thread, where the thread's pane is too narrow to share. */
    Over,
}

/** The narrowest pane that fits a thread and the editor side by side. */
internal val MinSideBySideWidth = 600.dp

/** Where the editor goes in a thread's pane [paneWidth] wide, on a window laid out as [layout]. */
internal fun editorPlacement(layout: WindowLayout, paneWidth: Dp): EditorPlacement = when {
    layout == WindowLayout.Tabletop -> EditorPlacement.Below
    paneWidth >= MinSideBySideWidth -> EditorPlacement.Beside
    else -> EditorPlacement.Over
}

/** How wide the editor is beside a thread in a pane [paneWidth] wide. */
internal fun editorWidth(paneWidth: Dp): Dp = (paneWidth * 0.45f).coerceIn(320.dp, 480.dp)

internal const val ARG_EDITOR_KEY = "editor_key"

/** [args] (`PostActivity.args`) for an editor in a pane: each opening is a post of its own. */
fun paneEditorArgs(args: Bundle): Bundle = Bundle(args).apply { putString(ARG_EDITOR_KEY, UUID.randomUUID().toString()) }

/**
 * The post editor in a pane beside or below a thread, with the same view model and screen as the editor's own
 * activity. [args] come from [paneEditorArgs]. Back closes it when nothing is written; the editor asks first
 * otherwise. Its draft is saved when it goes.
 */
@Composable
fun EditorPane(args: Bundle, settings: HiSettingsHelper, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val activity = LocalContext.current.findActivity()
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val defaults = (owner as HasDefaultViewModelProviderFactory).defaultViewModelCreationExtras
    // Keyed by the opening, so the next post starts afresh; the arguments reach its SavedStateHandle.
    val viewModel: PostViewModel = viewModel(
        viewModelStoreOwner = owner,
        key = args.getString(ARG_EDITOR_KEY),
        extras = MutableCreationExtras(defaults).apply { set(DEFAULT_ARGS_KEY, args) },
    )
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { viewModel.uploadImages(it) }

    // Composed before the editor, whose own Back (asking first, closing the smileys) comes first.
    BackHandler(onBack = onClose)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.saveDraft() }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.saveDraft()
            // A configuration change keeps the editor, whose text still draws the uploaded images' thumbnails.
            if (!activity.isChangingConfigurations) {
                SmileySpans.recycleThumbnails()
                // However it closes, the keyboard its text box opened goes too, instead of staying over the thread.
                activity.hideKeyboard()
            }
        }
    }
    Box(modifier) {
        EditorScreen(
            viewModel,
            settings,
            onPickImages = { pickImages.launch("image/*") },
            onUploadFailed = { message, detail -> UIUtils.errorSnack(activity.findViewById<View>(android.R.id.content), message, detail) },
            onClose = onClose,
        )
    }
}

private fun Activity.hideKeyboard() {
    val focused = currentFocus ?: window.decorView
    getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(focused.windowToken, 0)
    focused.clearFocus()
}

private tailrec fun Context.findActivity(): Activity = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("The editor shows in an activity")
}
