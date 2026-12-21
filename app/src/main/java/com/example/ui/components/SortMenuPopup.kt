package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.data.SortBy
import com.example.data.SortOrder
import kotlin.math.roundToInt

private data class SortCriterionMeta(
  val sortBy: SortBy,
  @StringRes val labelRes: Int,
  val icon: ImageVector,
  val testTag: String,
)

private val SORT_CRITERIA_OPTIONS =
  listOf(
    SortCriterionMeta(
      sortBy = SortBy.DATE_MODIFIED,
      labelRes = R.string.sort_by_date_modified,
      icon = Icons.Outlined.Schedule,
      testTag = "sort_by_date",
    ),
    SortCriterionMeta(
      sortBy = SortBy.NAME,
      labelRes = R.string.sort_by_name,
      icon = Icons.Outlined.SortByAlpha,
      testTag = "sort_by_name",
    ),
    SortCriterionMeta(
      sortBy = SortBy.SIZE,
      labelRes = R.string.sort_by_size,
      icon = Icons.Outlined.DataUsage,
      testTag = "sort_by_size",
    ),
    SortCriterionMeta(
      sortBy = SortBy.TYPE,
      labelRes = R.string.sort_by_type,
      icon = Icons.Outlined.Category,
      testTag = "sort_by_type",
    ),
  )

