package com.bbdyno.hyroxsim.feature.paywall

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.billing.PlanPricing
import com.bbdyno.hyroxsim.core.billing.SubscriptionPlan
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxSpacing
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.design.TextAction
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature

private const val TERMS_URL = "https://bbdyno.github.io/HyroxSim-iOS/terms.html"
private const val PRIVACY_URL = "https://bbdyno.github.io/HyroxSim-iOS/privacy.html"

/** 페이월 목록에 올리는 기능과 순서. 안드로이드에 실제로 있는 기능만 올린다. */
private val highlighted = listOf(
    PremiumFeature.LevelAssessment, PremiumFeature.WeaknessDiagnosis, PremiumFeature.FinishPrediction,
    PremiumFeature.TeamStrategy, PremiumFeature.TrainingPlan, PremiumFeature.RaceArchive,
    PremiumFeature.ResultScan, PremiumFeature.UnlimitedHistory, PremiumFeature.UnlimitedTemplates,
    PremiumFeature.AllTrainingSessions,
)

private fun featureTitle(feature: PremiumFeature): Int = when (feature) {
    PremiumFeature.LevelAssessment -> R.string.paywall_feature_level_assessment_title
    PremiumFeature.WeaknessDiagnosis -> R.string.paywall_feature_weakness_diagnosis_title
    PremiumFeature.FinishPrediction -> R.string.paywall_feature_finish_prediction_title
    PremiumFeature.TeamStrategy -> R.string.paywall_feature_team_strategy_title
    PremiumFeature.TrainingPlan -> R.string.paywall_feature_training_plan_title
    PremiumFeature.RaceArchive -> R.string.paywall_feature_race_archive_title
    PremiumFeature.ResultScan -> R.string.paywall_feature_result_scan_title
    PremiumFeature.UnlimitedHistory -> R.string.paywall_feature_unlimited_history_title
    PremiumFeature.UnlimitedTemplates -> R.string.paywall_feature_unlimited_templates_title
    PremiumFeature.AllTrainingSessions -> R.string.paywall_feature_all_training_sessions_title
    else -> R.string.paywall_caption
}

