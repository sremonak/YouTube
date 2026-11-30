@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.vidora.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.vidora.app.data.AppSettings
import com.vidora.app.data.ThemeMode
import com.vidora.app.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real controls, not a screenshot-only mock. No permissions, servers or external assets. */
class LiquidGlassGateTest {
    @get:Rule val compose = createComposeRule()
    private fun snapshot(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        for (cmd in listOf("mkdir -p /sdcard/Download/vidora-ui-snapshots", "screencap -p /sdcard/Download/vidora-ui-snapshots/$name.png")) {
            instrumentation.uiAutomation.executeShellCommand(cmd).use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
        }
    }

    @Test fun glassControlsPreserveInputSelectionDisabledSemanticsAndPopupActions() {
        var text by mutableStateOf("")
        var selected by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var menu by mutableStateOf(false)
        var dialog by mutableStateOf(false)
        var sheet by mutableStateOf(false)
        var clicks = 0
        compose.setContent {
            VidoraTheme(AppSettings(glassUi = true, dynamicColor = false, themeMode = ThemeMode.LIGHT)) {
                val focus = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                Column(Modifier.fillMaxSize().liquidBackdrop().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidOutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Liquid Glass", style = MaterialTheme.typography.headlineSmall)
                            Text("Readable controls · real actions")
                            LiquidOutlinedTextField(text, { text = it }, label = { Text("Find media") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); focus.clearFocus() }))
                            LiquidFilterChip(selected, { selected = !selected }, { Text("Audio") }, modifier = Modifier.testTag("glass-chip"))
                            LiquidButton({ clicks++ }, enabled = enabled, modifier = Modifier.testTag("glass-primary")) { Text("Play") }
                            LiquidIconButton({ menu = true }, modifier = Modifier.testTag("glass-icon")) { Text("⋯") }
                            LiquidDropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text("Show details") }, onClick = { menu = false; dialog = true })
                            }
                            LiquidTextButton({ sheet = true }) { Text("Open options") }
                            LiquidSwitch(selected, { selected = it }, modifier = Modifier.testTag("glass-switch"))
                        }
                    }
                }
                if (dialog) GlassAlertDialog(onDismissRequest = { dialog = false }, title = { Text("Media details") }, text = { Text("No upload or playback change") }, confirmButton = { LiquidTextButton({ dialog = false }) { Text("Done") } })
                if (sheet) GlassBottomSheet(onDismissRequest = { sheet = false }) {
                    Text("Playback options", Modifier.padding(24.dp))
                    LiquidTextButton({ sheet = false }) { Text("Close options") }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
        compose.onNodeWithText("Find media").performTextInput("piano")
        assertEquals("piano", text)
        compose.onNodeWithText("Find media").performImeAction()
        compose.waitForIdle()
        compose.onNodeWithTag("glass-chip").performClick().assertIsSelected()
        compose.onNodeWithTag("glass-primary").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, clicks)
        compose.runOnIdle { enabled = false }
        compose.onNodeWithTag("glass-primary").assertIsNotEnabled()
        compose.onNodeWithTag("compact-glass-icon-disc", useUnmergedTree = true)
            .assertWidthIsEqualTo(36.dp).assertHeightIsEqualTo(36.dp)
        compose.onNodeWithTag("glass-icon").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Show details").performClick()
        compose.onNodeWithText("Media details").assertIsDisplayed()
        snapshot("liquid-dialog")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Open options").performScrollTo().performClick()
        try {
            compose.waitUntil(5000) { compose.onAllNodesWithText("Playback options").fetchSemanticsNodes().isNotEmpty() && compose.onNodeWithText("Playback options").isDisplayed() }
        } finally { snapshot("liquid-sheet") }
        compose.onNodeWithText("Playback options").assertIsDisplayed()
        compose.onNodeWithText("Close options").performClick()
    }

    @Test fun darkLightLargeTypeAndLightweightFallbackKeepTheGlassStyleReadable() {
        data class Case(val name: String, val theme: ThemeMode, val scale: Float, val blur: Boolean)
        val cases = listOf(Case("liquid-light", ThemeMode.LIGHT, 1f, true), Case("liquid-dark", ThemeMode.DARK, 1f, true),
            Case("liquid-large-type", ThemeMode.DARK, 1.8f, false), Case("liquid-lightweight", ThemeMode.LIGHT, 1f, false))
        var current by mutableStateOf(cases.first())
        compose.setContent {
            val case = current
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(360.dp, 720.dp))) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(case.scale)) {
                    VidoraTheme(AppSettings(glassUi = true, dynamicColor = false, themeMode = case.theme)) {
                        CompositionLocalProvider(LocalGlass provides GlassPrefs(true, null, case.blur)) {
                            Column(Modifier.fillMaxSize().liquidBackdrop().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Your collection", style = MaterialTheme.typography.headlineSmall)
                                LiquidOutlinedTextField("", {}, placeholder = { Text("Search") }, singleLine = true)
                                LiquidOutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp)) {
                                    Text("A calmer way to listen", style = MaterialTheme.typography.titleLarge)
                                    Text("বাংলা · Music and video", style = MaterialTheme.typography.bodyMedium)
                                    LiquidButton({}, modifier = Modifier.testTag("gallery-play")) { Text("Play recording") }
                                } }
                                LiquidFilterChip(true, {}, { Text("Audio") })
                                LiquidListItem(headlineContent = { Text("Downloads") }, supportingContent = { Text("On this device") })
                                Text(if (LocalGlass.current.enabled) "Glass enabled" else "Glass disabled", Modifier.testTag("glass-policy"))
                            }
                        }
                    }
                }
            }
        }
        for (case in cases) {
            compose.runOnIdle { current = case }
            compose.onNodeWithTag("gallery-play").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            snapshot(case.name)
            compose.onNodeWithTag("glass-policy").performScrollTo().assertTextEquals("Glass enabled")
        }
    }
}
