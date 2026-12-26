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
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.ui.CameraUiState
import com.veryinterestingcam.app.ui.theme.ViColors
import com.veryinterestingcam.app.update.BranchKind
import com.veryinterestingcam.app.update.DebugBranchBuild
import com.veryinterestingcam.app.update.DebugBranchOtaManager
import com.veryinterestingcam.app.update.PromoteAction
import com.veryinterestingcam.app.update.QueueStatus
import java.util.Locale

/**
 * Debug-build-only Version & FIFO Branch OTA Switcher screen.
 * Displays the currently installed debug branch/version, lets the tester install
 * any CI-built bug/feat/default branch OTA, and promotes strictly #1 in FIFO order
 * into `feat/very-interesting-camera` via `promote-branch.yml`.
 */
@Composable
fun DebugVersionScreen(
    state: CameraUiState,
    packageName: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onInstallBranch: (DebugBranchBuild) -> Unit,
    onApproveBranch: (DebugBranchBuild) -> Unit = {},
    onRejectBranch: (DebugBranchBuild) -> Unit = {},
    onSavePromoteToken: (String) -> Unit = {},
    onClearPromoteToken: () -> Unit = {},
    onResetToBuiltIn: () -> Unit = {}
) {
    var showTokenDialog by remember { mutableStateOf(false) }
    var pendingConfirm by remember { mutableStateOf<Pair<DebugBranchBuild, PromoteAction>?>(null) }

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
                    text = "DEBUG · HOT-SWAP & FIFO QUEUE",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = ViColors.AmberLed,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "Pure in-app .dex hot-swap · zero APK reinstalls",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    color = ViColors.AluminumMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { showTokenDialog = true }) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = "GitHub promotion token",
                    tint = if (state.hasPromoteToken) ViColors.ReadySage else ViColors.AluminumMuted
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
                val modeLabel = if (state.activePayloadIsBuiltIn) "BUILT-IN" else "HOT-SWAP .DEX"
                Text(
                    text = "ACTIVE PAYLOAD · $modeLabel",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    color = if (state.activePayloadIsBuiltIn) ViColors.AmberLed else ViColors.ReadySage,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = "v${state.installedVersionName} · b${state.installedVersionCode} · ABI v${state.shellAbiVersion}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.installedBuildTimeUtc.isNotBlank()) {
                    Text(
                        text = "Built: ${state.installedBuildTimeUtc}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = ViColors.AluminumMuted
                    )
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!state.activePayloadIsBuiltIn && !state.isPlayFlavor) {
                        Text(
                            text = "RESET",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp,
                            color = ViColors.SignalOrange,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .border(1.dp, ViColors.SignalOrange.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                .clickable(onClick = onResetToBuiltIn)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = if (state.hasPromoteToken) "PAT: SET" else "PAT: NOT SET",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.sp,
                        color = if (state.hasPromoteToken) ViColors.ReadySage else ViColors.SignalOrange
                    )
                }
            }
        }

        if (!state.promoteStatusMessage.isNullOrBlank()) {
            Text(
                text = state.promoteStatusMessage,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = ViColors.ReadySage,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ViColors.DeckAnodized)
                    .border(1.dp, ViColors.ReadySage.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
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
            val queuedCount = state.debugBranchBuilds.count { it.queuePosition != null }
            Text(
                text = "QUEUE ($queuedCount) · ALL BRANCHES (${state.debugBranchBuilds.size})",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = ViColors.AluminumMuted,
                letterSpacing = 0.8.sp
            )
            Text(
                text = "FIFO ORDER",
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
                        text = "Discovering GitHub branches & FIFO queue...",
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
                    val isPromotingThis = state.promotingBranchName == item.branch
                    BranchBuildCard(
                        build = item,
                        shellAbiVersion = state.shellAbiVersion,
                        installedVersionCode = state.installedVersionCode,
                        installedBranch = state.installedBranch,
                        installedCommitSha = state.installedCommitSha,
                        isCurrent = isCurrent,
                        isDownloading = isDownloadingThis,
                        isPromoting = isPromotingThis,
                        downloadBusy = state.downloadingBranchName != null || state.promotingBranchName != null,
                        downloadProgress = if (isDownloadingThis) state.branchDownloadProgress else 0f,
                        onInstall = { onInstallBranch(item) },
                        onApprove = {
                            if (!state.hasPromoteToken) {
                                showTokenDialog = true
                            } else {
                                pendingConfirm = item to PromoteAction.APPROVE
                            }
                        },
                        onReject = {
                            if (!state.hasPromoteToken) {
                                showTokenDialog = true
                            } else {
                                pendingConfirm = item to PromoteAction.REJECT
                            }
                        }
                    )
                }
            }
        }
    }

    if (showTokenDialog) {
        var tokenDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            containerColor = ViColors.DeckAnodized,
            title = {
                Text(
                    text = "GITHUB PROMOTION TOKEN",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = ViColors.AmberLed
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a fine-grained PAT scoped only to VeryInterestingCamera with Actions: Read & Write. Stored encrypted via AndroidKeyStore (never baked into the APK).",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = ViColors.CeramicWhite.copy(alpha = 0.85f)
                    )
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = {
                            Text(
                                text = "github_pat_...",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = ViColors.AluminumMuted
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSavePromoteToken(tokenDraft)
                        showTokenDialog = false
                    },
                    enabled = tokenDraft.isNotBlank()
                ) {
                    Text("SAVE", fontFamily = FontFamily.Monospace, color = ViColors.ReadySage)
                }
            },
            dismissButton = {
                Row {
                    if (state.hasPromoteToken) {
                        TextButton(
                            onClick = {
                                onClearPromoteToken()
                                showTokenDialog = false
                            }
                        ) {
                            Text("CLEAR", fontFamily = FontFamily.Monospace, color = ViColors.SignalOrange)
                        }
                    }
                    TextButton(onClick = { showTokenDialog = false }) {
                        Text("CANCEL", fontFamily = FontFamily.Monospace, color = ViColors.AluminumMuted)
                    }
                }
            }
        )
    }

    pendingConfirm?.let { (target, action) ->
        val isApprove = action == PromoteAction.APPROVE
        val sha = target.manifest?.commitSha ?: target.headSha
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            containerColor = ViColors.DeckAnodized,
            title = {
                Text(
                    text = if (isApprove) "APPROVE & PROMOTE #1?" else "REJECT & ARCHIVE #1?",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = if (isApprove) ViColors.ReadySage else ViColors.SignalOrange
                )
            },
            text = {
                Text(
                    text = if (isApprove) {
                        "Dispatches promote-branch.yml to merge '${target.branch}' ($sha) into feat/very-interesting-camera and publish the next Release OTA. Remaining queued branches will require rebase/retest."
                    } else {
                        "Tags '${target.branch}' ($sha) under archive/ and removes it from the active FIFO queue so #2 becomes #1."
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = ViColors.CeramicWhite.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingConfirm = null
                        if (isApprove) onApproveBranch(target) else onRejectBranch(target)
                    }
                ) {
                    Text(
                        text = if (isApprove) "PROMOTE" else "ARCHIVE",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (isApprove) ViColors.ReadySage else ViColors.SignalOrange
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text("CANCEL", fontFamily = FontFamily.Monospace, color = ViColors.AluminumMuted)
                }
            }
        )
    }
}

