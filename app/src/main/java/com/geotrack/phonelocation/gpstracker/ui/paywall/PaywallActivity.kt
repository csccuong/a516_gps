package com.geotrack.phonelocation.gpstracker.ui.paywall

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.geotrack.phonelocation.gpstracker.R
import com.geotrack.phonelocation.gpstracker.ads.AdsManager
import com.geotrack.phonelocation.gpstracker.billing.IapCatalog
import com.geotrack.phonelocation.gpstracker.billing.PaywallMode
import com.geotrack.phonelocation.gpstracker.billing.PlanPeriod
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionState
import com.geotrack.phonelocation.gpstracker.databinding.ActivityPaywallBinding
import com.geotrack.phonelocation.gpstracker.ui.app.AppMainActivity
import com.geotrack.phonelocation.gpstracker.ui.common.LoadingOverlay
import com.geotrack.phonelocation.gpstracker.ui.common.NoInternetDialog
import com.geotrack.phonelocation.gpstracker.util.LocaleHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PaywallActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPaywallBinding
    private lateinit var loadingOverlay: LoadingOverlay

    private var paywallMode: PaywallMode = PaywallMode.IN_APP
    private var launchMainOnClose: Boolean = false
    private var selectedPeriod: PlanPeriod = PlanPeriod.MONTHLY

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocaleHelper.applySavedLocale(this)
        SubscriptionManager.initialize(this)

        paywallMode = intent.getStringExtra(EXTRA_MODE)?.let {
            runCatching { PaywallMode.valueOf(it) }.getOrNull()
        } ?: PaywallMode.IN_APP
        launchMainOnClose = intent.getBooleanExtra(EXTRA_LAUNCH_MAIN_ON_CLOSE, false)

        if (paywallMode == PaywallMode.POST_ONBOARDING) {
            SubscriptionManager.markPostOnboardingPaywallShown(this)
        }

        binding = ActivityPaywallBinding.inflate(layoutInflater)
        setContentView(binding.root)

        loadingOverlay = LoadingOverlay(this)
        setupEdgeToEdgeInsets()
        AdsManager.disableAOA()
        styleTitleHighlight()
        setupClicks()
        setupBackHandler()
        observeSubscription()
        startCountdownTicker()
    }

    private fun setupEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        val dp12 = (12 * resources.displayMetrics.density).toInt()
        val dp15 = (15 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            (binding.btnClosePaywall.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp12
                binding.btnClosePaywall.layoutParams = lp
            }
            (binding.tvSaleCountdownPill.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = sysBars.top + dp15
                binding.tvSaleCountdownPill.layoutParams = lp
            }
            v.setPadding(v.paddingLeft, 0, v.paddingRight, sysBars.bottom)
            insets
        }
    }

    override fun onPause() {
        loadingOverlay.dismiss()
        super.onPause()
    }

    override fun onDestroy() {
        AdsManager.enableAOA()
        super.onDestroy()
    }

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                closePaywall()
            }
        })
    }

    private fun closePaywall() {
        if (launchMainOnClose) {
            val shouldOfferWelcomePopup =
                paywallMode == PaywallMode.POST_ONBOARDING && !SubscriptionManager.isPro
            startActivity(
                Intent(this, AppMainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(AppMainActivity.EXTRA_SHOW_WELCOME_OFFER_POPUP, shouldOfferWelcomePopup)
                }
            )
        }
        finish()
    }

    private fun styleTitleHighlight() {
        val raw = getString(R.string.paywall_title)
        val spannable = SpannableString(raw)
        val proIndex = raw.indexOf("PRO", ignoreCase = true)
        if (proIndex >= 0) {
            spannable.setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this, R.color.app_primary)),
                proIndex,
                proIndex + 3,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            spannable.setSpan(
                StyleSpan(Typeface.BOLD_ITALIC),
                proIndex,
                proIndex + 3,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        binding.tvPaywallTitle.text = spannable
    }

    private fun setupClicks() {
        binding.btnClosePaywall.setOnClickListener { closePaywall() }

        binding.cardPlanMonthly.setOnClickListener {
            selectedPeriod = PlanPeriod.MONTHLY
            renderPlans(SubscriptionManager.state.value)
        }

        binding.cardPlanWeekly.setOnClickListener {
            selectedPeriod = PlanPeriod.WEEKLY
            renderPlans(SubscriptionManager.state.value)
        }

        binding.btnPaywallCta.setOnClickListener {
            if (NoInternetDialog.showIfOffline(this)) return@setOnClickListener
            val state = SubscriptionManager.state.value
            val (monthlySpec, weeklySpec) = IapCatalog.resolvePaywallPlans(
                tier = state.marketTier,
                mode = paywallMode,
                is24hSaleActive = state.is24hSaleActive
            )
            val chosenSpec = if (selectedPeriod == PlanPeriod.MONTHLY) monthlySpec else weeklySpec
            val token = loadingOverlay.show(
                message = getString(R.string.loading_opening_billing),
                graceDelayMs = 80L,
                maxDurationMs = 4_000L
            )
            SubscriptionManager.launchPurchase(this, chosenSpec.productId) {
                loadingOverlay.dismiss(token)
                Toast.makeText(
                    this,
                    getString(R.string.paywall_billing_unavailable),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.tvRestorePurchase.setOnClickListener {
            if (NoInternetDialog.showIfOffline(this)) return@setOnClickListener
            val token = loadingOverlay.show(
                message = getString(R.string.loading_restoring_purchase),
                graceDelayMs = 80L,
                maxDurationMs = 6_000L,
                onTimeout = {
                    Toast.makeText(this, getString(R.string.loading_timeout_retry), Toast.LENGTH_SHORT).show()
                }
            )
            SubscriptionManager.refreshPurchases { isPro ->
                runOnUiThread {
                    loadingOverlay.dismiss(token)
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    val msg = if (isPro) {
                        getString(R.string.paywall_restored_pro)
                    } else {
                        getString(R.string.paywall_no_active_sub)
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    if (isPro) closePaywall()
                }
            }
        }

        binding.tvPaywallPrivacy.setOnClickListener { openPolicyUrl() }
        binding.tvPaywallTerms.setOnClickListener { openPolicyUrl() }
    }

    private fun observeSubscription() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SubscriptionManager.state.collect { state ->
                    renderPlans(state)
                    if (state.isPro) {
                        closePaywall()
                    }
                }
            }
        }
    }

    private fun startCountdownTicker() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    val showSale = paywallMode == PaywallMode.IN_APP && SubscriptionManager.is24hSaleActiveNow()
                    if (showSale) {
                        val remaining = SubscriptionManager.getSaleRemainingMs()
                        binding.tvSaleCountdownPill.visibility = View.VISIBLE
                        binding.tvSaleCountdownPill.text = getString(
                            R.string.paywall_sale_timer,
                            IapCatalog.formatCountdown(remaining)
                        )
                    } else {
                        binding.tvSaleCountdownPill.visibility = View.GONE
                    }
                    delay(1000L)
                }
            }
        }
    }

    private fun renderPlans(state: SubscriptionState) {
        val showSale = paywallMode == PaywallMode.IN_APP && state.is24hSaleActive
        val (monthlySpec, weeklySpec) = IapCatalog.resolvePaywallPlans(
            tier = state.marketTier,
            mode = paywallMode,
            is24hSaleActive = showSale
        )
        val monthlyInfo = state.planInfo(monthlySpec)
        val weeklyInfo = state.planInfo(weeklySpec)

        // Header subtitle & 24h countdown visibility
        if (showSale) {
            binding.tvPaywallSubtitle.text = getString(R.string.paywall_sub_sale)
            binding.tvSaleCountdownPill.visibility = View.VISIBLE
            binding.tvSaleCountdownPill.text = getString(
                R.string.paywall_sale_timer,
                IapCatalog.formatCountdown(SubscriptionManager.getSaleRemainingMs())
            )
        } else {
            binding.tvPaywallSubtitle.text = getString(R.string.paywall_sub)
            binding.tvSaleCountdownPill.visibility = View.GONE
        }

        // Monthly Plan card
        binding.tvMonthlyPrice.text = monthlyInfo.formattedPrice
        binding.tvMonthlyPerWeek.text = monthlyInfo.perWeekLabel
        if (monthlySpec.isSale20) {
            binding.tvMonthlyBadge.text = getString(R.string.badge_save_20)
            binding.tvMonthlyBadge.setBackgroundResource(R.drawable.bg_sale_badge)
            if (!monthlyInfo.originalMonthlyPrice.isNullOrBlank()) {
                binding.tvMonthlyOriginalPrice.visibility = View.VISIBLE
                binding.tvMonthlyOriginalPrice.text = monthlyInfo.originalMonthlyPrice
                binding.tvMonthlyOriginalPrice.paintFlags =
                    binding.tvMonthlyOriginalPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else {
                binding.tvMonthlyOriginalPrice.visibility = View.GONE
            }
        } else {
            binding.tvMonthlyBadge.text = getString(R.string.badge_best_value)
            binding.tvMonthlyBadge.setBackgroundResource(R.drawable.bg_primary_button)
            binding.tvMonthlyOriginalPrice.visibility = View.GONE
        }

        // Weekly Plan card
        binding.tvWeeklyPrice.text = weeklyInfo.formattedPrice
        binding.tvWeeklyPerWeek.text = weeklyInfo.perWeekLabel

        // Selection visual state + CTA + Direct Payment summary
        val monthlySelected = selectedPeriod == PlanPeriod.MONTHLY
        binding.cardPlanMonthly.setBackgroundResource(
            if (monthlySelected) R.drawable.bg_plan_selected else R.drawable.bg_plan_default
        )
        binding.ivRadioMonthly.setImageResource(
            if (monthlySelected) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
        )
        binding.cardPlanWeekly.setBackgroundResource(
            if (!monthlySelected) R.drawable.bg_plan_selected else R.drawable.bg_plan_default
        )
        binding.ivRadioWeekly.setImageResource(
            if (!monthlySelected) R.drawable.ic_radio_checked else R.drawable.ic_radio_unchecked
        )

        if (monthlySelected) {
            binding.tvPaywallBillingNote.text =
                getString(R.string.billing_note_monthly, monthlyInfo.formattedPrice)
            binding.btnPaywallCta.text = if (monthlySpec.isSale20) {
                getString(R.string.paywall_cta_sale, monthlyInfo.formattedPrice)
            } else {
                getString(R.string.paywall_cta_monthly, monthlyInfo.formattedPrice)
            }
        } else {
            binding.tvPaywallBillingNote.text =
                getString(R.string.billing_note_weekly, weeklyInfo.formattedPrice)
            binding.btnPaywallCta.text =
                getString(R.string.paywall_cta_weekly, weeklyInfo.formattedPrice)
        }
    }

    private fun openPolicyUrl() {
        AdsManager.disableAOA()
        runCatching {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse(getString(R.string.privacy_policy_url))
            )
            startActivity(intent)
        }
    }

    companion object {
        const val EXTRA_MODE = "extra_paywall_mode"
        const val EXTRA_LAUNCH_MAIN_ON_CLOSE = "extra_launch_main_on_close"

        fun createIntent(
            context: Context,
            mode: PaywallMode = PaywallMode.IN_APP,
            launchMainOnClose: Boolean = false
        ): Intent {
            return Intent(context, PaywallActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode.name)
                putExtra(EXTRA_LAUNCH_MAIN_ON_CLOSE, launchMainOnClose)
            }
        }
    }
}
