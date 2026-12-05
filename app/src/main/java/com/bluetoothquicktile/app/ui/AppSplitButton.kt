package com.bluetoothquicktile.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Two-part pill button used by the hero card (toggle + Bluetooth settings) and the
 * permission card (grant/open-settings + app settings): a wide labelled main action on
 * the left and a narrow icon-only side action on the right.
 *
 * Extracted verbatim from those two call sites, which previously duplicated the row,
 * shapes, and sizing. Colours are parameters because the permission card inverts them
 * against its state-dependent background.
 */
@Composable
fun AppSplitButton(
    mainLabel: String,
    mainIcon: Painter,
    onMainClick: () -> Unit,
    sideIcon: Painter,
    sideContentDescription: String,
    onSideClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    mainLabelMaxLines: Int = Int.MAX_VALUE,
    mainLabelFontSize: TextUnit = 16.sp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Main action (pill-left)
        Button(
            onClick = onMainClick,
            modifier = Modifier
                .weight(1f)
                .height(56.dp),
            shape = RoundedCornerShape(
                topStart = 28.dp,
                bottomStart = 28.dp,
                topEnd = 6.dp,
                bottomEnd = 6.dp
            ),
            colors = ButtonDefaults.buttonColors(
                containerColor = containerColor,
                contentColor = contentColor
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = mainIcon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = mainLabel,
                    fontSize = mainLabelFontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = mainLabelMaxLines
                )
            }
        }

        // Side action (pill-right)
        Button(
            onClick = onSideClick,
            modifier = Modifier
                .width(64.dp)
                .height(56.dp),
            shape = RoundedCornerShape(
                topStart = 6.dp,
                bottomStart = 6.dp,
                topEnd = 28.dp,
                bottomEnd = 28.dp
            ),
            colors = ButtonDefaults.buttonColors(
                containerColor = containerColor,
                contentColor = contentColor
            )
        ) {
            Icon(
                painter = sideIcon,
                contentDescription = sideContentDescription,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
