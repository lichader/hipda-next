package com.lichader.hipdanext.ui.setting

import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** 应用错误日志's list: a tap opens the log of the row tapped, also after a row before it was swiped away. */
@RunWith(AndroidJUnit4::class)
class CrashLogsDialogTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun RecyclerView.layOut() {
        measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        layout(0, 0, 400, 800)
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun aRowSwipedAwayLeavesTheOthersOpeningTheirOwnLogs() {
        val logs = mutableListOf(File("crash-1.log"), File("crash-2.log"), File("crash-3.log"))
        val adapter = LogsAdapter(context, logs, null)
        val list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            this.adapter = adapter
            // No row lingers while it animates away.
            itemAnimator = null
        }
        list.layOut()

        adapter.removeAt(0)
        list.layOut()

        // A tap opens the log at the row's tag.
        val opened = (0 until list.childCount).map { adapter.getItem(list.getChildAt(it).tag as Int)?.name }
        assertEquals(listOf("crash-2.log", "crash-3.log"), opened)
    }
}
