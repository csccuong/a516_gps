package com.geotrack.phonelocation.gpstracker.ui.common

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.databinding.DialogActionBinding

/**
 * Reusable custom-view popup matching the Figma design system.
 * Replaces all default Android `AlertDialog` instances across the app with:
 * - 26dp rounded pure-white card + smooth 58% dim backdrop + subtle pop-in animation
 * - Dual-ring tonal icon badge (PRIMARY / WARNING / PRO / DANGER)
 * - Optional PRO badge tag, boxed bullet summary, or styled input field (for nicknames)
 * - Clean vertical hierarchy: Primary pill CTA, optional Secondary pill CTA, optional Tertiary dismiss CTA
 */
object AppActionDialog {

    enum class Tone {
        PRIMARY,
        WARNING,
        PRO,
        DANGER
    }

    data class Config(
        val tone: Tone = Tone.PRIMARY,
        @DrawableRes val iconRes: Int,
        val applyIconTint: Boolean = true,
        val tagText: String? = null,
        val title: String? = null,
        val message: String,
        val useBoxedMessage: Boolean = false,
        val primaryText: String,
        val showPrimaryCrown: Boolean = false,
        val onPrimary: (() -> Unit)? = null,
        val secondaryText: String? = null,
        val onSecondary: (() -> Unit)? = null,
        val tertiaryText: String? = null,
        val onTertiary: (() -> Unit)? = null,
        val cancelable: Boolean = true,
        val showCloseButton: Boolean = true
    )

    data class InputConfig(
        @DrawableRes val iconRes: Int,
        val title: String,
        val message: String,
        val hint: String,
        val initialText: String = "",
        val primaryText: String,
        val secondaryText: String,
        val onSubmit: (String) -> Unit
    )

    fun show(activity: Activity, config: Config): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val dialog = createBaseDialog(activity, config.cancelable)
        val binding = DialogActionBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(binding.root)

        applyTone(activity, binding, config.tone, config.iconRes, config.applyIconTint)

        if (!config.tagText.isNullOrBlank()) {
            binding.tvDialogTag.text = config.tagText
            binding.tvDialogTag.visibility = View.VISIBLE
        } else {
            binding.tvDialogTag.visibility = View.GONE
        }

        if (!config.title.isNullOrBlank()) {
            binding.tvDialogTitle.text = config.title
            binding.tvDialogTitle.visibility = View.VISIBLE
        } else {
            binding.tvDialogTitle.visibility = View.GONE
        }

        if (config.useBoxedMessage) {
            binding.tvDialogMessage.visibility = View.GONE
            binding.tvDialogBoxedMessage.text = config.message
            binding.tvDialogBoxedMessage.visibility = View.VISIBLE
        } else {
            binding.tvDialogBoxedMessage.visibility = View.GONE
            binding.tvDialogMessage.text = config.message
            binding.tvDialogMessage.visibility = View.VISIBLE
        }

        binding.btnDialogClose.visibility = if (config.cancelable && config.showCloseButton) View.VISIBLE else View.GONE
        binding.btnDialogClose.setOnClickListener { dialog.dismiss() }

        binding.tvDialogPrimary.text = config.primaryText
        binding.ivDialogPrimaryIcon.visibility = if (config.showPrimaryCrown) View.VISIBLE else View.GONE
        binding.btnDialogPrimary.setOnClickListener {
            dialog.dismiss()
            config.onPrimary?.invoke()
        }

        if (!config.secondaryText.isNullOrBlank()) {
            binding.btnDialogSecondary.text = config.secondaryText
            binding.btnDialogSecondary.visibility = View.VISIBLE
            binding.btnDialogSecondary.setOnClickListener {
                dialog.dismiss()
                config.onSecondary?.invoke()
            }
        } else {
            binding.btnDialogSecondary.visibility = View.GONE
        }

        if (!config.tertiaryText.isNullOrBlank()) {
            binding.tvDialogTertiary.text = config.tertiaryText
            binding.tvDialogTertiary.visibility = View.VISIBLE
            binding.tvDialogTertiary.setOnClickListener {
                dialog.dismiss()
                config.onTertiary?.invoke()
            }
        } else {
            binding.tvDialogTertiary.visibility = View.GONE
        }

