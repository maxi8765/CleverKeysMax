package tribixbite.cleverkeys.ui.settings.sections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tribixbite.cleverkeys.Config
import tribixbite.cleverkeys.Defaults
import tribixbite.cleverkeys.prefs.LayoutsPreference
import tribixbite.cleverkeys.SettingsActivity
import tribixbite.cleverkeys.SettingsRanges
import tribixbite.cleverkeys.ui.settings.SettingsSlider
import tribixbite.cleverkeys.ui.settings.SettingsSwitch
import tribixbite.cleverkeys.ui.settings.openDictionaryManager
import tribixbite.cleverkeys.ui.settings.saveSetting
import tribixbite.cleverkeys.ui.settings.updateConfigFromSettings
import kotlin.math.roundToInt

/**
 * CleverKeysMax: the whole Settings screen. Only the core choices are offered; every other
 * CleverKeys setting keeps its default.
 */
@Composable
internal fun SettingsActivity.SimpleSettingsSection() {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {

        Text("Layout", style = MaterialTheme.typography.titleMedium)
        var layoutChoice by remember { mutableStateOf(readLayoutChoice()) }
        for (choice in LayoutChoice.entries) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    layoutChoice = choice
                    saveLayoutChoice(choice)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = layoutChoice == choice, onClick = {
                    layoutChoice = choice
                    saveLayoutChoice(choice)
                })
                Text(choice.label)
            }
        }

        SettingsSlider(
            title = "Offset amount",
            description = "How far every second key sits lower on Offset QWERTY, in % of a key's height. 0 is flat.",
            value = offsetQwertyPercent.toFloat(),
            valueRange = SettingsRanges.OFFSET_QWERTY_PERCENT.first.toFloat()..SettingsRanges.OFFSET_QWERTY_PERCENT.last.toFloat(),
            increment = 5f,
            onValueChange = {
                offsetQwertyPercent = it.roundToInt()
                saveSetting("offset_qwerty_percent", offsetQwertyPercent)
            },
            displayValue = "$offsetQwertyPercent%"
        )

        SettingsSlider(
            title = "Keyboard height (portrait)",
            description = "Percent of the screen height.",
            value = keyboardHeight.toFloat(),
            valueRange = SettingsRanges.KEYBOARD_HEIGHT.first.toFloat()..SettingsRanges.KEYBOARD_HEIGHT.last.toFloat(),
            increment = 1f,
            onValueChange = {
                keyboardHeight = it.roundToInt()
                saveSetting("keyboard_height", keyboardHeight)
            },
            displayValue = "$keyboardHeight%"
        )

        SettingsSlider(
            title = "Keyboard height (landscape)",
            description = "Percent of the screen height.",
            value = keyboardHeightLandscape.toFloat(),
            valueRange = SettingsRanges.KEYBOARD_HEIGHT.first.toFloat()..SettingsRanges.KEYBOARD_HEIGHT.last.toFloat(),
            increment = 1f,
            onValueChange = {
                keyboardHeightLandscape = it.roundToInt()
                saveSetting("keyboard_height_landscape", keyboardHeightLandscape)
            },
            displayValue = "$keyboardHeightLandscape%"
        )

        Text("Autocorrect", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))

        SettingsSwitch(
            title = "From swipe memory",
            description = "Correct words as you type, and type the word you chose last time when the same swipe comes after the same word.",
            checked = autoCorrectEnabled,
            onCheckedChange = {
                autoCorrectEnabled = it
                saveSetting("autocorrect_enabled", it)
            }
        )

        var sentenceFix by remember {
            mutableStateOf(Config.safeGetBoolean(prefs, "sentence_fix_enabled", Defaults.SENTENCE_FIX_ENABLED))
        }
        SettingsSwitch(
            title = "From grammar, language model and style",
            description = "Offer a fix chip when earlier words in the sentence read better another way. Uses the built-in word-pair model now; the larger on-phone model and your writing style will be added to it.",
            checked = sentenceFix,
            onCheckedChange = {
                sentenceFix = it
                saveSetting("sentence_fix_enabled", it)
            }
        )

        SettingsSwitch(
            title = "Suggestions",
            description = "Show word suggestions above the keys.",
            checked = wordPredictionEnabled,
            onCheckedChange = {
                wordPredictionEnabled = it
                saveSetting("word_prediction_enabled", it)
            }
        )

        Button(onClick = { openDictionaryManager() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text("My words")
        }
    }
}

/** The layouts the simple screen offers. */
internal enum class LayoutChoice(val label: String, val names: List<String>) {
    QWERTY("QWERTY", listOf("latn_qwerty_us")),
    OFFSET("Offset QWERTY", listOf("latn_qwerty_offset")),
    BOTH("Both (swipe up on space to switch)", listOf("latn_qwerty_us", "latn_qwerty_offset")),
}

/** The stored layout list as one of [LayoutChoice]; anything else reads as plain QWERTY. */
private fun SettingsActivity.readLayoutChoice(): LayoutChoice {
    val stored = prefs.all[LayoutsPreference.KEY]?.toString().orEmpty()
    val qwerty = stored.contains("\"latn_qwerty_us\"")
    val offset = stored.contains("\"latn_qwerty_offset\"")
    return when {
        qwerty && offset -> LayoutChoice.BOTH
        offset -> LayoutChoice.OFFSET
        else -> LayoutChoice.QWERTY
    }
}

/** Replace the layout list with [choice]'s layouts and refresh the keyboard's config. */
private fun SettingsActivity.saveLayoutChoice(choice: LayoutChoice) {
    val editor = prefs.edit()
    LayoutsPreference.saveToPreferences(editor, choice.names.map { LayoutsPreference.NamedLayout(it) })
    editor.apply()
    updateConfigFromSettings()
}
