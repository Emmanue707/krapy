package com.waghitech.krapy

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.widget.EditText
import android.widget.TextView
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {
    private lateinit var shotsDir: File

    @Before
    fun assumeShotsDir() {
        val path = System.getProperty("krapy.shots")?.trim().orEmpty()
        Assume.assumeTrue(path.isNotEmpty())
        shotsDir = File(path).apply { mkdirs() }
    }

    @Test
    fun reviewShots() {
        val configs = listOf(
            Pair("w360dp-h780dp", "360"),
            Pair("w412dp-h892dp", "412"),
        )
        for ((baseQual, widthLabel) in configs) {
            for (night in listOf(false, true)) {
                val theme = if (night) "dark" else "light"
                val qual = if (night) {
                    "$baseQual-night-xxhdpi"
                } else {
                    "$baseQual-notnight-xxhdpi"
                }
                RuntimeEnvironment.setQualifiers(qual)
                val metrics = RuntimeEnvironment.getApplication().resources.displayMetrics
                val w = metrics.widthPixels
                val h = metrics.heightPixels
                freshPrefs()
                shotHomeIdle(w, h, widthLabel, theme)
                freshPrefs()
                seedEmmanuelPc()
                shotHomeLastPc(w, h, widthLabel, theme)
                freshPrefs()
                seedEmmanuelPc()
                shotHomeMirroring(w, h, widthLabel, theme)
                freshPrefs()
                shotHomeSettings(w, h, widthLabel, theme)
                freshPrefs()
                shotScan(w, h, widthLabel, theme)
                freshPrefs()
                shotPasteDialog(w, h, widthLabel, theme)
            }
        }
    }

    private fun shotHomeIdle(w: Int, h: Int, widthLabel: String, theme: String) {
        val activity = launchMain()
        saveShot(activity.window.decorView, w, h, "home_idle_${widthLabel}_$theme")
        activity.finish()
    }

    private fun shotHomeLastPc(w: Int, h: Int, widthLabel: String, theme: String) {
        val activity = launchMain()
        saveShot(activity.window.decorView, w, h, "home_last_pc_${widthLabel}_$theme")
        activity.finish()
    }

    private fun shotHomeMirroring(w: Int, h: Int, widthLabel: String, theme: String) {
        SessionState.mirroring = true
        SessionState.snap = SessionState.Snap(
            peerName = "Emmanuel-PC",
            transport = "lan",
            fps = 30,
            latencyMs = 12,
            bitrateBps = 8_000_000,
        )
        MirrorService.activePeerName = "Emmanuel-PC"
        val activity = launchMain()
        invokeRefresh(activity)
        saveShot(activity.window.decorView, w, h, "home_mirroring_${widthLabel}_$theme")
        activity.finish()
    }

    private fun shotHomeSettings(w: Int, h: Int, widthLabel: String, theme: String) {
        val activity = launchMain()
        expandSettings(activity)
        saveShot(activity.window.decorView, w, h, "home_settings_${widthLabel}_$theme")
        activity.finish()
    }

    private fun shotScan(w: Int, h: Int, widthLabel: String, theme: String) {
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .denyPermissions(Manifest.permission.CAMERA)
        val activity = Robolectric.buildActivity(ScanActivity::class.java).setup().get()
        idle()
        saveShot(activity.window.decorView, w, h, "scan_${widthLabel}_$theme")
        activity.finish()
    }

    private fun shotPasteDialog(w: Int, h: Int, widthLabel: String, theme: String) {
        val activity = launchMain()
        clickText(activity.window.decorView, activity.getString(R.string.paste_link))
        idle()
        val dialog = requireNotNull(ShadowAlertDialog.getLatestAlertDialog())
        val dialogRoot = dialog.window!!.decorView
        val input = requireNotNull(findInTree<EditText>(dialogRoot))
        input.setText("not a krapy link")
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        val decor = dialog.window!!.decorView
        saveShot(decor, w, h, "paste_dialog_${widthLabel}_$theme")
        dialog.dismiss()
        activity.finish()
    }

    private fun launchMain(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
            .get()
            .also { idle() }

    private fun invokeRefresh(activity: MainActivity) {
        val m = MainActivity::class.java.getDeclaredMethod("refreshStatus")
        m.isAccessible = true
        m.invoke(activity)
        idle()
    }

    private fun expandSettings(activity: MainActivity) {
        val f = MainActivity::class.java.getDeclaredField("settingsToggle")
        f.isAccessible = true
        (f.get(activity) as View).performClick()
        idle()
    }

    private fun freshPrefs() {
        resetStatics()
        Shadows.shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(Manifest.permission.CAMERA)
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("krapy_peers", 0).edit().clear().apply()
        PeerPrefs.prefs(ctx).edit().clear().apply()
        ctx.getSharedPreferences("krapy_last_mirror", 0).edit().clear().apply()
        SessionPrefs.prefs(ctx).edit().clear().apply()
    }

    private fun resetStatics() {
        SessionState.mirroring = false
        SessionState.snap = SessionState.Snap()
        SessionState.audioOnPc = false
        MirrorService.activePeerName = null
        MirrorService.activePeerId = null
        MirrorService.lastProblem = null
        MirrorService.isReconnecting = false
        MirrorService.lastDesktopClipboard = null
        MirrorService.lastPhoneClipboardSent = null
    }

    private fun seedEmmanuelPc() {
        val ctx = RuntimeEnvironment.getApplication()
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val peer = Peer(
            id = "0123456789abcdef0123456789abcdef",
            name = "Emmanuel-PC",
            secret = secret,
            host = "10.0.0.2",
            port = 9955,
            lastSeen = 1_767_000_000_000L,
        )
        Peers(ctx).upsert(peer)
        PeerPrefs.recordSessionEnd(ctx, peer.id, 1_767_000_000_000L, 1_767_000_125_000L)
        LastMirror.setPeerId(ctx, peer.id)
    }

    private fun saveShot(view: View, w: Int, h: Int, name: String) {
        val bitmap = renderView(view, w, h)
        FileOutputStream(File(shotsDir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    private fun renderView(view: View, w: Int, h: Int): Bitmap {
        view.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun idle() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun clickText(root: View, label: String) {
        val target = findTextView(root, label) ?: return
        var v: View = target
        while (v.parent is View && !v.hasOnClickListeners()) {
            v = v.parent as View
        }
        v.performClick()
    }

    private fun findTextView(root: View, text: String): TextView? {
        if (root is TextView && root.text?.toString() == text) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                findTextView(root.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    private inline fun <reified T : View> findInTree(root: View): T? =
        findInTree(root, T::class.java)

    private fun <T : View> findInTree(root: View, cls: Class<T>): T? {
        if (cls.isInstance(root)) return cls.cast(root)
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                findInTree(root.getChildAt(i), cls)?.let { return it }
            }
        }
        return null
    }
}