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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.PostViewModel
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
 * The view models of the editors opened in a screen's panes, each opening's in a store of its own: it goes when that
 * editor closes ([closeEditor]), with the thumbnails it holds and the uploads it runs, and stays over a configuration
 * change. Their saved state stays the screen's, as it was.
 */
internal class EditorStores : ViewModel() {
    private val stores = HashMap<String, ViewModelStore>()

    /** The keys of the openings whose view models are kept. */
    val openings: Set<String> get() = stores.keys

    fun store(key: String): ViewModelStore = stores.getOrPut(key, ::ViewModelStore)

    fun clear(key: String) {
        stores.remove(key)?.clear()
    }

    override fun onCleared() {
        stores.values.forEach(ViewModelStore::clear)
        stores.clear()
    }
}

private fun ViewModelStoreOwner.editorStores(): EditorStores = ViewModelProvider(this)[EditorStores::class.java]

/** The editor's view model of the post [args] are about, one for each opening, kept for [host] until it closes. */
internal fun postViewModel(host: ViewModelStoreOwner, args: Bundle): PostViewModel {
    val key = checkNotNull(args.getString(ARG_EDITOR_KEY))
    val defaults = host as HasDefaultViewModelProviderFactory
    // The arguments reach its SavedStateHandle, which [host] keeps.
    val extras = MutableCreationExtras(defaults.defaultViewModelCreationExtras).apply { set(DEFAULT_ARGS_KEY, args) }
    return ViewModelProvider(host.editorStores().store(key), defaults.defaultViewModelProviderFactory, extras)[key, PostViewModel::class.java]
}

/** The editor opened with [args] closed: its view model goes. */
internal fun closeEditor(host: ViewModelStoreOwner, args: Bundle) {
    host.editorStores().clear(checkNotNull(args.getString(ARG_EDITOR_KEY)))
}

/**
 * The post editor in a pane beside or below a thread, with the same view model and screen as the editor's own
 * activity. [args] come from [paneEditorArgs]. Back closes it; its draft is saved when it goes.
 */
@Composable
fun EditorPane(args: Bundle, settings: HiSettingsHelper, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val activity = LocalContext.current.findActivity()
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    // Keyed by the opening, so the next post starts afresh.
    val viewModel = remember(owner, args) { postViewModel(owner, args) }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { viewModel.uploadImages(it) }

    // Composed before the editor, whose own Back (closing the smileys) comes first.
    BackHandler(onBack = onClose)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.saveDraft() }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.saveDraft()
            if (!activity.isChangingConfigurations) {
                // However it closes, the keyboard its text box opened goes too, instead of staying over the thread.
                activity.hideKeyboard()
                closeEditor(owner, args)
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
