package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import androidx.compose.runtime.remember
import com.example.data.model.AssistantLanguage
import com.example.data.model.AssistantOrbState
import com.example.data.model.ChatMessageEntity
import com.example.data.model.CitationCodec
import com.example.ui.components.AiPlaceholderNoticeBanner
import com.example.ui.components.AiyaraOrb
import com.example.ui.components.GlassCard
import com.example.ui.components.LiveSearchStatusPill
import com.example.ui.components.OrbStateChip
import com.example.ui.components.SourceCitationsSection
import com.example.ui.components.VoiceWaveformBar
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.AiyaraTheme

private data class QuickSuggestion(val label: String, val command: String)

private val quickSuggestions = listOf(
    QuickSuggestion("Today's News", "What are today's top news headlines in India?"),
    QuickSuggestion("Tech & AI", "Latest AI and technology news updates today"),
    QuickSuggestion("Cricket Score", "Latest India cricket score today"),
    QuickSuggestion("आजच्या बातम्या", "आजच्या ताज्या बातम्या सांग"),
    QuickSuggestion("Weather", "Weather"),
    QuickSuggestion("Battery", "What is my battery level?"),
    QuickSuggestion("Time", "What time is it?"),
    QuickSuggestion("Flashlight On", "Turn on flashlight"),
    QuickSuggestion("25 × 8", "Calculate 25 * 8"),
    QuickSuggestion("हवामान", "आजचे हवामान सांग"),
    QuickSuggestion("बैटरी", "बैटरी कितनी है"),
    QuickSuggestion("Settings", "Open settings"),
    QuickSuggestion("Camera", "Open camera")
)

