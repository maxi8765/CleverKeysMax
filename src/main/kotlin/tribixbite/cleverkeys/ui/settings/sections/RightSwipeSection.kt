package tribixbite.cleverkeys.ui.settings.sections

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tribixbite.cleverkeys.BuildConfig
import tribixbite.cleverkeys.Defaults
import tribixbite.cleverkeys.KeyboardHeightPrefs
import tribixbite.cleverkeys.SettingsActivity
import tribixbite.cleverkeys.SettingsRanges
import tribixbite.cleverkeys.ui.settings.SettingsDropdown
import tribixbite.cleverkeys.ui.settings.SettingsSlider
import tribixbite.cleverkeys.ui.settings.SettingsSwitch
import tribixbite.cleverkeys.ui.settings.saveSetting

/** One setting in its own outlined box, so each slider sits with its own description. */
@Composable
private fun RsBox(content: @Composable () -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { content() }
    }
}

/** The colour choices of the pull-down: label to stored theme name. */
private val RS_COLOURS = listOf(
    "Black" to "black",
    "Dark grey" to "dark",
    "Light" to "light",
    "White" to "white",
)

/**
 * RightSwipe Settings (spec, Settings and Status): the only settings the app has, each in its
 * own box. Learning, autocorrection and the other CleverKeys settings are fixed by the spec.
 */
