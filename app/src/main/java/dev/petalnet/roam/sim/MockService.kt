package dev.petalnet.roam.sim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dev.petalnet.roam.MainActivity
import dev.petalnet.roam.R
import dev.petalnet.roam.automation.TaskerCondition
import dev.petalnet.roam.data.Store
import dev.petalnet.roam.geo.Joystick
import dev.petalnet.roam.geo.LatLon
import dev.petalnet.roam.geo.Route
import dev.petalnet.roam.geo.RouteMode
import dev.petalnet.roam.geo.Stick
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the service is doing, shared with the UI and the Tasker condition. */
data class MockStatus(
    val running: Boolean = false,
    val point: LatLon? = null,
    val bearing: Double = 0.0,
    val speed: Double = 0.0,
    /** "point", "route" or "joystick"; empty when stopped. */
    val mode: String = "",
    val routeName: String? = null,
    val routeFinished: Boolean = false,
    val joystick: Boolean = false,
    val error: String? = null,
)

/** Foreground service that owns the mock providers and the joystick overlay. */
class MockService : LifecycleService() {
    private lateinit var engine: MockEngine
    private var engineStarted = false
    private var loop: Job? = null
    private var overlay: JoystickOverlay? = null

    // Movement state; touched only on the main thread.
    private var hold: LatLon? = null
    private var route: Route? = null
    private var routeSpeed = 0.0
    private var routeStart = 0L
    @Volatile private var stick = Stick.IDLE

