package com.veryinterestingcam.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.ui.CameraUiState
import com.veryinterestingcam.app.ui.theme.ViColors
import com.veryinterestingcam.app.update.BranchKind
import com.veryinterestingcam.app.update.DebugBranchBuild
import java.util.Locale

/**
 * Debug-build-only Version & Branch OTA Switcher screen.
 * Displays the currently installed debug branch/version and lets the tester install
 * any CI-built bug, feat, or default branch directly over-the-air without merging.
 */
@Composable
fun DebugVersionScreen(
    state: CameraUiState,
    packageName: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onInstallBranch: (DebugBranchBuild) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ViColors.DeckAnodized)
                .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(12.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = ViColors.CeramicWhite
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "DEBUG · VERSION & BRANCHES",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = ViColors.AmberLed,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "OTA switch any bug/* or feat/* branch without merging",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = ViColors.AluminumMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !state.isLoadingDebugBranches && state.downloadingBranchName == null
            ) {
                if (state.isLoadingDebugBranches) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = ViColors.AmberLed,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Refresh branches",
                        tint = ViColors.CeramicWhite
                    )
                }
            }
        }

        // Installed Debug Build card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ViColors.InsetWell)
                .border(1.dp, ViColors.AmberLed.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "INSTALLED DEBUG BUILD",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = ViColors.AmberLed,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "v${state.installedVersionName} · b${state.installedVersionCode}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = ViColors.CeramicWhite
                )
            }
            Text(
                text = "Branch: ${state.installedBranch}",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = ViColors.ReadySage
            )
            Text(
                text = "Commit: ${state.installedCommitSha}  ·  Pkg: $packageName",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ViColors.AluminumMuted
            )
            if (state.installedBuildTimeUtc.isNotBlank()) {
                Text(
                    text = "Built: ${state.installedBuildTimeUtc}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = ViColors.AluminumMuted
                )
            }
        }

        if (!state.debugBranchError.isNullOrBlank()) {
            Text(
                text = state.debugBranchError,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ViColors.SignalOrange,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ViColors.DeckAnodized)
                    .border(1.dp, ViColors.SignalOrange.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "REMOTE BRANCHES (${state.debugBranchBuilds.size})",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = ViColors.AluminumMuted,
                letterSpacing = 0.8.sp
            )
            Text(
                text = "DEBUG CHANNEL ONLY",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = ViColors.AluminumMuted
            )
        }

        if (state.isLoadingDebugBranches && state.debugBranchBuilds.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ViColors.AmberLed, strokeWidth = 2.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Discovering GitHub branches & debug OTAs...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = ViColors.AluminumMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.debugBranchBuilds, key = { it.branch }) { item ->
                    val isCurrent = item.branch == state.installedBranch &&
                        (item.manifest?.commitSha ?: item.headSha) == state.installedCommitSha
                    val isDownloadingThis = state.downloadingBranchName == item.branch
                    BranchBuildCard(
                        build = item,
                        installedVersionCode = state.installedVersionCode,
                        isCurrent = isCurrent,
                        isDownloading = isDownloadingThis,
                        downloadBusy = state.downloadingBranchName != null,
                        downloadProgress = if (isDownloadingThis) state.branchDownloadProgress else 0f,
                        onInstall = { onInstallBranch(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BranchBuildCard(
    build: DebugBranchBuild,
    installedVersionCode: Long,
    isCurrent: Boolean,
    isDownloading: Boolean,
    downloadBusy: Boolean,
    downloadProgress: Float,
    onInstall: () -> Unit
) {
    val badgeColor = when (build.kind) {
        BranchKind.BUG -> ViColors.AmberLed
        BranchKind.FEAT -> ViColors.ReadySage
        BranchKind.DEFAULT -> ViColors.SignalOrange
        BranchKind.CICD -> ViColors.SkyLut
        BranchKind.OTHER -> ViColors.AluminumMuted
    }
    val manifest = build.manifest
    val isOlder = manifest != null && manifest.versionCode < installedVersionCode && !isCurrent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ViColors.DeckAnodized)
            .border(
                1.dp,
                when {
                    isCurrent -> ViColors.ReadySage
                    manifest != null -> ViColors.BevelHighlight
                    else -> ViColors.BevelHighlight.copy(alpha = 0.4f)
                },
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = build.kind.label,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 9.sp,
                color = ViColors.ChassisGraphite,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
            Text(
                text = build.branch,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = ViColors.CeramicWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isCurrent) {
                Text(
                    text = "CURRENT",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 8.sp,
                    color = ViColors.ReadySage,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, ViColors.ReadySage, RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }

        if (manifest != null) {
            val sizeMb = String.format(Locale.US, "%.1f MB", manifest.sizeBytes / 1_048_576.0)
            Text(
                text = "App v${manifest.versionName} · build ${manifest.versionCode} · ${manifest.commitSha} · $sizeMb",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = badgeColor
            )
            if (manifest.releaseNotes.isNotBlank()) {
                Text(
                    text = manifest.releaseNotes,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = ViColors.CeramicWhite.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (manifest.builtAtUtc.isNotBlank()) {
                Text(
                    text = "Built ${manifest.builtAtUtc}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    color = ViColors.AluminumMuted
                )
            }

            if (isDownloading) {
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { downloadProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = ViColors.AmberLed,
                    trackColor = ViColors.InsetWell
                )
                Text(
                    text = "Downloading & verifying SHA-256 (${(downloadProgress * 100).toInt()}%)...",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = ViColors.AmberLed
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isOlder) {
                            "Older buildCode (< b$installedVersionCode) — uninstall debug app first if Android blocks"
                        } else {
                            "SHA-256 verified · installs in-place"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        color = if (isOlder) ViColors.SignalOrange else ViColors.AluminumMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    val enabled = !downloadBusy
                    Text(
                        text = when {
                            isCurrent -> "REINSTALL"
                            isOlder -> "TRY INSTALL"
                            else -> "INSTALL OTA"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = if (enabled) ViColors.ChassisGraphite else ViColors.AluminumMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    !enabled -> ViColors.InsetWell
                                    isCurrent -> ViColors.AluminumMuted
                                    isOlder -> ViColors.SignalOrange
                                    else -> Color(0xFFF5B742)
                                }
                            )
                            .clickable(enabled = enabled, onClick = onInstall)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        } else {
            Text(
                text = "Commit ${build.headSha} · No debug OTA APK published yet (push a change to trigger CI)",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = ViColors.AluminumMuted
            )
        }
    }
}
