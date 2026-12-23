package com.geotrack.phonelocation.gpstracker.ui.common

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.databinding.DialogNoInternetBinding
import com.geotrack.phonelocation.gpstracker.util.NetworkMonitor
import java.lang.ref.WeakReference

/**
 * Global real-time No Internet popup matching the Figma card aesthetic.
 *
 * Managed cleanly from [com.geotrack.phonelocation.gpstracker.app.ApplicationControl]:
 * - Appears automatically on the active app/FO Activity whenever internet drops.
 * - Auto-dismisses immediately the moment connectivity returns.
 * - Dismisses safely on Activity pause/destroy to guarantee zero WindowLeaked crashes.
 */
object NoInternetDialog {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentActivityRef: WeakReference<Activity>? = null
    private var activeDialog: Dialog? = null
    private var activeDialogHost: WeakReference<Activity>? = null
    private var listenerAttached = false

    fun initGlobalObserver() {
        if (listenerAttached) return
        listenerAttached = true
        NetworkMonitor.addOnStateChangeListener { isOnline ->
            mainHandler.post {
                if (isOnline) {
                    dismissCurrent()
                } else {
                    val host = currentActivityRef?.get()
                    if (host != null && isEligibleHost(host)) {
                        showOn(host)
                    }
                }
            }
        }
    }

    fun onActivityResumed(activity: Activity) {
        if (!isEligibleHost(activity)) return
        currentActivityRef = WeakReference(activity)
        val online = NetworkMonitor.refreshNow(activity)
        if (!online) {
            showOn(activity)
        } else {
            dismissCurrent()
        }
    }

    fun onActivityPaused(activity: Activity) {
        if (activeDialogHost?.get() === activity) {
            dismissCurrent()
        }
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    fun onActivityDestroyed(activity: Activity) {
        if (activeDialogHost?.get() === activity) {
            dismissCurrent()
        }
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    /**
     * Explicit guard for network-dependent actions (Manual Refresh, Join Circle, IAP Purchase).
     * Returns `true` if offline and the popup was shown, `false` if online.
     */
    fun showIfOffline(activity: Activity): Boolean {
        if (NetworkMonitor.refreshNow(activity)) return false
        showOn(activity)
        return true
    }

    private fun showOn(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (activeDialog?.isShowing == true && activeDialogHost?.get() === activity) {
            return
        }
        dismissCurrent()

        runCatching {
            val dialog = Dialog(activity)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            val binding = DialogNoInternetBinding.inflate(LayoutInflater.from(activity))
            dialog.setContentView(binding.root)
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)

            dialog.window?.let { win ->
                win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                val marginPx = (24 * activity.resources.displayMetrics.density).toInt()
                val widthPx = (activity.resources.displayMetrics.widthPixels - marginPx * 2)
                    .coerceAtMost((352 * activity.resources.displayMetrics.density).toInt())
                win.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
            }

            binding.btnNoInternetSettings.setOnClickListener {
                openInternetSettings(activity)
            }

            binding.btnNoInternetRetry.setOnClickListener {
                if (NetworkMonitor.refreshNow(activity)) {
                    dismissCurrent()
                } else {
                    binding.tvNoInternetStatus.visibility = View.VISIBLE
                    binding.tvNoInternetStatus.text = activity.getString(R.string.no_internet_still_offline)
                    shakeCard(binding.rootNoInternetCard)
                }
            }

            dialog.setOnDismissListener {
                if (activeDialog === dialog) {
                    activeDialog = null
                    activeDialogHost = null
                }
            }

            activeDialog = dialog
            activeDialogHost = WeakReference(activity)
            dialog.show()
        }
    }

    private fun dismissCurrent() {
        runCatching {
            val dlg = activeDialog
            activeDialog = null
            activeDialogHost = null
            if (dlg != null && dlg.isShowing) {
                dlg.dismiss()
            }
        }
    }

    private fun openInternetSettings(activity: Activity) {
        AdsManager.disableAOA()
        val primaryIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        }
        runCatching {
            activity.startActivity(primaryIntent)
        }.onFailure {
            runCatching {
                activity.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }.onFailure {
                runCatching {
                    activity.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
    }

    private fun shakeCard(view: View) {
        view.animate().cancel()
        view.translationX = 0f
        view.animate()
            .translationX(-14f)
            .setDuration(55L)
            .withEndAction {
                view.animate()
                    .translationX(14f)
                    .setDuration(55L)
                    .withEndAction {
                        view.animate()
                            .translationX(-8f)
                            .setDuration(45L)
                            .withEndAction {
                                view.animate()
                                    .translationX(0f)
                                    .setDuration(45L)
                                    .start()
                            }
                            .start()
                    }
                    .start()
            }
            .start()
    }

    private fun isEligibleHost(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val name = activity.javaClass.name
        return name.startsWith("com.geotrack.phonelocation.gpstracker.") ||
            name.startsWith("com.cscmobi.libraryads.")
    }
}
