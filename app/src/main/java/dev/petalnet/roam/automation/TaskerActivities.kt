package dev.petalnet.roam.automation

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.petalnet.roam.R
import dev.petalnet.roam.data.Store
import dev.petalnet.roam.ui.RoamTheme

/** Tasker's configuration screen for the Roam action plugin. */
class TaskerActionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val old = intent.getBundleExtra(Locale.EXTRA_BUNDLE)
        val names = Store.get(this).saved.value
        setContent {
            RoamTheme {
                Surface {
                    ActionEditor(
                        initial = old,
                        placeHint = names.places.joinToString { it.name },
                        routeHint = names.routes.joinToString { it.name },
                        onCancel = ::finish,
                        onSave = { bundle, blurb ->
                            // Let Tasker substitute %variables into every parameter when the action fires.
                            bundle.putString(Tasker.EXTRA_VARIABLE_REPLACE_KEYS, "${Automation.EXTRA_LAT} ${Automation.EXTRA_LON} ${Automation.EXTRA_PLACE} ${Automation.EXTRA_ROUTE}")
                            setResult(RESULT_OK, Intent().putExtra(Locale.EXTRA_BUNDLE, bundle).putExtra(Locale.EXTRA_BLURB, blurb))
                            finish()
                        },
                    )
                }
            }
        }
    }
}

private val labels = linkedMapOf(
    Automation.SET_LOCATION to "Set location (lat/lon)",
    "place" to "Set location (saved place)",
    Automation.START_ROUTE to "Start saved route",
    Automation.JOYSTICK_START to "Start joystick",
    Automation.JOYSTICK_STOP to "Stop joystick",
    Automation.STOP to "Stop mocking",
)

@Composable
private fun ActionEditor(initial: Bundle?, placeHint: String, routeHint: String, onCancel: () -> Unit, onSave: (Bundle, String) -> Unit) {
    val initialCommand = initial?.getString(Automation.EXTRA_COMMAND)
    var choice by remember {
        mutableStateOf(
            if (initialCommand == Automation.SET_LOCATION && initial.getString(Automation.EXTRA_PLACE) != null) "place" else initialCommand ?: Automation.SET_LOCATION,
        )
    }
    var lat by remember { mutableStateOf(initial?.getString(Automation.EXTRA_LAT) ?: "") }
    var lon by remember { mutableStateOf(initial?.getString(Automation.EXTRA_LON) ?: "") }
    var place by remember { mutableStateOf(initial?.getString(Automation.EXTRA_PLACE) ?: "") }
    var route by remember { mutableStateOf(initial?.getString(Automation.EXTRA_ROUTE) ?: "") }

    Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Roam action", style = MaterialTheme.typography.headlineSmall)
        labels.forEach { (key, label) ->
            Row(Modifier.fillMaxWidth().selectable(choice == key, onClick = { choice = key }), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(choice == key, onClick = { choice = key })
                Text(label)
            }
        }
        when (choice) {
            Automation.SET_LOCATION -> {
                OutlinedTextField(lat, { lat = it }, label = { Text("Latitude, e.g. 41.8781 or %lat") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(lon, { lon = it }, label = { Text("Longitude, e.g. -87.6298 or %lon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            "place" -> OutlinedTextField(place, { place = it }, label = { Text("Saved place name") }, supportingText = { if (placeHint.isNotEmpty()) Text(placeHint) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Automation.START_ROUTE -> OutlinedTextField(route, { route = it }, label = { Text("Saved route name") }, supportingText = { if (routeHint.isNotEmpty()) Text(routeHint) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onCancel) { Text("Cancel") }
            Button(onClick = {
                val b = Bundle()
                val blurb = when (choice) {
                    Automation.SET_LOCATION -> { b.putString(Automation.EXTRA_LAT, lat.trim()); b.putString(Automation.EXTRA_LON, lon.trim()); "Set location $lat, $lon" }
                    "place" -> { b.putString(Automation.EXTRA_PLACE, place.trim()); "Set location to $place" }
                    Automation.START_ROUTE -> { b.putString(Automation.EXTRA_ROUTE, route.trim()); "Start route $route" }
                    else -> labels.getValue(choice)
                }
                b.putString(Automation.EXTRA_COMMAND, if (choice == "place") Automation.SET_LOCATION else choice)
                onSave(b, blurb)
            }) { Text("Save") }
        }
    }
}

/** Tasker's configuration screen for the "Roam is mocking" state; it has no settings. */
class TaskerConditionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RoamTheme {
                Surface {
                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Roam is mocking", style = MaterialTheme.typography.headlineSmall)
                        Text("Active while Roam is feeding a mock location. Tasks started by this state get %roam_lat, %roam_lon, %roam_mode, %roam_speed, %roam_bearing and %roam_route.")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(::finish) { Text("Cancel") }
                            Button(onClick = {
                                val result = Intent()
                                    .putExtra(Locale.EXTRA_BUNDLE, Bundle().apply { putString(Automation.EXTRA_COMMAND, "mocking") })
                                    .putExtra(Locale.EXTRA_BLURB, getString(R.string.condition_blurb))
                                    .putExtra(Tasker.EXTRA_RELEVANT_VARIABLES, TaskerCondition.RELEVANT)
                                setResult(RESULT_OK, result)
                                finish()
                            }) { Text("Save") }
                        }
                    }
                }
            }
        }
    }
}