@Composable
fun AssistantScreen(
    orbState: AssistantOrbState,
    audioLevel: Float,
    partialText: String,
    detectedLanguage: AssistantLanguage,
    selectedLanguage: AssistantLanguage,
    latestReply: ChatMessageEntity?,
    searchStatus: String? = null,
    statusBanner: String?,
    isLiveAiConnected: Boolean,
    isMicMuted: Boolean,
    onMicClick: () -> Unit,
    onToggleMicMute: () -> Unit,
    onPickWallpaper: () -> Unit,
    onSubmitText: (String) -> Unit,
    onSpeakReply: (ChatMessageEntity) -> Unit,
    onStopSpeaking: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = AiyaraTheme.extended
    var inputText by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()

    val submitCurrent: () -> Unit = {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty()) {
            onSubmitText(trimmed)
            inputText = ""
            keyboard?.hide()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Brand header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onToggleMicMute,
                        modifier = Modifier.testTag("assistant_mic_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.cd_mic_mute),
                            tint = if (isMicMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onPickWallpaper,
                        modifier = Modifier.testTag("assistant_wallpaper_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = "Choose liquid glass wallpaper",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .liquidGlassSurface(cornerRadius = 50.dp)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = when (selectedLanguage) {
                                AssistantLanguage.AUTO -> "MR • HI • EN"
                                AssistantLanguage.MARATHI -> "मराठी"
                                AssistantLanguage.HINDI -> "हिन्दी"
                                AssistantLanguage.ENGLISH -> "ENG"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Non-blocking status / permission / error banner
            AnimatedVisibility(
                visible = !statusBanner.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                statusBanner?.let { banner ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, ext.glassBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = banner,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.testTag("dismiss_status_banner")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss message",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Showpiece animated Siri-inspired Orb
            Spacer(modifier = Modifier.height(6.dp))
            AiyaraOrb(
                state = orbState,
                audioLevel = audioLevel,
                onClick = onMicClick,
                size = 224.dp
            )

            Spacer(modifier = Modifier.height(12.dp))

            OrbStateChip(
                state = orbState,
                detectedLanguageLabel = detectedLanguage.displayName
            )

            Spacer(modifier = Modifier.height(10.dp))

            VoiceWaveformBar(
                state = orbState,
                audioLevel = audioLevel,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(34.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Live transcript while listening / staged live search status / latest reply
            if (orbState == AssistantOrbState.LISTENING) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (partialText.isBlank()) "Listening... speak in Marathi, Hindi, or English" else "\"$partialText\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (partialText.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else if (orbState == AssistantOrbState.THINKING && !searchStatus.isNullOrBlank()) {
                LiveSearchStatusPill(stageText = searchStatus)
            } else if (latestReply != null) {
                val replyCitations = remember(latestReply.citationsJson) {
                    CitationCodec.decode(latestReply.citationsJson)
                }
                val replyQueries = remember(latestReply.searchQueries) {
                    CitationCodec.decodeQueries(latestReply.searchQueries)
                }
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    latestReply.actionSucceeded == false -> Icons.Rounded.ErrorOutline
                                    latestReply.usedWebSearch -> Icons.Rounded.Public
                                    else -> Icons.Rounded.CheckCircle
                                },
                                contentDescription = null,
                                tint = when {
                                    latestReply.actionSucceeded == false -> MaterialTheme.colorScheme.error
                                    latestReply.usedWebSearch -> MaterialTheme.colorScheme.primary
                                    else -> ext.success
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = latestReply.actionTag ?: "AIYARA",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (orbState == AssistantOrbState.SPEAKING) {
                                IconButton(
                                    onClick = onStopSpeaking,
                                    modifier = Modifier.testTag("stop_speaking_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = stringResource(R.string.cd_stop_speaking),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { onSpeakReply(latestReply) },
                                    modifier = Modifier.testTag("replay_reply_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = "Speak reply again",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = latestReply.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (replyCitations.isNotEmpty() || replyQueries.isNotEmpty() || latestReply.searchEntryPointHtml.isNotBlank() || latestReply.usedWebSearch) {
                        SourceCitationsSection(
                            citations = replyCitations,
                            searchQueries = replyQueries,
                            usedWebSearch = latestReply.usedWebSearch,
                            searchEntryPointHtml = latestReply.searchEntryPointHtml,
                            supportedClaimsCount = latestReply.supportedClaimsCount
                        )
                    }
                    if (latestReply.isAiPlaceholder) {
                        Spacer(modifier = Modifier.height(10.dp))
                        AiPlaceholderNoticeBanner()
                    }
                }
            } else {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.assistant_greeting),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isMicMuted) {
                            "Microphone is muted for privacy. Tap the mic-off icon above to unmute."
                        } else {
                            "Tap the glowing orb or say \"Hey AIYARA\" in Marathi, Hindi, or English."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isMicMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isLiveAiConnected) {
                        Spacer(modifier = Modifier.height(10.dp))
                        AiPlaceholderNoticeBanner()
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        // Quick command chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            items(quickSuggestions) { chip ->
                Box(
                    modifier = Modifier
                        .liquidGlassSurface(cornerRadius = 50.dp)
                        .testTag("quick_chip_${chip.label.lowercase().replace(" ", "_")}")
                        .clickable { onSubmitText(chip.command) }
                        .padding(horizontal = 15.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Input bar + glowing circular Microphone button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = "Ask or command in MR / HI / EN...",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ext.glassSurface,
                    unfocusedContainerColor = ext.glassSurface,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = ext.glassBorder
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                trailingIcon = {
                    if (inputText.isNotBlank()) {
                        IconButton(
                            onClick = submitCurrent,
                            modifier = Modifier.testTag("send_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.cd_send_message),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("command_text_input")
            )

            // Primary glowing Mic Button (56.dp > 48.dp touch target)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .shadow(
                        elevation = 14.dp,
                        shape = CircleShape,
                        ambientColor = ext.orbCyan,
                        spotColor = ext.orbViolet
                    )
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = when {
                                isMicMuted -> listOf(Color(0xFF9F1239), Color(0xFFE11D48))
                                orbState == AssistantOrbState.LISTENING -> listOf(ext.orbMagenta, ext.orbViolet)
                                orbState == AssistantOrbState.SPEAKING -> listOf(ext.orbViolet, ext.orbBlue)
                                else -> listOf(ext.orbCyan, ext.orbBlue, ext.orbViolet)
                            }
                        )
                    )
                    .testTag("mic_primary_button")
                    .clickable(onClick = onMicClick)
            ) {
                Icon(
                    imageVector = when {
                        isMicMuted -> Icons.Rounded.MicOff
                        orbState == AssistantOrbState.LISTENING -> Icons.Rounded.GraphicEq
                        orbState == AssistantOrbState.SPEAKING -> Icons.Rounded.Stop
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = stringResource(R.string.cd_mic_button),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}