@Composable
internal fun SettingsActivity.RightSwipeSection() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "RightSwipe build ${BuildConfig.RS_BUILD}",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        var colour by remember {
            mutableIntStateOf(RS_COLOURS.indexOfFirst { it.second == prefs.getString("theme", "black") }.coerceAtLeast(0))
        }
        RsBox {
            SettingsDropdown(
                title = "Colour",
                description = "The keyboard's colours.",
                options = RS_COLOURS.map { it.first },
                selectedIndex = colour,
                onSelectionChange = {
                    colour = it
                    saveSetting("theme", RS_COLOURS[it].second)
                },
            )
        }

        var vertical by remember { mutableFloatStateOf(prefs.getInt("rs_vertical_offset", 0).toFloat()) }
        RsBox {
            SettingsSlider(
                title = "Vertical offset",
                description = "Moves every second letter key down, as a % of the key height. Keys shrink so the keyboard keeps its size.",
                value = vertical,
                valueRange = 0f..50f,
                increment = 5f,
                onValueChange = {
                    vertical = it
                    saveSetting("rs_vertical_offset", it.toInt())
                },
                displayValue = "${vertical.toInt()}%",
            )
        }

        var horizontal by remember { mutableFloatStateOf(prefs.getInt("rs_horizontal_offset", 0).toFloat()) }
        RsBox {
            SettingsSlider(
                title = "Horizontal offset",
                description = "Moves every second letter row right, as a % of a key width. Keys narrow so the row keeps its width.",
                value = horizontal,
                valueRange = 0f..100f,
                increment = 5f,
                onValueChange = {
                    horizontal = it
                    saveSetting("rs_horizontal_offset", it.toInt())
                },
                displayValue = "${horizontal.toInt()}%",
            )
        }

        var swipeBalance by remember { mutableFloatStateOf(prefs.getInt("rs_swipe_balance", 50).toFloat()) }
        RsBox {
            SettingsSlider(
                title = "Swipe balance (geometry vs. context)",
                description = "How much a swiped word is chosen by its shape against the words before it. 100% = shape only.",
                value = swipeBalance,
                valueRange = 0f..100f,
                increment = 5f,
                onValueChange = {
                    swipeBalance = it
                    saveSetting("rs_swipe_balance", it.toInt())
                },
                displayValue = "${swipeBalance.toInt()}% geometry",
            )
        }

        var tapBalance by remember { mutableFloatStateOf(prefs.getInt("rs_tap_balance", 50).toFloat()) }
        RsBox {
            SettingsSlider(
                title = "Tap balance (geometry vs. context)",
                description = "How much a tapped word is kept as typed against the words before it. 100% = as typed only.",
                value = tapBalance,
                valueRange = 0f..100f,
                increment = 5f,
                onValueChange = {
                    tapBalance = it
                    saveSetting("rs_tap_balance", it.toInt())
                },
                displayValue = "${tapBalance.toInt()}% geometry",
            )
        }

        val heightRange = SettingsRanges.KEYBOARD_HEIGHT
        var portrait by remember {
            mutableFloatStateOf(prefs.getInt(KeyboardHeightPrefs.PORTRAIT, Defaults.KEYBOARD_HEIGHT_PORTRAIT).toFloat())
        }
        RsBox {
            SettingsSlider(
                title = "Keyboard height (portrait)",
                description = "Height of the keyboard as a % of the screen, phone upright.",
                value = portrait,
                valueRange = heightRange.first.toFloat()..heightRange.last.toFloat(),
                increment = 1f,
                onValueChange = {
                    portrait = it
                    saveSetting(KeyboardHeightPrefs.PORTRAIT, it.toInt())
                },
                displayValue = "${portrait.toInt()}%",
            )
        }
        var landscape by remember {
            mutableFloatStateOf(prefs.getInt(KeyboardHeightPrefs.LANDSCAPE, Defaults.KEYBOARD_HEIGHT_LANDSCAPE).toFloat())
        }
        RsBox {
            SettingsSlider(
                title = "Keyboard height (landscape)",
                description = "Height of the keyboard as a % of the screen, phone sideways.",
                value = landscape,
                valueRange = heightRange.first.toFloat()..heightRange.last.toFloat(),
                increment = 1f,
                onValueChange = {
                    landscape = it
                    saveSetting(KeyboardHeightPrefs.LANDSCAPE, it.toInt())
                },
                displayValue = "${landscape.toInt()}%",
            )
        }

        var holdTime by remember {
            mutableFloatStateOf(prefs.getInt("longpress_timeout", Defaults.LONGPRESS_TIMEOUT).coerceIn(150, 800).toFloat())
        }
        RsBox {
            SettingsSlider(
                title = "Hold time",
                description = "How long a key is held to type its symbol.",
                value = holdTime,
                valueRange = 150f..800f,
                increment = 50f,
                onValueChange = {
                    holdTime = it
                    saveSetting("longpress_timeout", it.toInt())
                },
                displayValue = "${holdTime.toInt()} ms",
            )
        }

        var learnEverywhere by remember { mutableStateOf(prefs.getBoolean("rs_learn_everywhere", true)) }
        RsBox {
            SettingsSwitch(
                title = "Learn in every app",
                description = "Learn your corrections even in apps that ask keyboards not to. Never in password boxes.",
                checked = learnEverywhere,
                onCheckedChange = {
                    learnEverywhere = it
                    saveSetting("rs_learn_everywhere", it)
                },
            )
        }

        var recording by remember { mutableStateOf(prefs.getBoolean(tribixbite.cleverkeys.RsRecorder.PREF, false)) }
        var recorded by remember { mutableIntStateOf(tribixbite.cleverkeys.RsRecorder.count(this@RightSwipeSection)) }
        RsBox {
            SettingsSwitch(
                title = "Record swipes for testing",
                description = "Saves every swipe and correction to a file you can send for checking. $recorded recorded.",
                checked = recording,
                onCheckedChange = {
                    recording = it
                    saveSetting(tribixbite.cleverkeys.RsRecorder.PREF, it)
                },
            )
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = {
                    val f = tribixbite.cleverkeys.RsRecorder.file(this@RightSwipeSection)
                    if (f.exists()) {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            this@RightSwipeSection, "$packageName.fileprovider", f
                        )
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(send, "Send recording"))
                    }
                }) { Text("Send") }
                TextButton(onClick = {
                    tribixbite.cleverkeys.RsRecorder.delete(this@RightSwipeSection)
                    recorded = 0
                }) { Text("Delete") }
            }
        }

        RsBox {
            Text(text = "Last word choices", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
            val lines = (prefs.getString(tribixbite.cleverkeys.RsSwipeMemory.STATUS_PREF, "") ?: "")
                .split("\n").filter { it.isNotBlank() }
            Text(
                text = if (lines.isEmpty()) "None yet. Each line: chosen word (C context, G geometry, B learning, in nats) over the runner-up."
                    else lines.joinToString("\n"),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        RsBox {
            Text(text = "Dictionary", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "Every word the keyboard knows, including the ones it learned from you.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = {
                startActivity(Intent(this@RightSwipeSection, tribixbite.cleverkeys.DictionaryManagerActivity::class.java))
            }) { Text("Open the Dictionary") }
        }
    }
}
