package com.lichader.hipdanext.ui.setting

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import android.widget.TimePicker
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatTextView
import androidx.documentfile.provider.DocumentFile
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.Forum
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.feedback.CrashReport
import com.lichader.hipdanext.ui.adapter.BaseRvAdapter
import com.lichader.hipdanext.ui.adapter.RecyclerItemClickListener
import com.lichader.hipdanext.ui.feedback.FeedbackDialogs
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import com.mikepenz.google_material_typeface_library.GoogleMaterial
import com.mikepenz.iconics.IconicsDrawable
import io.github.inflationx.calligraphy3.CalligraphyTypefaceSpan
import io.github.inflationx.calligraphy3.TypefaceUtils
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

private fun checkDrawable(context: Context): Drawable = IconicsDrawable(context, GoogleMaterial.Icon.gmd_check)
    .color(if (UIUtils.isInLightThemeMode(context)) Color.BLACK else Color.WHITE)
    .sizeDp(20).paddingDp(4)

/**
 * 自定义字体: no custom font, or one of the imported fonts, each drawn in its own face. Swiping a font away deletes
 * it; 导入字体 asks for another.
 */
internal fun showFontDialog(
    activity: Activity,
    settings: HiSettingsHelper,
    onChoose: (String) -> Unit,
    onImport: () -> Unit,
) {
    val fonts = try {
        Utils.getFontsDir().listFiles().orEmpty().sorted().toMutableList()
    } catch (e: Exception) {
        Logger.e(e)
        mutableListOf()
    }
    val view = LayoutInflater.from(activity).inflate(R.layout.dialog_font_selector, null)
    val check = checkDrawable(activity)
    val noFont = view.findViewById<AppCompatButton>(R.id.btn_no_font).apply { tag = "" }
    if (settings.font.isEmpty()) noFont.setCompoundDrawablesRelative(check, null, null, null)

    val itemClickListener = RecyclerItemClickListener(activity, settings, object : RecyclerItemClickListener.SimpleOnItemClickListener() {})
    val adapter = FontsAdapter(activity, itemClickListener, settings.font, check)
    adapter.datas = fonts
    val recyclerView = view.findViewById<RecyclerView>(R.id.rv_fonts).apply {
        layoutManager = LinearLayoutManager(activity)
        this.adapter = adapter
    }
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, swipeDir: Int) {
            val position = viewHolder.adapterPosition
            val font = fonts[position]
            try {
                if (font.delete()) {
                    UIUtils.toast(font.name + " 已经删除")
                    fonts.removeAt(position)
                    adapter.notifyItemRemoved(position)
                    if (font.name == settings.font) {
                        onChoose("")
                        noFont.setCompoundDrawablesRelative(check, null, null, null)
                    }
                } else {
                    UIUtils.toast(font.name + " 删除失败")
                }
            } catch (e: Exception) {
                UIUtils.errorSnack(activity.contentView(), font.name + " 删除失败", e.message)
            }
        }
    }).attachToRecyclerView(recyclerView)

    val dialog = AlertDialog.Builder(activity)
        .setView(view)
        .setTitle("自定义字体")
        .setPositiveButton(android.R.string.ok, null)
        .setNeutralButton("导入字体") { _, _ -> onImport() }
        .show()
    val choose = View.OnClickListener { button ->
        onChoose(button.tag.toString())
        dialog.dismiss()
    }
    adapter.buttonClickListener = choose
    noFont.setOnClickListener(choose)
}

