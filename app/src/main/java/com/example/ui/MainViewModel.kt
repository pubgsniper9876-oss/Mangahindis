package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BotProjectRepository
import com.example.data.GitHubUploadResult
import com.example.data.GitHubUploader
import com.example.data.HinglishJsonValidator
import com.example.data.PreferencesRepository
import com.example.model.AppTab
import com.example.model.BotConfigDraft
import com.example.model.BotFile
import com.example.model.BotUiState
import com.example.model.FileCategory
import com.example.model.GitHubUploadState
import com.example.model.SecretSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = BotProjectRepository(application)
    private val prefs = PreferencesRepository(application)

    private val _uiState = MutableStateFlow(
        BotUiState(
            isDarkTheme = prefs.isDarkTheme(),
            configDraft = prefs.loadConfigDraft(),
            completedStepIds = prefs.getCompletedSteps(),
            setupSteps = repo.getAndroidSetupSteps(),
            validatorInput = BotProjectRepository.SAMPLE_VALID_JSON,
            validationReport = HinglishJsonValidator.validate(BotProjectRepository.SAMPLE_VALID_JSON),
        )
    )
    val uiState: StateFlow<BotUiState> = _uiState.asStateFlow()

    val requiredSecrets: List<SecretSpec> = repo.getRequiredSecrets()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val loadedFiles = repo.loadAllFiles()
            _uiState.update { it.copy(files = loadedFiles) }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab, selectedFile = null) }
    }

    fun toggleTheme() {
        val next = !_uiState.value.isDarkTheme
        prefs.setDarkTheme(next)
        _uiState.update { it.copy(isDarkTheme = next) }
    }

    fun selectCategory(category: FileCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun openFile(file: BotFile) {
        _uiState.update { it.copy(selectedFile = file) }
    }

    fun closeFile() {
        _uiState.update { it.copy(selectedFile = null) }
    }

    fun updateConfigDraft(transform: (BotConfigDraft) -> BotConfigDraft) {
        val updated = transform(_uiState.value.configDraft)
        prefs.saveConfigDraft(updated)
        _uiState.update { it.copy(configDraft = updated) }
    }

    fun updateValidatorInput(input: String) {
        _uiState.update { it.copy(validatorInput = input) }
    }

    fun runValidator() {
        val current = _uiState.value.validatorInput
        val report = HinglishJsonValidator.validate(current)
        _uiState.update { it.copy(validationReport = report) }
    }

    fun loadValidSample() {
        val sample = BotProjectRepository.SAMPLE_VALID_JSON
        _uiState.update {
            it.copy(
                validatorInput = sample,
                validationReport = HinglishJsonValidator.validate(sample),
            )
        }
    }

    fun loadBrokenSample() {
        val sample = BotProjectRepository.SAMPLE_BROKEN_JSON
        _uiState.update {
            it.copy(
                validatorInput = sample,
                validationReport = HinglishJsonValidator.validate(sample),
            )
        }
    }

    fun toggleSetupStep(stepId: String) {
        val current = _uiState.value.completedStepIds.toMutableSet()
        if (!current.add(stepId)) {
            current.remove(stepId)
        }
        prefs.saveCompletedSteps(current)
        _uiState.update { it.copy(completedStepIds = current) }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun updateGitHubRepoName(name: String) {
        _uiState.update {
            it.copy(githubUpload = it.githubUpload.copy(repoName = name, errorMessage = null))
        }
    }

    fun uploadAllFilesToGitHub(token: String) {
        val currentFiles = _uiState.value.files
        val repoName = _uiState.value.githubUpload.repoName
        _uiState.update {
            it.copy(
                githubUpload = it.githubUpload.copy(
                    isUploading = true,
                    progressCurrent = 0,
                    progressTotal = currentFiles.size,
                    currentFileLabel = "Shuru ho raha hai...",
                    errorMessage = null,
                    uploadedRepoUrl = null,
                )
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                GitHubUploader.uploadAllFiles(
                    rawToken = token,
                    rawRepoInput = repoName,
                    files = currentFiles,
                ) { cur, total, label ->
                    _uiState.update {
                        it.copy(
                            githubUpload = it.githubUpload.copy(
                                progressCurrent = cur,
                                progressTotal = total,
                                currentFileLabel = label,
                            )
                        )
                    }
                }
            }
            when (result) {
                is GitHubUploadResult.Success -> {
                    val doneSteps = _uiState.value.completedStepIds + "upload_github"
                    prefs.saveCompletedSteps(doneSteps)
                    _uiState.update {
                        it.copy(
                            completedStepIds = doneSteps,
                            githubUpload = GitHubUploadState(
                                repoName = result.repo,
                                isUploading = false,
                                progressCurrent = result.uploadedCount,
                                progressTotal = result.uploadedCount,
                                currentFileLabel = "Saari ${result.uploadedCount} files upload ho gayi!",
                                uploadedRepoUrl = result.repoUrl,
                                secretsUrl = result.secretsUrl,
                                actionsUrl = result.actionsUrl,
                                permissionsUrl = result.permissionsUrl,
                            ),
                            statusBanner = "Done! ${result.uploadedCount} files uploaded to ${result.owner}/${result.repo}",
                        )
                    }
                }
                is GitHubUploadResult.Error -> {
                    _uiState.update {
                        it.copy(
                            githubUpload = it.githubUpload.copy(
                                isUploading = false,
                                errorMessage = result.message,
                                currentFileLabel = "",
                            )
                        )
                    }
                }
            }
        }
    }

    fun buildCustomEnvText(): String = repo.generateCustomEnvExample(_uiState.value.configDraft)

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        _uiState.update { it.copy(statusBanner = "Copied $label to clipboard") }
    }

    fun exportProjectZip(context: Context) {
        val currentFiles = _uiState.value.files
        if (currentFiles.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Files are still loading — try again in a second.") }
            return
        }
        _uiState.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    repo.exportProjectZip(currentFiles, _uiState.value.configDraft)
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "mangadub-telegram-bot.zip")
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Complete Telegram Manga/Manhwa Hinglish Translation Bot project " +
                            "(14 files, Python + official google-genai SDK + GitHub Actions).",
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Export Bot Project ZIP"))
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusBanner = "Ready! Upload mangadub-telegram-bot.zip contents to your private GitHub repo.",
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        statusBanner = "Export failed: ${e.message}",
                    )
                }
            }
        }
    }

    fun shareSingleFile(context: Context, file: BotFile) {
        viewModelScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    repo.exportSingleFile(file, _uiState.value.configDraft)
                }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, file.displayPath)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share ${file.displayPath}"))
            } catch (e: Exception) {
                _uiState.update { it.copy(statusBanner = "Share failed: ${e.message}") }
            }
        }
    }
}
