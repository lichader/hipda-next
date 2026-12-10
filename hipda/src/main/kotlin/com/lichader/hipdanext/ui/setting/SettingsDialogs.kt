package com.lichader.hipdanext.ui.setting

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TimePicker
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatTextView
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.Forum
import com.lichader.hipdanext.data.feedback.CrashReport
import com.lichader.hipdanext.ui.adapter.BaseRvAdapter
import com.lichader.hipdanext.ui.adapter.RecyclerItemClickListener
import com.lichader.hipdanext.ui.feedback.FeedbackDialogs
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale

// The settings' dialogs drawn with Views, as the preference screens showed them.

/** 版面选择: the forums shown in the drawer, ticked and in order; a long press drags a forum to its place. */
internal fun showForumsDialog(context: Context, selected: List<Int>, onSave: (List<Int>) -> Unit) {
    class ForumStatus(val forum: Forum, var enabled: Boolean)

    val forums = (
        selected.mapNotNull { HiUtils.getForumByFid(it) }.map { ForumStatus(it, true) } +
            HiUtils.FORUMS.filter { it.id !in selected }.map { ForumStatus(it, false) }
        ).toMutableList()
    val inflater = LayoutInflater.from(context)
    val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_forum_selector, parent, false)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val status = forums[position]
            holder.itemView.findViewById<CheckBox>(R.id.forum_enabled).apply {
                text = status.forum.name
                isChecked = status.enabled
                setOnClickListener { status.enabled = isChecked }
            }
        }

        override fun getItemCount() = forums.size
    }
    val recyclerView = RecyclerView(context).apply {
        layoutManager = LinearLayoutManager(context)
        this.adapter = adapter
    }
    ItemTouchHelper(object : ItemTouchHelper.Callback() {
        override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) =
            makeFlag(ItemTouchHelper.ACTION_STATE_DRAG, ItemTouchHelper.DOWN or ItemTouchHelper.UP)

        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
            Collections.swap(forums, viewHolder.adapterPosition, target.adapterPosition)
            adapter.notifyItemMoved(viewHolder.adapterPosition, target.adapterPosition)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

        override fun isLongPressDragEnabled() = true
    }).attachToRecyclerView(recyclerView)

    AlertDialog.Builder(context)
        .setView(recyclerView)
        .setTitle("版面选择")
        .setPositiveButton(android.R.string.ok) { _, _ ->
            val chosen = forums.filter { it.enabled }.map { it.forum.id }
            if (chosen.isEmpty()) UIUtils.toast("至少选择一个版面") else onSave(chosen)
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}