private class FontsAdapter(
    context: Context,
    itemClickListener: RecyclerItemClickListener,
    private val current: String,
    private val check: Drawable,
) : BaseRvAdapter<File>() {

    private val inflater = LayoutInflater.from(context)
    var buttonClickListener: View.OnClickListener? = null

    init {
        mItemClickListener = itemClickListener
    }

    override fun onCreateViewHolderImpl(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_font, parent, false)) {}

    override fun onBindViewHolderImpl(viewHolder: RecyclerView.ViewHolder, position: Int) {
        val font = getItem(position)
        val button = viewHolder.itemView.findViewById<AppCompatButton>(R.id.btn_font)
        val name = SpannableStringBuilder(font.name).apply {
            val face = TypefaceUtils.load(button.context.assets, font.absolutePath)
            setSpan(CalligraphyTypefaceSpan(face), 0, font.name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        button.setText(name, TextView.BufferType.SPANNABLE)
        if (font.name == current) button.setCompoundDrawables(check, null, null, null)
        else button.setCompoundDrawables(null, null, null, null)
        button.tag = font.name
        button.setOnClickListener(buttonClickListener)
    }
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

/** Copies the TrueType font at [uri] into the fonts directory; returns whether it did. */
internal fun importFont(activity: Activity, uri: Uri?): Boolean {
    if (uri == null) return false
    val view = activity.contentView()
    try {
        val document = DocumentFile.fromSingleUri(activity, uri)
        var filename = document?.name.orEmpty()
        if (document?.name == null) {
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
        if (!filename.lowercase(Locale.ROOT).endsWith(".ttf")) {
            UIUtils.errorSnack(view, "$filename 不是字体文件 (支持后缀 ttf)", "Uri : $uri")
            return false
        }
        val destination = fontDestination(Utils.getFontsDir(), filename)
        if (destination == null) {
            UIUtils.errorSnack(view, "无法导入字体", "文件名 : $filename")
            return false
        }
        if (document != null && document.length() > MAX_FONT_BYTES) {
            UIUtils.errorSnack(view, "字体文件太大", Utils.toSizeText(document.length()))
            return false
        }
        Utils.copy(uri, destination)
        return true
    } catch (e: Exception) {
        UIUtils.errorSnack(view, "无法导入字体", e.message)
        Logger.e(e)
        return false
    }
}

/** 应用错误日志: the crash logs, newest first; tapping one shows it, swiping one away deletes it. */
internal fun showCrashLogsDialog(activity: Activity, settings: HiSettingsHelper) {
    val logs = try {
        Utils.getLogsDir().listFiles().orEmpty().sortedByDescending { it.lastModified() }.toMutableList()
    } catch (e: Exception) {
        UIUtils.errorSnack(activity.contentView(), "发生错误", Utils.getStackTrace(e))
        return
    }
    if (logs.isEmpty()) {
        UIUtils.showMessageDialog(activity, "", "没有应用错误日志", false)
        return
    }
    val view = LayoutInflater.from(activity).inflate(R.layout.dialog_crash_logs, null)
    val itemClickListener = RecyclerItemClickListener(activity, settings, object : RecyclerItemClickListener.SimpleOnItemClickListener() {
        override fun onItemClick(view: View, position: Int) {
            super.onItemClick(view, position)
            try {
                val log = logs[position]
                showCrashLog(activity, log.name, Utils.readFileContent(log))
            } catch (e: Exception) {
                UIUtils.toast("不能打开文件 : " + e.message)
            }
        }
    })
    val adapter = LogsAdapter(activity, itemClickListener)
    adapter.datas = logs
    val recyclerView = view.findViewById<RecyclerView>(R.id.rv_logs).apply {
        layoutManager = LinearLayoutManager(activity)
        this.adapter = adapter
    }
    ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, swipeDir: Int) {
            val position = viewHolder.adapterPosition
            val log = logs[position]
            try {
                if (log.delete()) {
                    UIUtils.toast(log.name + " 已经删除")
                    logs.removeAt(position)
                    adapter.notifyItemRemoved(position)
                } else {
                    UIUtils.toast(log.name + " 删除失败")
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

private class LogsAdapter(context: Context, itemClickListener: RecyclerItemClickListener) : BaseRvAdapter<File>() {

    private val inflater = LayoutInflater.from(context)

    init {
        mItemClickListener = itemClickListener
    }

    override fun onCreateViewHolderImpl(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_log, parent, false)) {}

    override fun onBindViewHolderImpl(viewHolder: RecyclerView.ViewHolder, position: Int) {
        viewHolder.itemView.findViewById<AppCompatTextView>(R.id.tv_log).text = getItem(position).name
    }
}

/** Where a snackbar about the settings shows. */
private fun Activity.contentView(): View = findViewById(android.R.id.content)