@Composable
fun SortMenuPopup(
  expanded: Boolean,
  currentSortBy: SortBy,
  currentSortOrder: SortOrder,
  onSelectSort: (SortBy, SortOrder) -> Unit,
  onDismiss: () -> Unit,
  showHiddenFolders: Boolean = false,
  onToggleShowHiddenFolders: ((Boolean) -> Unit)? = null,
) {
  val menuVisibleState = remember { MutableTransitionState(false) }
  var expandedCriterion by remember { mutableStateOf<SortBy?>(null) }
  var lastExpandedCriterion by remember { mutableStateOf<SortBy?>(null) }

  LaunchedEffect(expanded) {
    menuVisibleState.targetState = expanded
    if (expanded) {
      expandedCriterion = null
      lastExpandedCriterion = null
    }
  }

  if (expandedCriterion != null) {
    lastExpandedCriterion = expandedCriterion
  }

  if (!menuVisibleState.currentState && !menuVisibleState.targetState) {
    return
  }

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  val density = LocalDensity.current
  val isLightTheme = colors.surface.luminance() > 0.5f
  val subCardColor = if (isLightTheme) colors.surface else colors.surfaceContainerHigh
  val cardShape = RoundedCornerShape(22.dp)
  val rowTopOffsets = remember { mutableStateMapOf<SortBy, Int>() }

  Popup(
    alignment = Alignment.TopEnd,
    offset =
      IntOffset(
        x = with(density) { 12.dp.roundToPx() },
        y = with(density) { 46.dp.roundToPx() },
      ),
    onDismissRequest = onDismiss,
    properties = PopupProperties(focusable = true),
  ) {
    AnimatedVisibility(
      visibleState = menuVisibleState,
      enter =
        fadeIn(tween(180)) +
          expandVertically(
            expandFrom = Alignment.Top,
            animationSpec = tween(220, easing = FastOutSlowInEasing),
          ) +
          scaleIn(
            initialScale = 0.92f,
            transformOrigin = TransformOrigin(0.9f, 0f),
            animationSpec =
              spring(
                dampingRatio = 0.86f,
                stiffness = Spring.StiffnessMedium,
              ),
          ),
      exit =
        fadeOut(tween(140)) +
          shrinkVertically(
            shrinkTowards = Alignment.Top,
            animationSpec = tween(160, easing = FastOutSlowInEasing),
          ) +
          scaleOut(
            targetScale = 0.94f,
            transformOrigin = TransformOrigin(0.9f, 0f),
            animationSpec = tween(140),
          ),
    ) {
      Box(
        modifier =
          Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
      ) {
        Box(modifier = Modifier.width(268.dp).testTag("sort_dropdown_menu")) {
          // Layer 1: Primary Sort Menu Card
          Surface(
            shape = cardShape,
            color = colors.surface,
            tonalElevation = 2.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Box(modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                  text = stringResource(R.string.sort_menu_title),
                  style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = colors.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                HorizontalDivider(
                  thickness = 0.5.dp,
                  color = colors.outlineVariant.copy(alpha = 0.65f),
                )

                SORT_CRITERIA_OPTIONS.forEach { option ->
                  val isActiveCriterion = currentSortBy == option.sortBy
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .onGloballyPositioned { coords ->
                          rowTopOffsets[option.sortBy] = coords.positionInParent().y.roundToInt()
                        }
                        .clickable {
                          expandedCriterion =
                            if (expandedCriterion == option.sortBy) null else option.sortBy
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag(option.testTag),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = option.icon,
                      contentDescription = null,
                      tint = if (isActiveCriterion) colors.primary else colors.onSurfaceVariant,
                      modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                      text = stringResource(option.labelRes),
                      style = typography.bodyLarge,
                      fontWeight = if (isActiveCriterion) FontWeight.SemiBold else FontWeight.Normal,
                      color = if (isActiveCriterion) colors.primary else colors.onSurface,
                      modifier = Modifier.weight(1f),
                    )
                    if (isActiveCriterion) {
                      Text(
                        text =
                          stringResource(
                            if (currentSortOrder == SortOrder.ASCENDING) {
                              R.string.sort_order_ascending
                            } else {
                              R.string.sort_order_descending
                            },
                          ),
                        style = typography.labelSmall,
                        color = colors.primary,
                      )
                      Spacer(modifier = Modifier.width(4.dp))
                    }
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                      contentDescription = null,
                      tint = if (isActiveCriterion) colors.primary else colors.onSurfaceVariant,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }

                if (onToggleShowHiddenFolders != null) {
                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.outlineVariant.copy(alpha = 0.65f),
                  )
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Switch) {
                          onToggleShowHiddenFolders(!showHiddenFolders)
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("sort_toggle_hidden_folders"),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector =
                        if (showHiddenFolders) {
                          Icons.Outlined.Visibility
                        } else {
                          Icons.Outlined.VisibilityOff
                        },
                      contentDescription = null,
                      tint = if (showHiddenFolders) colors.primary else colors.onSurfaceVariant,
                      modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                      text = stringResource(R.string.sort_show_hidden_folders),
                      style = typography.bodyMedium,
                      fontWeight = if (showHiddenFolders) FontWeight.SemiBold else FontWeight.Normal,
                      color = if (showHiddenFolders) colors.primary else colors.onSurface,
                      modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                      checked = showHiddenFolders,
                      onCheckedChange = null,
                    )
                  }
                }
              }

              // Dim scrim over parent card when the nested Ascending/Descending sub-card is expanded
              val targetScrim =
                if (expandedCriterion != null) {
                  if (isLightTheme) 0.16f else 0.36f
                } else {
                  0f
                }
              val scrimAlpha by
                animateFloatAsState(
                  targetValue = targetScrim,
                  animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                  label = "SortParentDimScrim",
                )
              if (scrimAlpha > 0.005f) {
                val scrimInteractionSource = remember { MutableInteractionSource() }
                Box(
                  modifier =
                    Modifier.matchParentSize()
                      .clip(cardShape)
                      .background(Color.Black.copy(alpha = scrimAlpha))
                      .clickable(
                        interactionSource = scrimInteractionSource,
                        indication = null,
                      ) {
                        expandedCriterion = null
                      },
                )
              }
            }
          }

          // Layer 2: Elevated Sub-Card popping downward directly from the selected criterion row
          val activeOrLast = expandedCriterion ?: lastExpandedCriterion
          val topOffsetPx = activeOrLast?.let { rowTopOffsets[it] } ?: 0
          val topOffsetDp = with(density) { topOffsetPx.toDp() }

          Box(modifier = Modifier.fillMaxWidth().padding(top = topOffsetDp)) {
            AnimatedVisibility(
              visible = expandedCriterion != null && activeOrLast != null,
              enter =
                fadeIn(tween(180)) +
                  expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec =
                      spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMedium,
                      ),
                  ) +
                  scaleIn(
                    initialScale = 0.96f,
                    transformOrigin = TransformOrigin(0.5f, 0f),
                    animationSpec =
                      spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMedium,
                      ),
                  ),
              exit =
                fadeOut(tween(140)) +
                  shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(170, easing = FastOutSlowInEasing),
                  ) +
                  scaleOut(
                    targetScale = 0.96f,
                    transformOrigin = TransformOrigin(0.5f, 0f),
                    animationSpec = tween(150),
                  ),
            ) {
              val subCriterion = activeOrLast ?: return@AnimatedVisibility
              val criterionMeta =
                SORT_CRITERIA_OPTIONS.first { it.sortBy == subCriterion }

              var chevronExpanded by remember(subCriterion) { mutableStateOf(false) }
              LaunchedEffect(expandedCriterion, subCriterion) {
                chevronExpanded = expandedCriterion == subCriterion
              }
              val chevronRotation by
                animateFloatAsState(
                  targetValue = if (chevronExpanded) -90f else 0f,
                  animationSpec =
                    spring(
                      dampingRatio = 0.82f,
                      stiffness = Spring.StiffnessMediumLow,
                    ),
                  label = "SortSubcardChevronRotation",
                )

              Surface(
                shape = cardShape,
                color = subCardColor,
                tonalElevation = 4.dp,
                shadowElevation = 14.dp,
                border =
                  BorderStroke(
                    0.5.dp,
                    if (isLightTheme) {
                      colors.outlineVariant.copy(alpha = 0.55f)
                    } else {
                      colors.outline.copy(alpha = 0.45f)
                    },
                  ),
                modifier = Modifier.fillMaxWidth().testTag("sort_subcard"),
              ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { expandedCriterion = null }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .testTag("sort_subcard_header"),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = criterionMeta.icon,
                      contentDescription = null,
                      tint = colors.onSurface,
                      modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                      text = stringResource(criterionMeta.labelRes),
                      style = typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                      color = colors.onSurface,
                      modifier = Modifier.weight(1f),
                    )
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                      contentDescription = null,
                      tint = colors.onSurfaceVariant,
                      modifier =
                        Modifier.size(20.dp).graphicsLayer { rotationZ = chevronRotation },
                    )
                  }

                  HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.outlineVariant.copy(alpha = 0.7f),
                  )

                  val orderOptions =
                    listOf(
                      Triple(
                        SortOrder.ASCENDING,
                        R.string.sort_order_ascending,
                        Icons.Rounded.ArrowUpward,
                      ) to "sort_order_asc",
                      Triple(
                        SortOrder.DESCENDING,
                        R.string.sort_order_descending,
                        Icons.Rounded.ArrowDownward,
                      ) to "sort_order_desc",
                    )
                  orderOptions.forEach { (meta, tag) ->
                    val (order, labelRes, icon) = meta
                    val selected =
                      currentSortBy == subCriterion && currentSortOrder == order
                    Row(
                      modifier =
                        Modifier.fillMaxWidth()
                          .minimumInteractiveComponentSize()
                          .clickable {
                            onSelectSort(subCriterion, order)
                            onDismiss()
                          }
                          .padding(horizontal = 20.dp, vertical = 14.dp)
                          .testTag(tag),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                      )
                      Spacer(modifier = Modifier.width(12.dp))
                      Text(
                        text = stringResource(labelRes),
                        style = typography.bodyLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) colors.primary else colors.onSurface,
                        modifier = Modifier.weight(1f),
                      )
                      if (selected) {
                        Icon(
                          imageVector = Icons.Rounded.Check,
                          contentDescription = null,
                          tint = colors.primary,
                          modifier = Modifier.size(20.dp),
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
  }
}
