package tribixbite.cleverkeys.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tribixbite.cleverkeys.R
import tribixbite.cleverkeys.SettingsActivity
import tribixbite.cleverkeys.ui.settings.sections.AccessibilitySection
import tribixbite.cleverkeys.ui.settings.sections.SupportSection
import tribixbite.cleverkeys.ui.settings.sections.RightSwipeSection
import tribixbite.cleverkeys.ui.settings.sections.ActivitiesSection
import tribixbite.cleverkeys.ui.settings.sections.AdvancedSection
import tribixbite.cleverkeys.ui.settings.sections.VoiceInputSection
import tribixbite.cleverkeys.ui.settings.sections.AppearanceSection
import tribixbite.cleverkeys.ui.settings.sections.AutoCorrectionSection
import tribixbite.cleverkeys.ui.settings.sections.BackupRestoreSection
import tribixbite.cleverkeys.ui.settings.sections.ClipboardSection
import tribixbite.cleverkeys.ui.settings.sections.GestureTuningSection
import tribixbite.cleverkeys.ui.settings.sections.GifPanelSection
import tribixbite.cleverkeys.ui.settings.sections.HelpSection
import tribixbite.cleverkeys.ui.settings.sections.InputBehaviorSection
import tribixbite.cleverkeys.ui.settings.sections.MultiLanguageSection
import tribixbite.cleverkeys.ui.settings.sections.SwipeTypingSection
import tribixbite.cleverkeys.ui.settings.sections.PrivacySection
import tribixbite.cleverkeys.ui.settings.sections.SwipeTrailSection
import tribixbite.cleverkeys.ui.settings.sections.TestKeyboardSection
import tribixbite.cleverkeys.ui.settings.sections.VersionActionsSection

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun SettingsActivity.SettingsScreen() {
        val scrollState = rememberScrollState()
        // A search result's landing row must not sit under the keyboard the search field opened.
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        // Store references for scroll-to-setting functionality.
        // composeScope has MonotonicFrameClock needed for animateScrollTo.
        //
        // Published from SideEffect, not from the composition body (ARC-048): a body write
        // also runs for compositions that are later ABANDONED, and the scope from an
        // abandoned composition is cancelled — so the Activity kept a dead CoroutineScope
        // and every later scrollToSetting() silently no-opped. SideEffect runs only after a
        // composition is successfully applied, and still before this frame's layout pass, so
        // the onGloballyPositioned readers in SettingsControls see the same values as before.
        val scope = rememberCoroutineScope()
        SideEffect {
            mainScrollState = scrollState
            composeScope = scope
        }

        // Collected Data Viewer Dialog
        if (showCollectedDataViewer) {
            CollectedDataViewerDialog(
                dataList = collectedDataList,
                stats = collectedDataStats,
                onDismiss = { showCollectedDataViewer = false }
            )
        }

        // Performance Stats Viewer Dialog
        if (showPerfStatsViewer) {
            PerfStatsViewerDialog(
                summary = perfStatsSummary,
                onDismiss = { showPerfStatsViewer = false }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
                // The viewport's top in root space: positions recorded for search scrolling are
                // made relative to it (contentYOf), or every scroll overshoots by this offset.
                .onGloballyPositioned { scrollViewportTop = it.positionInRoot().y }
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // RightSwipe: one page holding only the spec's settings, each in its own box.
            Text(
                text = "RightSwipe",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            RightSwipeSection()
        }
    }
