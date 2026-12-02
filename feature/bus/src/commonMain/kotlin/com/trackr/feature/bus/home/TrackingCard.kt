package com.trackr.feature.bus.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.component.ExpressiveCard
import com.trackr.core.designsystem.component.HeroNumeral
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.action_end
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.theme.TrackrTheme
import com.trackr.core.designsystem.theme.eta
import com.trackr.ui.components.arrival.arrivalToneColor
import org.jetbrains.compose.resources.stringResource

/**
 * 追踪卡（Expressive Hero）：一项追踪一张。
 *
 * 版面：标题行（追踪对象 + 结束）、52sp 主数字、一行状态。
 * 底色是 `primaryContainer` 大色块，右上角两枚半透明装饰形状（圆 + 旋转方块）拉开层次；
 * 整卡按下时圆角 32→26、缩到 0.98（见 [ExpressiveCard]）。
 * 点卡片去这条线的线路页，点「结束」只停这一项（一起等里则是去掉这一条线）。
 */
@Composable
internal fun TrackingCard(
    card: TrackingCardUi,
    onOpen: () -> Unit,
    onStop: () -> Unit
) {
    val dimens = TrackrTheme.dimens
    val tone = arrivalToneColor(card.arrival.tone)

    ExpressiveCard(
        onClick = onOpen,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        cornerRadius = 32.dp,
        pressedCornerRadius = 26.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = dimens.screenPadding)
            .testTag(BusHomeTags.TRACKING_CARD)
    ) {
        Box {
            // 装饰形状：右上角大圆大部分探出卡片外，左下角一枚小圆——纯装饰、不吃点击，
            // 位置避开文字和「结束」按钮，只做背景层次。
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 72.dp, y = (-84).dp)
                    .size(184.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f), TrackrShape.pill)
            )

            Column(
                modifier = Modifier.padding(
                    start = dimens.cardPadding,
                    end = dimens.spaceM,
                    top = dimens.spaceL,
                    bottom = dimens.cardPadding
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.size(dimens.spaceS))
                    Surface(
                        onClick = onStop,
                        shape = TrackrShape.pill,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                        contentColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag(BusHomeTags.STOP_TRACKING)
                    ) {
                        Text(
                            text = stringResource(Res.string.action_end),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.size(dimens.spaceM))
                HeroNumeral(
                    text = card.arrival.big,
                    color = tone,
                    unitStyle = MaterialTheme.typography.titleMedium,
                )
                if (card.detail.isNotBlank()) {
                    Spacer(modifier = Modifier.size(dimens.spaceS))
                    Text(
                        text = card.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