@Composable
private fun BranchBuildCard(
    build: DebugBranchBuild,
    shellAbiVersion: Int,
    installedVersionCode: Long,
    installedBranch: String,
    installedCommitSha: String,
    isCurrent: Boolean,
    isDownloading: Boolean,
    isPromoting: Boolean,
    downloadBusy: Boolean,
    downloadProgress: Float,
    onInstall: () -> Unit,
    onApprove: () -> Unit,
    onReject: () -> Unit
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
    val needsShellAbi = build.isHotBundle && build.minShellAbiVersion > shellAbiVersion
    val approveEligible = DebugBranchOtaManager.canApprove(build, installedBranch, installedCommitSha)
    val rejectEligible = DebugBranchOtaManager.canReject(build)
    val isQueueHead = build.queuePosition == 1
    val isBlocked = build.blockedByBranch != null

    val statusColor = when (build.queueStatus) {
        QueueStatus.READY -> ViColors.ReadySage
        QueueStatus.NEEDS_REBASE -> ViColors.AmberLed
        QueueStatus.CONFLICT -> ViColors.SignalOrange
        else -> ViColors.AluminumMuted
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ViColors.DeckAnodized)
            .border(
                1.dp,
                when {
                    isQueueHead -> ViColors.ReadySage.copy(alpha = 0.85f)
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
            if (build.queuePosition != null) {
                Text(
                    text = "#${build.queuePosition}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 9.sp,
                    color = ViColors.ChassisGraphite,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isQueueHead) ViColors.ReadySage else ViColors.AluminumMuted)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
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
            val sizeLabel = if (manifest.sizeBytes in 1 until 1_000_000) {
                String.format(Locale.US, "%d KB", (manifest.sizeBytes / 1024L).coerceAtLeast(1L))
            } else {
                String.format(Locale.US, "%.1f MB", manifest.sizeBytes / 1_048_576.0)
            }
            Text(
                text = "App v${manifest.versionName} · build ${manifest.versionCode} · ${manifest.commitSha} · $sizeLabel",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = badgeColor
            )
            if (build.queuePosition != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = build.queueStatus.label,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.sp,
                        color = statusColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .border(1.dp, statusColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                    val queuedAt = manifest.queueCreatedAtUtc.ifBlank { manifest.builtAtUtc }
                    if (queuedAt.isNotBlank()) {
                        Text(
                            text = "Queued $queuedAt",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            color = ViColors.AluminumMuted
                        )
                    }
                }
            }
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
                    text = "Downloading & verifying ECDSA P-256 (${(downloadProgress * 100).toInt()}%)...",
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
                        text = when {
                            !build.isHotBundle -> "Legacy APK branch — push once to publish signed .dex hot bundle"
                            needsShellAbi -> "Requires Shell ABI v${build.minShellAbiVersion} (current: v$shellAbiVersion) · silent shell update"
                            isOlder -> "Older build (b${manifest.versionCode}) · hot-swaps & rolls back instantly in-app"
                            else -> "ECDSA P-256 signed .dex · instant live swap (zero reinstall)"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 8.sp,
                        color = if (needsShellAbi || !build.isHotBundle) ViColors.SignalOrange else ViColors.AluminumMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    val enabled = !downloadBusy && build.isHotBundle && !needsShellAbi
                    Text(
                        text = when {
                            !build.isHotBundle -> "NO .DEX"
                            needsShellAbi -> "ABI v${build.minShellAbiVersion}"
                            isCurrent -> "RELOAD"
                            isOlder -> "ROLLBACK"
                            else -> "HOT SWAP"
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
                                    isOlder -> ViColors.AmberLed
                                    else -> ViColors.ReadySage
                                }
                            )
                            .clickable(enabled = enabled, onClick = onInstall)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                // FIFO promotion controls
                if (isQueueHead) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val approveEnabled = approveEligible && !downloadBusy && !isPromoting
                        val approveLabel = when {
                            isPromoting -> "DISPATCHING..."
                            build.queueStatus == QueueStatus.CONFLICT -> "CONFLICT · FIX FIRST"
                            !isCurrent -> "INSTALL TO APPROVE"
                            else -> "APPROVE #1"
                        }
                        Text(
                            text = approveLabel,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            color = if (approveEnabled) ViColors.ChassisGraphite else ViColors.AluminumMuted,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (approveEnabled) ViColors.ReadySage else ViColors.InsetWell
                                )
                                .clickable(enabled = approveEnabled, onClick = onApprove)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                        if (rejectEligible) {
                            val rejectEnabled = !downloadBusy && !isPromoting
                            Text(
                                text = "REJECT",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = if (rejectEnabled) ViColors.SignalOrange else ViColors.AluminumMuted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(
                                        1.dp,
                                        if (rejectEnabled) ViColors.SignalOrange.copy(alpha = 0.7f) else ViColors.BevelHighlight.copy(alpha = 0.4f),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable(enabled = rejectEnabled, onClick = onReject)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                } else if (isBlocked) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(ViColors.InsetWell)
                            .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Locked behind #1",
                            tint = ViColors.AluminumMuted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "LOCKED · WAIT FOR #1 (${build.blockedByBranch})",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            color = ViColors.AluminumMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
