package com.bbdyno.hyroxsim.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.health.connect.client.PermissionController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bbdyno.hyroxsim.core.billing.RestoreResult
import com.bbdyno.hyroxsim.core.billing.SubscriptionProducts
import com.bbdyno.hyroxsim.core.design.AccentIconSquircle
import com.bbdyno.hyroxsim.core.design.ApexCard
import com.bbdyno.hyroxsim.core.design.CapsulePill
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxProTheme
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.SectionCaption
import com.bbdyno.hyroxsim.core.design.VSpace
import com.bbdyno.hyroxsim.core.domain.subscription.AccessTier
import com.bbdyno.hyroxsim.core.sensors.HeartRateSource
import com.bbdyno.hyroxsim.core.design.R as DesignR

private const val FITBOOST_URL = "https://play.google.com/store/apps/details?id=com.bbdyno.app.fitboost"
private const val TERMS_URL = "https://bbdyno.github.io/HyroxSim-iOS/terms.html"
private const val PRIVACY_URL = "https://bbdyno.github.io/HyroxSim-iOS/privacy.html"

/** 설정: 프로 테마 피커, 구독, Wear OS + 가민 워치, 센서 권한, 앱 정보. */
@Composable
fun SettingsRoute(
    onBack: (() -> Unit)? = null,
    onOpenPaywall: () -> Unit,
    modifier: Modifier = Modifier,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val tier by vm.tier.collectAsState()
    val selectedTheme by vm.selectedTheme.collectAsState()
    val wearConnection by vm.wearConnection.collectAsState()
    val restoreResult by vm.restoreResult.collectAsState()

    LaunchedEffect(Unit) { vm.refreshWearStatus() }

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
        SectionCaption(stringResource(R.string.settings_section_appearance))
        ThemePickerCard(
            selected = selectedTheme,
            onSelect = { vm.selectTheme(context, it) },
        )

        SectionCaption(stringResource(R.string.settings_section_subscription))
        ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            LinkRow(
                title = stringResource(R.string.settings_row_subscription),
                subtitle = stringResource(
                    if (tier.isUnlocked) R.string.settings_row_subscription_subscriber else R.string.settings_row_subscription_free,
                ),
                titleColor = HyroxColors.Accent,
                uppercaseTitle = false,
                leading = { AccentIconSquircle(icon = Icons.Rounded.WorkspacePremium, tint = HyroxColors.Accent) },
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
        }

        SectionCaption(stringResource(R.string.settings_section_device))
        ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            LinkRow(
                title = stringResource(R.string.settings_row_wear),
                subtitle = wearConnection.primaryNodeName?.let {
                    stringResource(R.string.settings_row_wear_connected, it)
                } ?: stringResource(R.string.settings_row_wear_disconnected),
                leading = { AccentIconSquircle(icon = Icons.Rounded.Watch, tint = HyroxColors.Official) },
                trailing = {
                    CapsulePill(
                        text = if (wearConnection.isSyncing) "…" else stringResource(R.string.settings_row_wear_sync_now),
                        tint = if (wearConnection.isConnected) HyroxColors.Official else HyroxColors.TextSecondary,
                        onClick = vm::syncWearNow,
                    )
                },
                onClick = vm::syncWearNow,
                showArrow = false,
                modifier = Modifier.testTag("settings_wear"),
            )
            Text(
                stringResource(R.string.settings_row_wear_instructions),
                style = HyroxType.body(11),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            var garminLaunched by remember { mutableStateOf(false) }
            LinkRow(
                title = stringResource(R.string.settings_row_garmin),
                subtitle = vm.connectedDeviceName
                    ?: stringResource(
                        if (garminLaunched) R.string.settings_garmin_status_launched else R.string.settings_row_garmin_disconnected,
                    ),
                leading = { AccentIconSquircle(icon = Icons.Rounded.Sync, tint = HyroxColors.Run) },
                onClick = {
                    vm.requestDeviceSelection()
                    garminLaunched = true
                },
            )
            Text(
                stringResource(R.string.settings_garmin_instructions),
                style = HyroxType.body(11),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
            )
        }

        SectionCaption(stringResource(R.string.settings_sensor_title))
        ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            SensorRows()
        }

        SectionCaption(stringResource(R.string.settings_section_about))
        ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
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
        }

        if (isDebuggable) {
            var override by remember { mutableStateOf(vm.debugOverride) }
            SectionCaption("DEBUG · TIER OVERRIDE", color = HyroxColors.OverGoal)
            ApexCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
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
        }

        Text(
            stringResource(R.string.settings_footer_unofficial),
            style = HyroxType.body(11),
            color = HyroxColors.TextTertiary,
            modifier = Modifier.padding(top = 20.dp),
        )
        Box(Modifier.height(28.dp))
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

@Composable
private fun ThemePickerCard(
    selected: HyroxProTheme,
    onSelect: (HyroxProTheme) -> Unit,
) {
    ApexCard(modifier = Modifier.testTag("settings_theme_picker")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccentIconSquircle(icon = Icons.Rounded.Palette, tint = selected.accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.settings_theme_title),
                    style = HyroxType.body(14, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                )
                Text(
                    stringResource(R.string.settings_theme_subtitle),
                    style = HyroxType.body(11),
                    color = HyroxColors.TextSecondary,
                )
            }
        }
        VSpace(14.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HyroxProTheme.entries.forEach { theme ->
                val isSelected = theme == selected
                val tileShape = RoundedCornerShape(16.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(tileShape)
                        .background(
                            if (isSelected) theme.accent.copy(alpha = 0.14f) else HyroxColors.SurfaceElevated,
                            tileShape,
                        )
                        .border(
                            0.5.dp,
                            if (isSelected) theme.accent.copy(alpha = 0.6f) else HyroxColors.CardRim,
                            tileShape,
                        )
                        .clickable(role = Role.RadioButton) { onSelect(theme) }
                        .padding(vertical = 10.dp, horizontal = 4.dp)
                        .testTag("theme_${theme.id}"),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(theme.accent, CircleShape),
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = theme.displayName,
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = theme.displayName.split(" ").last().uppercase(),
                        style = HyroxType.caption(9, 0.5, FontWeight.ExtraBold),
                        color = if (isSelected) theme.accent else HyroxColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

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
        valueColor = if (locationGranted) HyroxColors.Official else HyroxColors.Accent,
        showArrow = false,
        leading = { AccentIconSquircle(icon = Icons.Rounded.LocationOn, tint = HyroxColors.Run) },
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
        valueColor = when {
            !hrAvailable -> HyroxColors.TextSecondary
            hrGranted -> HyroxColors.Official
            else -> HyroxColors.Accent
        },
        showArrow = false,
        leading = { AccentIconSquircle(icon = Icons.Rounded.Favorite, tint = HyroxColors.RoxZone) },
        onClick = if (hrAvailable && !hrGranted) ({ hcLauncher.launch(HeartRateSource.REQUIRED_PERMISSIONS) }) else null,
    )
}
