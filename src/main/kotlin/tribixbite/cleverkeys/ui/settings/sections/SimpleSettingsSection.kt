package tribixbite.cleverkeys.ui.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tribixbite.cleverkeys.Config
import tribixbite.cleverkeys.SuggestionHandler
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
    // Solid black with white text: every label and radio button is readable whatever the
    // phone's theme says (plain Text otherwise drew black on black).
    androidx.compose.material3.Surface(
        color = androidx.compose.ui.graphics.Color.Black,
        contentColor = androidx.compose.ui.graphics.Color.White,
    ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {

        Text("Colours", style = MaterialTheme.typography.titleMedium)
        var colours by remember {
            mutableStateOf(Config.safeGetString(prefs, "theme", Defaults.THEME))
        }
        var coloursOpen by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            androidx.compose.material3.OutlinedButton(
                onClick = { coloursOpen = true },
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    contentColor = androidx.compose.ui.graphics.Color.White,
                ),
            ) {
                Text(
                    (COLOUR_CHOICES.firstOrNull { it.second == colours }?.first ?: "Default") + "  \u25BE",
                    modifier = Modifier.weight(1f),
                )
            }
            androidx.compose.material3.DropdownMenu(
                expanded = coloursOpen,
                onDismissRequest = { coloursOpen = false },
                modifier = Modifier.background(androidx.compose.ui.graphics.Color(0xFF1E1E1E)),
            ) {
                for ((label, value) in COLOUR_CHOICES) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label, color = androidx.compose.ui.graphics.Color.White) },
                        onClick = {
                            colours = value
                            saveSetting("theme", value)
                            coloursOpen = false
                        },
                    )
                }
            }
        }

        Text("Key offsets", style = MaterialTheme.typography.titleMedium)

        RsBox {
            SettingsSlider(
                title = "Vertical offset",
                description = "Every second key sits lower, in % of a key's height. Keys get shorter as it grows, so the keyboard stays the same height. 0 is flat.",
                value = offsetQwertyPercent.toFloat(),
                valueRange = SettingsRanges.OFFSET_QWERTY_PERCENT.first.toFloat()..SettingsRanges.OFFSET_QWERTY_PERCENT.last.toFloat(),
                increment = 5f,
                onValueChange = {
                    offsetQwertyPercent = it.roundToInt()
                    saveSetting("offset_qwerty_percent", offsetQwertyPercent)
                },
                displayValue = "$offsetQwertyPercent%"
            )
        }

        RsBox {
            SettingsSlider(
                title = "Horizontal offset",
                description = "Every second letter row moves right, in % of a key's width. Keys get narrower as it grows, so the keyboard stays on screen. 0 is straight.",
                value = horizontalOffsetPercent.toFloat(),
                valueRange = SettingsRanges.HORIZONTAL_OFFSET_PERCENT.first.toFloat()..SettingsRanges.HORIZONTAL_OFFSET_PERCENT.last.toFloat(),
                increment = 5f,
                onValueChange = {
                    horizontalOffsetPercent = it.roundToInt()
                    saveSetting("horizontal_offset_percent", horizontalOffsetPercent)
                },
                displayValue = "$horizontalOffsetPercent%"
            )
        }

        RsBox {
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
        }

        RsBox {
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
        }


        var holdMs by remember {
            mutableIntStateOf(Config.safeGetInt(prefs, "longpress_timeout", Defaults.LONGPRESS_TIMEOUT))
        }
        RsBox {
            SettingsSlider(
                title = "Hold time",
                description = "How long to hold a key for its symbol (for example ? on the full stop key).",
                value = holdMs.toFloat(),
                valueRange = 150f..800f,
                increment = 50f,
                onValueChange = {
                    holdMs = it.roundToInt()
                    saveSetting("longpress_timeout", holdMs)
                },
                displayValue = "$holdMs ms"
            )
        }

        // Nano build only: Gemini Nano's state, checked off the main thread.
        val nano = remember { tribixbite.cleverkeys.sentencefix.ExternalProofreader.load(this@SimpleSettingsSection) }
        val nanoLast = remember {
            getSharedPreferences(SuggestionHandler.LLM_STATUS_PREFS, android.content.Context.MODE_PRIVATE)
                .getString(SuggestionHandler.NANO_STATUS_KEY, null)
        }
        var nanoStatus by remember { mutableStateOf(if (nano != null) "checking..." else null) }
        if (nano != null) {
            androidx.compose.runtime.LaunchedEffect(nano) {
                nanoStatus = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try { nano.availability() } catch (e: Throwable) { "check failed (${e.javaClass.simpleName})" }
                }
            }
        }

        Text("Autocorrect", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        val fixConfidenceNow = Config.safeGetInt(prefs, "sentence_fix_confidence_tenths", Defaults.SENTENCE_FIX_CONFIDENCE_TENTHS)
        val swipeTrustNow = Config.safeGetInt(prefs, "sentence_fix_swipe_weight_percent", Defaults.SENTENCE_FIX_SWIPE_WEIGHT_PERCENT)
        Text(
            "Corrections are always on and tune themselves: undoing a fix makes the keyboard more careful, correcting a word by hand makes it bolder. " +
                "Now: confidence needed ${kotlin.math.exp(fixConfidenceNow / 10.0).roundToInt()}x, trust in swipe shape $swipeTrustNow%.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )

        val llmStatus = remember {
            getSharedPreferences(SuggestionHandler.LLM_STATUS_PREFS, android.content.Context.MODE_PRIVATE)
                .getString(SuggestionHandler.LLM_STATUS_KEY, null)
                ?: "not started yet (it loads on the third swipe of a sentence)"
        }
        Text(
            "RightSwipe build ${tribixbite.cleverkeys.BuildConfig.RS_BUILD}",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Language model: $llmStatus",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )

        nanoStatus?.let {
            Text(
                "Gemini Nano: $it" + (nanoLast?.let { last -> ". Last sentence: $last" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        var llmFix by remember { mutableStateOf(prefs.getBoolean("sentence_fix_enabled", true)) }
        RsBox {
            SettingsSwitch(
                title = "LLM fix",
                description = "Let the on-phone language model fix the last word you swiped or typed. Off: words go in as the swipe decoder and My words choose them.",
                checked = llmFix,
                onCheckedChange = {
                    llmFix = it
                    saveSetting("sentence_fix_enabled", it)
                }
            )
        }

        var learnEverywhere by remember { mutableStateOf(prefs.getBoolean("rs_learn_everywhere", true)) }
        RsBox {
            SettingsSwitch(
                title = "Learn in every app",
                description = "Learn your corrections even in apps that ask keyboards not to learn (such as the Claude app and private browser tabs). Never in password boxes.",
                checked = learnEverywhere,
                onCheckedChange = {
                    learnEverywhere = it
                    saveSetting("rs_learn_everywhere", it)
                }
            )
        }

        // RightSwipe test recording: swipes saved to a file to replay off the phone.
        var recording by remember {
            mutableStateOf(prefs.getBoolean(tribixbite.cleverkeys.ml.RightSwipeRecorder.PREF, false))
        }
        var recorded by remember { mutableIntStateOf(tribixbite.cleverkeys.ml.RightSwipeRecorder.count(this@SimpleSettingsSection)) }
        RsBox {
            SettingsSwitch(
                title = "Record swipes for testing",
                description = "Saves every swipe (the path and the word chosen) and the text before it, so the swipes can be replayed off the phone. Everything you swipe is saved while this is on. $recorded swipes recorded.",
                checked = recording,
                onCheckedChange = {
                    recording = it
                    prefs.edit().putBoolean(tribixbite.cleverkeys.ml.RightSwipeRecorder.PREF, it).apply()
                    recorded = tribixbite.cleverkeys.ml.RightSwipeRecorder.count(this@SimpleSettingsSection)
                }
            )
        }
        androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Button(
                onClick = {
                    val f = tribixbite.cleverkeys.ml.RightSwipeRecorder.file(this@SimpleSettingsSection)
                    if (f != null && f.exists()) {
                        try {
                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                this@SimpleSettingsSection, "$packageName.fileprovider", f
                            )
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(android.content.Intent.createChooser(send, f.name))
                        } catch (_: Exception) {
                        }
                    }
                },
                modifier = Modifier.weight(1f).padding(end = 4.dp),
            ) { Text("Send recording") }
            Button(
                onClick = {
                    tribixbite.cleverkeys.ml.RightSwipeRecorder.clear(this@SimpleSettingsSection)
                    recorded = 0
                },
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            ) { Text("Delete recording") }
        }

        Button(onClick = { openDictionaryManager() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text("My words")
        }
    }
    }
}

/** RightSwipe: the keyboard colour choices (label to the built-in theme they select). */
private val COLOUR_CHOICES = listOf(
    "Black" to "black",
    "Dark grey" to "dark",
    "Light" to "light",
    "White" to "white",
    "Match my wallpaper" to "monet",
    "Cobalt blue" to "cobalt",
    "Pine green" to "pine",
    "Rose" to "rosepine",
    "Jungle" to "jungle",
    "Desert" to "desert",
)


/** RightSwipe: a thin outlined box around one setting, so each slider sits with its own words. */
@Composable
private fun RsBox(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { content() }
}
