package com.example.model

import androidx.compose.runtime.Immutable

enum class AppTab {
    STUDIO,
    FILES,
    VALIDATOR,
    GUIDE,
}

enum class FileCategory(val label: String) {
    ALL("All"),
    CORE("Core Python"),
    CONFIG("Config & CI"),
    TESTS("Tests"),
    DOCS("Docs"),
}

@Immutable
data class BotFile(
    val displayPath: String,
    val assetPath: String,
    val summary: String,
    val category: FileCategory,
    val content: String,
    val lineCount: Int,
    val sizeBytes: Int,
)

@Immutable
data class BotConfigDraft(
    val ocrModel: String = "gemini-2.5-flash",
    val translateModel: String = "gemini-2.5-flash",
    val fallbackModel: String = "gemini-2.5-flash-lite",
    val ocrBatchSize: Int = 3,
    val translateBatchItems: Int = 45,
    val maxImageWidth: Int = 1600,
    val tileMaxHeight: Int = 2600,
    val runTimeBudgetSeconds: Int = 240,
    val sendOcrJsonToo: Boolean = false,
)

enum class FindingSeverity {
    ERROR,
    WARNING,
}

@Immutable
data class ValidationFinding(
    val severity: FindingSeverity,
    val code: String,
    val message: String,
    val itemId: String? = null,
)

@Immutable
data class ValidationReport(
    val isValid: Boolean,
    val pageCount: Int,
    val bubbleCount: Int,
    val findings: List<ValidationFinding>,
) {
    val errorCount: Int get() = findings.count { it.severity == FindingSeverity.ERROR }
    val warningCount: Int get() = findings.count { it.severity == FindingSeverity.WARNING }
}

@Immutable
data class SetupStep(
    val id: String,
    val stepNumber: Int,
    val title: String,
    val subtitle: String,
    val instructions: List<String>,
    val tip: String? = null,
    val actionCopyLabel: String? = null,
    val actionCopyValue: String? = null,
    val externalUrl: String? = null,
)

@Immutable
data class SecretSpec(
    val name: String,
    val required: Boolean,
    val description: String,
    val example: String,
)

@Immutable
data class GitHubUploadState(
    val repoName: String = "mangadub-bot",
    val isUploading: Boolean = false,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val currentFileLabel: String = "",
    val errorMessage: String? = null,
    val uploadedRepoUrl: String? = null,
    val secretsUrl: String? = null,
    val actionsUrl: String? = null,
    val permissionsUrl: String? = null,
)

@Immutable
data class BotUiState(
    val currentTab: AppTab = AppTab.STUDIO,
    val isDarkTheme: Boolean = true,
    val files: List<BotFile> = emptyList(),
    val selectedCategory: FileCategory = FileCategory.ALL,
    val selectedFile: BotFile? = null,
    val searchQuery: String = "",
    val configDraft: BotConfigDraft = BotConfigDraft(),
    val validatorInput: String = "",
    val validationReport: ValidationReport? = null,
    val completedStepIds: Set<String> = emptySet(),
    val setupSteps: List<SetupStep> = emptyList(),
    val githubUpload: GitHubUploadState = GitHubUploadState(),
    val isExporting: Boolean = false,
    val statusBanner: String? = null,
)
