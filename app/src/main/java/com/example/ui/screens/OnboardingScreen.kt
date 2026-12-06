package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class OnboardingStep {
  WELCOME,
  PERMISSION,
  THEME,
  READY,
}

@Composable
fun OnboardingScreen(
  hasPermission: Boolean,
  currentThemeMode: AppThemeMode,
  onRequestAllFilesPermission: () -> Unit,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onCompleteOnboarding: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var currentStep by rememberSaveable { mutableStateOf(OnboardingStep.WELCOME) }

  val canStepBack = currentStep == OnboardingStep.PERMISSION || currentStep == OnboardingStep.THEME
  BackHandler(enabled = canStepBack) {
    currentStep =
      when (currentStep) {
        OnboardingStep.THEME -> OnboardingStep.PERMISSION
        OnboardingStep.PERMISSION -> OnboardingStep.WELCOME
        else -> currentStep
      }
  }

  val colors = MaterialTheme.colorScheme
  val animatedBg by animateColorAsState(colors.background, tween(360), label = "OnboardingBg")
  val animatedPrimaryGlow by
    animateColorAsState(colors.primaryContainer.copy(alpha = 0.42f), tween(360), label = "Glow1")
  val animatedSecondaryGlow by
    animateColorAsState(colors.secondaryContainer.copy(alpha = 0.34f), tween(360), label = "Glow2")

  val infinite = rememberInfiniteTransition(label = "OnboardingAura")
  val auraDrift by
    infinite.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "AuraDrift",
    )

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("onboarding_screen"),
    containerColor = animatedBg,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .drawBehind {
            val topCenter =
              Offset(
                x = size.width * (0.72f - 0.08f * auraDrift),
                y = size.height * (0.14f + 0.04f * auraDrift),
              )
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(animatedPrimaryGlow, Color.Transparent),
                  center = topCenter,
                  radius = size.maxDimension * 0.65f,
                ),
              center = topCenter,
              radius = size.maxDimension * 0.65f,
            )
            val bottomCenter =
              Offset(
                x = size.width * (0.24f + 0.08f * auraDrift),
                y = size.height * (0.88f - 0.04f * auraDrift),
              )
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(animatedSecondaryGlow, Color.Transparent),
                  center = bottomCenter,
                  radius = size.maxDimension * 0.58f,
                ),
              center = bottomCenter,
              radius = size.maxDimension * 0.58f,
            )
          }
          .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier.fillMaxSize().widthIn(max = 560.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        // Top Step Bar
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
              visible = canStepBack,
              enter = fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.85f),
              exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
            ) {
              IconButton(
                onClick = {
                  currentStep =
                    if (currentStep == OnboardingStep.THEME) {
                      OnboardingStep.PERMISSION
                    } else {
                      OnboardingStep.WELCOME
                    }
                },
                modifier =
                  Modifier.minimumInteractiveComponentSize().testTag("onboarding_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                  contentDescription = stringResource(R.string.onboarding_step_back),
                  tint = colors.onBackground,
                )
              }
            }
          }

          Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            OnboardingStepIndicator(currentStep = currentStep)
          }

          Spacer(modifier = Modifier.size(48.dp))
        }

        // Animated Step Content
        AnimatedContent(
          targetState = currentStep,
          transitionSpec = {
            val forward = targetState.ordinal >= initialState.ordinal
            val slideSpec =
              spring<androidx.compose.ui.unit.IntOffset>(
                dampingRatio = 0.88f,
                stiffness = Spring.StiffnessMediumLow,
              )
            if (forward) {
              (slideInHorizontally(slideSpec) { it / 3 } +
                fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                scaleIn(tween(340), initialScale = 0.96f)) togetherWith
                (slideOutHorizontally(tween(240)) { -it / 4 } + fadeOut(tween(200)))
            } else {
              (slideInHorizontally(slideSpec) { -it / 3 } +
                fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                scaleIn(tween(340), initialScale = 0.96f)) togetherWith
                (slideOutHorizontally(tween(240)) { it / 4 } + fadeOut(tween(200)))
            }
          },
          label = "OnboardingStepTransition",
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { step ->
          when (step) {
            OnboardingStep.WELCOME -> {
              WelcomeStepContent(
                onStart = { currentStep = OnboardingStep.PERMISSION },
              )
            }
            OnboardingStep.PERMISSION -> {
              PermissionStepContent(
                hasPermission = hasPermission,
                onRequestPermission = onRequestAllFilesPermission,
                onContinue = { currentStep = OnboardingStep.THEME },
              )
            }
            OnboardingStep.THEME -> {
              ThemeStepContent(
                selectedMode = currentThemeMode,
                onSelectThemeMode = onSelectThemeMode,
                onContinue = { currentStep = OnboardingStep.READY },
              )
            }
            OnboardingStep.READY -> {
              ReadyStepContent(
                onFinish = onCompleteOnboarding,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OnboardingStepIndicator(currentStep: OnboardingStep) {
  val colors = MaterialTheme.colorScheme
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.testTag("onboarding_step_indicator"),
  ) {
    OnboardingStep.entries.forEach { step ->
      val isActive = step == currentStep
      val isPast = step.ordinal < currentStep.ordinal
      val width by
        animateDpAsState(
          targetValue = if (isActive) 28.dp else 8.dp,
          animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
          label = "StepPillWidth",
        )
      val pillColor by
        animateColorAsState(
          targetValue =
            when {
              isActive -> colors.primary
              isPast -> colors.primary.copy(alpha = 0.45f)
              else -> colors.outlineVariant
            },
          animationSpec = tween(260),
          label = "StepPillColor",
        )
      Box(
        modifier =
          Modifier.height(8.dp)
            .width(width)
            .clip(CircleShape)
            .background(pillColor),
      )
    }
  }
}

@Composable
private fun WelcomeStepContent(
  onStart: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val iconAlpha = remember { Animatable(0f) }
  val iconScale = remember { Animatable(0.82f) }
  var titleVisible by remember { mutableStateOf(false) }
  var ctaVisible by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    launch { iconAlpha.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing)) }
    launch {
      iconScale.animateTo(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
      )
    }
    delay(160)
    titleVisible = true
    delay(160)
    ctaVisible = true
  }

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.alpha(iconAlpha.value).scale(iconScale.value),
      ) {
        Box(
          modifier =
            Modifier.size(144.dp)
              .clip(CircleShape)
              .background(
                Brush.radialGradient(
                  colors = listOf(colors.primary.copy(alpha = 0.18f), Color.Transparent),
                ),
              ),
        )
        Surface(
          shape = RoundedCornerShape(30.dp),
          shadowElevation = 12.dp,
          tonalElevation = 4.dp,
          color = colors.surfaceContainerLow,
          modifier = Modifier.size(108.dp).testTag("onboarding_app_icon"),
        ) {
          Image(
            painter = painterResource(id = R.drawable.locus_app_icon),
            contentDescription = stringResource(R.string.onboarding_cd_app_icon),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }
      }

      Spacer(modifier = Modifier.height(30.dp))

      AnimatedVisibility(
        visible = titleVisible,
        enter =
          fadeIn(tween(460, easing = FastOutSlowInEasing)) +
            slideInVertically(
              animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
              initialOffsetY = { it / 3 },
            ),
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = stringResource(R.string.onboarding_welcome_title),
            style = typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("onboarding_welcome_title"),
          )
          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            style = typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    AnimatedVisibility(
      visible = ctaVisible,
      enter =
        fadeIn(tween(400)) +
          slideInVertically(tween(380, easing = FastOutSlowInEasing)) { it / 2 },
    ) {
      Button(
        onClick = onStart,
        shape = RoundedCornerShape(16.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .padding(bottom = 2.dp)
            .testTag("onboarding_start_button"),
      ) {
        Text(
          text = stringResource(R.string.onboarding_welcome_cta),
          style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun PermissionStepContent(
  hasPermission: Boolean,
  onRequestPermission: () -> Unit,
  onContinue: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val hadPermissionOnEntry = remember { hasPermission }
  var autoAdvanced by remember { mutableStateOf(false) }

  LaunchedEffect(hasPermission) {
    if (!hadPermissionOnEntry && hasPermission && !autoAdvanced) {
      autoAdvanced = true
      delay(650)
      onContinue()
    }
  }

  val pulse = rememberInfiniteTransition(label = "PermissionPulse")
  val haloScale by
    pulse.animateFloat(
      initialValue = 0.94f,
      targetValue = 1.08f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(1400, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "PermissionHaloScale",
    )

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      AnimatedContent(
        targetState = hasPermission,
        transitionSpec = {
          (scaleIn(spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)) +
            fadeIn(tween(260))) togetherWith (scaleOut(tween(180)) + fadeOut(tween(160)))
        },
        label = "PermissionIconState",
      ) { granted ->
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.size(124.dp),
        ) {
          Box(
            modifier =
              Modifier.size(116.dp)
                .scale(if (granted) 1f else haloScale)
                .clip(CircleShape)
                .background(
                  if (granted) colors.primary.copy(alpha = 0.16f)
                  else colors.primaryContainer.copy(alpha = 0.7f),
                ),
          )
          Surface(
            shape = RoundedCornerShape(26.dp),
            color = if (granted) colors.primary else colors.primaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.size(80.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = if (granted) colors.onPrimary else colors.primary,
                modifier = Modifier.size(40.dp),
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = stringResource(R.string.onboarding_permission_title),
        style = typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = colors.onBackground,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("onboarding_permission_title"),
      )

      Spacer(modifier = Modifier.height(12.dp))

      Text(
        text = stringResource(R.string.onboarding_permission_subtitle),
        style = typography.bodyMedium,
        color = colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      AnimatedVisibility(
        visible = hasPermission,
        enter = fadeIn(tween(260)) + scaleIn(spring(dampingRatio = 0.72f), initialScale = 0.9f),
      ) {
        Surface(
          color = colors.primaryContainer,
          shape = RoundedCornerShape(999.dp),
          modifier =
            Modifier.padding(top = 18.dp).testTag("onboarding_permission_granted_badge"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Check,
              contentDescription = null,
              tint = colors.primary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.onboarding_permission_granted_badge),
              style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = colors.onPrimaryContainer,
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    if (hasPermission) {
      Button(
        onClick = onContinue,
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .testTag("onboarding_permission_next_button"),
      ) {
        Text(
          text = stringResource(R.string.onboarding_permission_next),
          style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
      }
    } else {
      Button(
        onClick = onRequestPermission,
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .testTag("onboarding_grant_permission_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.AdminPanelSettings,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.onboarding_permission_grant_cta),
          style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      TextButton(
        onClick = onContinue,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .testTag("onboarding_permission_skip_button"),
      ) {
        Text(
          text = stringResource(R.string.onboarding_permission_skip),
          style = typography.labelLarge,
          color = colors.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))
  }
}

@Composable
private fun ThemeStepContent(
  selectedMode: AppThemeMode,
  onSelectThemeMode: (AppThemeMode) -> Unit,
  onContinue: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val animatedTextColor by animateColorAsState(colors.onBackground, tween(340), label = "ThemeText")
  val animatedSubColor by
    animateColorAsState(colors.onSurfaceVariant, tween(340), label = "ThemeSubText")

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = stringResource(R.string.onboarding_theme_title),
        style = typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        color = animatedTextColor,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("onboarding_theme_title"),
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.onboarding_theme_subtitle),
        style = typography.bodyMedium,
        color = animatedSubColor,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(24.dp))

      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ThemeChoiceCard(
          mode = AppThemeMode.SYSTEM,
          title = stringResource(R.string.settings_theme_system),
          description = stringResource(R.string.onboarding_theme_system_desc),
          icon = Icons.Outlined.PhoneAndroid,
          selected = selectedMode == AppThemeMode.SYSTEM,
          onClick = { onSelectThemeMode(AppThemeMode.SYSTEM) },
        )
        ThemeChoiceCard(
          mode = AppThemeMode.LIGHT,
          title = stringResource(R.string.settings_theme_light),
          description = stringResource(R.string.onboarding_theme_light_desc),
          icon = Icons.Outlined.LightMode,
          selected = selectedMode == AppThemeMode.LIGHT,
          onClick = { onSelectThemeMode(AppThemeMode.LIGHT) },
        )
        ThemeChoiceCard(
          mode = AppThemeMode.DARK,
          title = stringResource(R.string.settings_theme_dark),
          description = stringResource(R.string.onboarding_theme_dark_desc),
          icon = Icons.Outlined.DarkMode,
          selected = selectedMode == AppThemeMode.DARK,
          onClick = { onSelectThemeMode(AppThemeMode.DARK) },
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Button(
      onClick = onContinue,
      shape = RoundedCornerShape(16.dp),
      modifier =
        Modifier.fillMaxWidth()
          .height(54.dp)
          .testTag("onboarding_theme_next_button"),
    ) {
      Text(
        text = stringResource(R.string.onboarding_theme_next),
        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun ThemeChoiceCard(
  mode: AppThemeMode,
  title: String,
  description: String,
  icon: ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val scale by
    animateFloatAsState(
      targetValue = if (selected) 1.015f else 1f,
      animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
      label = "ThemeCardScale",
    )
  val borderColor by
    animateColorAsState(
      targetValue = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
      animationSpec = tween(260),
      label = "ThemeCardBorder",
    )
  val containerColor by
    animateColorAsState(
      targetValue =
        if (selected) colors.primaryContainer.copy(alpha = 0.55f) else colors.surfaceContainerLow,
      animationSpec = tween(280),
      label = "ThemeCardBg",
    )

  Surface(
    color = containerColor,
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    modifier =
      Modifier.fillMaxWidth()
        .scale(scale)
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onClick)
        .minimumInteractiveComponentSize()
        .testTag("onboarding_theme_option_${mode.name}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ThemeMiniSwatch(mode = mode)
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.primary else colors.onSurface,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = title,
            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
          )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = description,
          style = typography.bodySmall,
          color = colors.onSurfaceVariant,
        )
      }
      Box(
        modifier =
          Modifier.size(24.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primary else Color.Transparent)
            .border(
              width = 1.5.dp,
              color = if (selected) colors.primary else colors.outline,
              shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
      ) {
        androidx.compose.animation.AnimatedVisibility(
          visible = selected,
          enter = scaleIn(spring(dampingRatio = 0.65f)) + fadeIn(tween(150)),
          exit = scaleOut(tween(120)) + fadeOut(tween(100)),
        ) {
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

@Composable
private fun ThemeMiniSwatch(mode: AppThemeMode) {
  val colors = MaterialTheme.colorScheme
  val lightBg = Color(0xFFF6F7FB)
  val darkBg = Color(0xFF131722)
  val accent = colors.primary

  Box(
    modifier =
      Modifier.size(width = 48.dp, height = 38.dp)
        .clip(RoundedCornerShape(10.dp))
        .border(0.75.dp, colors.outlineVariant, RoundedCornerShape(10.dp)),
  ) {
    when (mode) {
      AppThemeMode.LIGHT -> {
        Box(modifier = Modifier.fillMaxSize().background(lightBg)) {
          Box(
            modifier =
              Modifier.align(Alignment.TopStart)
                .padding(6.dp)
                .size(width = 20.dp, height = 5.dp)
                .clip(CircleShape)
                .background(accent),
          )
          Box(
            modifier =
              Modifier.align(Alignment.BottomStart)
                .padding(6.dp)
                .size(width = 30.dp, height = 10.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFE3E8F4)),
          )
        }
      }
      AppThemeMode.DARK -> {
        Box(modifier = Modifier.fillMaxSize().background(darkBg)) {
          Box(
            modifier =
              Modifier.align(Alignment.TopStart)
                .padding(6.dp)
                .size(width = 20.dp, height = 5.dp)
                .clip(CircleShape)
                .background(accent),
          )
          Box(
            modifier =
              Modifier.align(Alignment.BottomStart)
                .padding(6.dp)
                .size(width = 30.dp, height = 10.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF232A3B)),
          )
        }
      }
      AppThemeMode.SYSTEM -> {
        Row(modifier = Modifier.fillMaxSize()) {
          Box(modifier = Modifier.weight(1f).fillMaxSize().background(lightBg))
          Box(modifier = Modifier.weight(1f).fillMaxSize().background(darkBg))
        }
        Box(
          modifier =
            Modifier.align(Alignment.Center)
              .size(14.dp)
              .clip(CircleShape)
              .background(accent),
        )
      }
    }
  }
}

@Composable
private fun ReadyStepContent(
  onFinish: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val badgeScale = remember { Animatable(0.55f) }
  val checkProgress = remember { Animatable(0f) }
  val ringProgress = remember { Animatable(0f) }
  var textVisible by remember { mutableStateOf(false) }
  var ctaVisible by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    launch {
      badgeScale.animateTo(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
      )
    }
    launch {
      ringProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
      )
    }
    delay(180)
    launch {
      checkProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
      )
    }
    delay(160)
    textVisible = true
    delay(160)
    ctaVisible = true
  }

  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(144.dp).testTag("onboarding_ready_badge"),
      ) {
        val ringColor = colors.primary
        val badgeBg = colors.primaryContainer
        Canvas(modifier = Modifier.fillMaxSize()) {
          val center = Offset(size.width / 2f, size.height / 2f)
          val ringRadius = (size.minDimension / 2f) * (0.65f + 0.35f * ringProgress.value)
          val ringAlpha = (1f - ringProgress.value) * 0.45f
          if (ringAlpha > 0.01f) {
            drawCircle(
              color = ringColor.copy(alpha = ringAlpha),
              radius = ringRadius,
              center = center,
              style = Stroke(width = 3.dp.toPx()),
            )
          }

          val circleRadius = 46.dp.toPx() * badgeScale.value
          drawCircle(
            color = badgeBg,
            radius = circleRadius,
            center = center,
          )
          drawCircle(
            color = ringColor,
            radius = circleRadius,
            center = center,
            style = Stroke(width = 2.5.dp.toPx()),
          )

          if (checkProgress.value > 0f) {
            val fullPath =
              Path().apply {
                moveTo(center.x - 17.dp.toPx(), center.y + 1.dp.toPx())
                lineTo(center.x - 4.dp.toPx(), center.y + 14.dp.toPx())
                lineTo(center.x + 20.dp.toPx(), center.y - 12.dp.toPx())
              }
            val measure = PathMeasure().apply { setPath(fullPath, false) }
            val segmentPath = Path()
            measure.getSegment(0f, measure.length * checkProgress.value, segmentPath, true)
            drawPath(
              path = segmentPath,
              color = ringColor,
              style =
                Stroke(
                  width = 4.5.dp.toPx(),
                  cap = StrokeCap.Round,
                  join = StrokeJoin.Round,
                ),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(24.dp))

      AnimatedVisibility(
        visible = textVisible,
        enter =
          fadeIn(tween(420, easing = FastOutSlowInEasing)) +
            slideInVertically(
              animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
              initialOffsetY = { it / 3 },
            ),
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = stringResource(R.string.onboarding_ready_title),
            style = typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("onboarding_ready_title"),
          )
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.onboarding_ready_subtitle),
            style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("onboarding_ready_subtitle"),
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = stringResource(R.string.onboarding_ready_detail),
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    AnimatedVisibility(
      visible = ctaVisible,
      enter =
        fadeIn(tween(380)) +
          slideInVertically(tween(360, easing = FastOutSlowInEasing)) { it / 2 },
    ) {
      Button(
        onClick = onFinish,
        shape = RoundedCornerShape(16.dp),
        modifier =
          Modifier.fillMaxWidth()
            .height(54.dp)
            .testTag("onboarding_finish_button"),
      ) {
        Text(
          text = stringResource(R.string.onboarding_ready_cta),
          style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}
