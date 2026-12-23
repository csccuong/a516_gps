package com.geotrack.phonelocation.gpstracker.ui.common

import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.databinding.ViewLoadingOverlayBinding

/**
 * Lifecycle-bound, non-blocking, timeout-guarded loading overlay attached to an Activity's
 * `android.R.id.content` FrameLayout (zero WindowLeaked risk, zero main-thread blocking).
 *
 * Safeguards:
 * - Optional grace delay (`graceDelayMs`) prevents jarring flashes when cached data loads instantly.
 * - Mandatory hard timeout (`maxDurationMs`) guarantees the overlay can NEVER spin forever.
 * - Automatically cleans up animators and detaches on `ON_STOP` / `ON_DESTROY`.
 */
class LoadingOverlay(
    private val activity: ComponentActivity
) : DefaultLifecycleObserver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var binding: ViewLoadingOverlayBinding? = null
    private var activeToken: Long = 0L
    private var pendingShowRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null

    init {
        activity.lifecycle.addObserver(this)
    }

    fun show(
        message: String = activity.getString(R.string.loading_default),
        graceDelayMs: Long = 100L,
        maxDurationMs: Long = DEFAULT_MAX_DURATION_MS,
        onTimeout: (() -> Unit)? = null
    ): Long {
        val token = ++activeToken
        cancelTimers()

        val clampedMax = maxDurationMs.coerceIn(1_500L, HARD_CEILING_DURATION_MS)
        val timeoutAction = Runnable {
            if (activeToken == token) {
                hideInternal(immediate = false)
                onTimeout?.invoke()
            }
        }
        timeoutRunnable = timeoutAction
        mainHandler.postDelayed(timeoutAction, clampedMax)

        val showAction = Runnable {
            if (activeToken != token || activity.isFinishing || activity.isDestroyed) return@Runnable
            showInternal(message)
        }
        pendingShowRunnable = showAction
        if (graceDelayMs <= 0L) {
            mainHandler.post(showAction)
        } else {
            mainHandler.postDelayed(showAction, graceDelayMs)
        }
        return token
    }

    fun dismiss(token: Long? = null) {
        if (token != null && token != activeToken) return
        activeToken++
        cancelTimers()
        mainHandler.post { hideInternal(immediate = false) }
    }

    private fun showInternal(message: String) {
        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val b = binding ?: ViewLoadingOverlayBinding.inflate(
            LayoutInflater.from(activity),
            contentRoot,
            false
        ).also { created ->
            created.rootLoadingOverlay.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            binding = created
        }

        b.tvLoadingMessage.text = message
        if (b.rootLoadingOverlay.parent == null) {
            contentRoot.addView(b.rootLoadingOverlay)
        }
        b.rootLoadingOverlay.visibility = View.VISIBLE
        b.rootLoadingOverlay.animate().cancel()
        b.cardLoadingBox.animate().cancel()

        b.rootLoadingOverlay.alpha = 0f
        b.cardLoadingBox.scaleX = 0.92f
        b.cardLoadingBox.scaleY = 0.92f
        b.radarLoader.startAnimation()

        b.rootLoadingOverlay.animate()
            .alpha(1f)
            .setDuration(180L)
            .start()
        b.cardLoadingBox.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200L)
            .start()
    }

    private fun hideInternal(immediate: Boolean) {
        val b = binding ?: return
        if (b.rootLoadingOverlay.parent == null) return

        b.rootLoadingOverlay.animate().cancel()
        b.cardLoadingBox.animate().cancel()

        if (immediate) {
            b.radarLoader.stopAnimation()
            (b.rootLoadingOverlay.parent as? ViewGroup)?.removeView(b.rootLoadingOverlay)
            return
        }

        b.rootLoadingOverlay.animate()
            .alpha(0f)
            .setDuration(150L)
            .withEndAction {
                b.radarLoader.stopAnimation()
                (b.rootLoadingOverlay.parent as? ViewGroup)?.removeView(b.rootLoadingOverlay)
            }
            .start()
    }

    private fun cancelTimers() {
        pendingShowRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingShowRunnable = null
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    override fun onStop(owner: LifecycleOwner) {
        activeToken++
        cancelTimers()
        hideInternal(immediate = true)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        activeToken++
        cancelTimers()
        hideInternal(immediate = true)
        binding = null
        owner.lifecycle.removeObserver(this)
    }

    companion object {
        const val DEFAULT_MAX_DURATION_MS = 8_000L
        private const val HARD_CEILING_DURATION_MS = 12_000L
    }
}
