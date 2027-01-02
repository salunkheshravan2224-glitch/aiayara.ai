package com.example.ui.components

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.CitationCodec
import com.example.data.model.SourceCitation
import com.example.ui.theme.AiyaraTheme

@Composable
fun LiveSearchStatusPill(
    stageText: String,
    modifier: Modifier = Modifier
) {
    val ext = AiyaraTheme.extended
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_search_status_pill"),
        shape = RoundedCornerShape(22.dp),
        color = ext.glassSurfaceHighlight,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.4.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = stageText,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "search_stage_text"
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (stageText.contains("internet", ignoreCase = true)) {
                        "Checking live Google Search results"
                    } else if (stageText.contains("Analyzing", ignoreCase = true)) {
                        "Verifying sources and facts"
                    } else {
                        "Crafting a clear answer in your language"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceCitationsSection(
    citations: List<SourceCitation>,
    searchQueries: List<String> = emptyList(),
    usedWebSearch: Boolean = false,
    searchEntryPointHtml: String = "",
    supportedClaimsCount: Int = 0,
    onOpenUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val sanitizedEntryHtml = remember(searchEntryPointHtml) {
        CitationCodec.sanitizeSearchEntryPointHtml(searchEntryPointHtml)
    }
    if (citations.isEmpty() && searchQueries.isEmpty() && sanitizedEntryHtml.isBlank() && !usedWebSearch) {
        return
    }

    val context = LocalContext.current
    val ext = AiyaraTheme.extended

    val launchUrl: (String) -> Unit = { url ->
        if (CitationCodec.isSafeWebUrl(url)) {
            if (onOpenUrl != null) {
                onOpenUrl(url)
            } else {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    // Ignore if no browser available
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("source_citations_section")
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = ext.glassBorder.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (citations.isNotEmpty()) {
                        "Sources • Google Search"
                    } else {
                        "Grounded with Google Search"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (supportedClaimsCount > 0) {
                Text(
                    text = "$supportedClaimsCount verified citation${if (supportedClaimsCount == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.success
                )
            }
        }

        // Verified clickable source titles & URLs
        if (citations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                citations.forEachIndexed { index, source ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (ext.isDark) 0.72f else 0.88f),
                        border = BorderStroke(1.dp, ext.glassBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(max = 260.dp)
                            .testTag("source_citation_chip_$index")
                            .clickable { launchUrl(source.url) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = source.domain,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (source.title.isNotBlank() && !source.title.equals(source.domain, ignoreCase = true)) {
                                    Text(
                                        text = source.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open ${source.domain}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        // Clickable Google Search suggestions returned by Gemini webSearchQueries
        if (searchQueries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Search suggestions",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                searchQueries.forEachIndexed { index, query ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = ext.glassSurfaceHighlight,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(max = 260.dp)
                            .testTag("search_suggestion_chip_$index")
                            .clickable { launchUrl(CitationCodec.buildGoogleSearchUrl(query)) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search Google for $query",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = query,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Official Gemini searchEntryPoint widget (rendered safely with JS disabled)
        if (sanitizedEntryHtml.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            SearchEntryPointWidget(
                sanitizedHtml = sanitizedEntryHtml,
                onOpenUrl = launchUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_entry_point_widget")
            )
        }
    }
}

@Composable
private fun SearchEntryPointWidget(
    sanitizedHtml: String,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val wrappedHtml = remember(sanitizedHtml) {
        """
        <!DOCTYPE html>
        <html>
          <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src data:;" />
          </head>
          <body style="margin:0;padding:0;background:transparent;overflow-x:auto;">
            $sanitizedHtml
          </body>
        </html>
        """.trimIndent()
    }
    AndroidView(
        modifier = modifier.heightIn(min = 48.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setBackgroundColor(AndroidColor.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    blockNetworkLoads = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    domStorageEnabled = false
                    setSupportMultipleWindows(false)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString().orEmpty()
                        if (CitationCodec.isSafeWebUrl(url)) {
                            onOpenUrl(url)
                        }
                        return true
                    }
                }
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL(
                null,
                wrappedHtml,
                "text/html",
                "UTF-8",
                null
            )
        }
    )
}
