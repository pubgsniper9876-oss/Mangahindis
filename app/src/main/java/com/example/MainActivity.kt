package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.ui.MainViewModel
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.SetupGuideScreen
import com.example.ui.screens.StudioHomeScreen
import com.example.ui.screens.ValidatorScreen
import com.example.ui.theme.MangaDubTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            MangaDubTheme(darkTheme = uiState.isDarkTheme) {
                MangaDubAppShell(viewModel = viewModel)
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val navDestinations = listOf(
    NavDestination(
        tab = AppTab.STUDIO,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
        testTag = "nav_tab_studio",
    ),
    NavDestination(
        tab = AppTab.FILES,
        labelRes = R.string.nav_files,
        selectedIcon = Icons.Rounded.Code,
        unselectedIcon = Icons.Outlined.Code,
        testTag = "nav_tab_files",
    ),
    NavDestination(
        tab = AppTab.VALIDATOR,
        labelRes = R.string.nav_rules,
        selectedIcon = Icons.Rounded.FactCheck,
        unselectedIcon = Icons.Outlined.FactCheck,
        testTag = "nav_tab_validator",
    ),
    NavDestination(
        tab = AppTab.GUIDE,
        labelRes = R.string.nav_guide,
        selectedIcon = Icons.Rounded.PhoneAndroid,
        unselectedIcon = Icons.Outlined.PhoneAndroid,
        testTag = "nav_tab_guide",
    ),
)

@Composable
fun MangaDubAppShell(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusBanner) {
        val message = uiState.statusBanner
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearStatusBanner()
        }
    }

    // Back from secondary tabs returns cleanly to Studio Home
    if (uiState.currentTab != AppTab.STUDIO && uiState.selectedFile == null) {
        BackHandler { viewModel.selectTab(AppTab.STUDIO) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = uiState.currentTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = uiState.currentTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                modifier = Modifier.testTag(dest.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                            )
                        }
                    }
                }

                Crossfade(
                    targetState = uiState.currentTab,
                    label = "tab_crossfade",
                    modifier = Modifier.weight(1f),
                ) { tab ->
                    when (tab) {
                        AppTab.STUDIO -> StudioHomeScreen(
                            uiState = uiState,
                            onExportZip = { viewModel.exportProjectZip(context) },
                            onRepoNameChange = viewModel::updateGitHubRepoName,
                            onUploadToGitHub = viewModel::uploadAllFilesToGitHub,
                            onNavigate = viewModel::selectTab,
                            onToggleTheme = viewModel::toggleTheme,
                        )

                        AppTab.FILES -> FilesScreen(
                            uiState = uiState,
                            onSelectCategory = viewModel::selectCategory,
                            onSearchChange = viewModel::updateSearchQuery,
                            onOpenFile = viewModel::openFile,
                            onCloseFile = viewModel::closeFile,
                            onCopyFile = { file ->
                                viewModel.copyToClipboard(context, file.displayPath, file.content)
                            },
                            onShareFile = { file -> viewModel.shareSingleFile(context, file) },
                        )

                        AppTab.VALIDATOR -> ValidatorScreen(
                            uiState = uiState,
                            onInputChange = viewModel::updateValidatorInput,
                            onRunValidator = viewModel::runValidator,
                            onLoadValid = viewModel::loadValidSample,
                            onLoadBroken = viewModel::loadBrokenSample,
                        )

                        AppTab.GUIDE -> SetupGuideScreen(
                            uiState = uiState,
                            requiredSecrets = viewModel.requiredSecrets,
                            onToggleStep = viewModel::toggleSetupStep,
                            onCopyText = { label, value ->
                                viewModel.copyToClipboard(context, label, value)
                            },
                        )
                    }
                }
            }
        }
    }
}
