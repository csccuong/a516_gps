package com.geotrack.phonelocation.gpstracker.ui.paywall

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Dialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs
import com.geotrack.phonelocation.gpstracker.billing.IapCatalog
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionState
import com.geotrack.phonelocation.gpstracker.databinding.DialogPremiumPopupBinding
import com.geotrack.phonelocation.gpstracker.ui.common.NoInternetDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * 20% OFF First-24h Premium Offer Popup matching Figma (`Premium` section popup).
 *
 * Features a prominent live-animated HH : MM : SS countdown block aligned with the exact
 * remaining 24h offer window, blinking live dot & colons, and subtle seconds tick feedback.
 */
object PremiumOfferPopupDialog {

    private const val PREF_NAME = "gpstracker_premium_popup_prefs"
    private const val KEY_AUTO_SHOWN_ONCE = "auto_shown_welcome_20_off"

    private var activeDialogRef: WeakReference<Dialog>? = null

    fun shouldAutoShowWelcomeOffer(activity: AppCompatActivity): Boolean {
        if (!RemoteConfigs.featureConfig().showWelcomeSalePopup) return false
        if (SubscriptionManager.isPro) return false
        if (!SubscriptionManager.is24hSaleActiveNow()) return false
        val prefs = activity.getSharedPreferences(PREF_NAME, AppCompatActivity.MODE_PRIVATE)
        return !prefs.getBoolean(KEY_AUTO_SHOWN_ONCE, false)
    }

    fun markAutoShownWelcomeOffer(activity: AppCompatActivity) {
        activity.getSharedPreferences(PREF_NAME, AppCompatActivity.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_SHOWN_ONCE, true)
            .apply()
    }

    fun show(
        activity: AppCompatActivity,
        onDismiss: (() -> Unit)? = null
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        activeDialogRef?.get()?.let { existing ->
            if (existing.isShowing) return existing
        }

        SubscriptionManager.initialize(activity)

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val binding = DialogPremiumPopupBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)

