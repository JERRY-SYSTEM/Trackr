@file:OptIn(ExperimentalMaterial3Api::class)

package com.trackr.ui.screens.me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.trackr.core.designsystem.component.SegmentedCard
import com.trackr.core.designsystem.component.TopBarIconButton
import com.trackr.core.designsystem.theme.TrackrShape
import com.trackr.core.designsystem.resources.Res
import com.trackr.core.designsystem.resources.action_back
import com.trackr.core.designsystem.resources.action_close
import com.trackr.core.designsystem.resources.action_retry
import com.trackr.core.designsystem.resources.ic_back
import com.trackr.core.designsystem.resources.ic_bus
import com.trackr.core.designsystem.resources.ic_check
import com.trackr.core.designsystem.resources.ic_warning
import com.trackr.feature.me.resources.Res as MeRes
import com.trackr.feature.me.resources.me_about_changelog
import com.trackr.feature.me.resources.me_about_check_failed
import com.trackr.feature.me.resources.me_about_check_failed_retry
import com.trackr.feature.me.resources.me_about_check_update
import com.trackr.feature.me.resources.me_about_checking
import com.trackr.feature.me.resources.me_about_data_body
import com.trackr.feature.me.resources.me_about_data_title
import com.trackr.feature.me.resources.me_about_got_it
import com.trackr.feature.me.resources.me_about_latest
import com.trackr.feature.me.resources.me_about_latest_body
import com.trackr.feature.me.resources.me_about_live_body_1
import com.trackr.feature.me.resources.me_about_live_body_2
import com.trackr.feature.me.resources.me_about_live_title
import com.trackr.feature.me.resources.me_about_new_version
import com.trackr.feature.me.resources.me_about_new_version_name
import com.trackr.feature.me.resources.me_about_publish_time
import com.trackr.feature.me.resources.me_about_tap_to_check
import com.trackr.feature.me.resources.me_about_title
import com.trackr.feature.me.resources.me_about_up_to_date
import com.trackr.feature.me.resources.me_about_version
import com.trackr.feature.me.resources.me_about_version_unknown
import com.trackr.feature.me.resources.me_app_name
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/**
 * 关于页（第 25 步从 `androidMain` 的旧页改成 commonMain）。
 *
 * 「检查更新」只有 Android 有（`AboutUiState.canCheckUpdates`，§2.9）；iOS 走 App Store，这一行不显示。
 * 应用图标是设计系统里的公交图标，不读平台 Manifest，保证 iOS 也画得出来。
 */