        configureWindow(activity, dialog, binding.rootActionDialogCard, adjustForKeyboard = false)
        dialog.show()
        animateEntrance(binding.rootActionDialogCard, binding.flDialogIconBadge)
        return dialog
    }

    fun showInput(activity: Activity, config: InputConfig): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        val dialog = createBaseDialog(activity, cancelable = true)
        val binding = DialogActionBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(binding.root)

        applyTone(activity, binding, Tone.PRIMARY, config.iconRes, applyIconTint = true)

        binding.tvDialogTitle.text = config.title
        binding.tvDialogTitle.visibility = View.VISIBLE
        binding.tvDialogMessage.text = config.message
        binding.tvDialogMessage.visibility = View.VISIBLE
        binding.tvDialogBoxedMessage.visibility = View.GONE
        binding.tvDialogTag.visibility = View.GONE

        binding.llDialogInputContainer.visibility = View.VISIBLE
        binding.edtDialogInput.hint = config.hint
        binding.edtDialogInput.setText(config.initialText)
        binding.edtDialogInput.setSelection(config.initialText.length)
        binding.btnDialogInputClear.visibility = if (config.initialText.isNotEmpty()) View.VISIBLE else View.GONE

        binding.edtDialogInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.btnDialogInputClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        binding.btnDialogInputClear.setOnClickListener {
            binding.edtDialogInput.setText("")
        }

        val submitAction = {
            val value = binding.edtDialogInput.text?.toString().orEmpty()
            dialog.dismiss()
            config.onSubmit(value)
        }

        binding.edtDialogInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitAction()
                true
            } else {
                false
            }
        }

        binding.btnDialogClose.visibility = View.VISIBLE
        binding.btnDialogClose.setOnClickListener { dialog.dismiss() }

        binding.tvDialogPrimary.text = config.primaryText
        binding.btnDialogPrimary.setOnClickListener { submitAction() }

        binding.btnDialogSecondary.text = config.secondaryText
        binding.btnDialogSecondary.visibility = View.VISIBLE
        binding.btnDialogSecondary.setOnClickListener { dialog.dismiss() }

        binding.tvDialogTertiary.visibility = View.GONE

        configureWindow(activity, dialog, binding.rootActionDialogCard, adjustForKeyboard = true)
        dialog.show()
        animateEntrance(binding.rootActionDialogCard, binding.flDialogIconBadge)
        binding.edtDialogInput.requestFocus()
        return dialog
    }

    private fun createBaseDialog(activity: Activity, cancelable: Boolean): Dialog {
        return Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(cancelable)
            setCanceledOnTouchOutside(cancelable)
        }
    }

    private fun applyTone(
        activity: Activity,
        binding: DialogActionBinding,
        tone: Tone,
        @DrawableRes iconRes: Int,
        applyIconTint: Boolean
    ) {
        binding.ivDialogIcon.setImageResource(iconRes)
        when (tone) {
            Tone.PRIMARY -> {
                binding.flDialogIconBadge.setBackgroundResource(R.drawable.bg_dialog_badge_primary)
                binding.ivDialogIcon.imageTintList = if (applyIconTint) {
                    ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.app_primary))
                } else {
                    null
                }
                binding.btnDialogPrimary.setBackgroundResource(R.drawable.bg_primary_button)
                binding.btnDialogSecondary.setBackgroundResource(R.drawable.bg_secondary_button)
                binding.btnDialogSecondary.setTextColor(ContextCompat.getColor(activity, R.color.app_primary))
            }
            Tone.WARNING -> {
                binding.flDialogIconBadge.setBackgroundResource(R.drawable.bg_dialog_badge_warning)
                binding.ivDialogIcon.imageTintList = if (applyIconTint) {
                    ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.pro_gold_text))
                } else {
                    null
                }
                binding.btnDialogPrimary.setBackgroundResource(R.drawable.bg_primary_button)
                binding.btnDialogSecondary.setBackgroundResource(R.drawable.bg_secondary_button)
                binding.btnDialogSecondary.setTextColor(ContextCompat.getColor(activity, R.color.app_primary))
            }
            Tone.PRO -> {
                binding.flDialogIconBadge.setBackgroundResource(R.drawable.bg_dialog_badge_pro)
                binding.ivDialogIcon.imageTintList = if (applyIconTint) {
                    ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.pro_gold_text))
                } else {
                    null
                }
                binding.btnDialogPrimary.setBackgroundResource(R.drawable.bg_primary_button)
                binding.btnDialogSecondary.setBackgroundResource(R.drawable.bg_secondary_button)
                binding.btnDialogSecondary.setTextColor(ContextCompat.getColor(activity, R.color.app_primary))
            }
            Tone.DANGER -> {
                binding.flDialogIconBadge.setBackgroundResource(R.drawable.bg_dialog_badge_danger)
                binding.ivDialogIcon.imageTintList = if (applyIconTint) {
                    ColorStateList.valueOf(ContextCompat.getColor(activity, R.color.status_red))
                } else {
                    null
                }
                binding.btnDialogPrimary.setBackgroundResource(R.drawable.bg_danger_button)
                binding.btnDialogSecondary.setBackgroundResource(R.drawable.bg_neutral_button)
                binding.btnDialogSecondary.setTextColor(ContextCompat.getColor(activity, R.color.app_text_primary))
            }
        }
    }

    private fun configureWindow(
        activity: Activity,
        dialog: Dialog,
        rootCard: View,
        adjustForKeyboard: Boolean
    ) {
        val dm = activity.resources.displayMetrics
        val horizontalMarginPx = (24 * dm.density).toInt() * 2
        val maxCardWidthPx = (376 * dm.density).toInt()
        val targetWidth = (dm.widthPixels - horizontalMarginPx).coerceAtMost(maxCardWidthPx)

        // Cap scroll height for long messages so buttons always stay comfortably on screen
        val maxScrollPx = (dm.heightPixels * 0.36f).toInt()
        rootCard.findViewById<View>(R.id.svDialogMessage)?.let { sv ->
            sv.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
                if (bottom - top > maxScrollPx && v.layoutParams.height != maxScrollPx) {
                    v.layoutParams = v.layoutParams.apply { height = maxScrollPx }
                }
            }
        }

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.58f)
            if (adjustForKeyboard) {
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
    }

    private fun animateEntrance(card: View, badge: View) {
        card.alpha = 0f
        card.scaleX = 0.90f
        card.scaleY = 0.90f
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(OvershootInterpolator(1.05f))
            .start()

        badge.scaleX = 0.72f
        badge.scaleY = 0.72f
        badge.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(50L)
            .setDuration(260L)
            .setInterpolator(OvershootInterpolator(1.4f))
            .start()
    }
}
