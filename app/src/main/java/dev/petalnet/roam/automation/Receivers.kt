package dev.petalnet.roam.automation

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import dev.petalnet.roam.data.Store
import dev.petalnet.roam.sim.MockService

/** Runs a parsed command. Returns an error message, or null on success. */
fun Command.run(context: Context): String? = try {
    val store = Store.get(context)
    when (this) {
        is Command.SetLocation -> MockService.point(context, point)
        is Command.SetPlace -> MockService.point(context, (store.place(name) ?: return "no saved place named \"$name\"").point)
        is Command.StartRoute -> {
            val r = store.route(name) ?: return "no saved route named \"$name\""
            MockService.route(context, r.points, r.speed, r.mode, r.name)
        }
        Command.JoystickStart -> MockService.joystick(context, true)
        Command.JoystickStop -> if (MockService.status.value.running) MockService.joystick(context, false)
        Command.Stop -> MockService.stop(context)
    }
    null
} catch (e: IllegalStateException) {
    // ForegroundServiceStartNotAllowedException: Android 12+ blocks starting from the background
    // unless Roam's battery usage is Unrestricted.
    Log.w("Roam", "automation start refused", e)
    "Android blocked Roam from starting in the background; set Roam's battery usage to Unrestricted"
}

private fun Bundle.lookup(key: String): Any? = @Suppress("DEPRECATION") get(key)

/** Plain broadcasts, guarded by [Automation.PERMISSION]. See README "Automation". */
class CommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val extras = intent.extras ?: Bundle.EMPTY
        val error = Automation.parse(intent.action) { extras.lookup(it) }.fold({ it.run(context) }, { it.message })
        if (error != null) Log.w("Roam", "${intent.action}: $error")
        if (isOrderedBroadcast) {
            resultCode = if (error == null) Activity.RESULT_OK else Activity.RESULT_CANCELED
            resultData = error
        }
    }
}

/** Locale/Tasker action plugin: FIRE_SETTING with the bundle [TaskerActionActivity] saved. */
class TaskerFireReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Locale.ACTION_FIRE_SETTING) return
        val bundle = intent.getBundleExtra(Locale.EXTRA_BUNDLE) ?: return
        val error = Automation.parse(bundle.getString(Automation.EXTRA_COMMAND)) { bundle.lookup(it) }
            .fold({ it.run(context) }, { it.message })
        if (!isOrderedBroadcast) return
        resultCode = if (error == null) Tasker.RESULT_OK else Tasker.RESULT_FAILED
        if (error != null && Tasker.hostSupports(intent.extras, Tasker.CAPABILITY_SETTING_RETURN_VARIABLES)) {
            getResultExtras(true).putBundle(Tasker.EXTRA_VARIABLES, Bundle().apply { putString("%errmsg", error) })
        }
    }
}

/** Locale/Tasker state condition "Roam is mocking", with the current fix as variables. */
class TaskerQueryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Locale.ACTION_QUERY_CONDITION) return
        val s = MockService.status.value
        resultCode = if (s.running) Locale.RESULT_CONDITION_SATISFIED else Locale.RESULT_CONDITION_UNSATISFIED
        if (s.running && Tasker.hostSupports(intent.extras, Tasker.CAPABILITY_CONDITION_RETURN_VARIABLES)) {
            getResultExtras(true).putBundle(Tasker.EXTRA_VARIABLES, TaskerCondition.variables(s))
        }
    }
}

object TaskerCondition {
    /** Name, label and description of each variable, in Tasker's relevant-variables format. */
    val RELEVANT = arrayOf(
        "%roam_lat\nLatitude\nMocked latitude in decimal degrees",
        "%roam_lon\nLongitude\nMocked longitude in decimal degrees",
        "%roam_mode\nMode\npoint, route or joystick",
        "%roam_speed\nSpeed\nMetres per second",
        "%roam_bearing\nBearing\nDegrees clockwise from north",
        "%roam_route\nRoute\nName of the running saved route, if any",
    )

    fun variables(s: dev.petalnet.roam.sim.MockStatus) = Bundle().apply {
        putString("%roam_lat", s.point?.lat?.toString() ?: "")
        putString("%roam_lon", s.point?.lon?.toString() ?: "")
        putString("%roam_mode", s.mode)
        putString("%roam_speed", "%.2f".format(java.util.Locale.ROOT, s.speed))
        putString("%roam_bearing", "%.1f".format(java.util.Locale.ROOT, s.bearing))
        putString("%roam_route", s.routeName ?: "")
    }

    /** Asks Tasker to re-query the condition; called when mocking starts or stops. */
    fun requestQuery(context: Context) = context.sendBroadcast(
        Intent(Locale.ACTION_REQUEST_QUERY).putExtra(Locale.EXTRA_ACTIVITY, TaskerConditionActivity::class.java.name),
    )
}

/** The Locale plugin API (com.twofortyfouram.locale), which Tasker and other hosts implement. */
object Locale {
    const val ACTION_EDIT_SETTING = "com.twofortyfouram.locale.intent.action.EDIT_SETTING"
    const val ACTION_FIRE_SETTING = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    const val ACTION_QUERY_CONDITION = "com.twofortyfouram.locale.intent.action.QUERY_CONDITION"
    const val ACTION_REQUEST_QUERY = "com.twofortyfouram.locale.intent.action.REQUEST_QUERY"
    const val EXTRA_BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"
    const val EXTRA_BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"
    const val EXTRA_ACTIVITY = "com.twofortyfouram.locale.intent.extra.ACTIVITY"
    const val RESULT_CONDITION_SATISFIED = 16
    const val RESULT_CONDITION_UNSATISFIED = 17
}

/** Tasker's extensions to the Locale API, from tasker.joaoapps.com/plugins.html. */
object Tasker {
    const val EXTRA_VARIABLES = "net.dinglisch.android.tasker.extras.VARIABLES"
    const val EXTRA_HOST_CAPABILITIES = "net.dinglisch.android.tasker.extras.HOST_CAPABILITIES"
    const val EXTRA_VARIABLE_REPLACE_KEYS = "net.dinglisch.android.tasker.extras.VARIABLE_REPLACE_KEYS"
    const val EXTRA_RELEVANT_VARIABLES = "net.dinglisch.android.tasker.RELEVANT_VARIABLES"
    const val CAPABILITY_SETTING_RETURN_VARIABLES = 2
    const val CAPABILITY_CONDITION_RETURN_VARIABLES = 4
    const val RESULT_OK = Activity.RESULT_OK
    const val RESULT_FAILED = Activity.RESULT_FIRST_USER + 1

    fun hostSupports(extras: Bundle?, capability: Int) = (extras?.getInt(EXTRA_HOST_CAPABILITIES, 0) ?: 0) and capability != 0
}