        dialog.window?.let { win ->
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val marginPx = (20 * activity.resources.displayMetrics.density).toInt()
            val widthPx = (activity.resources.displayMetrics.widthPixels - marginPx * 2)
                .coerceAtMost((372 * activity.resources.displayMetrics.density).toInt())
            win.setLayout(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        fun bindState(state: SubscriptionState) {
            val saleSpec = IapCatalog.saleMonthlyPlanFor(state.marketTier)
            val saleInfo = state.planInfo(saleSpec)
            val stdSpec = IapCatalog.standardMonthlyPlanFor(state.marketTier)
            val stdInfo = state.planInfo(stdSpec)

            val originalMonthly = saleInfo.originalMonthlyPrice ?: stdInfo.formattedPrice
            val cleanPerWeek = saleInfo.perWeekLabel.removePrefix("~").trim()

            binding.tvPopupOriginalPrice.text =
                activity.getString(R.string.popup_price_month, originalMonthly)
            binding.tvPopupOriginalPrice.paintFlags =
                binding.tvPopupOriginalPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG

            binding.tvPopupPerWeek.text = cleanPerWeek
            binding.tvPopupMonthlyPrice.text =
                activity.getString(R.string.popup_price_month, saleInfo.formattedPrice)
            binding.tvPopupBilledCaption.text =
                activity.getString(R.string.popup_billed_caption, saleInfo.formattedPrice)
        }

        var lastRenderedSec = -1L
        var lastRenderedMin = -1L
        var lastRenderedHour = -1L
        var colonVisible = true

        fun pulseUnit(view: TextView) {
            view.animate().cancel()
            view.scaleX = 0.90f
            view.scaleY = 0.90f
            view.alpha = 0.85f
            view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        fun renderCountdown(animateTick: Boolean): Boolean {
            val remainingMs = SubscriptionManager.getSaleRemainingMs()
            if (remainingMs <= 0L) {
                binding.llPopupCountdownPill.visibility = View.GONE
                return false
            }
            binding.llPopupCountdownPill.visibility = View.VISIBLE
            val (hours, minutes, seconds) = IapCatalog.splitCountdown(remainingMs)

            binding.tvCountdownHours.text = String.format(Locale.US, "%02d", hours)
            binding.tvCountdownMinutes.text = String.format(Locale.US, "%02d", minutes)
            binding.tvCountdownSeconds.text = String.format(Locale.US, "%02d", seconds)

            if (animateTick) {
                if (seconds != lastRenderedSec) pulseUnit(binding.tvCountdownSeconds)
                if (minutes != lastRenderedMin) pulseUnit(binding.tvCountdownMinutes)
                if (hours != lastRenderedHour) pulseUnit(binding.tvCountdownHours)
                colonVisible = !colonVisible
                val colonAlpha = if (colonVisible) 1f else 0.28f
                binding.tvCountdownColon1.animate().alpha(colonAlpha).setDuration(180L).start()
                binding.tvCountdownColon2.animate().alpha(colonAlpha).setDuration(180L).start()
            }

            lastRenderedHour = hours
            lastRenderedMin = minutes
            lastRenderedSec = seconds
            return true
        }

        // Subtle continuous pulse on the live red dot & 20% OFF seal to draw attention
        val dotPulseAnim = AnimatorSet().apply {
            val alpha = ObjectAnimator.ofFloat(binding.dotCountdownLive, View.ALPHA, 1f, 0.28f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 650L
            }
            val scaleX = ObjectAnimator.ofFloat(binding.dotCountdownLive, View.SCALE_X, 1f, 1.35f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 650L
            }
            val scaleY = ObjectAnimator.ofFloat(binding.dotCountdownLive, View.SCALE_Y, 1f, 1.35f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 650L
            }
            playTogether(alpha, scaleX, scaleY)
        }

        val sealPulseAnim = AnimatorSet().apply {
            val sx = ObjectAnimator.ofFloat(binding.badgePopup20Off, View.SCALE_X, 1f, 1.07f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 900L
            }
            val sy = ObjectAnimator.ofFloat(binding.badgePopup20Off, View.SCALE_Y, 1f, 1.07f).apply {
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                duration = 900L
            }
            playTogether(sx, sy)
        }

        bindState(SubscriptionManager.state.value)
        renderCountdown(animateTick = false)

        binding.btnClosePopup.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnPopupCta.setOnClickListener {
            if (NoInternetDialog.showIfOffline(activity)) return@setOnClickListener
            val saleSpec = IapCatalog.saleMonthlyPlanFor(SubscriptionManager.state.value.marketTier)
            SubscriptionManager.launchPurchase(activity, saleSpec.productId) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.paywall_billing_unavailable),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        // Show dialog FIRST so dialog.isShowing is true when the live ticker coroutine starts!
        var collectJob: Job? = null
        dialog.setOnDismissListener {
            collectJob?.cancel()
            dotPulseAnim.cancel()
            sealPulseAnim.cancel()
            binding.tvCountdownHours.animate().cancel()
            binding.tvCountdownMinutes.animate().cancel()
            binding.tvCountdownSeconds.animate().cancel()
            binding.tvCountdownColon1.animate().cancel()
            binding.tvCountdownColon2.animate().cancel()
            if (activeDialogRef?.get() === dialog) {
                activeDialogRef = null
            }
            onDismiss?.invoke()
        }

        activeDialogRef = WeakReference(dialog)
        dialog.show()
        dotPulseAnim.start()
        sealPulseAnim.start()

        collectJob = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    SubscriptionManager.state.collect { state ->
                        if (!dialog.isShowing) return@collect
                        if (state.isPro) {
                            dialog.dismiss()
                        } else {
                            bindState(state)
                        }
                    }
                }
                launch {
                    var firstLoop = true
                    while (isActive && dialog.isShowing) {
                        val remainingMs = SubscriptionManager.getSaleRemainingMs()
                        if (remainingMs <= 0L) {
                            dialog.dismiss()
                            break
                        }
                        renderCountdown(animateTick = !firstLoop)
                        firstLoop = false
                        // Align cleanly to the next wall-clock second boundary
                        val waitMs = (remainingMs % 1_000L).let { mod ->
                            if (mod in 50L..999L) mod + 20L else 1_000L
                        }
                        delay(waitMs)
                    }
                }
            }
        }

        return dialog
    }
}
