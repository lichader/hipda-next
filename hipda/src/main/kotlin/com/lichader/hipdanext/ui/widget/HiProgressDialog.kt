package com.lichader.hipdanext.ui.widget

import android.app.ProgressDialog
import android.content.Context
import android.os.Bundle
import android.os.CountDownTimer
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.lichader.hipdanext.R
import com.mikepenz.google_material_typeface_library.GoogleMaterial
import com.mikepenz.iconics.IconicsDrawable

/**
 * a simple progress dialog
 */
@Suppress("DEPRECATION")
class HiProgressDialog private constructor(context: Context) : ProgressDialog(context) {

    private var mAttachedToWindow = false
    private var mDismissed = false
    private var mMillisToWait: Long = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setProgressStyle(STYLE_SPINNER)
    }

    fun dismiss(message: String?) {
        setCancelable(true)
        dismiss(message, 1000, INFO)
    }

    fun dismiss(message: String?, millisToWait: Int) {
        setCancelable(true)
        dismiss(message, millisToWait, INFO)
    }

    fun dismissError(message: String?) {
        setCancelable(true)
        dismiss(message, 3000, ERROR)
    }

    private fun dismiss(message: String?, millisToWait: Int, status: Int) {
        setCancelable(true)
        if (message != null) setMessage(message)
        if (status == ERROR) {
            setIndeterminateDrawable(
                IconicsDrawable(context, GoogleMaterial.Icon.gmd_error).sizeDp(48)
                    .color(ContextCompat.getColor(context, R.color.red)),
            )
        } else {
            setIndeterminateDrawable(
                IconicsDrawable(context, GoogleMaterial.Icon.gmd_info).sizeDp(48)
                    .color(ContextCompat.getColor(context, R.color.md_green_500)),
            )
        }
        isIndeterminate = true
        mMillisToWait = maxOf(millisToWait, MIN_SHOW_TIME).toLong()
        dismiss()
    }

    override fun show() {
        if (!mDismissed) super.show()
    }

    override fun dismiss() {
        mDismissed = true
        mMillisToWait = maxOf(mMillisToWait, MIN_SHOW_TIME.toLong())
        object : CountDownTimer(mMillisToWait, mMillisToWait) {
            override fun onTick(millisUntilFinished: Long) {
            }

            override fun onFinish() {
                if (mAttachedToWindow && this@HiProgressDialog.isShowing) super@HiProgressDialog.dismiss()
            }
        }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mAttachedToWindow = true
        setCancelable(false)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }

    override fun onDetachedFromWindow() {
        mAttachedToWindow = false
        super.onDetachedFromWindow()
    }

    companion object {
        private const val INFO = 0
        private const val ERROR = 9
        private const val MIN_SHOW_TIME = 300

        @JvmStatic
        fun show(context: Context, message: String?): HiProgressDialog {
            val progressDialog = HiProgressDialog(context)
            progressDialog.setMessage(message)
            progressDialog.show()
            progressDialog.setCancelable(false)
            return progressDialog
        }
    }
}