    override fun onCreate() {
        super.onCreate()
        engine = MockEngine(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.channel_mocking), NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // Every start must enter the foreground, even one that only stops.
        ServiceCompat.startForeground(this, NOTIFICATION, notification(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        when (intent?.action) {
            ACTION_POINT -> {
                route = null
                hold = LatLon(intent.getDoubleExtra(EXTRA_LAT, 0.0), intent.getDoubleExtra(EXTRA_LON, 0.0))
                begin()
            }
            ACTION_ROUTE -> {
                val flat = intent.getDoubleArrayExtra(EXTRA_POINTS) ?: return stop("no route points")
                val points = flat.toList().chunked(2) { LatLon(it[0], it[1]) }
                route = Route(points, RouteMode.valueOf(intent.getStringExtra(EXTRA_MODE) ?: RouteMode.ONCE.name))
                routeSpeed = intent.getDoubleExtra(EXTRA_SPEED, 1.4)
                routeStart = SystemClock.elapsedRealtime()
                hold = null
                setJoystick(false)
                _status.value = _status.value.copy(routeName = intent.getStringExtra(EXTRA_NAME))
                begin()
            }
            ACTION_JOYSTICK -> {
                val on = intent.getBooleanExtra(EXTRA_ENABLED, true)
                if (on && !_status.value.running) {
                    // Start from wherever Roam last was.
                    val from = _status.value.point ?: Store.get(this).saved.value.history.firstOrNull()
                        ?: return stop("pick a point before starting the joystick")
                    hold = from
                    begin()
                }
                if (on && route != null) { hold = _status.value.point; route = null }
                setJoystick(on)
                if (!on && !_status.value.running) return stop(null)
            }
            ACTION_STOP -> return stop(null)
            else -> if (!_status.value.running) return stop(null) // restarted with no work
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        if (!engineStarted) {
            try {
                engine.start()
                engineStarted = true
            } catch (e: SecurityException) {
                stop(getString(R.string.error_not_mock_app))
                return
            }
        }
        hold?.let { Store.get(this).addHistory(it) }
        val wasRunning = _status.value.running
        tick()
        if (!wasRunning) TaskerCondition.requestQuery(this)
        if (loop?.isActive != true) loop = lifecycleScope.launch {
            var n = 0
            while (isActive) {
                val joy = overlay != null
                delay(if (joy) JOYSTICK_TICK_MS else TICK_MS)
                tick(if (joy) JOYSTICK_TICK_MS / 1000.0 else TICK_MS / 1000.0)
                if (++n % 10 == 0) notify(notification())
            }
        }
    }

    private fun tick(seconds: Double = 0.0) {
        val r = route
        val s = _status.value
        if (r != null) {
            val travelled = (SystemClock.elapsedRealtime() - routeStart) / 1000.0 * routeSpeed
            val pos = r.positionAt(travelled)
            val speed = if (pos.finished) 0.0 else routeSpeed
            engine.push(pos.point, pos.bearing, speed)
            _status.value = s.copy(running = true, point = pos.point, bearing = pos.bearing, speed = speed, mode = "route", routeFinished = pos.finished, error = null)
        } else {
            val maxSpeed = Store.get(this).joystickMaxSpeed
            val st = stick
            val next = Joystick.step(hold ?: return, st, maxSpeed, seconds)
            hold = next
            val speed = st.throttle * maxSpeed
            val bearing = if (speed > 0) st.bearing else s.bearing
            engine.push(next, bearing, speed)
            _status.value = s.copy(
                running = true, point = next, bearing = bearing, speed = speed,
                mode = if (overlay != null) "joystick" else "point", routeName = null, routeFinished = false, error = null,
            )
        }
    }

    private fun setJoystick(on: Boolean) {
        if (on == (overlay != null)) return
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                _status.value = _status.value.copy(error = getString(R.string.error_no_overlay))
                return
            }
            overlay = JoystickOverlay(this) { stick = it }.also { it.show() }
        } else {
            overlay?.hide()
            overlay = null
            stick = Stick.IDLE
        }
        _status.value = _status.value.copy(joystick = on, mode = if (on) "joystick" else if (route != null) "route" else "point")
        notify(notification())
    }

    private fun stop(error: String?): Int {
        val wasRunning = _status.value.running
        loop?.cancel()
        setJoystick(false)
        if (engineStarted) engine.stop()
        engineStarted = false
        route = null
        hold = null
        _status.value = MockStatus(point = _status.value.point, error = error)
        if (wasRunning) TaskerCondition.requestQuery(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (_status.value.running) stop(null)
        super.onDestroy()
    }

    private fun notify(n: Notification) = getSystemService(NotificationManager::class.java).notify(NOTIFICATION, n)

    private fun notification(): Notification {
        val s = _status.value
        fun pending(action: String, code: Int, extra: Intent.() -> Unit = {}) = PendingIntent.getService(
            this, code, Intent(this, MockService::class.java).setAction(action).apply(extra), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = when (s.mode) {
            "route" -> getString(R.string.notif_route, s.routeName ?: getString(R.string.route))
            "joystick" -> getString(R.string.notif_joystick)
            else -> getString(R.string.notif_point)
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(s.point?.toString() ?: getString(R.string.notif_starting))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, getString(R.string.stop), pending(ACTION_STOP, 1))
            .addAction(0, getString(if (s.joystick) R.string.joystick_off else R.string.joystick_on), pending(ACTION_JOYSTICK, 2) { putExtra(EXTRA_ENABLED, !s.joystick) })
            .build()
    }

    companion object {
        private const val CHANNEL = "mocking"
        private const val NOTIFICATION = 1
        private const val TICK_MS = 1000L
        private const val JOYSTICK_TICK_MS = 250L

        const val ACTION_POINT = "dev.petalnet.roam.service.POINT"
        const val ACTION_ROUTE = "dev.petalnet.roam.service.ROUTE"
        const val ACTION_JOYSTICK = "dev.petalnet.roam.service.JOYSTICK"
        const val ACTION_STOP = "dev.petalnet.roam.service.STOP"
        private const val EXTRA_LAT = "lat"
        private const val EXTRA_LON = "lon"
        private const val EXTRA_POINTS = "points"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_ENABLED = "enabled"

        private val _status = MutableStateFlow(MockStatus())
        val status: StateFlow<MockStatus> = _status

        private fun send(context: Context, action: String, extra: Intent.() -> Unit = {}) =
            ContextCompat.startForegroundService(context, Intent(context, MockService::class.java).setAction(action).apply(extra))

        fun point(context: Context, p: LatLon) = send(context, ACTION_POINT) { putExtra(EXTRA_LAT, p.lat); putExtra(EXTRA_LON, p.lon) }

        fun route(context: Context, points: List<LatLon>, speed: Double, mode: RouteMode, name: String?) = send(context, ACTION_ROUTE) {
            putExtra(EXTRA_POINTS, points.flatMap { listOf(it.lat, it.lon) }.toDoubleArray())
            putExtra(EXTRA_SPEED, speed)
            putExtra(EXTRA_MODE, mode.name)
            putExtra(EXTRA_NAME, name)
        }

        fun joystick(context: Context, on: Boolean) = send(context, ACTION_JOYSTICK) { putExtra(EXTRA_ENABLED, on) }

        fun stop(context: Context) {
            if (_status.value.running) send(context, ACTION_STOP)
        }
    }
}
