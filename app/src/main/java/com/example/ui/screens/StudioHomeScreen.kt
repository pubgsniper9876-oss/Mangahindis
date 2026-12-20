package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppTab
import com.example.model.BotUiState
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard

@Composable
fun StudioHomeScreen(
    uiState: BotUiState,
    onExportZip: () -> Unit,
    onRepoNameChange: (String) -> Unit,
    onUploadToGitHub: (String) -> Unit,
    onNavigate: (AppTab) -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uploadState = uiState.githubUpload
    // Token is kept strictly in memory and never saved to disk.
    var githubToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val doneCount = uiState.completedStepIds.count { id -> uiState.setupSteps.any { it.id == id } }
    val totalSteps = uiState.setupSteps.size.coerceAtLeast(1)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "No Manual Upload • No Gemini Key",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("toggle_theme_button"),
                    ) {
                        Icon(
                            imageVector = if (uiState.isDarkTheme) {
                                Icons.Outlined.LightMode
                            } else {
                                Icons.Outlined.DarkMode
                            },
                            contentDescription = stringResource(R.string.cd_toggle_theme),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Hero Banner
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.img_hero_banner_1797704462339),
                            contentDescription = stringResource(R.string.cd_hero_banner),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        0f to MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                                        0.68f to MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                        1f to Color.Transparent,
                                    )
                                ),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            StatusBadge(
                                label = "1-TAP GITHUB UPLOAD",
                                dotColor = MaterialTheme.colorScheme.tertiary,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Free OCR +\nHinglish Replacer",
                                    style = MaterialTheme.typography.displaySmall,
                                    color = Color(0xFFF5F4F0),
                                )
                                Text(
                                    text = "App khud GitHub repo bana ke saari files daal dega",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFD0D5E2),
                                )
                            }
                        }
                    }
                }
            }

            // STAR FEATURE: Direct 1-Tap GitHub Auto-Uploader!
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto Upload to GitHub",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = "Manual upload ki bilkul zarurat nahi!",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Pre-checked GitHub token button (repo + workflow already ticked!)
                        OutlinedButton(
                            onClick = {
                                openUrl("https://github.com/settings/tokens/new?scopes=repo,workflow&description=MangaDubBot")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("get_github_token_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("1. GitHub Token Banao (Boxes pre-ticked!)")
                        }
                        Text(
                            text = "Link khule -> niche 'Generate token' dabao -> token copy karke yahan paste karo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        OutlinedTextField(
                            value = uploadState.repoName,
                            onValueChange = onRepoNameChange,
                            label = { Text("Repo naam (auto private banega)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            enabled = !uploadState.isUploading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_repo_name_input"),
                        )

                        OutlinedTextField(
                            value = githubToken,
                            onValueChange = { githubToken = it },
                            label = { Text("2. GitHub Token paste karo") },
                            placeholder = { Text("ghp_...") },
                            singleLine = true,
                            visualTransformation = if (showToken) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showToken = !showToken }) {
                                    Icon(
                                        imageVector = if (showToken) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = "Show or hide token",
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            enabled = !uploadState.isUploading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("github_token_input"),
                        )

                        Text(
                            text = "Safe: Token hum kahin save nahi karte — sirf upload ke liye use hota hai.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        )

                        // Progress indicator during upload
                        if (uploadState.isUploading) {
                            val progress = if (uploadState.progressTotal > 0) {
                                uploadState.progressCurrent.toFloat() / uploadState.progressTotal.toFloat()
                            } else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                                Text(
                                    text = "${uploadState.progressCurrent}/${uploadState.progressTotal} • ${uploadState.currentFileLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Error banner
                        if (!uploadState.errorMessage.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = uploadState.errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        // Primary Upload Button
                        Button(
                            onClick = { onUploadToGitHub(githubToken) },
                            enabled = !uploadState.isUploading && uiState.files.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("auto_upload_github_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            if (uploadState.isUploading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Uploading...")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("3. Upload All ${uiState.files.size} Files Automatically")
                            }
                        }

                        // Success Card with direct 1-tap links!
                        if (!uploadState.uploadedRepoUrl.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("github_upload_success_card"),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Text(
                                            text = "UPLOAD DONE! Ab bas 2 tap bache:",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        )
                                    }
                                    Text(
                                        text = "• Permissions page pe 'Read and write' Save karo.\n" +
                                            "• Secrets page pe TELEGRAM_BOT_TOKEN add karo.\n" +
                                            "• Actions page pe 'Run workflow' dabao!",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
                                    )
                                    uploadState.permissionsUrl?.let { url ->
                                        OutlinedButton(
                                            onClick = { openUrl(url) },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text("Open Actions Permissions")
                                        }
                                    }
                                    uploadState.secretsUrl?.let { url ->
                                        Button(
                                            onClick = { openUrl(url) },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text("Add TELEGRAM_BOT_TOKEN Secret")
                                        }
                                    }
                                    uploadState.actionsUrl?.let { url ->
                                        OutlinedButton(
                                            onClick = { openUrl(url) },
                                            modifier = Modifier.fillMaxWidth().height(48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text("Open Actions & Run Bot")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Simple 2-Way Flow Card
            item {
                StudioCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Use Kaise Hoga",
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                        Text(
                            text = "1. Telegram pe chapter .ZIP bhejo → Free Tesseract OCR karke ocr.json + prompt milega.\n" +
                                "2. Kisi bhi AI me Hinglish translate karke .JSON wapas bhejo → English replace hokar clean final JSON milega!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Optional Manual ZIP Backup + Quick Links
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onExportZip,
                        enabled = !uiState.isExporting,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("export_zip_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.cd_export_zip),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ZIP Backup")
                    }
                    OutlinedButton(
                        onClick = { onNavigate(AppTab.GUIDE) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_setup_guide_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Guide ($doneCount/$totalSteps)")
                    }
                }
            }

            // Files & Validator Shortcuts
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { onNavigate(AppTab.FILES) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("browse_files_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Bot Files (${uiState.files.size})")
                    }
                    OutlinedButton(
                        onClick = { onNavigate(AppTab.VALIDATOR) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_validator_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Check JSON")
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}
