package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CallType
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen

@Composable
fun CallTypeBadge(callType: CallType, modifier: Modifier = Modifier) {
    val (bgColor, textColor, label) = when (callType) {
        CallType.INCOMING -> Triple(EmeraldGreen.copy(alpha = 0.15f), EmeraldGreen, "ورودی")
        CallType.OUTGOING -> Triple(CyanPrimary.copy(alpha = 0.15f), CyanPrimary, "خروجی")
        CallType.MISSED -> Triple(CoralRed.copy(alpha = 0.15f), CoralRed, "بی‌پاسخ")
        CallType.REJECTED -> Triple(Color(0xFF64748B).copy(alpha = 0.15f), Color(0xFF94A3B8), "رد شده")
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            style = MaterialTheme.typography.labelSmall
        )
    }
}
