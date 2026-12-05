package app.toque

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.toque.machine.MachineService
import app.toque.ui.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Fork : l'API Home Assistant annonce l'écran éteint (`screenOn`, d'après [ToqueApp.standbyAsleep]) dans la veille
 * ordinaire comme dans l'extinction totale, et de nouveau allumé au réveil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-rFR-w1024dp-h600dp-land-mdpi", application = ScreenshotApp::class)
class StandbyApiTest {
    private lateinit var activity: MainActivity
    private var activityController: ActivityController<MainActivity>? = null
    private var serviceController: ServiceController<MachineService>? = null

    private val app get() = RuntimeEnvironment.getApplication() as ScreenshotApp

    @After fun tearDown() {
        try { activityController?.pause()?.stop()?.destroy() } catch (_: Throwable) {}
        try { serviceController?.destroy() } catch (_: Throwable) {}
        idle()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start() {
        val service = Robolectric.buildService(MachineService::class.java).create().also { serviceController = it }.get()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, MachineService::class.java),
            service.onBind(Intent(app, MachineService::class.java)))
        activity = Robolectric.buildActivity(MainActivity::class.java).setup().also { activityController = it }.get()
        val end = System.currentTimeMillis() + 10_000
        while (!app.machine.snapshot.ready) {
            assertTrue("base simulée prête", System.currentTimeMillis() < end)
            idle()
        }
    }

    private fun showsText(v: View, text: String): Boolean =
        (v is TextView && v.text.toString() == text) || (v is ViewGroup && (0 until v.childCount).any { showsText(v.getChildAt(it), text) })

    /** [blackOnly] : extinction totale, un écran noir sans l'heure ni l'invitation à reprendre. */
    private fun sleepThenWake(blackOnly: Boolean) {
        app.prefs.standbyMinutes = 2
        assertFalse(app.standbyAsleep)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(4))
        idle()
        assertTrue("en veille", activity.asleep)
        assertEquals("la veille attendue", !blackOnly, showsText(activity.window.decorView, "Touchez l'écran pour reprendre"))
        assertTrue("l'API voit la veille", app.standbyAsleep)
        activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
        idle()
        assertFalse("réveillé", activity.asleep)
        assertFalse("l'API voit le réveil", app.standbyAsleep)
    }

    @Test fun theUsualStandbyIsSeenByTheApi() {
        start()
        sleepThenWake(blackOnly = false)
    }

    @Test fun theDeepSleepIsSeenByTheApiToo() {
        start()
        app.prefs.deepSleep = true
        app.prefs.mode = Prefs.Mode.HARDWARE
        sleepThenWake(blackOnly = true)
    }
}
