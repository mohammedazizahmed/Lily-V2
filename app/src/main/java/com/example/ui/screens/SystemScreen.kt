package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.brain.AbCompareResult
import com.example.brain.RecommendedModelCatalogItem
import com.example.capability.voice.VoiceUiState
import com.example.core.data.db.AuditLogEntity
import com.example.core.data.db.DiagnosticEventEntity
import com.example.core.data.db.ModelSlotConfigEntity
import com.example.core.data.db.RegisteredModelEntity
import com.example.core.data.db.SkillConfigEntity
import com.example.core.model.LilyPreferences
import com.example.core.model.ModelProfilePreset
import com.example.core.model.SamplingSettings
import com.example.core.model.VoiceCallMode
import com.example.core.rl.RlPolicySnapshot
import com.example.ui.DeviceResourceSnapshot
import com.example.ui.ModelDownloadUiState

@Composable
fun SystemScreen(
    prefs: LilyPreferences,
    models: List<RegisteredModelEntity>,
    modelSlots: List<ModelSlotConfigEntity>,
    recommendedModels: List<RecommendedModelCatalogItem>,
    downloadState: ModelDownloadUiState,
    resources: DeviceResourceSnapshot,
    voiceState: VoiceUiState,
    wakeWordRunning: Boolean,
    wakeWordStatusNote: String,
    skills: List<SkillConfigEntity>,
    accessibilityConnected: Boolean,
    diagnostics: List<DiagnosticEventEntity>,
    auditLogs: List<AuditLogEntity>,
    exportedAuditJson: String?,
    exportedProfileJson: String?,
    abCompareResult: AbCompareResult?,
    isComparing: Boolean,
    autoLoadOnDeviceImport: Boolean,
    statusBanner: String?,
    onDismissStatusBanner: () -> Unit,
    onImportModelClick: () -> Unit,
    onToggleAutoLoadOnDeviceImport: (Boolean) -> Unit,
    onDownloadRecommended: (RecommendedModelCatalogItem) -> Unit,
    onCancelDownload: () -> Unit,
    onLoadModel: (String, Boolean) -> Unit,
    onUnloadModel: (String) -> Unit,
    onActivatePrimary: (String) -> Unit,
    onUpdateModelPrompt: (String, String) -> Unit,
    onRemoveModel: (RegisteredModelEntity) -> Unit,
    onUpdateSampling: (SamplingSettings) -> Unit,
    onUpdateGovernorConfig: (Boolean, Int) -> Unit,
    onAssignModelSlot: (ModelSlotConfigEntity) -> Unit,
    onApplySmartCombo: (String) -> Unit,
    onSetModelRoutingAndProfile: (Boolean, Boolean, ModelProfilePreset) -> Unit,
    onRunBenchmark: (String) -> Unit,
    onRunAbCompare: (String, String, String) -> Unit,
    onClearAbCompare: () -> Unit,
    onExportProfileBundle: () -> Unit,
    onDismissProfileExport: () -> Unit,
    onUpdateVoiceSettings: (Boolean, Boolean, Float, Float, Boolean, Boolean, String) -> Unit,
    onUpdateAdvancedVoiceOptions: (Boolean, Boolean, Boolean, Int, VoiceCallMode, String) -> Unit,
    onToggleWakeWord: (Boolean, String, Float) -> Unit,
    onToggleProactive: (Boolean, Int, Int) -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSetSecurityFlags: (Boolean, Boolean, Boolean) -> Unit,
    onExportAuditLogs: () -> Unit,
    onDismissAuditExport: () -> Unit,
    onPanicWipe: () -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onClearDiagnostics: () -> Unit,
    rlPolicy: RlPolicySnapshot = RlPolicySnapshot(),
    onUpdateOnlineAndRlConfig: (Boolean, Boolean) -> Unit = { _, _ -> },
    onResetRlPolicy: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Brains", "Voice & Wake", "Security", "Skills", "Diagnostics")

    Column(modifier = modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 16.dp
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) }
                )
            }
        }

        if (statusBanner != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                onClick = onDismissStatusBanner,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "$statusBanner (tap to dismiss)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        when (selectedTab) {
            0 -> BrainsTabContent(
                models = models,
                modelSlots = modelSlots,
                recommendedModels = recommendedModels,
                downloadState = downloadState,
                resources = resources,
                prefs = prefs,
                autoLoadOnDeviceImport = autoLoadOnDeviceImport,
                abCompareResult = abCompareResult,
                isComparing = isComparing,
                exportedProfileJson = exportedProfileJson,
                onImportModelClick = onImportModelClick,
                onToggleAutoLoadOnDeviceImport = onToggleAutoLoadOnDeviceImport,
                onDownloadRecommended = onDownloadRecommended,
                onCancelDownload = onCancelDownload,
                onLoadModel = onLoadModel,
                onUnloadModel = onUnloadModel,
                onActivatePrimary = onActivatePrimary,
                onUpdateModelPrompt = onUpdateModelPrompt,
                onRemoveModel = onRemoveModel,
                onUpdateSampling = onUpdateSampling,
                onUpdateGovernorConfig = onUpdateGovernorConfig,
                onAssignModelSlot = onAssignModelSlot,
                onApplySmartCombo = onApplySmartCombo,
                onSetModelRoutingAndProfile = onSetModelRoutingAndProfile,
                onRunBenchmark = onRunBenchmark,
                onRunAbCompare = onRunAbCompare,
                onClearAbCompare = onClearAbCompare,
                onExportProfileBundle = onExportProfileBundle,
                onDismissProfileExport = onDismissProfileExport,
                rlPolicy = rlPolicy,
                onUpdateOnlineAndRlConfig = onUpdateOnlineAndRlConfig,
                onResetRlPolicy = onResetRlPolicy
            )

            1 -> VoiceAndWakeTabContent(
                prefs = prefs,
                voiceState = voiceState,
                wakeWordRunning = wakeWordRunning,
                wakeWordStatusNote = wakeWordStatusNote,
                onUpdateVoiceSettings = onUpdateVoiceSettings,
                onUpdateAdvancedVoiceOptions = onUpdateAdvancedVoiceOptions,
                onToggleWakeWord = onToggleWakeWord,
                onToggleProactive = onToggleProactive,
                onToggleDarkTheme = onToggleDarkTheme
            )

            2 -> SecurityTabContent(
                prefs = prefs,
                auditLogs = auditLogs,
                exportedAuditJson = exportedAuditJson,
                onSetSecurityFlags = onSetSecurityFlags,
                onExportAuditLogs = onExportAuditLogs,
                onDismissAuditExport = onDismissAuditExport,
                onPanicWipe = onPanicWipe
            )

            3 -> SkillsTabContent(
                skills = skills,
                accessibilityConnected = accessibilityConnected,
                onToggleSkill = onToggleSkill,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings
            )

            else -> DiagnosticsTabContent(
                events = diagnostics,
                resources = resources,
                onRefresh = onRefreshDiagnostics,
                onClear = onClearDiagnostics
            )
        }
    }
}