/** 免打扰 开始 or 结束: a 24-hour time, saved as HH:mm. */
internal fun showTimeDialog(context: Context, title: String, current: String, onSet: (String) -> Unit) {
    val picker = TimePicker(context).apply { setIs24HourView(true) }
    val pieces = current.split(":").map { it.toIntOrNull() ?: -1 }
    val hour = pieces.getOrElse(0) { -1 }
    val minute = pieces.getOrElse(1) { -1 }
    if (hour in 0..23 && minute in 0..59) {
        picker.hour = hour
        picker.minute = minute
    }
    AlertDialog.Builder(context)
        .setView(picker)
        .setMessage(title)
        .setPositiveButton(android.R.string.ok) { _, _ ->
            onSet(picker.hour.toString().padStart(2, '0') + ":" + picker.minute.toString().padStart(2, '0'))
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}

// Larger than any font people use; a bigger file is not a font worth copying.
private const val MAX_FONT_BYTES = 64L * 1024 * 1024

/**
 * Where an imported font named [name] is saved: its last path segment, inside [fontsDir]; null if the name leaves
 * nothing usable (TD-21).
 */
internal fun fontDestination(fontsDir: File, name: String): File? {
    val basename = File(name).name
    if (basename.isEmpty() || basename == "." || basename == "..") return null
    val destination = File(fontsDir, basename)
    return try {
        if (destination.canonicalFile.parentFile == fontsDir.canonicalFile) destination else null
    } catch (e: IOException) {
        null
    }
}

/** Copies the TrueType or OpenType font at [uri] into the fonts directory, off the main thread; returns whether it did. */
internal suspend fun importFont(activity: Activity, uri: Uri?): Boolean {
    if (uri == null) return false
    val view = activity.contentView()
    try {
        val document = DocumentFile.fromSingleUri(activity, uri)
        var filename = withContext(Dispatchers.IO) { document?.name }.orEmpty()
        if (filename.isEmpty()) {
            val address = uri.toString()
            if (address.startsWith("file://")) {
                filename = address.substring(address.lastIndexOf("/") + 1)
                if (filename.contains("%")) filename = URLDecoder.decode(filename, "UTF-8")
            }
        }
        if (filename.isEmpty()) {
            UIUtils.errorSnack(view, "无法读取字体文件", "Uri : $uri")
            return false
        }
        val extension = filename.lowercase(Locale.ROOT).substringAfterLast('.', "")
        if (extension != "ttf" && extension != "otf") {
            UIUtils.errorSnack(view, "$filename 不是字体文件 (支持后缀 ttf、otf)", "Uri : $uri")
            return false
        }
        val destination = fontDestination(Utils.getFontsDir(), filename)
        if (destination == null) {
            UIUtils.errorSnack(view, "无法导入字体", "文件名 : $filename")
            return false
        }
        val length = withContext(Dispatchers.IO) { document?.length() ?: 0 }
        if (length > MAX_FONT_BYTES) {
            UIUtils.errorSnack(view, "字体文件太大", Utils.toSizeText(length))
            return false
        }
        withContext(Dispatchers.IO) { Utils.copy(uri, destination) }
        return true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        UIUtils.errorSnack(view, "无法导入字体", e.message)
        Logger.e(e)
        return false
    }
}

/**
 * 应用错误日志: the crash logs, newest first; tapping one shows it, swiping one away deletes it. The files are read
 * off the main thread.
 */
internal fun showCrashLogsDialog(activity: AppCompatActivity) {
    activity.lifecycleScope.launch {
        val logs = try {
            withContext(Dispatchers.IO) {
                Utils.getLogsDir().listFiles().orEmpty().sortedByDescending { it.lastModified() }.toMutableList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UIUtils.errorSnack(activity.contentView(), "发生错误", Utils.getStackTrace(e))
            return@launch
        }
        if (logs.isEmpty()) {
            UIUtils.showMessageDialog(activity, "", "没有应用错误日志", false)
            return@launch
        }
        showCrashLogs(activity, logs)
    }
}

private fun showCrashLogs(activity: AppCompatActivity, logs: MutableList<File>) {
    val view = LayoutInflater.from(activity).inflate(R.layout.dialog_crash_logs, null)
    lateinit var adapter: LogsAdapter
    val itemClickListener = RecyclerItemClickListener(activity, object : RecyclerItemClickListener.SimpleOnItemClickListener() {
        override fun onItemClick(view: View, position: Int) {
            super.onItemClick(view, position)
            val log = adapter.getItem(position) ?: return
            activity.lifecycleScope.launch {
                try {
                    val content = withContext(Dispatchers.IO) { Utils.readFileContent(log) }
                    showCrashLog(activity, log.name, content)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    UIUtils.toast("不能打开文件 : " + e.message)
                }
            }
        }
    })
    adapter = LogsAdapter(activity, logs, itemClickListener)
    val recyclerView = view.findViewById<RecyclerView>(R.id.rv_logs).apply {
        layoutManager = LinearLayoutManager(activity)
        this.adapter = adapter
    }
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, swipeDir: Int) {
            val position = viewHolder.adapterPosition
            val log = adapter.getItem(position) ?: return
            try {
                if (log.delete()) {
                    UIUtils.toast(log.name + " 已经删除")
                    adapter.removeAt(position)
                } else {
                    UIUtils.toast(log.name + " 删除失败")
                    // The swiped row comes back.
                    adapter.notifyItemChanged(position)
                }
            } catch (e: Exception) {
                UIUtils.errorSnack(activity.contentView(), log.name + " 删除失败", e.message)
            }
        }
    }).attachToRecyclerView(recyclerView)

    AlertDialog.Builder(activity)
        .setView(view)
        .setTitle(R.string.pref_crash_logs)
        .setPositiveButton(android.R.string.ok, null)
        .show()
}

/** Shows a crash log, with 报告 for a crash the dialog at launch didn't offer (docs/feedback.md). */
private fun showCrashLog(context: Context, name: String, content: String) {
    UIUtils.getMessageDialogBuilder(context, name, content)
        .setPositiveButton("报告") { _, _ -> FeedbackDialogs.report(context, CrashReport.parse(content)) }
        .setNeutralButton(R.string.action_copy) { _, _ ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("HiPDA Next 错误日志", content))
            UIUtils.toast("内容已复制")
        }
        .setNegativeButton(R.string.action_close, null)
        .show()
}

/** The crash logs' rows, over [logs]. */
internal class LogsAdapter(
    context: Context,
    private val logs: MutableList<File>,
    itemClickListener: RecyclerItemClickListener?,
) : BaseRvAdapter<File>() {

    private val inflater = LayoutInflater.from(context)

    init {
        mItemClickListener = itemClickListener
        datas = logs
    }

    /**
     * Takes the row at [position] away. The rows after it move up and are bound again, as a row's tag holds the place
     * a tap opens.
     */
    fun removeAt(position: Int) {
        logs.removeAt(position)
        notifyItemRemoved(position)
        notifyItemRangeChanged(position, logs.size - position)
    }

    override fun onCreateViewHolderImpl(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_log, parent, false)) {}

    override fun onBindViewHolderImpl(viewHolder: RecyclerView.ViewHolder, position: Int) {
        viewHolder.itemView.findViewById<AppCompatTextView>(R.id.tv_log).text = getItem(position)!!.name
    }
}

/** Where a snackbar about the settings shows. */
private fun Activity.contentView(): View = findViewById(android.R.id.content)
