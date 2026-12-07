package com.bbdyno.hyroxsim.feature.summary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.bbdyno.hyroxsim.core.design.Caption
import com.bbdyno.hyroxsim.core.design.HyroxColors
import com.bbdyno.hyroxsim.core.design.HyroxScreen
import com.bbdyno.hyroxsim.core.design.HyroxSpacing
import com.bbdyno.hyroxsim.core.domain.CompletedWorkout
import com.bbdyno.hyroxsim.core.domain.share.ShareTemplate
import com.bbdyno.hyroxsim.core.domain.subscription.FeatureGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.bbdyno.hyroxsim.core.design.R as DesignR

/**
 * 공유할 레이아웃을 고른다 (iOS `ShareTemplatePickerViewController`).
 * 미리보기는 실제로 공유될 이미지를 줄인 것이다. 잠긴 레이아웃을 누르면 페이월로 간다.
 */
@Composable
internal fun SharePicker(
    workout: CompletedWorkout,
    topPercent: Double?,
    gate: FeatureGate,
    shareText: String,
    onClose: () -> Unit,
    onOpenPaywall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val title = stringResource(R.string.summary_share)
    // 언어가 바뀌면 이미지 안의 글자도 바뀌므로 다시 그린다.
    val locales = LocalConfiguration.current.locales.toLanguageTags()
    val cards by produceState<List<ShareCard>?>(null, workout, topPercent, locales) {
        value = withContext(Dispatchers.Default) {
            runCatching { ShareCards.renderAll(context.applicationContext, workout, topPercent) }.getOrDefault(emptyList())
        }
    }

    BackHandler(onBack = onClose)
    HyroxScreen(
        title = title,
        onBack = onClose,
        backLabel = stringResource(DesignR.string.common_back),
        closeStyle = true,
        modifier = modifier.testTag("share_picker"),
        contentPadding = PaddingValues(0.dp),
    ) {
        val ready = cards
        if (ready == null) {
            Caption(
                stringResource(R.string.summary_loading),
                modifier = Modifier.padding(horizontal = HyroxSpacing.screen, vertical = 24.dp),
            )
            return@HyroxScreen
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            ready.forEach { card ->
                val locked = !card.template.isUnlocked(gate)
                val name = stringResource(card.template.titleRes)
                Column(
                    Modifier
                        .width(220.dp)
                        .clickable(role = Role.Button, onClickLabel = name) {
                            if (locked) onOpenPaywall() else ShareCards.share(context, card, shareText, title)
                        }
                        .testTag("share_layout_${card.template.ordinal}"),
                ) {
                    Image(
                        bitmap = card.preview.asImageBitmap(),
                        contentDescription = name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(220.dp)
                            .aspectRatio(card.template.width.toFloat() / card.template.height)
                            .border(0.5.dp, HyroxColors.CardRim, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                            .alpha(if (locked) 0.45f else 1f),
                    )
                    Caption(
                        if (locked) "PRO · $name" else name,
                        color = if (locked) HyroxColors.TextSecondary else HyroxColors.Accent,
                        size = 11,
                        tracking = 0.5,
                        wide = true,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

private val ShareTemplate.titleRes: Int
    get() = when (this) {
        ShareTemplate.Classic -> R.string.share_template_classic
        ShareTemplate.BigNumber -> R.string.share_template_big_number
        ShareTemplate.Splits -> R.string.share_template_splits
    }