private fun featureDetail(feature: PremiumFeature): Int = when (feature) {
    PremiumFeature.LevelAssessment -> R.string.paywall_feature_level_assessment_detail
    PremiumFeature.WeaknessDiagnosis -> R.string.paywall_feature_weakness_diagnosis_detail
    PremiumFeature.FinishPrediction -> R.string.paywall_feature_finish_prediction_detail
    PremiumFeature.TeamStrategy -> R.string.paywall_feature_team_strategy_detail
    PremiumFeature.TrainingPlan -> R.string.paywall_feature_training_plan_detail
    PremiumFeature.RaceArchive -> R.string.paywall_feature_race_archive_detail
    PremiumFeature.ResultScan -> R.string.paywall_feature_result_scan_detail
    PremiumFeature.UnlimitedHistory -> R.string.paywall_feature_unlimited_history_detail
    PremiumFeature.UnlimitedTemplates -> R.string.paywall_feature_unlimited_templates_detail
    PremiumFeature.AllTrainingSessions -> R.string.paywall_feature_all_training_sessions_detail
    else -> R.string.paywall_caption
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 구독 안내 화면 (iOS `PaywallViewController`).
 *
 * @param triggerRaw 이 화면을 띄운 기능의 raw 값. 있으면 목록 맨 위로 올리고 한 줄로 밝힌다.
 */
@Composable
fun PaywallRoute(
    triggerRaw: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    vm: PaywallViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val tier by vm.tier.collectAsState()
    val context = LocalContext.current
    val trigger = PremiumFeature.fromRaw(triggerRaw)?.takeIf { it in highlighted }

    // 구독이 확인되면 닫는다 — 사용자는 하려던 일로 돌아간다.
    LaunchedEffect(tier) { if (tier.isUnlocked) onClose() }

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(HyroxColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("paywall"),
    ) {
        val closeLabel = stringResource(R.string.paywall_close)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(start = 12.dp, top = 4.dp)
                .size(44.dp)
                .clickable(role = Role.Button, onClick = onClose)
                .semantics { contentDescription = closeLabel },
        ) {
            Text("✕", style = HyroxType.body(20, FontWeight.Bold), color = HyroxColors.TextPrimary)
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HyroxSpacing.screen),
        ) {
            Caption(stringResource(R.string.paywall_caption), color = HyroxColors.Accent, size = 11, tracking = 2.0, wide = true)
            Text(
                stringResource(R.string.paywall_headline),
                style = HyroxType.wide(27, FontWeight.Black).copy(lineHeight = 34.sp),
                color = HyroxColors.TextPrimary,
                modifier = Modifier.padding(top = 10.dp),
            )
            if (trigger != null) {
                Text(
                    stringResource(R.string.paywall_trigger_format, stringResource(featureTitle(trigger))),
                    style = HyroxType.body(13, FontWeight.SemiBold),
                    color = HyroxColors.Accent,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Hairline(Modifier.padding(top = 20.dp))
            val features = if (trigger == null) highlighted else listOf(trigger) + (highlighted - trigger)
            features.forEach { feature ->
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        stringResource(featureTitle(feature)),
                        style = HyroxType.body(14, FontWeight.Bold),
                        color = if (feature == trigger) HyroxColors.Accent else HyroxColors.TextPrimary,
                    )
                    Text(
                        stringResource(featureDetail(feature)),
                        style = HyroxType.body(12),
                        color = HyroxColors.TextSecondary,
                    )
                }
                Hairline()
            }
            Text(
                stringResource(R.string.paywall_free_note),
                style = HyroxType.body(12),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }

        Hairline()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = HyroxSpacing.screen).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                ui.loading -> Text(
                    stringResource(R.string.paywall_loading),
                    style = HyroxType.body(12), color = HyroxColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                ui.hasPlans -> {
                    ui.yearly?.let { yearly ->
                        val note = PlanPricing.yearlyNote(yearly, ui.monthly)
                        PlanRow(
                            title = stringResource(R.string.paywall_plan_yearly),
                            price = yearly.formattedPrice,
                            note = note.savingPercent?.let {
                                stringResource(R.string.paywall_per_month_saving_format, note.perMonthText, it)
                            } ?: stringResource(R.string.paywall_per_month_format, note.perMonthText),
                            selected = ui.selectedPlan == yearly,
                            onClick = { vm.select(yearly = true) },
                        )
                    }
                    ui.monthly?.let { monthly ->
                        PlanRow(
                            title = stringResource(R.string.paywall_plan_monthly),
                            price = monthly.formattedPrice,
                            note = null,
                            selected = ui.selectedPlan == monthly,
                            onClick = { vm.select(yearly = false) },
                        )
                    }
                    if (ui.samplePrices) {
                        Text(stringResource(R.string.paywall_debug_plans), style = HyroxType.body(11), color = HyroxColors.OverGoal)
                    }
                }
            }

            val statusText = when (ui.status) {
                PaywallStatus.None -> null
                PaywallStatus.ProductsUnavailable -> stringResource(R.string.paywall_products_unavailable)
                PaywallStatus.PurchaseFailed -> stringResource(R.string.paywall_purchase_failed)
                PaywallStatus.RestoreNothing -> stringResource(R.string.paywall_restore_nothing)
                PaywallStatus.RestoreFailed -> stringResource(R.string.paywall_restore_failed)
            }
            if (statusText != null) {
                Text(
                    statusText, style = HyroxType.body(12, FontWeight.SemiBold), color = HyroxColors.OverGoal,
                    modifier = Modifier.testTag("paywall_status"),
                )
            }

            if (ui.hasPlans) {
                PrimaryButton(
                    stringResource(R.string.paywall_subscribe),
                    onClick = { context.findActivity()?.let(vm::subscribe) },
                    enabled = !ui.busy,
                )
            } else if (!ui.loading) {
                PrimaryButton(stringResource(R.string.paywall_retry), onClick = vm::loadPlans)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextAction(stringResource(R.string.paywall_restore), vm::restore)
                TextAction(stringResource(R.string.paywall_terms), { open(TERMS_URL) })
                TextAction(stringResource(R.string.paywall_privacy), { open(PRIVACY_URL) })
            }
            Text(
                stringResource(R.string.paywall_disclosure),
                style = HyroxType.body(10).copy(lineHeight = 14.sp),
                color = HyroxColors.TextTertiary,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun PlanRow(title: String, price: String, note: String?, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (selected) HyroxColors.Accent.copy(alpha = 0.12f) else HyroxColors.Surface, shape)
            .border(
                0.5.dp,
                if (selected) HyroxColors.Accent.copy(alpha = 0.45f) else HyroxColors.CardRim,
                shape,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = HyroxType.wide(14, FontWeight.ExtraBold),
                color = if (selected) HyroxColors.Accent else HyroxColors.TextPrimary,
            )
            if (note != null) {
                Text(note, style = HyroxType.body(11), color = HyroxColors.TextSecondary)
            }
        }
        Text(price, style = HyroxType.number(18), color = HyroxColors.TextPrimary, maxLines = 1)
    }
}
