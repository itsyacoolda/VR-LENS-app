package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ScreenDestination
import com.example.model.VrSettings
import com.example.ui.components.LiveSbsPreview
import com.example.ui.components.QuickAppLauncher
import com.example.ui.components.VrHeadTrackingDeck
import com.example.ui.theme.VrCardBorder
import com.example.ui.theme.VrCardSurface
import com.example.ui.theme.VrCyanNeon
import com.example.ui.theme.VrDeepSpace
import com.example.ui.theme.VrGreenNeon
import com.example.ui.theme.VrRedAlert
import com.example.ui.theme.VrTextPrimary
import com.example.ui.theme.VrTextSecondary
import com.example.ui.theme.VrVioletNeon

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    settings: VrSettings,
    isOverlayActive: Boolean,
    overlayPermissionGranted: Boolean,
    accessibilityEnabled: Boolean,
    touchpadDeviceName: String,
    onRequestOverlayPermission: () -> Unit,
    onRequestAccessibilityPermission: () -> Unit,
    onStartOverlay: (Int, Intent) -> Unit,
    onStopOverlay: () -> Unit,
    onToggleTouchPass: () -> Unit,
    onTogglePause: () -> Unit,
    onAdjustScale: (Float) -> Unit,
    onAdjustSplit: (Float) -> Unit,
    onToggleTouchPeek: () -> Unit,
    onUpdateSettings: (VrSettings) -> Unit,
    onMoveCursor: (Float, Float) -> Unit,
    onPulseCursorClick: () -> Unit,
    onTriggerHandGesture: (String, String) -> Unit,
    onTriggerGearVrSideButton: (String) -> Unit,
    onTriggerVoiceCommand: (String) -> Unit,
    onPresetSelected: (String) -> Unit,
    onNavigate: (ScreenDestination) -> Unit,
    onSetTouchpadMode: (Int) -> Unit,
    onRecenterCursor: () -> Unit,
    onToggleSimpleUiMode: (Boolean) -> Unit,
    onSetOnboardingStep: (Int) -> Unit,
    onCompleteOnboarding: () -> Unit,
    onRestartOnboarding: () -> Unit,
    onSaveConfiguration: (String) -> Unit,
    onRestoreConfiguration: () -> Boolean,
    onResumeDashboard: () -> Unit
) {
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onStartOverlay(result.resultCode, result.data!!)
            Toast.makeText(context, "VR SBS Overlay Activated! Insert phone into headset", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "Screen capture permission required for VR SBS mirroring", Toast.LENGTH_SHORT).show()
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VrDeepSpace)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp)) {
            // Hero Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, VrCardBorder, RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_vr_hero_1790343009512),
                    contentDescription = "VR Headset Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xCC090D14), Color(0xF2090D14))
                            )
                        )
                )

                // Simple / Pro Mode Pill
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC0B101B))
                        .border(1.dp, VrCardBorder, RoundedCornerShape(20.dp))
                        .clickable { onToggleSimpleUiMode(!settings.isSimpleUiMode) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("ui_mode_toggle_pill"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (settings.isSimpleUiMode) "Simple UI" else "Pro Controls",
                        color = if (settings.isSimpleUiMode) VrCyanNeon else VrVioletNeon,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isOverlayActive) VrGreenNeon else VrCyanNeon)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isOverlayActive) "VR SBS ENGINE ONLINE" else "GEAR VR & MOBILE SBS SUITE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOverlayActive) VrGreenNeon else VrCyanNeon,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "VR Lens SBS Overlay",
                        style = MaterialTheme.typography.titleLarge,
                        color = VrTextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Onboarding Wizard Banner (dismissible to dashboard)
            AnimatedVisibility(visible = !settings.hasCompletedOnboarding) {
                OnboardingBannerCard(
                    step = settings.onboardingStep,
                    overlayGranted = overlayPermissionGranted,
                    accessibilityGranted = accessibilityEnabled,
                    onNextStep = {
                        if (settings.onboardingStep < 3) onSetOnboardingStep(settings.onboardingStep + 1)
                        else onCompleteOnboarding()
                    },
                    onSkipToDashboard = onResumeDashboard
                )
            }

            // Overlay Permission Alert
            AnimatedVisibility(visible = !overlayPermissionGranted) {
                PermissionAlertCard(
                    title = "Display Over Other Apps Permission",
                    subtitle = "Required so the SBS VR view can project over YouTube, games, and any app.",
                    accentColor = Color(0xFFFF9100),
                    icon = Icons.Default.Warning,
                    buttonLabel = "Grant",
                    testTag = "grant_overlay_permission_button",
                    onClick = onRequestOverlayPermission
                )
            }

            // Accessibility Trusted Touch Alert
            AnimatedVisibility(visible = !accessibilityEnabled) {
                PermissionAlertCard(
                    title = "Enable Trusted VR Touch & Trackpad",
                    subtitle = "Lets the 3D center reticle & Gear VR pad click directly inside external apps.",
                    accentColor = VrVioletNeon,
                    icon = Icons.Default.AccessibilityNew,
                    buttonLabel = "Enable",
                    testTag = "grant_accessibility_permission_button",
                    onClick = onRequestAccessibilityPermission
                )
            }

            // Master Launch / Stop VR Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isOverlayActive) 2.dp else 1.dp,
                        color = if (isOverlayActive) VrGreenNeon else VrCyanNeon.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(20.dp)
                    ),
                colors = CardDefaults.cardColors(containerColor = VrCardSurface),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isOverlayActive) "VR OVERLAY IS RUNNING" else "VR SBS SYSTEM READY",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isOverlayActive) VrGreenNeon else VrCyanNeon,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isOverlayActive) {
                                    "Projecting YouTube VR wide theater in dual SBS"
                                } else {
                                    "Mirror any app into dual SBS theater lenses"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = VrTextSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isOverlayActive) VrGreenNeon.copy(alpha = 0.15f)
                                    else VrCyanNeon.copy(alpha = 0.15f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isOverlayActive) Icons.Default.Visibility else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = if (isOverlayActive) VrGreenNeon else VrCyanNeon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            if (isOverlayActive) {
                                onStopOverlay()
                            } else if (!overlayPermissionGranted) {
                                onRequestOverlayPermission()
                            } else {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                                mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .scale(if (isOverlayActive) pulseScale else 1.0f)
                            .testTag("start_stop_vr_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isOverlayActive) VrRedAlert else VrCyanNeon
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            imageVector = if (isOverlayActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isOverlayActive) "STOP VR SBS OVERLAY" else "START SBS VR OVERLAY",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            letterSpacing = 0.5.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Interactive Quick Controls Row
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0B101B))
                            .border(1.dp, Color(0xFF26334D), RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "LIVE OVERLAY INTERACTIVE CONTROLS",
                            style = MaterialTheme.typography.labelSmall,
                            color = VrCyanNeon,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = onTogglePause,
                                modifier = Modifier.testTag("toggle_pause_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (settings.isPaused) VrCyanNeon else Color(0xFF1E293B)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (settings.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = "Play/Pause",
                                    tint = if (settings.isPaused) Color.Black else VrCyanNeon,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (settings.isPaused) "Resume" else "Pause",
                                    color = if (settings.isPaused) Color.Black else VrTextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E293B))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "－",
                                    color = VrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onAdjustScale(-0.05f) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "${(settings.scale * 100).toInt()}%",
                                    color = VrCyanNeon,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "＋",
                                    color = VrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onAdjustScale(+0.05f) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E293B))
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "◀",
                                    color = VrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onAdjustSplit(-0.01f) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                Text(
                                    text = "IPD ${(settings.ipdOffset * 100).toInt()}",
                                    color = VrVioletNeon,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "▶",
                                    color = VrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable { onAdjustSplit(+0.01f) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Touch Pass-Through Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0F172A))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = if (settings.touchPassThrough) VrGreenNeon else Color(0xFFFF9100),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (settings.touchPassThrough) "Touch Pass: Enabled" else "Touch Pass: Off (VR Adjust)",
                                    color = VrTextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (settings.touchPassThrough) "Taps pass through to app" else "Pinch & drag adjust VR lens",
                                    color = VrTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Switch(
                            checked = settings.touchPassThrough,
                            onCheckedChange = { onToggleTouchPass() },
                            modifier = Modifier.testTag("touch_pass_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = VrGreenNeon,
                                uncheckedTrackColor = Color(0xFF334155)
                            )
                        )
                    }

                    if (isOverlayActive) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = onToggleTouchPeek,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("touch_peek_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (settings.isTouchPeekMode) VrCyanNeon else Color(0xFF10281F)
                            ),
                            border = BorderStroke(1.dp, VrGreenNeon),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TouchApp,
                                contentDescription = null,
                                tint = if (settings.isTouchPeekMode) Color.Black else VrGreenNeon,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (settings.isTouchPeekMode) "Tap to Return to VR SBS" else "Touch Screen Now (Peek Mode)",
                                color = if (settings.isTouchPeekMode) Color.Black else VrGreenNeon,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // YouTube VR Style Viewing Screen Width Control Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_width_card"),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1728)),
                border = BorderStroke(1.dp, VrCyanNeon.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AspectRatio,
                                contentDescription = "Viewing Screen Width",
                                tint = VrCyanNeon,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "VIEWING SCREEN WIDTH",
                                color = VrCyanNeon,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                        Text(
                            text = "${String.format("%.2f", settings.cinemaScreenWidth)} m Wide",
                            color = VrGreenNeon,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "YouTube VR widescreen theater width (16:9 curved cinema default)",
                        color = VrTextSecondary,
                        fontSize = 11.sp
                    )
                    Slider(
                        value = settings.cinemaScreenWidth,
                        onValueChange = { width ->
                            onUpdateSettings(
                                settings.copy(
                                    cinemaScreenWidth = width,
                                    presetName = VrSettings.PRESET_CUSTOM
                                )
                            )
                        },
                        valueRange = 1.8f..4.5f,
                        modifier = Modifier.testTag("home_screen_width_slider"),
                        colors = SliderDefaults.colors(
                            thumbColor = VrCyanNeon,
                            activeTrackColor = VrCyanNeon,
                            inactiveTrackColor = Color(0xFF1E293B)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Quick Preset Selector Chips
            Text(
                text = "SELECT HEADSET PRESET",
                style = MaterialTheme.typography.labelSmall,
                color = VrVioletNeon,
                letterSpacing = 1.1.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val presets = listOf(
                    VrSettings.PRESET_GEAR_VR_S23,
                    VrSettings.PRESET_YOUTUBE_VR,
                    VrSettings.PRESET_CURVED_CINEMA,
                    VrSettings.PRESET_CINEMA_FLAT,
                    VrSettings.PRESET_CARDBOARD,
                    VrSettings.PRESET_DAYDREAM
                )
                presets.forEach { preset ->
                    val isSelected = settings.presetName == preset
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isSelected) VrCyanNeon else VrCardSurface)
                            .border(
                                1.dp,
                                if (isSelected) VrCyanNeon else VrCardBorder,
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { onPresetSelected(preset) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = preset,
                            color = if (isSelected) Color.Black else VrTextPrimary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Live SBS optical simulation
            LiveSbsPreview(settings = settings)

            Spacer(modifier = Modifier.height(16.dp))

            // 3DoF Head Tracking Control Deck
            VrHeadTrackingDeck(
                settings = settings,
                onUpdateSettings = onUpdateSettings,
                onRecenter = onRecenterCursor
            )

            // Pro Controls: Gear VR Touchpad, Side Buttons, Voice, & Saved Snapshot
            AnimatedVisibility(visible = !settings.isSimpleUiMode) {
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    ProGearVrControlsCard(
                        settings = settings,
                        touchpadDeviceName = touchpadDeviceName,
                        onSetTouchpadMode = onSetTouchpadMode,
                        onMoveCursor = onMoveCursor,
                        onPulseCursorClick = onPulseCursorClick,
                        onTriggerGearVrSideButton = onTriggerGearVrSideButton,
                        onTriggerHandGesture = onTriggerHandGesture,
                        onTriggerVoiceCommand = onTriggerVoiceCommand,
                        onSaveConfiguration = onSaveConfiguration,
                        onRestoreConfiguration = onRestoreConfiguration,
                        onRestartOnboarding = onRestartOnboarding
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            QuickAppLauncher()

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "VR TOOLS & CONFIGURATION",
                style = MaterialTheme.typography.labelSmall,
                color = VrVioletNeon,
                letterSpacing = 1.1.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTile(
                    title = "Calibrate Lenses",
                    subtitle = "Optical targets & IPD",
                    icon = Icons.Default.Adjust,
                    iconColor = VrCyanNeon,
                    modifier = Modifier.weight(1f)
                ) { onNavigate(ScreenDestination.Calibration) }

                ActionTile(
                    title = "S23+ & Gear VR",
                    subtitle = "Hardware setup guide",
                    icon = Icons.Default.Help,
                    iconColor = VrVioletNeon,
                    modifier = Modifier.weight(1f)
                ) { onNavigate(ScreenDestination.GearVrGuide) }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTile(
                    title = "VR Web Browser",
                    subtitle = "SBS web cinema & videos",
                    icon = Icons.Default.Language,
                    iconColor = VrGreenNeon,
                    modifier = Modifier.weight(1f)
                ) { onNavigate(ScreenDestination.VrBrowser) }

                ActionTile(
                    title = "Optics & Shader",
                    subtitle = "Width, barrel & scale",
                    icon = Icons.Default.Tune,
                    iconColor = Color(0xFFFF9100),
                    modifier = Modifier.weight(1f)
                ) { onNavigate(ScreenDestination.Settings) }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OnboardingBannerCard(
    step: Int,
    overlayGranted: Boolean,
    accessibilityGranted: Boolean,
    onNextStep: () -> Unit,
    onSkipToDashboard: () -> Unit
) {
    val titles = listOf(
        "Step 1: Grant Overlay Permission",
        "Step 2: Enable Trusted VR Touch",
        "Step 3: Wide YouTube VR Screen Ready",
        "Step 4: Launch & Place Phone in Headset"
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .testTag("onboarding_banner_card"),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1D33)),
        border = BorderStroke(1.dp, VrCyanNeon.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titles.getOrElse(step) { titles.last() },
                    color = VrCyanNeon,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = "${step + 1}/4",
                    color = VrVioletNeon,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = when {
                    !overlayGranted -> "Tap Grant below so SBS projection can display over apps."
                    !accessibilityGranted -> "Enable Trusted Touch so the 3D reticle can tap inside apps."
                    else -> "Your 3.05m 16:9 wide theater screen is calibrated and ready."
                },
                color = VrTextSecondary,
                fontSize = 11.5.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNextStep,
                    colors = ButtonDefaults.buttonColors(containerColor = VrCyanNeon),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (step < 3) "Next" else "Finish Setup",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                OutlinedButton(
                    onClick = onSkipToDashboard,
                    border = BorderStroke(1.dp, VrCardBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("Hide Guide", color = VrTextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PermissionAlertCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    icon: ImageVector,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1610)),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.7f)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = VrTextSecondary,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onClick,
                modifier = Modifier.testTag(testTag),
                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(buttonLabel, color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProGearVrControlsCard(
    settings: VrSettings,
    touchpadDeviceName: String,
    onSetTouchpadMode: (Int) -> Unit,
    onMoveCursor: (Float, Float) -> Unit,
    onPulseCursorClick: () -> Unit,
    onTriggerGearVrSideButton: (String) -> Unit,
    onTriggerHandGesture: (String, String) -> Unit,
    onTriggerVoiceCommand: (String) -> Unit,
    onSaveConfiguration: (String) -> Unit,
    onRestoreConfiguration: () -> Boolean,
    onRestartOnboarding: () -> Unit
) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = VrCardSurface),
        border = BorderStroke(1.dp, VrCardBorder),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "PRO HARDWARE & PROFILE CONTROLS",
                color = VrVioletNeon,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Input: $touchpadDeviceName",
                color = VrTextSecondary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Touchpad mode selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val modes = listOf(
                    VrSettings.TOUCHPAD_MODE_POINTER to "Aim & Tap",
                    VrSettings.TOUCHPAD_MODE_SCROLL to "Scroll",
                    VrSettings.TOUCHPAD_MODE_ZOOM_IPD to "Zoom/IPD"
                )
                modes.forEach { (mode, label) ->
                    val selected = settings.touchpadMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) VrCyanNeon else Color(0xFF121A2B))
                            .border(1.dp, if (selected) VrCyanNeon else VrCardBorder, RoundedCornerShape(10.dp))
                            .clickable { onSetTouchpadMode(mode) }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else VrTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Side buttons + Click + Voice quick triggers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "Click" to { onPulseCursorClick() },
                    "Vol+" to { onTriggerGearVrSideButton("VOLUME_UP") },
                    "Vol-" to { onTriggerGearVrSideButton("VOLUME_DOWN") },
                    "Home" to { onTriggerGearVrSideButton("HOME") },
                    "Back" to { onTriggerGearVrSideButton("BACK") }
                ).forEach { (label, action) ->
                    OutlinedButton(
                        onClick = action,
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, VrCardBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(label, color = VrTextPrimary, fontSize = 10.5.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onTriggerHandGesture("PINCH_TAP", "Pinch Tap") },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VrCardBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Test Pinch Click", color = VrCyanNeon, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = { onTriggerVoiceCommand("Wide") },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VrCardBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = VrGreenNeon, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Voice: Wide", color = VrGreenNeon, fontSize = 11.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSaveConfiguration("My Calibrated VR Setup")
                        Toast.makeText(context, "Saved VR calibration profile", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15293D)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = VrCyanNeon, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save Setup", color = VrCyanNeon, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        val restored = onRestoreConfiguration()
                        val msg = if (restored) "Restored saved VR profile" else "No saved profile yet"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, VrCardBorder),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = VrTextPrimary, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Restore", color = VrTextPrimary, fontSize = 11.5.sp)
                }
                OutlinedButton(
                    onClick = onRestartOnboarding,
                    border = BorderStroke(1.dp, VrCardBorder),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Guide", color = VrTextSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = VrCardSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, VrCardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = VrTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = VrTextSecondary,
                fontSize = 11.sp
            )
        }
    }
}
