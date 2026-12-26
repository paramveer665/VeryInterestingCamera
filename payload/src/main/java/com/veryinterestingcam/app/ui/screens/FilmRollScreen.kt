package com.veryinterestingcam.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veryinterestingcam.app.imaging.BitmapImageAdapter
import com.veryinterestingcam.app.model.CapturedPhotoItem
import com.veryinterestingcam.app.ui.theme.ViColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Contact-sheet gallery viewer for burned-in shots stored directly in DCIM/VeryInterestingCam.
 */
@Composable
fun FilmRollScreen(
    shots: List<CapturedPhotoItem>,
    onBack: () -> Unit,
    onDelete: (CapturedPhotoItem) -> Unit
) {
    val context = LocalContext.current
    var selectedShot by remember { mutableStateOf<CapturedPhotoItem?>(null) }
    var pendingDelete by remember { mutableStateOf<CapturedPhotoItem?>(null) }

    BackHandler(enabled = selectedShot != null || pendingDelete != null) {
        if (pendingDelete != null) {
            pendingDelete = null
        } else {
            selectedShot = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ViColors.ChassisGraphite)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ViColors.DeckAnodized)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(ViColors.MachinedCap)
                    .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(8.dp))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = ViColors.CeramicWhite, modifier = Modifier.size(18.dp))
            }
            Column {
                Text("FILM ROLL", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 14.sp, letterSpacing = 1.4.sp, color = ViColors.CeramicWhite)
                Text("${shots.size} EXPOSURES · DCIM/VeryInterestingCam", fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = ViColors.AluminumMuted)
            }
        }

        if (shots.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("NO EXPOSURES YET", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ViColors.AluminumMuted)
                    Text("Burned-in JPEGs appear here immediately after shutter release.", fontSize = 12.sp, color = ViColors.AluminumDim)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(shots, key = { it.contentUri }) { shot ->
                    FilmRollTile(shot = shot, onClick = { selectedShot = shot })
                }
            }
        }
    }

    // Full-screen shot inspector
    val inspected = selectedShot
    if (inspected != null) {
        var fullBitmap by remember(inspected.contentUri) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(inspected.contentUri) {
            fullBitmap = withContext(Dispatchers.IO) {
                BitmapImageAdapter.decodeThumbnailFromUri(context, Uri.parse(inspected.contentUri), maxDimension = 1440)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ViColors.InsetWell)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val bmp = fullBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = inspected.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color(0xAA0B0C0E))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = inspected.presetName ?: "BURNED-IN",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp,
                        color = ViColors.SignalOrange
                    )
                    Text(
                        text = SimpleDateFormat("yyyy-MM-dd · HH:mm", Locale.US).format(Date(inspected.dateTakenMs)),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.5.sp,
                        color = ViColors.AluminumMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ViColors.MachinedCap)
                        .clickable { selectedShot = null },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = ViColors.CeramicWhite, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xCC0B0C0E))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ViewerActionButton("SHARE", Icons.Outlined.Share, ViColors.CeramicWhite) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, Uri.parse(inspected.contentUri))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share burned-in shot"))
                }
                ViewerActionButton("DELETE", Icons.Outlined.DeleteOutline, ViColors.DangerRed) {
                    pendingDelete = inspected
                }
            }
        }
    }

    val del = pendingDelete
    if (del != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = ViColors.DeckAnodized,
            title = { Text("Delete Exposure?", color = ViColors.CeramicWhite, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) },
            text = { Text("Removes ${del.displayName} from DCIM/VeryInterestingCam.", color = ViColors.AluminumMuted) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(del)
                    pendingDelete = null
                    selectedShot = null
                }) {
                    Text("DELETE", color = ViColors.DangerRed, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("CANCEL", color = ViColors.CeramicWhite, fontFamily = FontFamily.Monospace)
                }
            }
        )
    }
}

@Composable
private fun FilmRollTile(shot: CapturedPhotoItem, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember(shot.contentUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(shot.contentUri) {
        thumb = withContext(Dispatchers.IO) {
            BitmapImageAdapter.decodeThumbnailFromUri(context, Uri.parse(shot.contentUri), maxDimension = 300)
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(ViColors.InsetWell)
            .border(1.dp, ViColors.BevelHighlight.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = shot.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        shot.presetName?.let { name ->
            Text(
                text = name,
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
                fontWeight = FontWeight.Bold,
                color = ViColors.CeramicWhite,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xBB0B0C0E))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ViewerActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ViColors.MachinedCap)
            .border(1.dp, ViColors.BevelHighlight, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(18.dp))
        Text(label, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = color)
    }
}
