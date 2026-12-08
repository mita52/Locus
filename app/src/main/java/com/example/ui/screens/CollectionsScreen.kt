package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CollectionEntryItem
import com.example.data.FileCollectionSummary
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.ui.LocusUiState
import com.example.ui.components.SelectionIndicator
import com.example.ui.components.StorageItemBadge
import com.example.ui.components.collectionAccentColor

@Composable
fun CollectionsScreen(
  uiState: LocusUiState,
  onCloseCollections: () -> Unit,
  onOpenCollectionDetail: (String) -> Unit,
  onCloseCollectionDetail: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onOpenCreateCollection: () -> Unit,
  onOpenRenameCollection: (FileCollectionSummary) -> Unit,
  onRequestDeleteCollection: (FileCollectionSummary) -> Unit,
  onEntryClick: (CollectionEntryItem) -> Unit,
  onEntryLongClick: (CollectionEntryItem) -> Unit,
  onToggleEntrySelection: (String) -> Unit,
  onToggleSelectAllEntries: () -> Unit,
  onClearEntrySelection: () -> Unit,
  onRemoveSelectedEntries: () -> Unit,
  onRemoveSingleEntry: (String) -> Unit,
  onRemoveMissingEntries: () -> Unit,
  onOpenOriginalLocation: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
  onTogglePinCollection: (FileCollectionSummary) -> Unit = {},
  backHandlerEnabled: Boolean = true,
) {
  val activeCollection = uiState.activeCollection

  BackHandler(enabled = backHandlerEnabled) {
    when {
      uiState.isCollectionSelectionMode -> onClearEntrySelection()
      activeCollection != null -> onCloseCollectionDetail()
      else -> onCloseCollections()
    }
  }

  val colors = MaterialTheme.colorScheme
  val showFab = activeCollection == null

  Scaffold(
    modifier = Modifier.fillMaxSize().testTag("collections_screen"),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
    floatingActionButton = {
      if (showFab) {
        FloatingActionButton(
          onClick = onOpenCreateCollection,
          containerColor = colors.primary,
          contentColor = colors.onPrimary,
          shape = RoundedCornerShape(16.dp),
          modifier = Modifier.testTag("create_collection_fab"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = stringResource(R.string.collections_create_action),
          )
        }
      }
    },
    bottomBar = {
      if (activeCollection != null && uiState.isCollectionSelectionMode) {
        CollectionSelectionBottomBar(
          selectedCount = uiState.selectedCollectionItemPaths.size,
          onRemoveSelected = onRemoveSelectedEntries,
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(modifier = Modifier.fillMaxSize().widthIn(max = 760.dp)) {
        AnimatedContent(
          targetState = activeCollection?.id,
          transitionSpec = {
            if (targetState != null && initialState == null) {
              (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(180)))
            } else if (targetState == null && initialState != null) {
              (slideInHorizontally(tween(240)) { -it / 6 } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(180)))
            } else {
              fadeIn(tween(200)) togetherWith fadeOut(tween(160))
            }
          },
          label = "CollectionDetailTransition",
        ) { targetCollectionId ->
          val detailCollection =
            targetCollectionId?.let { id -> uiState.collections.firstOrNull { it.id == id } }
          if (detailCollection == null) {
            CollectionsOverviewContent(
              collections = uiState.collections,
              onBack = onCloseCollections,
              onOpenCollection = onOpenCollectionDetail,
              onCreateCollection = onOpenCreateCollection,
              onRenameCollection = onOpenRenameCollection,
              onDeleteCollection = onRequestDeleteCollection,
              onTogglePinCollection = onTogglePinCollection,
            )
          } else {
            CollectionDetailContent(
              collection = detailCollection,
              uiState = uiState,
              onBack = onCloseCollectionDetail,
              onTogglePinCollection = { onTogglePinCollection(detailCollection) },
              onRenameCollection = { onOpenRenameCollection(detailCollection) },
              onDeleteCollection = { onRequestDeleteCollection(detailCollection) },
              onSearchQueryChange = onSearchQueryChange,
              onToggleSelectAll = onToggleSelectAllEntries,
              onClearSelection = onClearEntrySelection,
              onEntryClick = onEntryClick,
              onEntryLongClick = onEntryLongClick,
              onToggleEntrySelection = onToggleEntrySelection,
              onRemoveSingleEntry = onRemoveSingleEntry,
              onRemoveMissingEntries = onRemoveMissingEntries,
              onOpenOriginalLocation = onOpenOriginalLocation,
              onOpenWithExternal = onOpenWithExternal,
              onViewDetails = onViewDetails,
              onShareItem = onShareItem,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CollectionsOverviewContent(
  collections: List<FileCollectionSummary>,
  onBack: () -> Unit,
  onOpenCollection: (String) -> Unit,
  onCreateCollection: () -> Unit,
  onRenameCollection: (FileCollectionSummary) -> Unit,
  onDeleteCollection: (FileCollectionSummary) -> Unit,
  onTogglePinCollection: (FileCollectionSummary) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("collections_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = stringResource(R.string.cd_navigate_up),
          tint = colors.onSurface,
        )
      }
      Spacer(modifier = Modifier.width(4.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.collections_title),
          style = typography.titleLarge,
          color = colors.onBackground,
        )
        val pinnedCount = collections.count { it.isPinned }
        Text(
          text =
            if (pinnedCount > 0) {
              "${stringResource(R.string.collections_count_format, collections.size)} • ${
                stringResource(R.string.collections_pinned_count_format, pinnedCount)
              }"
            } else {
              stringResource(R.string.collections_count_format, collections.size)
            },
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = onCreateCollection,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("collections_header_add_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Add,
          contentDescription = stringResource(R.string.collections_create_action),
          tint = colors.primary,
        )
      }
    }

    Text(
      text = stringResource(R.string.collections_subtitle),
      style = typography.bodySmall,
      color = colors.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )

    if (collections.isEmpty()) {
      Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.size(72.dp)
              .clip(RoundedCornerShape(20.dp))
              .background(colors.primaryContainer.copy(alpha = 0.7f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.CollectionsBookmark,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(34.dp),
          )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
          text = stringResource(R.string.collections_empty_title),
          style = typography.titleMedium,
          color = colors.onSurface,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.collections_empty_subtitle),
          style = typography.bodyMedium,
          color = colors.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
          onClick = onCreateCollection,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.height(48.dp).testTag("collections_empty_create_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.collections_create_action))
        }
      }
    } else {
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("collections_grid"),
      ) {
        items(collections, key = { it.id }) { collection ->
          CollectionSummaryCard(
            collection = collection,
            onClick = { onOpenCollection(collection.id) },
            onTogglePin = { onTogglePinCollection(collection) },
            onRename = { onRenameCollection(collection) },
            onDelete = { onDeleteCollection(collection) },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }
}

@Composable
private fun CollectionSummaryCard(
  collection: FileCollectionSummary,
  onClick: () -> Unit,
  onTogglePin: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val accent = collectionAccentColor(collection.colorIndex)
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onClick)
        .testTag("collection_card_${collection.name}"),
    shape = RoundedCornerShape(18.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.5.dp, colors.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(accent.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.CollectionsBookmark,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp),
          )
        }

        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("collection_card_more_${collection.name}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_actions),
              tint = colors.onSurfaceVariant,
            )
          }
          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
          ) {
            DropdownMenuItem(
              text = {
                Text(
                  stringResource(
                    if (collection.isPinned) {
                      R.string.collections_unpin_action
                    } else {
                      R.string.collections_pin_action
                    },
                  ),
                )
              },
              leadingIcon = {
                Icon(
                  imageVector =
                    if (collection.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                  contentDescription = null,
                )
              },
              onClick = {
                menuExpanded = false
                onTogglePin()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.collections_rename_action)) },
              leadingIcon = {
                Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null)
              },
              onClick = {
                menuExpanded = false
                onRename()
              },
            )
            DropdownMenuItem(
              text = {
                Text(
                  text = stringResource(R.string.collections_delete_action),
                  color = colors.error,
                )
              },
              leadingIcon = {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error)
              },
              onClick = {
                menuExpanded = false
                onDelete()
              },
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = collection.name,
        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = colors.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(end = 10.dp),
      )

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(end = 10.dp),
      ) {
        Text(
          text = stringResource(R.string.collections_item_count_format, collection.itemCount),
          style = typography.labelSmall,
          color = colors.onSurfaceVariant,
        )
        if (collection.isPinned) {
          Icon(
            imageVector = Icons.Rounded.PushPin,
            contentDescription = stringResource(R.string.cd_pinned_badge),
            tint = accent,
            modifier = Modifier.size(13.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun CollectionDetailContent(
  collection: FileCollectionSummary,
  uiState: LocusUiState,
  onBack: () -> Unit,
  onTogglePinCollection: () -> Unit,
  onRenameCollection: () -> Unit,
  onDeleteCollection: () -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onToggleSelectAll: () -> Unit,
  onClearSelection: () -> Unit,
  onEntryClick: (CollectionEntryItem) -> Unit,
  onEntryLongClick: (CollectionEntryItem) -> Unit,
  onToggleEntrySelection: (String) -> Unit,
  onRemoveSingleEntry: (String) -> Unit,
  onRemoveMissingEntries: () -> Unit,
  onOpenOriginalLocation: (StorageItem) -> Unit,
  onOpenWithExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShareItem: (StorageItem) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val accent = collectionAccentColor(collection.colorIndex)
  var headerMenuExpanded by remember { mutableStateOf(false) }

  val missingCount =
    remember(uiState.activeCollectionEntries) {
      uiState.activeCollectionEntries.count { !it.existsOnStorage }
    }

  Column(modifier = Modifier.fillMaxSize()) {
    if (uiState.isCollectionSelectionMode) {
      Surface(
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().testTag("collection_selection_top_bar"),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onClearSelection,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_exit_selection),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              stringResource(
                R.string.selection_count_format,
                uiState.selectedCollectionItemPaths.size,
              ),
            style = typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = onToggleSelectAll,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Rounded.DoneAll,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.action_select_all))
          }
        }
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("collection_detail_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = stringResource(R.string.cd_navigate_up),
            tint = colors.onSurface,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Box(
          modifier =
            Modifier.size(32.dp)
              .clip(RoundedCornerShape(9.dp))
              .background(accent.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.CollectionsBookmark,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = collection.name,
            style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              stringResource(
                R.string.collections_item_count_format,
                uiState.filteredCollectionEntries.size,
              ),
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }

        IconButton(
          onClick = onTogglePinCollection,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("collection_detail_pin_button"),
        ) {
          Icon(
            imageVector =
              if (collection.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            contentDescription =
              stringResource(
                if (collection.isPinned) {
                  R.string.collections_unpin_action
                } else {
                  R.string.collections_pin_action
                },
              ),
            tint = if (collection.isPinned) accent else colors.onSurfaceVariant,
          )
        }

        Box {
          IconButton(
            onClick = { headerMenuExpanded = true },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_actions),
              tint = colors.onSurfaceVariant,
            )
          }
          DropdownMenu(
            expanded = headerMenuExpanded,
            onDismissRequest = { headerMenuExpanded = false },
          ) {
            DropdownMenuItem(
              text = {
                Text(
                  stringResource(
                    if (collection.isPinned) {
                      R.string.collections_unpin_action
                    } else {
                      R.string.collections_pin_action
                    },
                  ),
                )
              },
              leadingIcon = {
                Icon(
                  imageVector =
                    if (collection.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                  contentDescription = null,
                )
              },
              onClick = {
                headerMenuExpanded = false
                onTogglePinCollection()
              },
            )
            DropdownMenuItem(
              text = { Text(stringResource(R.string.collections_rename_action)) },
              leadingIcon = {
                Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null)
              },
              onClick = {
                headerMenuExpanded = false
                onRenameCollection()
              },
            )
            DropdownMenuItem(
              text = {
                Text(
                  text = stringResource(R.string.collections_delete_action),
                  color = colors.error,
                )
              },
              leadingIcon = {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = colors.error)
              },
              onClick = {
                headerMenuExpanded = false
                onDeleteCollection()
              },
            )
          }
        }
      }
    }

    SearchBarInput(
      query = uiState.collectionSearchQuery,
      onQueryChange = onSearchQueryChange,
      placeholderText = stringResource(R.string.collections_search_placeholder),
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )

    if (missingCount > 0) {
      Surface(
        color = colors.errorContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = colors.error,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.collections_missing_banner_format, missingCount),
            style = typography.labelSmall,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
          )
          TextButton(onClick = onRemoveMissingEntries) {
            Text(
              text = stringResource(R.string.collections_cleanup_missing),
              style = typography.labelMedium,
            )
          }
        }
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        uiState.isLoadingCollectionItems -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = colors.primary, strokeWidth = 2.5.dp)
          }
        }
        uiState.filteredCollectionEntries.isEmpty() -> {
          Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier =
                Modifier.size(64.dp)
                  .clip(RoundedCornerShape(18.dp))
                  .background(colors.surfaceContainerLow),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.CollectionsBookmark,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
              )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
              text =
                stringResource(
                  if (uiState.collectionSearchQuery.isNotBlank()) {
                    R.string.empty_search_title
                  } else {
                    R.string.collections_detail_empty_title
                  },
                ),
              style = typography.titleMedium,
              color = colors.onSurface,
              textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text =
                stringResource(
                  if (uiState.collectionSearchQuery.isNotBlank()) {
                    R.string.empty_search_subtitle
                  } else {
                    R.string.collections_detail_empty_subtitle
                  },
                ),
              style = typography.bodyMedium,
              color = colors.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
        else -> {
          LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("collection_items_list"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
          ) {
            itemsIndexed(
              items = uiState.filteredCollectionEntries,
              key = { _, entry -> entry.item.path },
            ) { index, entry ->
              val isSelected = entry.item.path in uiState.selectedCollectionItemPaths
              CollectionEntryRow(
                entry = entry,
                showExtension = uiState.appSettings.showExtensions,
                isSelectionMode = uiState.isCollectionSelectionMode,
                isSelected = isSelected,
                onClick = {
                  if (uiState.isCollectionSelectionMode) {
                    onToggleEntrySelection(entry.item.path)
                  } else {
                    onEntryClick(entry)
                  }
                },
                onLongClick = {
                  if (uiState.isCollectionSelectionMode) {
                    onToggleEntrySelection(entry.item.path)
                  } else {
                    onEntryLongClick(entry)
                  }
                },
                onRemoveFromCollection = { onRemoveSingleEntry(entry.item.path) },
                onOpenOriginalLocation = { onOpenOriginalLocation(entry.item) },
                onOpenWithExternal = { onOpenWithExternal(entry.item) },
                onViewDetails = { onViewDetails(entry.item) },
                onShareItem = { onShareItem(entry.item) },
                showDivider = index < uiState.filteredCollectionEntries.lastIndex,
                modifier = Modifier.animateItem(),
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollectionEntryRow(
  entry: CollectionEntryItem,
  showExtension: Boolean,
  isSelectionMode: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  onRemoveFromCollection: () -> Unit,
  onOpenOriginalLocation: () -> Unit,
  onOpenWithExternal: () -> Unit,
  onViewDetails: () -> Unit,
  onShareItem: () -> Unit,
  showDivider: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptics = LocalHapticFeedback.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val item = entry.item
  val shownName = FileFormatUtils.formatDisplayName(item.displayName, item.isDirectory, showExtension)
  var menuExpanded by remember { mutableStateOf(false) }

  val rowBackground =
    if (isSelected) colors.primaryContainer.copy(alpha = 0.35f) else Color.Transparent
  val borderModifier =
    if (isSelected) {
      Modifier.border(1.dp, colors.primary.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
    } else {
      Modifier
    }

  val locationHint =
    remember(item.parentPath) {
      val norm = item.parentPath.replace('\\', '/').trimEnd('/')
      when {
        norm == "/storage/emulated/0" -> "内部ストレージ"
        norm.startsWith("/storage/emulated/0/") ->
          norm.removePrefix("/storage/emulated/0/")
        else -> norm.substringAfterLast('/', norm)
      }
    }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(14.dp))
          .background(rowBackground)
          .then(borderModifier)
          .combinedClickable(
            onClick = onClick,
            onLongClick = {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              onLongClick()
            },
          )
          .padding(horizontal = 12.dp, vertical = 12.dp)
          .testTag("collection_entry_${item.displayName}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSelectionMode) {
        SelectionIndicator(isSelected = isSelected)
        Spacer(modifier = Modifier.width(12.dp))
      }

      StorageItemBadge(item = item, containerSize = 48.dp, iconSize = 22.dp)

      Spacer(modifier = Modifier.width(14.dp))

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = shownName,
          style = typography.titleSmall,
          color = if (entry.existsOnStorage) colors.onSurface else colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        if (!entry.existsOnStorage) {
          Text(
            text = stringResource(R.string.collections_missing_file_badge),
            style = typography.labelSmall,
            color = colors.error,
          )
        } else {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!item.isDirectory) {
              Text(
                text = FileFormatUtils.formatFileSize(item.sizeBytes),
                style = typography.labelSmall,
                color = colors.onSurfaceVariant,
              )
            } else {
              Text(
                text = stringResource(R.string.folder_label),
                style = typography.labelSmall,
                color = colors.primary,
              )
            }
            if (locationHint.isNotBlank()) {
              Text(
                text = "• $locationHint",
                style = typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      if (!isSelectionMode) {
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("collection_entry_more_${item.displayName}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_actions),
              tint = colors.onSurfaceVariant,
            )
          }
          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
          ) {
            if (entry.existsOnStorage) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.collections_open_original_location)) },
                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onOpenOriginalLocation()
                },
              )
              if (!item.isDirectory) {
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_open_with)) },
                  leadingIcon = {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null)
                  },
                  onClick = {
                    menuExpanded = false
                    onOpenWithExternal()
                  },
                )
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_view_details)) },
                  leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onViewDetails()
                  },
                )
                DropdownMenuItem(
                  text = { Text(stringResource(R.string.action_share)) },
                  leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                  onClick = {
                    menuExpanded = false
                    onShareItem()
                  },
                )
              }
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
            }
            DropdownMenuItem(
              text = {
                Text(
                  text = stringResource(R.string.collections_remove_from_collection),
                  color = colors.error,
                )
              },
              leadingIcon = {
                Icon(
                  Icons.Outlined.BookmarkRemove,
                  contentDescription = null,
                  tint = colors.error,
                )
              },
              onClick = {
                menuExpanded = false
                onRemoveFromCollection()
              },
            )
          }
        }
      }
    }

    if (showDivider && !isSelected) {
      HorizontalDivider(
        modifier = Modifier.padding(start = if (isSelectionMode) 102.dp else 70.dp, end = 12.dp),
        thickness = 0.5.dp,
        color = colors.outlineVariant,
      )
    }
  }
}

@Composable
private fun CollectionSelectionBottomBar(
  selectedCount: Int,
  onRemoveSelected: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    color = colors.surface,
    tonalElevation = 4.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Button(
        onClick = onRemoveSelected,
        enabled = selectedCount > 0,
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("collection_remove_selected_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.error,
            contentColor = colors.onError,
          ),
      ) {
        Icon(
          imageVector = Icons.Outlined.BookmarkRemove,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.collections_remove_selected))
      }
    }
  }
}
