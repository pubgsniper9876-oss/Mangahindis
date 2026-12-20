package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BotUiState
import com.example.model.FindingSeverity
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.components.StudioCard
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ValidatorScreen(
    uiState: BotUiState,
    onInputChange: (String) -> Unit,
    onRunValidator: () -> Unit,
    onLoadValid: () -> Unit,
    onLoadBroken: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = uiState.validationReport

    val rules = listOf(
        "ALL UPPERCASE",
        "ROMAN HINDI ONLY",
        "ANIME DUB STYLE",
        "USE TUM / TUMHE / TUMHARE",
        "NEVER TU / TUJHE / TERE",
        "PRESERVE IDs & ORDER",
        "SEPARATE BUBBLES",
        "NO UNTRANSLATED ENGLISH",
    )

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionHeader(
                    title = "Hinglish JSON Validator",
                    subtitle = "Runs the exact same rules as json_validator.py on device",
                    icon = Icons.Outlined.Rule,
                )
            }

            // Rule Chips Card
            item {
                StudioCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Enforced Dubbing Rules",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rules.forEach { rule ->
                                val isDanger = rule.startsWith("NEVER")
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isDanger) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                ) {
                                    Text(
                                        text = rule,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isDanger) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Sample loader buttons
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onLoadValid,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("load_valid_sample_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.action_load_valid), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onLoadBroken,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("load_broken_sample_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.action_load_broken), maxLines = 1)
                    }
                }
            }

            // JSON Input editor
            item {
                OutlinedTextField(
                    value = uiState.validatorInput,
                    onValueChange = onInputChange,
                    label = { Text("Paste translated.json") },
                    textStyle = TextStyle(
                        fontFamily = MonoFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    ),
                    minLines = 8,
                    maxLines = 14,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("validator_json_input"),
                )
            }

            // Run Check Button
            item {
                Button(
                    onClick = onRunValidator,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("run_validator_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_validate))
                }
            }

            // Results Summary
            if (report != null) {
                item {
                    val pass = report.isValid
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("validation_summary_card"),
                        shape = MaterialTheme.shapes.medium,
                        color = if (pass) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (pass) {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (pass) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.ErrorOutline
                                },
                                contentDescription = null,
                                tint = if (pass) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(28.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (pass) {
                                        "PASSED — Ready for Telegram delivery"
                                    } else {
                                        "FAILED — ${report.errorCount} rule issue(s) found"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (pass) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                )
                                Text(
                                    text = "Pages: ${report.pageCount} • Bubbles: ${report.bubbleCount} • Warnings: ${report.warningCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (pass) {
                                        MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                    },
                                )
                            }
                        }
                    }
                }

                items(report.findings) { finding ->
                    val isErr = finding.severity == FindingSeverity.ERROR
                    StudioCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (isErr) {
                                    Icons.Rounded.ErrorOutline
                                } else {
                                    Icons.Rounded.WarningAmber
                                },
                                contentDescription = null,
                                tint = if (isErr) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusBadge(
                                        label = finding.code,
                                        dotColor = if (isErr) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.secondary
                                        },
                                        containerColor = if (isErr) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        },
                                        contentColor = if (isErr) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                    )
                                    if (!finding.itemId.isNullOrBlank()) {
                                        Text(
                                            text = finding.itemId,
                                            fontFamily = MonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    text = finding.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(10.dp)) }
        }
    }
}
