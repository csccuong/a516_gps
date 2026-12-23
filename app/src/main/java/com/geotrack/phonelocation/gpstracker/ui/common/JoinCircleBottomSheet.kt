package com.geotrack.phonelocation.gpstracker.ui.common

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.databinding.DialogJoinCircleBinding
import com.geotrack.phonelocation.gpstracker.util.QrCodeUtils
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Dedicated Bottom Sheet for joining a Circle by 6-character Invite Code or QR Scan.
 *
 * Isolating Join Circle inside its own `BottomSheetDialog` keeps the underlying Google Map,
 * top overlay, map controls, and dark bottom navigation bar completely stationary when the
 * keyboard opens (zero ugly panning/squashing of the map screen).
 */
class JoinCircleBottomSheet(
    private val activity: Activity,
    private val onSubmitCode: (code: String, shareLocation: Boolean, sheet: JoinCircleBottomSheet) -> Unit,
    private val onScanQrRequested: (sheet: JoinCircleBottomSheet) -> Unit,
    private val onDismissed: () -> Unit = {}
) {

    private var dialog: BottomSheetDialog? = null
    private var binding: DialogJoinCircleBinding? = null
    private var otpViews: List<TextView> = emptyList()
    private var isUpdatingText = false
    private var isLoading = false
    private var hasErrorState = false

    private val handler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null

    val isShowing: Boolean
        get() = dialog?.isShowing == true

    fun currentShareLocationPreference(): Boolean {
        return binding?.switchJoinShareLocation?.isChecked ?: true
    }

    fun show(prefilledCode: String? = null, autoOpenKeyboard: Boolean = false) {
        if (activity.isFinishing || activity.isDestroyed) return
        dismiss()

        val sheetDialog = BottomSheetDialog(activity)
        val b = DialogJoinCircleBinding.inflate(LayoutInflater.from(activity))
        sheetDialog.setContentView(b.root)
        sheetDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheetDialog.behavior.skipCollapsed = true
        sheetDialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        sheetDialog.setOnShowListener {
            sheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(Color.TRANSPARENT)
        }
        sheetDialog.setOnDismissListener {
            cancelTimeoutWatchdog()
            dialog = null
            binding = null
            otpViews = emptyList()
            isLoading = false
            onDismissed()
        }

        dialog = sheetDialog
        binding = b
        otpViews = listOf(b.tvOtp0, b.tvOtp1, b.tvOtp2, b.tvOtp3, b.tvOtp4, b.tvOtp5)

        b.btnJoinSheetClose.setOnClickListener {
            if (!isLoading) dismiss()
        }

        b.edtJoinHiddenCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (isUpdatingText) return
                val raw = s?.toString().orEmpty()
                val normalized = normalizeInputCode(raw)
                if (normalized != raw) {
                    isUpdatingText = true
                    b.edtJoinHiddenCode.setText(normalized)
                    b.edtJoinHiddenCode.setSelection(normalized.length)
                    isUpdatingText = false
                }
                clearError()
                renderOtpSlots(normalized)
            }
        })

        b.edtJoinHiddenCode.setOnFocusChangeListener { _, _ ->
            renderOtpSlots(currentCode())
        }

        b.edtJoinHiddenCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptSubmit()
                true
            } else {
                false
            }
        }

        b.flOtpInputBox.setOnClickListener {
            focusCodeInputAndShowKeyboard()
        }

        b.btnJoinClearCode.setOnClickListener {
            if (isLoading) return@setOnClickListener
            setCode("")
            focusCodeInputAndShowKeyboard()
        }

        b.btnJoinPasteCode.setOnClickListener {
            if (isLoading) return@setOnClickListener
            pasteFromClipboard(showErrorIfMissing = true)
        }

        fun renderShareToggleState(shareOn: Boolean) {
            b.tvJoinShareSub.text = activity.getString(
                if (shareOn) R.string.join_share_location_on_sub
                else R.string.join_share_location_off_sub
            )
            val tintColor = ContextCompat.getColor(
                activity,
                if (shareOn) R.color.app_primary else R.color.app_text_secondary
            )
            ImageViewCompat.setImageTintList(b.ivJoinShareIcon, ColorStateList.valueOf(tintColor))
        }
        b.switchJoinShareLocation.isChecked = true
        renderShareToggleState(true)
        b.switchJoinShareLocation.setOnCheckedChangeListener { _, isChecked ->
            renderShareToggleState(isChecked)
        }
        b.cardJoinShareLocation.setOnClickListener {
            if (!isLoading) {
                b.switchJoinShareLocation.isChecked = !b.switchJoinShareLocation.isChecked
            }
        }

        b.btnJoinSubmit.setOnClickListener {
            attemptSubmit()
        }

        b.btnJoinScanQr.setOnClickListener {
            if (isLoading) return@setOnClickListener
            hideKeyboard()
            onScanQrRequested(this)
        }

        val initial = prefilledCode?.let { normalizeInputCode(it) }.orEmpty()
        setCode(initial)
        if (initial.isEmpty()) {
            detectClipboardSuggestion()
        }

        sheetDialog.show()

        if (autoOpenKeyboard && initial.length < CODE_LENGTH) {
            b.edtJoinHiddenCode.postDelayed({ focusCodeInputAndShowKeyboard() }, 160L)
        }
    }

    fun fillCodeAndSubmit(rawInput: String) {
        val code = normalizeInputCode(rawInput)
        if (code.isEmpty()) {
            showInlineError(activity.getString(R.string.err_invalid_code))
            return
        }
        setCode(code)
        if (code.length == CODE_LENGTH) {
            attemptSubmit()
        }
    }

    fun setLoading(loading: Boolean, maxDurationMs: Long = 9_000L, onTimeout: (() -> Unit)? = null) {
        val b = binding ?: return
        isLoading = loading
        cancelTimeoutWatchdog()

        b.edtJoinHiddenCode.isEnabled = !loading
        b.btnJoinScanQr.isEnabled = !loading
        b.btnJoinScanQr.alpha = if (loading) 0.5f else 1f
        b.btnJoinPasteCode.isEnabled = !loading
        b.btnJoinClearCode.isEnabled = !loading
        b.btnJoinSheetClose.isEnabled = !loading
        b.switchJoinShareLocation.isEnabled = !loading
        b.cardJoinShareLocation.isEnabled = !loading
        dialog?.setCancelable(!loading)
        dialog?.setCanceledOnTouchOutside(!loading)

        b.tvJoinSubmitText.visibility = if (loading) View.INVISIBLE else View.VISIBLE
        b.progressJoinSubmit.visibility = if (loading) View.VISIBLE else View.GONE
        if (loading) {
            b.btnJoinSubmit.alpha = 1f
            val r = Runnable {
                if (isLoading) {
                    setLoading(false)
                    showInlineError(activity.getString(R.string.loading_timeout_retry))
                    onTimeout?.invoke()
                }
            }
            timeoutRunnable = r
            handler.postDelayed(r, maxDurationMs)
        } else {
            renderOtpSlots(currentCode())
        }
    }

    fun showInlineError(message: String) {
        val b = binding ?: return
        hasErrorState = true
        b.tvJoinInlineError.text = message
        b.tvJoinInlineError.visibility = View.VISIBLE
        renderOtpSlots(currentCode())
        shakeOtpRow(b.llOtpSlots)
    }

    fun dismiss() {
        cancelTimeoutWatchdog()
        hideKeyboard()
        runCatching { dialog?.dismiss() }
        dialog = null
        binding = null
        otpViews = emptyList()
        isLoading = false
    }

    private fun attemptSubmit() {
        if (isLoading) return
        val code = currentCode()
        if (code.length < CODE_LENGTH) {
            showInlineError(activity.getString(R.string.err_invalid_code))
            focusCodeInputAndShowKeyboard()
            return
        }
        clearError()
        hideKeyboard()
        val shareLocation = binding?.switchJoinShareLocation?.isChecked ?: true
        onSubmitCode(code, shareLocation, this)
    }

    private fun currentCode(): String {
        return binding?.edtJoinHiddenCode?.text?.toString().orEmpty()
    }

    private fun setCode(code: String) {
        val b = binding ?: return
        isUpdatingText = true
        b.edtJoinHiddenCode.setText(code)
        b.edtJoinHiddenCode.setSelection(code.length)
        isUpdatingText = false
        clearError()
        renderOtpSlots(code)
    }

    private fun normalizeInputCode(raw: String): String {
        if (raw.isBlank()) return ""
        // Smart Paste: if user pasted an invite link, QR payload, or full WhatsApp/Zalo message,
        // extract the exact 6-char code instead of truncating the first 6 characters.
        if (raw.length > CODE_LENGTH || raw.contains("code=", ignoreCase = true) || raw.contains("://")) {
            QrCodeUtils.extractInviteCode(raw)?.let { return it }
        }
        val cleaned = raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
        return cleaned.take(CODE_LENGTH)
    }

    private fun renderOtpSlots(code: String) {
        val b = binding ?: return
        val focused = b.edtJoinHiddenCode.hasFocus()
        val activeIdx = code.length.coerceAtMost(CODE_LENGTH - 1)

        otpViews.forEachIndexed { idx, tv ->
            val ch = code.getOrNull(idx)?.toString().orEmpty()
            tv.text = ch
            val bgRes = when {
                hasErrorState -> R.drawable.bg_otp_box_error
                ch.isNotEmpty() -> R.drawable.bg_otp_box_filled
                focused && idx == activeIdx -> R.drawable.bg_otp_box_active
                !focused && idx == 0 && code.isEmpty() -> R.drawable.bg_otp_box_active
                else -> R.drawable.bg_otp_box_empty
            }
            tv.setBackgroundResource(bgRes)
        }

        b.btnJoinClearCode.visibility = if (code.isNotEmpty()) View.VISIBLE else View.GONE
        if (!isLoading) {
            b.btnJoinSubmit.alpha = if (code.length == CODE_LENGTH) 1.0f else 0.45f
        }
        if (code.isNotEmpty()) {
            b.llClipboardChip.visibility = View.GONE
        }
    }

    private fun detectClipboardSuggestion() {
        val b = binding ?: return
        val detected = readInviteCodeFromClipboard() ?: return
        b.tvClipboardChip.text = activity.getString(R.string.paste_detected_code, detected)
        b.llClipboardChip.visibility = View.VISIBLE
        b.llClipboardChip.setOnClickListener {
            if (isLoading) return@setOnClickListener
            setCode(detected)
            b.llClipboardChip.visibility = View.GONE
        }
    }

    private fun pasteFromClipboard(showErrorIfMissing: Boolean) {
        val detected = readInviteCodeFromClipboard()
        if (detected != null) {
            setCode(detected)
            binding?.llClipboardChip?.visibility = View.GONE
        } else if (showErrorIfMissing) {
            showInlineError(activity.getString(R.string.err_invalid_code))
        }
    }

    private fun readInviteCodeFromClipboard(): String? {
        return runCatching {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip
            if (clip == null || clip.itemCount == 0) return null
            val raw = clip.getItemAt(0).coerceToText(activity)?.toString()
            QrCodeUtils.extractInviteCode(raw)
        }.getOrNull()
    }

    private fun clearError() {
        hasErrorState = false
        binding?.tvJoinInlineError?.visibility = View.INVISIBLE
    }

    private fun shakeOtpRow(view: View) {
        ObjectAnimator.ofFloat(
            view,
            View.TRANSLATION_X,
            0f, -14f, 14f, -10f, 10f, -5f, 5f, 0f
        ).apply {
            duration = 340L
            start()
        }
    }

    private fun focusCodeInputAndShowKeyboard() {
        val edit = binding?.edtJoinHiddenCode ?: return
        edit.requestFocus()
        edit.setSelection(edit.text?.length ?: 0)
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val view = binding?.edtJoinHiddenCode ?: return
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun cancelTimeoutWatchdog() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    companion object {
        private const val CODE_LENGTH = 6
    }
}
