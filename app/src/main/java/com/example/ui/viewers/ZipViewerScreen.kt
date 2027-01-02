package com.example.ui.viewers

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.ZipArchiveEntryItem
import com.example.data.ZipArchiveHelper
import com.example.data.ZipArchiveIndex
import com.example.data.ZipEntryPreviewResult
import com.example.data.ZipUnsupportedReason
import com.example.ui.components.StorageCategoryBadge
import com.example.ui.components.ZipCreateFolderDialog
import com.example.ui.components.ZipDeleteConfirmDialog
import com.example.ui.components.ZipPasswordDialog
import com.example.ui.components.ZipRenameEntryDialog
import com.example.ui.screens.SearchBarInput
import com.example.ui.theme.LocusMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ActiveZipPreview(
  val entry: ZipArchiveEntryItem,
  val result: ZipEntryPreviewResult,
)

private data class ActiveZipInfoModal(
  val entry: ZipArchiveEntryItem,
  val unsupportedReason: ZipUnsupportedReason? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZipViewerScreen(
  item: StorageItem,
  isActive: Boolean = true,
  canEdit: Boolean = false,
  reloadKey: Int = 0,
  isMutating: Boolean = false,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
  onShowCopiedNotice: () -> Unit = {},
  onExtractArchive: ((StorageItem, password: String?, knownEncrypted: Boolean) -> Unit)? = null,
  onExtractEntry: ((ZipArchiveEntryItem, password: String?, knownEncrypted: Boolean) -> Unit)? = null,
  onAddFiles: ((List<Uri>, targetZipDir: String, charsetName: String) -> Unit)? = null,
  onCreateFolder: ((parentZipDir: String, folderName: String, charsetName: String) -> Unit)? = null,
  onRenameEntry: ((ZipArchiveEntryItem, newName: String, charsetName: String) -> Unit)? = null,
  onDeleteEntry: ((ZipArchiveEntryItem, charsetName: String) -> Unit)? = null,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val coroutineScope = rememberCoroutineScope()

  var archiveIndex by remember(item.path) { mutableStateOf<ZipArchiveIndex?>(null) }
  var isLoading by remember(item.path) { mutableStateOf(true) }
  var errorMessage by remember(item.path) { mutableStateOf<String?>(null) }

  var currentZipPath by rememberSaveable(item.path) { mutableStateOf("") }
  var searchQuery by rememberSaveable(item.path) { mutableStateOf("") }
  var isReadingEntry by remember { mutableStateOf(false) }
  var activePreview by remember { mutableStateOf<ActiveZipPreview?>(null) }
  var activeInfoModal by remember { mutableStateOf<ActiveZipInfoModal?>(null) }

  // Memory-only password state (deliberately NOT rememberSaveable so it is never persisted)
  var sessionPassword by remember(item.path) { mutableStateOf<String?>(null) }
  var passwordPromptEntry by remember(item.path) { mutableStateOf<ZipArchiveEntryItem?>(null) }
  var passwordPromptError by remember(item.path) { mutableStateOf<String?>(null) }

  var addMenuExpanded by remember { mutableStateOf(false) }
  var showCreateFolderDialog by remember { mutableStateOf(false) }
  var entryToRename by remember { mutableStateOf<ZipArchiveEntryItem?>(null) }
  var entryToDelete by remember { mutableStateOf<ZipArchiveEntryItem?>(null) }

  val effectiveCanEdit = canEdit && !(archiveIndex?.hasEncryptedEntries == true)

  val addFilesLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      val idx = archiveIndex
      if (uris.isNotEmpty() && idx != null) {
        onAddFiles?.invoke(uris, currentZipPath, idx.charsetName)
      }
    }

  LaunchedEffect(item.path, reloadKey) {
    isLoading = archiveIndex == null
    errorMessage = null
    val result =
      withContext(Dispatchers.IO) {
        runCatching { ZipArchiveHelper.loadIndex(context, item) }
      }
    result
      .onSuccess { index ->
        archiveIndex = index
        if (currentZipPath.isNotEmpty() &&
          !index.entriesByParent.containsKey(currentZipPath) &&
          index.allEntries.none { it.isDirectory && it.fullPath == currentZipPath }
        ) {
          currentZipPath = ""
        }
        isLoading = false
      }
      .onFailure { err ->
        isLoading = false
        errorMessage =
          context.getString(
            R.string.viewer_zip_error,
            err.localizedMessage ?: "",
          )
      }
  }

  val handleBack = {
    when {
      currentZipPath.isNotEmpty() -> {
        val lastSlash = currentZipPath.lastIndexOf('/')
        currentZipPath = if (lastSlash > 0) currentZipPath.substring(0, lastSlash) else ""
      }
      else -> onBack()
    }
  }

  val loadAndShowEntryPreview: (ZipArchiveEntryItem, String?, Boolean) -> Unit =
    { entry, passwordAttempt, fromPasswordDialog ->
      val idx = archiveIndex
      if (idx != null && !isReadingEntry && !isMutating) {
        coroutineScope.launch {
          isReadingEntry = true
          val preview =
            withContext(Dispatchers.IO) {
              ZipArchiveHelper.readEntryPreview(
                context = context,
                archiveItem = item,
                entryItem = entry,
                charsetName = idx.charsetName,
                password = passwordAttempt,
              )
            }
          isReadingEntry = false
          when (preview) {
            is ZipEntryPreviewResult.TextPreview,
            is ZipEntryPreviewResult.ImagePreview -> {
              if (!passwordAttempt.isNullOrEmpty()) {
                sessionPassword = passwordAttempt
              }
              passwordPromptEntry = null
              passwordPromptError = null
              activePreview = ActiveZipPreview(entry, preview)
            }
            is ZipEntryPreviewResult.Unsupported -> {
              when (preview.reason) {
                ZipUnsupportedReason.ENCRYPTED -> {
                  passwordPromptError = null
                  passwordPromptEntry = entry
                }
                ZipUnsupportedReason.WRONG_PASSWORD -> {
                  sessionPassword = null
                  passwordPromptError =
                    context.getString(R.string.viewer_zip_entry_wrong_password)
                  passwordPromptEntry = entry
                }
                else -> {
                  if (fromPasswordDialog && !passwordAttempt.isNullOrEmpty()) {
                    sessionPassword = passwordAttempt
                  }
                  passwordPromptEntry = null
                  passwordPromptError = null
                  activeInfoModal = ActiveZipInfoModal(entry, preview.reason)
                }
              }
            }
          }
        }
      }
    }

  val openZipEntry: (ZipArchiveEntryItem) -> Unit = { entry ->
    if (entry.isDirectory) {
      searchQuery = ""
      currentZipPath = entry.fullPath
    } else if (!isReadingEntry && !isMutating) {
      if (entry.isEncrypted && sessionPassword.isNullOrEmpty()) {
        if (ZipArchiveHelper.isPreviewSupported(entry)) {
          passwordPromptError = null
          passwordPromptEntry = entry
        } else {
          activeInfoModal = ActiveZipInfoModal(entry, ZipUnsupportedReason.UNSUPPORTED_FORMAT)
        }
      } else {
        loadAndShowEntryPreview(entry, sessionPassword, false)
      }
    }
  }

  val subtitleText =
    buildString {
      append(FileFormatUtils.formatFileSize(item.sizeBytes))
      append(" • ")
      append(
        stringResource(
          when {
            archiveIndex?.hasEncryptedEntries == true -> R.string.viewer_zip_encrypted_badge
            effectiveCanEdit -> R.string.viewer_zip_editable_badge
            else -> R.string.viewer_zip_readonly_badge
          },
        ),
      )
    }

  ViewerScaffold(
    title = item.displayName,
    subtitle = subtitleText,
    backHandlerEnabled = isActive,
    onBack = handleBack,
    onOpenExternal = { onOpenExternal(item) },
    onViewDetails = { onViewDetails(item) },
    onShare = { onShare(item) },
    extraActions = {
      if (onExtractArchive != null && archiveIndex != null) {
        IconButton(
          onClick = {
            onExtractArchive(
              item,
              sessionPassword,
              archiveIndex?.hasEncryptedEntries == true,
            )
          },
          enabled = !isMutating,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("zip_extract_all_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Unarchive,
            contentDescription = stringResource(R.string.action_extract_all),
          )
        }
      }
      if (effectiveCanEdit && archiveIndex != null && (onAddFiles != null || onCreateFolder != null)) {
        Box {
          IconButton(
            onClick = { addMenuExpanded = true },
            enabled = !isMutating,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("zip_edit_add_menu_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = stringResource(R.string.viewer_zip_add_files),
            )
          }
          DropdownMenu(
            expanded = addMenuExpanded,
            onDismissRequest = { addMenuExpanded = false },
          ) {
            if (onAddFiles != null) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.viewer_zip_add_files)) },
                leadingIcon = { Icon(Icons.Outlined.NoteAdd, contentDescription = null) },
                onClick = {
                  addMenuExpanded = false
                  addFilesLauncher.launch(arrayOf("*/*"))
                },
                modifier = Modifier.testTag("zip_add_files_button"),
              )
            }
            if (onCreateFolder != null) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.viewer_zip_create_folder)) },
                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
                onClick = {
                  addMenuExpanded = false
                  showCreateFolderDialog = true
                },
                modifier = Modifier.testTag("zip_create_folder_button"),
              )
            }
          }
        }
      }
    },
  ) { modifier ->
    Box(
      modifier =
        modifier
          .background(colors.background)
          .testTag("zip_viewer_root"),
    ) {
      when {
        isLoading -> {
          CircularProgressIndicator(
            color = colors.primary,
            modifier = Modifier.align(Alignment.Center),
          )
        }
        errorMessage != null -> {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier.size(64.dp)
                  .clip(RoundedCornerShape(18.dp))
                  .background(colors.surfaceContainerLow),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.FolderZip,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(30.dp),
              )
            }
            Text(
              text = errorMessage.orEmpty(),
              style = typography.bodyMedium,
              color = colors.onSurface,
              textAlign = TextAlign.Center,
            )
            Button(
              onClick = { onOpenExternal(item) },
              shape = RoundedCornerShape(12.dp),
            ) {
              Text(stringResource(R.string.viewer_unsupported_open_external))
            }
          }
        }
        archiveIndex != null -> {
          val index = archiveIndex!!
          val trimmedQuery = searchQuery.trim()
          val visibleEntries =
            remember(index, currentZipPath, trimmedQuery) {
              if (trimmedQuery.isNotEmpty()) {
                val scopedBase = currentZipPath.trim('/')
                index.allEntries.filter { entry ->
                  val inSubtree =
                    if (scopedBase.isEmpty()) {
                      true
                    } else {
                      val fullNorm = entry.fullPath.trim('/')
                      val parentNorm = entry.parentPath.trim('/')
                      fullNorm == scopedBase ||
                        parentNorm == scopedBase ||
                        parentNorm.startsWith("$scopedBase/")
                    }
                  inSubtree && entry.name.contains(trimmedQuery, ignoreCase = true)
                }
              } else {
                index.entriesByParent[currentZipPath].orEmpty()
              }
            }

          Column(
            modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
          ) {
            // Archive summary header
            Surface(
              color = colors.surfaceContainerLow,
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(0.5.dp, colors.outlineVariant),
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(colors.primaryContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.FolderZip,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text =
                      stringResource(
                        R.string.viewer_zip_summary_format,
                        index.totalFolderCount,
                        index.totalFileCount,
                      ),
                    style = typography.labelLarge,
                    color = colors.onSurface,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text =
                      stringResource(
                        R.string.viewer_zip_compressed_format,
                        FileFormatUtils.formatFileSize(index.totalUncompressedBytes),
                        FileFormatUtils.formatFileSize(index.totalCompressedBytes),
                      ),
                    style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
                    color = colors.onSurfaceVariant,
                  )
                }
              }
            }

            if (index.hasEncryptedEntries) {
              Surface(
                color = colors.secondaryContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector =
                      if (sessionPassword != null) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text =
                      if (sessionPassword != null) {
                        stringResource(R.string.viewer_zip_password_unlocked_badge) +
                          " • " +
                          stringResource(R.string.viewer_zip_encrypted_banner)
                      } else {
                        stringResource(R.string.viewer_zip_encrypted_banner)
                      },
                    style = typography.labelSmall,
                    color = colors.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                  )
                  if (sessionPassword != null) {
                    TextButton(
                      onClick = { sessionPassword = null },
                      modifier = Modifier.testTag("zip_password_lock_button"),
                    ) {
                      Text(stringResource(R.string.viewer_zip_password_lock_action))
                    }
                  }
                }
              }
            }

            SearchBarInput(
              query = searchQuery,
              onQueryChange = { searchQuery = it },
              placeholderText = stringResource(R.string.viewer_zip_search_placeholder),
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            if (trimmedQuery.isEmpty()) {
              ZipBreadcrumbStrip(
                currentPath = currentZipPath,
                itemCount = visibleEntries.size,
                onNavigateToPath = { currentZipPath = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
              )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
              AnimatedContent(
                targetState = "$currentZipPath|$trimmedQuery",
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                label = "ZipFolderTransition",
              ) { _ ->
                if (visibleEntries.isEmpty()) {
                  Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Icon(
                      imageVector =
                        if (trimmedQuery.isNotEmpty()) {
                          Icons.Outlined.SearchOff
                        } else {
                          Icons.Outlined.FolderZip
                        },
                      contentDescription = null,
                      tint = colors.onSurfaceVariant,
                      modifier = Modifier.size(36.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                      text =
                        stringResource(
                          when {
                            trimmedQuery.isNotEmpty() -> R.string.empty_search_title
                            index.allEntries.isEmpty() -> R.string.viewer_zip_empty_archive
                            else -> R.string.viewer_zip_empty_folder
                          },
                        ),
                      style = typography.bodyMedium,
                      color = colors.onSurfaceVariant,
                      textAlign = TextAlign.Center,
                    )
                  }
                } else {
                  LazyColumn(
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 28.dp),
                    modifier = Modifier.fillMaxSize().testTag("zip_entry_list"),
                  ) {
                    itemsIndexed(
                      items = visibleEntries,
                      key = { _, entry -> "${entry.isDirectory}:${entry.fullPath}" },
                    ) { idx, entry ->
                      val childCount =
                        if (entry.isDirectory) {
                          index.entriesByParent[entry.fullPath]?.size ?: 0
                        } else {
                          0
                        }
                      ZipEntryRow(
                        entry = entry,
                        childCount = childCount,
                        showParentPath = trimmedQuery.isNotEmpty() && entry.parentPath.isNotEmpty(),
                        showDivider = idx < visibleEntries.lastIndex,
                        canEdit = effectiveCanEdit,
                        onClick = { openZipEntry(entry) },
                        onInfoClick = { activeInfoModal = ActiveZipInfoModal(entry) },
                        onExtractClick =
                          onExtractEntry?.let { cb ->
                            {
                              cb(
                                entry,
                                sessionPassword,
                                archiveIndex?.hasEncryptedEntries == true || entry.isEncrypted,
                              )
                            }
                          },
                        onRenameClick = if (effectiveCanEdit && onRenameEntry != null) ({ entryToRename = entry }) else null,
                        onDeleteClick = if (effectiveCanEdit && onDeleteEntry != null) ({ entryToDelete = entry }) else null,
                      )
                    }
                  }
                }
              }

              if (isReadingEntry || isMutating) {
                Surface(
                  color = colors.surfaceContainerHigh.copy(alpha = 0.94f),
                  shape = RoundedCornerShape(16.dp),
                  tonalElevation = 4.dp,
                  modifier = Modifier.align(Alignment.Center),
                ) {
                  Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    CircularProgressIndicator(
                      color = colors.primary,
                      modifier = Modifier.size(32.dp),
                    )
                    if (isMutating) {
                      Text(
                        text = stringResource(R.string.viewer_zip_edit_in_progress),
                        style = typography.labelMedium,
                        color = colors.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  activePreview?.let { preview ->
    ZipEntryPreviewDialog(
      preview = preview,
      onDismiss = { activePreview = null },
      onShowCopiedNotice = onShowCopiedNotice,
    )
  }

  activeInfoModal?.let { info ->
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
      onDismissRequest = { activeInfoModal = null },
      sheetState = sheetState,
      containerColor = colors.surface,
    ) {
      ZipEntryInfoSheetContent(
        entry = info.entry,
        unsupportedReason = info.unsupportedReason,
      )
    }
  }

  passwordPromptEntry?.let { targetEntry ->
    ZipPasswordDialog(
      targetName = targetEntry.name,
      errorMessage = passwordPromptError,
      isUnlocking = isReadingEntry,
      onConfirm = { enteredPassword ->
        loadAndShowEntryPreview(targetEntry, enteredPassword, true)
      },
      onDismiss = {
        passwordPromptEntry = null
        passwordPromptError = null
      },
    )
  }

  if (showCreateFolderDialog) {
    val idx = archiveIndex
    val siblingNames = idx?.entriesByParent?.get(currentZipPath)?.map { it.name }?.toSet().orEmpty()
    ZipCreateFolderDialog(
      existingNamesInDir = siblingNames,
      onConfirm = { folderName ->
        showCreateFolderDialog = false
        onCreateFolder?.invoke(currentZipPath, folderName, idx?.charsetName ?: "UTF-8")
      },
      onDismiss = { showCreateFolderDialog = false },
    )
  }

  entryToRename?.let { target ->
    val idx = archiveIndex
    val siblingNames = idx?.entriesByParent?.get(target.parentPath)?.map { it.name }?.toSet().orEmpty()
    ZipRenameEntryDialog(
      entry = target,
      existingNamesInDir = siblingNames,
      onConfirm = { newName ->
        entryToRename = null
        onRenameEntry?.invoke(target, newName, idx?.charsetName ?: "UTF-8")
      },
      onDismiss = { entryToRename = null },
    )
  }

  entryToDelete?.let { target ->
    val idx = archiveIndex
    ZipDeleteConfirmDialog(
      entry = target,
      onConfirm = {
        entryToDelete = null
        onDeleteEntry?.invoke(target, idx?.charsetName ?: "UTF-8")
      },
      onDismiss = { entryToDelete = null },
    )
  }
}

@Composable
private fun ZipBreadcrumbStrip(
  currentPath: String,
  itemCount: Int,
  onNavigateToPath: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val segments =
    remember(currentPath) {
      buildList {
        add("" to null)
        if (currentPath.isNotEmpty()) {
          val parts = currentPath.split('/')
          var acc = ""
          parts.forEach { part ->
            acc = if (acc.isEmpty()) part else "$acc/$part"
            add(acc to part)
          }
        }
      }
    }

  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      segments.forEachIndexed { index, (path, label) ->
        val isCurrent = index == segments.lastIndex
        Text(
          text = label ?: stringResource(R.string.viewer_zip_root_name),
          style = typography.labelLarge,
          color = if (isCurrent) colors.onBackground else colors.onSurfaceVariant,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable(enabled = !isCurrent) { onNavigateToPath(path) }
              .padding(horizontal = 6.dp, vertical = 4.dp)
              .testTag("zip_breadcrumb_$index"),
        )
        if (!isCurrent) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }

    Spacer(modifier = Modifier.width(8.dp))

    Text(
      text = stringResource(R.string.item_count_format, itemCount),
      style = typography.labelSmall,
      color = colors.onSurfaceVariant,
      modifier =
        Modifier.clip(RoundedCornerShape(8.dp))
          .background(colors.surfaceContainerLow)
          .padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun ZipEntryRow(
  entry: ZipArchiveEntryItem,
  childCount: Int,
  showParentPath: Boolean,
  showDivider: Boolean,
  canEdit: Boolean,
  onClick: () -> Unit,
  onInfoClick: () -> Unit,
  onExtractClick: (() -> Unit)? = null,
  onRenameClick: (() -> Unit)? = null,
  onDeleteClick: (() -> Unit)? = null,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var menuExpanded by remember { mutableStateOf(false) }

  val hasOverflowActions =
    onExtractClick != null || (canEdit && (onRenameClick != null || onDeleteClick != null))

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .clickable(onClick = onClick)
          .padding(horizontal = 10.dp, vertical = 10.dp)
          .testTag("zip_entry_row_${entry.fullPath}"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StorageCategoryBadge(
        isDirectory = entry.isDirectory,
        extension = entry.extension,
        mimeType = "",
        containerSize = 44.dp,
        iconSize = 22.dp,
      )

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = entry.name,
            style = typography.bodyMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (entry.isEncrypted && !entry.isDirectory) {
            Icon(
              imageVector = Icons.Outlined.Lock,
              contentDescription = stringResource(R.string.viewer_zip_cd_encrypted),
              tint = colors.primary,
              modifier = Modifier.size(14.dp),
            )
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        val metaText =
          buildList {
            if (showParentPath) add(entry.parentPath)
            if (entry.isDirectory) {
              add(stringResource(R.string.item_count_format, childCount))
            } else {
              if (entry.uncompressedSize >= 0L) {
                add(FileFormatUtils.formatFileSize(entry.uncompressedSize))
              }
              ZipArchiveHelper.formatCompressionRatio(
                entry.uncompressedSize,
                entry.compressedSize,
              )?.let { add(it) }
            }
          }.joinToString(" • ")
        Text(
          text = metaText,
          style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
          color = colors.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (hasOverflowActions) {
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .testTag("zip_entry_more_${entry.fullPath}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = stringResource(R.string.cd_more_actions),
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
          ) {
            if (onExtractClick != null) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_extract)) },
                leadingIcon = { Icon(Icons.Outlined.Unarchive, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onExtractClick()
                },
                modifier = Modifier.testTag("zip_entry_extract_${entry.fullPath}"),
              )
            }
            if (!entry.isDirectory) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.action_view_details)) },
                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onInfoClick()
                },
                modifier = Modifier.testTag("zip_entry_info_${entry.fullPath}"),
              )
            }
            if (canEdit && onRenameClick != null) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.viewer_zip_rename_entry)) },
                leadingIcon = {
                  Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = null)
                },
                onClick = {
                  menuExpanded = false
                  onRenameClick()
                },
                modifier = Modifier.testTag("zip_entry_rename_${entry.fullPath}"),
              )
            }
            if (canEdit && onDeleteClick != null) {
              DropdownMenuItem(
                text = {
                  Text(
                    text = stringResource(R.string.viewer_zip_delete_entry),
                    color = colors.error,
                  )
                },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = colors.error,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onDeleteClick()
                },
                modifier = Modifier.testTag("zip_entry_delete_${entry.fullPath}"),
              )
            }
          }
        }
      } else if (!entry.isDirectory) {
        IconButton(
          onClick = onInfoClick,
          modifier = Modifier.minimumInteractiveComponentSize(),
        ) {
          Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = stringResource(R.string.viewer_zip_cd_view_info),
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      if (entry.isDirectory) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = null,
          tint = colors.onSurfaceVariant,
          modifier = Modifier.padding(end = 6.dp).size(20.dp),
        )
      }
    }

    if (showDivider) {
      HorizontalDivider(
        thickness = 0.5.dp,
        color = colors.outlineVariant.copy(alpha = 0.65f),
        modifier = Modifier.padding(start = 66.dp, end = 10.dp),
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZipEntryPreviewDialog(
  preview: ActiveZipPreview,
  onDismiss: () -> Unit,
  onShowCopiedNotice: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  @Suppress("DEPRECATION")
  val clipboardManager = LocalClipboardManager.current

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = colors.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = preview.entry.name,
                style = typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val sub =
                buildList {
                  if (preview.entry.uncompressedSize >= 0L) {
                    add(FileFormatUtils.formatFileSize(preview.entry.uncompressedSize))
                  }
                  if (preview.result is ZipEntryPreviewResult.TextPreview) {
                    add(preview.result.charsetName)
                  }
                }.joinToString(" • ")
              if (sub.isNotBlank()) {
                Text(
                  text = sub,
                  style = typography.labelSmall,
                  color = colors.onSurfaceVariant,
                )
              }
            }
          },
          navigationIcon = {
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("zip_preview_close"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.viewer_zip_close_preview),
              )
            }
          },
          actions = {
            if (preview.result is ZipEntryPreviewResult.TextPreview) {
              IconButton(
                onClick = {
                  clipboardManager.setText(AnnotatedString(preview.result.text))
                  onShowCopiedNotice()
                },
                modifier = Modifier.minimumInteractiveComponentSize(),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentCopy,
                  contentDescription = stringResource(R.string.viewer_text_copy_all),
                )
              }
            }
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = colors.surface,
              titleContentColor = colors.onSurface,
            ),
        )
      },
    ) { innerPadding ->
      Box(
        modifier =
          Modifier.fillMaxSize()
            .padding(innerPadding)
            .background(colors.background),
      ) {
        when (val res = preview.result) {
          is ZipEntryPreviewResult.TextPreview -> {
            Column(modifier = Modifier.fillMaxSize()) {
              if (res.truncated) {
                Surface(
                  color = colors.secondaryContainer,
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                  Text(
                    text = stringResource(R.string.viewer_text_large_truncated),
                    style = typography.bodySmall,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.padding(10.dp),
                  )
                }
              }
              Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier =
                  Modifier.fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
              ) {
                Column(
                  modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                ) {
                  Text(
                    text =
                      if (res.text.isEmpty()) {
                        stringResource(R.string.viewer_text_empty)
                      } else {
                        res.text
                      },
                    style = typography.bodyMedium.copy(fontFamily = LocusMonoFamily),
                    color = colors.onSurface,
                  )
                }
              }
            }
          }
          is ZipEntryPreviewResult.ImagePreview -> {
            val imageBitmap = remember(res.bitmap) { res.bitmap.asImageBitmap() }
            Box(
              modifier = Modifier.fillMaxSize().padding(16.dp),
              contentAlignment = Alignment.Center,
            ) {
              Image(
                bitmap = imageBitmap,
                contentDescription = preview.entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
          is ZipEntryPreviewResult.Unsupported -> Unit
        }
      }
    }
  }
}

