package com.bbdyno.hyroxsim.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** APEX CARBON 22.dp squircle dark alert. */
@Composable
fun DarkAlert(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = null,
    confirmColor: Color = HyroxColors.Accent,
) {
    val shape = RoundedCornerShape(HyroxSpacing.cardRadius)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(HyroxColors.Surface, shape)
                .border(0.5.dp, HyroxColors.CardRim, shape)
                .padding(20.dp),
        ) {
            Text(title.uppercase(), style = HyroxType.wide(14, FontWeight.ExtraBold), color = HyroxColors.TextPrimary)
            if (message != null) {
                Text(message, style = HyroxType.body(13), color = HyroxColors.TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                if (dismissLabel != null) {
                    OutlineButton(dismissLabel, onDismiss, Modifier.weight(1f), color = HyroxColors.TextSecondary)
                }
                OutlineButton(confirmLabel, onConfirm, Modifier.weight(1f), color = confirmColor)
            }
        }
    }
}

/** APEX CARBON 22.dp squircle dark picker list. */
@Composable
fun <T> DarkPicker(
    title: String,
    options: List<T>,
    label: (T) -> String,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(HyroxSpacing.cardRadius)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(HyroxColors.Surface, shape)
                .border(0.5.dp, HyroxColors.CardRim, shape)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Caption(title, modifier = Modifier.padding(bottom = 6.dp))
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    LinkRow(
                        title = label(option),
                        onClick = { onSelect(option) },
                        showArrow = false,
                        uppercaseTitle = false,
                        titleColor = if (option == selected) HyroxColors.Accent else HyroxColors.TextPrimary,
                    )
                }
            }
        }
    }
}
