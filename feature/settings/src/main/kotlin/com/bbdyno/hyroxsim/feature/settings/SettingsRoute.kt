package com.bbdyno.hyroxsim.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bbdyno.hyroxsim.core.billing.RestoreResult
import com.bbdyno.hyroxsim.core.billing.SubscriptionProducts
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.sensors.HeartRateSource
import com.bbdyno.hyroxsim.core.design.R as DesignR

private const val FITBOOST_URL = "https://play.google.com/store/apps/details?id=com.bbdyno.app.fitboost"
private const val TERMS_URL = "https://bbdyno.github.io/HyroxSim-iOS/terms.html"
private const val PRIVACY_URL = "https://bbdyno.github.io/HyroxSim-iOS/privacy.html"

/** 설정: 구독, 가민, 센서 권한, 앱 정보. 헤어라인으로 나뉜 줄 목록이다. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenPaywall: () -> Unit,
    modifier: Modifier = Modifier,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val tier by vm.tier.collectAsState()
    val restoreResult by vm.restoreResult.collectAsState()

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "—"
    }
    val isDebuggable = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    HyroxScreen(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        modifier = modifier.testTag("settings"),
    ) {
        SectionCaption(stringResource(R.string.settings_section_subscription))
        Hairline()
        LinkRow(
            title = stringResource(R.string.settings_row_subscription),
            subtitle = stringResource(
                if (tier.isUnlocked) R.string.settings_row_subscription_subscriber else R.string.settings_row_subscription_free,
            ),
            titleColor = HyroxColors.Accent,
            uppercaseTitle = false,
            onClick = if (tier.isUnlocked) null else onOpenPaywall,
            modifier = Modifier.testTag("settings_subscription"),
        )
        LinkRow(
            title = stringResource(R.string.settings_row_subscription_manage),
            onClick = {
                open(
                    "https://play.google.com/store/account/subscriptions" +
                        "?sku=${SubscriptionProducts.PRODUCT_ID}&package=${context.packageName}",
                )
            },
        )
        LinkRow(title = stringResource(R.string.settings_row_subscription_restore), onClick = vm::restore, showArrow = false)

        SectionCaption(stringResource(R.string.settings_section_device))
        Hairline()
        var garminLaunched by remember { mutableStateOf(false) }
        LinkRow(
            title = stringResource(R.string.settings_row_garmin),
            subtitle = vm.connectedDeviceName
                ?: stringResource(
                    if (garminLaunched) R.string.settings_garmin_status_launched else R.string.settings_row_garmin_disconnected,
                ),
            onClick = {
                vm.requestDeviceSelection()
                garminLaunched = true
            },
        )
        Text(
            stringResource(R.string.settings_garmin_instructions),
            style = HyroxType.body(11),
            color = HyroxColors.TextSecondary,
            modifier = Modifier.padding(vertical = 10.dp),
        )
        Hairline()

        SectionCaption(stringResource(R.string.settings_sensor_title))
        Hairline()
        SensorRows()

        SectionCaption(stringResource(R.string.settings_section_about))
        Hairline()
        LinkRow(
            title = stringResource(R.string.settings_row_fitboost),
            subtitle = stringResource(R.string.settings_row_fitboost_subtitle),
            uppercaseTitle = false,
            onClick = { open(FITBOOST_URL) },
            modifier = Modifier.testTag("settings_fitboost"),
        )
        LinkRow(title = stringResource(R.string.settings_row_terms), onClick = { open(TERMS_URL) })
        LinkRow(title = stringResource(R.string.settings_row_privacy), onClick = { open(PRIVACY_URL) })
        LinkRow(title = stringResource(R.string.settings_row_version), value = versionName, onClick = null)

        if (isDebuggable) {
            var override by remember { mutableStateOf(vm.debugOverride) }
            SectionCaption("DEBUG · TIER OVERRIDE", color = HyroxColors.OverGoal)
            Hairline()
            listOf<Pair<String, AccessTier?>>(
                "Use real tier" to null, "Force free" to AccessTier.Free, "Force subscriber" to AccessTier.Subscriber,
            ).forEach { (label, value) ->
                LinkRow(
                    title = label,
                    value = if (override == value) "●" else null,
                    valueColor = HyroxColors.Accent,
                    showArrow = false,
                    onClick = {
                        vm.setDebugTier(value)
                        override = value
                    },
                    modifier = Modifier.testTag("debug_tier_${value?.raw ?: "real"}"),
                )
            }
        }

        Text(
            stringResource(R.string.settings_footer_unofficial),
            style = HyroxType.body(11),
            color = HyroxColors.TextTertiary,
            modifier = Modifier.padding(top = 24.dp),
        )
        Box(Modifier.height(24.dp))
    }

    restoreResult?.let { result ->
        DarkAlert(
            title = stringResource(R.string.settings_row_subscription_restore),
            message = stringResource(
                when (result) {
                    RestoreResult.Restored -> R.string.settings_row_subscription_subscriber
                    RestoreResult.NothingToRestore -> R.string.settings_restore_nothing
                    RestoreResult.Failed -> R.string.settings_restore_failed
                },
            ),
            confirmLabel = stringResource(DesignR.string.common_ok),
            onConfirm = vm::clearRestoreResult,
            onDismiss = vm::clearRestoreResult,
        )
    }
}

/**
 * GPS 와 Health Connect 심박 권한. 위치는 일반 런타임 권한이고 Health Connect 는 전용 계약을
 * 쓴다. Health Connect 가 없는 기기에서는 "미지원" 으로만 보인다.
 */
@Composable
private fun SensorRows() {
    val context = LocalContext.current
    val hrSource = remember { HeartRateSource(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var locationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var hrGranted by remember { mutableStateOf(false) }
    var hrAvailable by remember { mutableStateOf(true) }

    LaunchedEffect(lifecycleOwner.lifecycle) {
        hrAvailable = runCatching { hrSource.isAvailable() }.getOrDefault(false)
        if (hrAvailable) hrGranted = runCatching { hrSource.hasPermissions() }.getOrDefault(false)
    }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locationGranted = granted
    }
    val hcLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        hrGranted = granted.containsAll(HeartRateSource.REQUIRED_PERMISSIONS)
    }

    val allowed = stringResource(R.string.settings_permission_granted)
    val allow = stringResource(R.string.settings_permission_allow)
    LinkRow(
        title = stringResource(R.string.settings_permission_location_label),
        subtitle = stringResource(R.string.settings_permission_location_desc),
        value = if (locationGranted) allowed else allow,
        valueColor = if (locationGranted) HyroxColors.TextSecondary else HyroxColors.Accent,
        showArrow = false,
        onClick = if (locationGranted) null else ({ locationLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }),
    )
    LinkRow(
        title = stringResource(R.string.settings_permission_hr_label),
        subtitle = stringResource(
            if (hrAvailable) R.string.settings_permission_hr_desc else R.string.settings_permission_hr_missing,
        ),
        value = when {
            !hrAvailable -> stringResource(R.string.settings_permission_unsupported)
            hrGranted -> allowed
            else -> allow
        },
        valueColor = if (hrAvailable && !hrGranted) HyroxColors.Accent else HyroxColors.TextSecondary,
        showArrow = false,
        onClick = if (hrAvailable && !hrGranted) ({ hcLauncher.launch(HeartRateSource.REQUIRED_PERMISSIONS) }) else null,
    )
}
