package com.geotrack.phonelocation.gpstracker.ads

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Window
import android.view.WindowManager
import com.geotrack.phonelocation.gpstracker.R
import java.lang.ref.WeakReference

class AdLoadingDialog(activity: Activity) : Dialog(activity, R.style.Theme_Transparent_Dialog) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(R.layout.dialog_ad_loading)
        setCancelable(false)
        setCanceledOnTouchOutside(false)

        window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            win.setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
        }
    }

    companion object {
        private const val TAG = "AdLoadingDialog"
        private const val HARD_TIMEOUT_MS = 8_000L

        private val mainHandler = Handler(Looper.getMainLooper())
        private var currentDialog: AdLoadingDialog? = null
        private var hostActivityRef: WeakReference<Activity>? = null
        private val autoTimeoutRunnable = Runnable { dismiss() }

        fun show(activity: Activity?): AdLoadingDialog? {
            if (activity == null || activity.isFinishing || activity.isDestroyed) {
                return null
            }

            dismiss()

            return try {
                val dialog = AdLoadingDialog(activity)
                hostActivityRef = WeakReference(activity)
                currentDialog = dialog

                val showTask = Runnable {
                    try {
                        val host = hostActivityRef?.get()
                        if (currentDialog === dialog && host != null && !host.isFinishing && !host.isDestroyed) {
                            dialog.show()
                            mainHandler.removeCallbacks(autoTimeoutRunnable)
                            mainHandler.postDelayed(autoTimeoutRunnable, HARD_TIMEOUT_MS)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error showing dialog on UI thread", e)
                        dismiss()
                    }
                }

                if (Looper.myLooper() == Looper.getMainLooper()) {
                    showTask.run()
                } else {
                    mainHandler.post(showTask)
                }
                dialog
            } catch (e: Exception) {
                Log.e(TAG, "Error creating AdLoadingDialog", e)
                null
            }
        }

        fun dismiss() {
            mainHandler.removeCallbacks(autoTimeoutRunnable)
            val dialogToDismiss = currentDialog ?: return
            currentDialog = null
            hostActivityRef = null

            val dismissRunnable = Runnable {
                try {
                    if (dialogToDismiss.isShowing) {
                        dialogToDismiss.dismiss()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error dismissing dialog", e)
                }
            }

            if (Looper.myLooper() == Looper.getMainLooper()) {
                dismissRunnable.run()
            } else {
                mainHandler.post(dismissRunnable)
            }
        }
    }
}
