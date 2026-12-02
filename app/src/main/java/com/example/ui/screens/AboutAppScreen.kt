package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun AboutAppScreen(
  onBack: () -> Unit,
) {
  BackHandler { onBack() }

  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val repoUrl = stringResource(R.string.about_github_repo_url)
  val linkErrorMessage = stringResource(R.string.about_link_open_error)

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = colors.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .widthIn(max = 760.dp)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 32.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("about_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = stringResource(R.string.cd_navigate_up),
              tint = colors.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.about_title),
            style = typography.titleLarge,
            color = colors.onBackground,
          )
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
          // Developer Information Section
          Text(
            text = stringResource(R.string.about_section_developer),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              // Developer Icon directly beneath the Developer Info title
              Box(
                modifier =
                  Modifier.size(104.dp)
                    .clip(CircleShape)
                    .background(
                      Brush.radialGradient(
                        colors =
                          listOf(
                            colors.primaryContainer.copy(alpha = 0.65f),
                            colors.surfaceContainerHigh,
                          ),
                      ),
                    ),
                contentAlignment = Alignment.Center,
              ) {
                Surface(
                  shape = CircleShape,
                  border = BorderStroke(2.dp, colors.primary.copy(alpha = 0.35f)),
                  modifier = Modifier.size(92.dp).testTag("about_developer_icon"),
                ) {
                  Image(
                    painter = painterResource(id = R.drawable.img_developer_avatar),
                    contentDescription = stringResource(R.string.about_cd_developer_icon),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                  )
                }
              }

              Spacer(modifier = Modifier.height(12.dp))

              Text(
                text = stringResource(R.string.about_value_developer),
                style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
              )

              Spacer(modifier = Modifier.height(18.dp))
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)

              AboutDetailRow(
                label = stringResource(R.string.about_label_developer),
                value = stringResource(R.string.about_value_developer),
              )
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              AboutDetailRow(
                label = stringResource(R.string.about_label_app_name),
                value = stringResource(R.string.app_name),
              )
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              AboutDetailRow(
                label = stringResource(R.string.about_label_supported_os),
                value = stringResource(R.string.about_value_supported_os),
              )
              HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
              AboutDetailRow(
                label = stringResource(R.string.about_label_license),
                value = stringResource(R.string.about_value_license),
              )
            }
          }

          Spacer(modifier = Modifier.height(24.dp))

          // Links Section
          Text(
            text = stringResource(R.string.about_section_links),
            style = typography.labelMedium,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )

          Surface(
            color = colors.surfaceContainerLow,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)),
          ) {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable {
                    val launched =
                      runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl))
                        context.startActivity(intent)
                        true
                      }.getOrDefault(false)
                    if (!launched) {
                      Toast.makeText(context, linkErrorMessage, Toast.LENGTH_SHORT).show()
                    }
                  }
                  .padding(horizontal = 16.dp, vertical = 14.dp)
                  .testTag("about_github_repo_button"),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier =
                  Modifier.size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Outlined.Code,
                  contentDescription = null,
                  tint = colors.onPrimaryContainer,
                  modifier = Modifier.size(20.dp),
                )
              }

              Spacer(modifier = Modifier.width(14.dp))

              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.about_label_github_repo),
                  style = typography.titleSmall,
                  color = colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text = repoUrl,
                  style = typography.bodySmall,
                  color = colors.primary,
                )
              }

              Spacer(modifier = Modifier.width(8.dp))

              Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.about_label_github_repo),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AboutDetailRow(
  label: String,
  value: String,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = typography.bodyMedium,
      color = colors.onSurfaceVariant,
      modifier = Modifier.padding(end = 16.dp),
    )
    Text(
      text = value,
      style = typography.labelMedium,
      color = colors.onSurface,
      textAlign = TextAlign.End,
      modifier = Modifier.weight(1f, fill = false),
    )
  }
}
