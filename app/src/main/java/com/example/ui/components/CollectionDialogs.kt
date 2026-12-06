package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CollectionAccentColor
import com.example.data.FileCollectionSummary
import com.example.data.StorageItem

@Composable
fun collectionAccentColor(colorIndex: Int): Color =
  when (CollectionAccentColor.fromIndex(colorIndex)) {
    CollectionAccentColor.BLUE -> Color(0xFF2563EB)
    CollectionAccentColor.INDIGO -> Color(0xFF4F46E5)
    CollectionAccentColor.TEAL -> Color(0xFF0D9488)
    CollectionAccentColor.AMBER -> Color(0xFFD97706)
    CollectionAccentColor.ROSE -> Color(0xFFE11D48)
    CollectionAccentColor.VIOLET -> Color(0xFF7C3AED)
  }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToCollectionSheet(
  targets: List<StorageItem>,
  collections: List<FileCollectionSummary>,
  memberships: Map<String, Set<String>>,
  onToggleCollection: (FileCollectionSummary) -> Unit,
  onCreateNewCollection: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.surface,
    modifier = Modifier.testTag("add_to_collection_sheet"),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp)
          .padding(bottom = 24.dp),
    ) {
      Text(
        text = stringResource(R.string.collections_sheet_title),
        style = typography.titleLarge,
        color = colors.onSurface,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text =
          if (targets.size == 1) {
            stringResource(R.string.collections_sheet_single_subtitle, targets.first().displayName)
          } else {
            stringResource(R.string.collections_sheet_multi_subtitle, targets.size)
          },
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(16.dp))

      if (collections.isEmpty()) {
        Surface(
          color = colors.surfaceContainerLow,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = stringResource(R.string.collections_sheet_empty),
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
          )
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(vertical = 2.dp),
        ) {
          items(collections, key = { it.id }) { collection ->
            val allMembers =
              targets.isNotEmpty() &&
                targets.all { collection.id in (memberships[it.path] ?: emptySet()) }
            val someMembers =
              !allMembers &&
                targets.any { collection.id in (memberships[it.path] ?: emptySet()) }
            val accent = collectionAccentColor(collection.colorIndex)

            Surface(
              shape = RoundedCornerShape(14.dp),
              color =
                if (allMembers) {
                  colors.primaryContainer.copy(alpha = 0.35f)
                } else {
                  colors.surfaceContainerLow
                },
              border =
                BorderStroke(
                  width = if (allMembers) 1.dp else 0.5.dp,
                  color = if (allMembers) colors.primary else colors.outlineVariant,
                ),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { onToggleCollection(collection) }
                  .testTag("collection_picker_row_${collection.name}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier =
                    Modifier.size(38.dp)
                      .clip(RoundedCornerShape(10.dp))
                      .background(accent.copy(alpha = 0.14f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.CollectionsBookmark,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = collection.name,
                    style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = stringResource(R.string.collections_item_count_format, collection.itemCount),
                    style = typography.labelSmall,
                    color = colors.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                  modifier =
                    Modifier.size(24.dp)
                      .clip(CircleShape)
                      .background(
                        when {
                          allMembers -> colors.primary
                          someMembers -> colors.primary.copy(alpha = 0.25f)
                          else -> Color.Transparent
                        },
                      )
                      .border(
                        width = 1.5.dp,
                        color = if (allMembers || someMembers) colors.primary else colors.outline,
                        shape = CircleShape,
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  if (allMembers) {
                    Icon(
                      imageVector = Icons.Rounded.Check,
                      contentDescription = null,
                      tint = colors.onPrimary,
                      modifier = Modifier.size(15.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      OutlinedButton(
        onClick = onCreateNewCollection,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_create_collection_button"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.collections_sheet_new_button))
      }
    }
  }
}

@Composable
fun CreateOrEditCollectionDialog(
  initialName: String = "",
  initialColorIndex: Int = 0,
  isEditing: Boolean = false,
  onConfirm: (name: String, colorIndex: Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var name by remember(initialName) { mutableStateOf(initialName) }
  var selectedColorIndex by remember(initialColorIndex) { mutableIntStateOf(initialColorIndex) }
  var showError by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text =
          stringResource(
            if (isEditing) R.string.collections_rename_dialog_title else R.string.collections_create_dialog_title,
          ),
      )
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = name,
          onValueChange = {
            name = it
            if (showError && it.isNotBlank()) showError = false
          },
          label = { Text(stringResource(R.string.collections_name_label)) },
          placeholder = { Text(stringResource(R.string.collections_name_placeholder)) },
          singleLine = true,
          isError = showError,
          supportingText =
            if (showError) {
              { Text(stringResource(R.string.collections_name_error_empty)) }
            } else {
              null
            },
          modifier = Modifier.fillMaxWidth().testTag("collection_name_input"),
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
          text = stringResource(R.string.collections_color_label),
          style = typography.labelMedium,
          color = colors.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          CollectionAccentColor.entries.forEach { preset ->
            val swatch = collectionAccentColor(preset.colorIndex)
            val isSelected = selectedColorIndex == preset.colorIndex
            Box(
              modifier =
                Modifier.size(34.dp)
                  .clip(CircleShape)
                  .background(swatch)
                  .border(
                    width = if (isSelected) 2.5.dp else 0.dp,
                    color = if (isSelected) colors.onSurface else Color.Transparent,
                    shape = CircleShape,
                  )
                  .clickable { selectedColorIndex = preset.colorIndex }
                  .testTag("collection_color_${preset.colorIndex}"),
              contentAlignment = Alignment.Center,
            ) {
              if (isSelected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (name.trim().isEmpty()) {
            showError = true
          } else {
            onConfirm(name.trim(), selectedColorIndex)
          }
        },
        modifier = Modifier.testTag("collection_dialog_confirm"),
      ) {
        Text(
          stringResource(
            if (isEditing) R.string.collections_save_button else R.string.collections_create_confirm,
          ),
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
fun DeleteCollectionConfirmDialog(
  collection: FileCollectionSummary,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.collections_delete_title)) },
    text = {
      Text(
        text = stringResource(R.string.collections_delete_message, collection.name),
        color = colors.onSurfaceVariant,
      )
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
        modifier = Modifier.testTag("collection_delete_confirm"),
      ) {
        Text(stringResource(R.string.collections_delete_confirm))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel))
      }
    },
  )
}