@Composable
fun AboutScreen(
    state: AboutUiState,
    onEvent: (AboutEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(MeRes.string.me_about_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    TopBarIconButton(
                        icon = vectorResource(Res.drawable.ic_back),
                        contentDescription = stringResource(Res.string.action_back),
                        onClick = { onEvent(AboutEvent.Back) },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 应用标识：图标 + 名字 + 版本胶囊，和设置页的分组标题保持同一套节奏
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 图标直接用桌面图标（换了 app icon 这里跟着变）；取不到时退回内置的公交图标。
                // 方块 80dp、圆角 20dp（= 边长的 25%，和 ColorOS 桌面图标的圆角率一致）、纯白底；
                // 图标整张画布铺满方块，图案约占 64% × 59%（量的 ColorOS 桌面图标）
                val appIcon = rememberAppIconPainter()
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    if (appIcon != null) {
                        Image(
                            painter = appIcon,
                            contentDescription = stringResource(MeRes.string.me_app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_bus),
                            contentDescription = stringResource(MeRes.string.me_app_name),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(MeRes.string.me_app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = TrackrShape.pill,
                    // 取色和设置页每行右侧的值胶囊一致（secondaryContainer + onSecondaryContainer），
                    // 整页的「小胶囊」读起来是同一族
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Text(
                        text = if (state.versionName.isBlank()) {
                            stringResource(MeRes.string.me_about_version_unknown)
                        } else {
                            stringResource(MeRes.string.me_about_version, state.versionName)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            SettingsGroup(title = "应用信息") {
                if (state.canCheckUpdates) {
                    item { UpdateRow(state = state, onClick = { onEvent(AboutEvent.CheckForUpdates) }) }
                }
                item {
                    LinkRow(
                        title = "GitHub",
                        value = "5151561/Trackr",
                        badge = "原作者",
                        onClick = { uriHandler.openUri(PROJECT_URL) }
                    )
                }
                item { TextRow(title = "友情提醒", value = "完全免费") }
            }

            SettingsGroup(title = "说明") {
                item {
                    TextBlock(
                        title = stringResource(MeRes.string.me_about_data_title),
                        body = stringResource(MeRes.string.me_about_data_body)
                    )
                }
                if (state.showLiveUpdateNote) {
                    item {
                        TextBlock(
                            title = stringResource(MeRes.string.me_about_live_title),
                            body = stringResource(MeRes.string.me_about_live_body_1) +
                                stringResource(MeRes.string.me_about_live_body_2)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Copyright (c) 2026 busonroad contributors",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
    }

    UpdateDialogs(
        update = state.update,
        onRetry = { onEvent(AboutEvent.CheckForUpdates) },
        onDismiss = { onEvent(AboutEvent.DismissUpdateDialog) }
    )
}

/** 「检查新版本」那一行：检查中转圈，发现新版本给个标签 */
@Composable
private fun UpdateRow(state: AboutUiState, onClick: () -> Unit) {
    val checking = state.update is AboutUpdateUiState.Checking
    val value: String?
    val valueColor: Color?
    when (val update = state.update) {
        is AboutUpdateUiState.Checking -> {
            value = null
            valueColor = null
        }
        is AboutUpdateUiState.HasUpdate -> {
            value = stringResource(MeRes.string.me_about_new_version)
            valueColor = MaterialTheme.colorScheme.primary
        }
        is AboutUpdateUiState.UpToDate -> {
            value = stringResource(MeRes.string.me_about_up_to_date)
            valueColor = MaterialTheme.colorScheme.primary
        }
        is AboutUpdateUiState.Error -> {
            value = stringResource(MeRes.string.me_about_check_failed_retry)
            valueColor = MaterialTheme.colorScheme.error
        }
        AboutUpdateUiState.Idle -> {
            value = stringResource(MeRes.string.me_about_tap_to_check)
            valueColor = MaterialTheme.colorScheme.primary
        }
    }
    SettingRow(
        title = stringResource(MeRes.string.me_about_check_update),
        onClick = onClick,
        // 值本身就是「这里可以点」，和设置页的下拉行一样不画箭头
        dropdown = true,
        value = value,
        valueColor = valueColor,
        trailing = if (checking) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(MeRes.string.me_about_checking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            null
        }
    )
}

@Composable
private fun LinkRow(title: String, value: String, badge: String? = null, onClick: () -> Unit) {
    SettingRow(
        title = title,
        onClick = onClick,
        dropdown = true,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!badge.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    // 和设置页每行右侧的值胶囊同一套取色（secondaryContainer + onSecondaryContainer）；
                    // 原来用的 primaryContainer 比旁边那圈「值」更重，一眼看着像另一个层级的按钮
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    )
}

/** 纯展示的一行（不可点）：和可点的行同一套卡，只是没有水波纹 */
@Composable
private fun TextRow(title: String, value: String) {
    SegmentedCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RowTexts(title = title, subtitle = null, modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}

/** 说明段落：和设置页同一种卡（cardContainer + 组内圆角），不再单独画虚线分隔 */
@Composable
private fun TextBlock(title: String, body: String) {
    SegmentedCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 更新检查的结果弹窗；Idle / Checking 不弹 */
@Composable
private fun UpdateDialogs(
    update: AboutUpdateUiState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    when (update) {
        is AboutUpdateUiState.HasUpdate -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_bus),
                    contentDescription = stringResource(MeRes.string.me_about_new_version),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(MeRes.string.me_about_new_version_name, update.updateInfo.versionName),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!update.updateInfo.publishTime.isNullOrBlank()) {
                        Text(
                            text = stringResource(MeRes.string.me_about_publish_time, update.updateInfo.publishTime.toString()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = stringResource(MeRes.string.me_about_changelog),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = update.updateInfo.changelog,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            // 只提示有新版本，不下载、不跳转：点「确认」就关掉
            confirmButton = {
                Button(onClick = onDismiss) {
                    Text(stringResource(MeRes.string.me_about_got_it))
                }
            }
        )

        is AboutUpdateUiState.UpToDate -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_check),
                    contentDescription = stringResource(MeRes.string.me_about_latest),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(MeRes.string.me_about_latest),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = stringResource(MeRes.string.me_about_latest_body, update.currentVersionName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(MeRes.string.me_about_got_it)) }
            }
        )

        is AboutUpdateUiState.Error -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_warning),
                    contentDescription = stringResource(MeRes.string.me_about_check_failed),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(MeRes.string.me_about_check_failed),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = update.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_close)) }
            }
        )

        AboutUpdateUiState.Idle, AboutUpdateUiState.Checking -> Unit
    }
}
