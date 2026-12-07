package com.bbdyno.hyroxsim.feature.racearchive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.DarkAlert
import com.bbdyno.hyroxsim.core.design.Hairline
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxFormat
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxType
import com.bbdyno.hyroxsim.core.design.LinkRow
import com.bbdyno.hyroxsim.core.design.PrimaryButton
import com.bbdyno.hyroxsim.core.domain.race.RaceResult
import com.bbdyno.hyroxsim.core.domain.subscription.PremiumFeature
import java.text.DateFormat
import java.util.Date
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 대회 기록 보관함 (iOS `RaceArchiveViewController`). 직접 입력하거나 결과 화면 사진을 읽어
 * 넣는다. 사진에서 읽은 값도 항상 편집 화면에서 확인한 뒤에 저장된다.
 */
@Composable
fun RaceArchiveRoute(
    onBack: () -> Unit,
    onOpenEditor: (resultId: String?) -> Unit,
    onOpenPaywall: (PremiumFeature) -> Unit,
    modifier: Modifier = Modifier,
    vm: RaceArchiveViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val results by vm.results.collectAsState()
    val scanning by vm.scanning.collectAsState()
    var chooseSource by remember { mutableStateOf(false) }
    var scanFailed by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.scan(context, uri) { found -> if (found) onOpenEditor(null) else scanFailed = true }
        }
    }

    HyroxScreen(
        title = stringResource(R.string.race_archive_title),
        onBack = onBack,
        backLabel = stringResource(DesignR.string.common_back),
        scrollable = false,
        modifier = modifier.testTag("race_archive"),
        bottomBar = {
            PrimaryButton(
                stringResource(if (scanning) R.string.race_archive_scanning else R.string.race_archive_add_title),
                enabled = !scanning,
                onClick = {
                    val blocked = vm.blockedFeatureForAdd()
                    if (blocked != null) onOpenPaywall(blocked) else chooseSource = true
                },
                modifier = Modifier.testTag("race_add"),
            )
        },
    ) {
        if (results.isEmpty()) {
            Text(
                stringResource(R.string.race_archive_empty),
                style = HyroxType.body(13),
                color = HyroxColors.TextSecondary,
                modifier = Modifier.padding(top = 32.dp),
            )
        } else {
            val bests = vm.personalBests(results)
            LazyColumn(Modifier.fillMaxWidth()) {
                items(results, key = { it.id }) { result ->
                    ResultRow(result, isBest = result.id in bests, onClick = { onOpenEditor(result.id) })
                }
            }
        }
    }

    if (chooseSource) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
        Dialog(onDismissRequest = { chooseSource = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(HyroxColors.Surface, shape)
                    .border(0.5.dp, HyroxColors.CardRim, shape)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                Caption(stringResource(R.string.race_archive_add_title), color = HyroxColors.Accent)
                Text(
                    stringResource(R.string.race_archive_add_message),
                    style = HyroxType.body(12),
                    color = HyroxColors.TextSecondary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                )
                Hairline()
                LinkRow(
                    title = stringResource(R.string.race_archive_add_scan),
                    value = if (vm.blockedFeatureForScan() != null) "PRO" else null,
                    valueColor = HyroxColors.Accent,
                    onClick = {
                        chooseSource = false
                        val blocked = vm.blockedFeatureForScan()
                        if (blocked != null) onOpenPaywall(blocked)
                        else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("race_add_scan"),
                )
                LinkRow(
                    title = stringResource(R.string.race_archive_add_manual),
                    onClick = {
                        chooseSource = false
                        onOpenEditor(null)
                    },
                    modifier = Modifier.testTag("race_add_manual"),
                )
            }
        }
    }

    if (scanFailed) {
        DarkAlert(
            title = stringResource(R.string.race_archive_scan_failed_title),
            message = stringResource(R.string.race_archive_scan_failed_message),
            confirmLabel = stringResource(DesignR.string.common_ok),
            onConfirm = { scanFailed = false },
            onDismiss = { scanFailed = false },
        )
    }
}

@Composable
private fun ResultRow(result: RaceResult, isBest: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).testTag("race_row")) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    result.eventName.uppercase(),
                    style = HyroxType.body(13, FontWeight.Bold),
                    color = HyroxColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(result.dateEpochMs)) +
                            "  ·  " + result.division.shortName,
                        style = HyroxType.body(11),
                        color = HyroxColors.TextSecondary,
                        maxLines = 1,
                    )
                    if (isBest) Text("PB", style = HyroxType.number(11, FontWeight.Black), color = HyroxColors.Accent)
                }
            }
            Text(
                HyroxFormat.hms(result.totalSeconds.toDouble()),
                style = HyroxType.number(17),
                color = if (isBest) HyroxColors.Accent else HyroxColors.TextPrimary,
            )
            Text("→", style = HyroxType.body(15, FontWeight.Bold), color = HyroxColors.TextSecondary)
        }
        Hairline()
    }
}
