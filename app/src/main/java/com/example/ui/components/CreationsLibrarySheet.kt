package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.library.CreationEntity
import com.example.shapes.DepthQualityLevel
import com.example.ui.theme.NeuroCyan
import com.example.ui.theme.NeuroError
import com.example.ui.theme.NeuroOutline
import com.example.ui.theme.NeuroOutlineSubtle
import com.example.ui.theme.NeuroSurface
import com.example.ui.theme.NeuroSurfaceElevated
import com.example.ui.theme.NeuroTextPrimary
import com.example.ui.theme.NeuroTextSecondary
import com.example.ui.theme.NeuroVoid
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreationsLibrarySheet(
    creations: List<CreationEntity>,
    activeTitle: String,
    onSaveCurrent: () -> Unit,
    onOpenCreation: (CreationEntity) -> Unit,
    onRenameCreation: (id: String, newTitle: String) -> Unit,
    onDuplicateCreation: (CreationEntity) -> Unit,
    onToggleFavorite: (CreationEntity) -> Unit,
    onExportCreation: (CreationEntity, asPly: Boolean) -> Unit,
    onDeleteCreation: (CreationEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renameTarget by remember { mutableStateOf<CreationEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NeuroSurface,
        contentColor = NeuroTextPrimary,
        modifier = Modifier.testTag("creations_library_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = NeuroTextPrimary
                    )
                    Text(
                        text = stringResource(R.string.library_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroTextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.settings_close),
                        tint = NeuroTextSecondary
                    )
                }
            }

            Button(
                onClick = onSaveCurrent,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NeuroCyan,
                    contentColor = NeuroVoid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("library_save_current_button")
            ) {
                Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save \"$activeTitle\" Snapshot", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            if (creations.isEmpty()) {
                Surface(
                    color = NeuroSurfaceElevated,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NeuroOutlineSubtle, RoundedCornerShape(18.dp))
                ) {
                    Text(
                        text = stringResource(R.string.library_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeuroTextSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 430.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(creations, key = { it.id }) { item ->
                        CreationCard(
                            entity = item,
                            onOpen = { onOpenCreation(item) },
                            onRename = {
                                renameTarget = item
                                renameInput = item.title
                            },
                            onDuplicate = { onDuplicateCreation(item) },
                            onToggleFavorite = { onToggleFavorite(item) },
                            onExportPly = { onExportCreation(item, true) },
                            onExportJson = { onExportCreation(item, false) },
                            onDelete = { onDeleteCreation(item) }
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = NeuroSurface,
            title = { Text(stringResource(R.string.library_rename), color = NeuroTextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameCreation(target.id, renameInput)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NeuroCyan, contentColor = NeuroVoid)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.text_cancel), color = NeuroTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun CreationCard(
    entity: CreationEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleFavorite: () -> Unit,
    onExportPly: () -> Unit,
    onExportJson: () -> Unit,
    onDelete: () -> Unit
) {
    val qualityLabel = runCatching {
        DepthQualityLevel.valueOf(entity.qualityLevelName).badgeTitle
    }.getOrDefault(entity.qualityLevelName)

    Surface(
        color = NeuroSurfaceElevated,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, NeuroOutline, RoundedCornerShape(18.dp))
            .testTag("creation_card_${entity.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val imgFile = entity.sourceImagePath?.let { File(it) }?.takeIf { it.exists() }
                if (imgFile != null) {
                    AsyncImage(
                        model = imgFile,
                        contentDescription = entity.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, NeuroOutlineSubtle, RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeuroVoid)
                            .border(1.dp, NeuroOutlineSubtle, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Psychology,
                            contentDescription = null,
                            tint = NeuroCyan
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entity.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = NeuroTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$qualityLabel • ${entity.pointCount} pts",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entity.motionTypeName} • ${entity.providerSummary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeuroTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (entity.isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Toggle Favorite",
                        tint = if (entity.isFavorite) NeuroCyan else NeuroTextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onOpen,
                    colors = ButtonDefaults.buttonColors(containerColor = NeuroCyan, contentColor = NeuroVoid),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_open))
                }
                OutlinedButton(onClick = onRename, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_rename), color = NeuroTextPrimary)
                }
                OutlinedButton(onClick = onDuplicate, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_duplicate), color = NeuroTextPrimary)
                }
                OutlinedButton(onClick = onExportPly, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_export_ply), color = NeuroTextPrimary)
                }
                OutlinedButton(onClick = onExportJson, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_export_json), color = NeuroTextPrimary)
                }
                OutlinedButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = NeuroError, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.library_delete), color = NeuroError)
                }
            }
        }
    }
}