@Composable
private fun ZipEntryInfoSheetContent(
  entry: ZipArchiveEntryItem,
  unsupportedReason: ZipUnsupportedReason?,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 12.dp)
        .padding(bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = stringResource(R.string.viewer_zip_entry_info_title),
      style = typography.titleMedium,
      color = colors.onSurface,
    )

    if (unsupportedReason != null) {
      Surface(
        color = colors.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text =
            stringResource(
              when (unsupportedReason) {
                ZipUnsupportedReason.UNSUPPORTED_FORMAT -> R.string.viewer_zip_entry_no_preview
                ZipUnsupportedReason.TOO_LARGE -> R.string.viewer_zip_entry_too_large
                ZipUnsupportedReason.ENCRYPTED -> R.string.viewer_zip_entry_encrypted
                ZipUnsupportedReason.WRONG_PASSWORD -> R.string.viewer_zip_entry_wrong_password
              },
            ),
          style = typography.bodySmall,
          color = colors.onSecondaryContainer,
          modifier = Modifier.padding(12.dp),
        )
      }
    }

    Surface(
      color = colors.surfaceContainerLow,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(0.5.dp, colors.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        ZipMetaRow(
          label = stringResource(R.string.viewer_zip_entry_path),
          value = entry.fullPath,
          monospace = true,
        )
        if (entry.uncompressedSize >= 0L) {
          ZipMetaRow(
            label = stringResource(R.string.viewer_zip_entry_uncompressed),
            value =
              buildString {
                append(FileFormatUtils.formatFileSize(entry.uncompressedSize))
                FileFormatUtils.formatExactBytes(entry.uncompressedSize)?.let { append(" ($it)") }
              },
            monospace = true,
          )
        }
        if (entry.compressedSize >= 0L) {
          ZipMetaRow(
            label = stringResource(R.string.viewer_zip_entry_compressed),
            value = FileFormatUtils.formatFileSize(entry.compressedSize),
            monospace = true,
          )
        }
        ZipArchiveHelper.formatCompressionRatio(
          entry.uncompressedSize,
          entry.compressedSize,
        )?.let { ratio ->
          ZipMetaRow(
            label = stringResource(R.string.viewer_zip_entry_ratio),
            value = ratio,
            monospace = true,
          )
        }
        entry.compressionMethod?.let { method ->
          ZipMetaRow(
            label = stringResource(R.string.viewer_zip_entry_method),
            value = method,
            monospace = true,
          )
        }
        FileFormatUtils.formatDateTime(entry.lastModifiedMillis)?.let { modified ->
          ZipMetaRow(
            label = stringResource(R.string.viewer_zip_entry_modified),
            value = modified,
          )
        }
      }
    }
  }
}

@Composable
private fun ZipMetaRow(
  label: String,
  value: String,
  monospace: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = label,
      style = typography.labelSmall,
      color = colors.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = value,
      style = if (monospace) typography.bodySmall.copy(fontFamily = LocusMonoFamily) else typography.bodySmall,
      color = colors.onSurface,
    )
  }
}
