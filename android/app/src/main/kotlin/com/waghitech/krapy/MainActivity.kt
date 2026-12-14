package com.waghitech.krapy

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.method.ScrollingMovementMethod
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Switch
import android.widget.ScrollView
import android.widget.Toast
import android.os.Handler
import android.os.Looper
import android.view.View.MeasureSpec
import kotlin.math.max

class MainActivity : Activity() {
    private lateinit var peers: Peers
    private lateinit var listView: ListView
    private lateinit var uriField: EditText
    private lateinit var statusLine: TextView
    private lateinit var remoteBlock: LinearLayout
    private lateinit var pairedLabel: TextView
    private var peerRows: List<Peer> = emptyList()
    private var peerAdapter: PeerAdapter? = null
    private var pendingPeer: Peer? = null
    private var pendingHostOverride: String? = null
    private var pendingPortOverride: Int? = null
    private var remoteHintText = "remote control needs accessibility (optional)"
    private var pendingResumeCapture = false
    private var resumedNow = false
    private var usbPromptBlock: LinearLayout? = null
    private var connectedCard: LinearLayout? = null
    private var connectedTitle: TextView? = null
    private var connectedStats: TextView? = null
    private var soundSwitch: Switch? = null
    private var wakeSwitch: Switch? = null
    private var clipSwitch: Switch? = null
    private var pauseButton: Button? = null
    private var notifOffBlock: LinearLayout? = null
    private var notifPermissionAsked = false
    private var presetSmooth: Button? = null
    private var presetBalanced: Button? = null
    private var presetSharp: Button? = null
    private var emptyCard: LinearLayout? = null
    private var setupCard: LinearLayout? = null
    private var autoReconnectSwitch: Switch? = null
    private var wasMirroring = false
    private val tickHandler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (resumedNow && SessionState.mirroring) {
                refreshConnectedCard()
                tickHandler.postDelayed(this, 1000)
            }
        }
    }
    private val basePadH by lazy { dp(20) }
    private val basePadTop by lazy { dp(16) }
    private val basePadBottom by lazy { dp(20) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        peers = Peers(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val scroll = ScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            isFillViewport = true
            addView(content)
        }
        val root = scroll
        applyWindowInsets(scroll)
        content.addView(TextView(this).apply {
            text = getString(R.string.app_title)
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textPrimary())
        })
        content.addView(TextView(this).apply {
            text = "${peers.phoneName()} · ${peers.phoneId()}"
            textSize = 13f
            setTextColor(textSecondary())
            setPadding(0, dp(4), 0, dp(12))
        })
        statusLine = TextView(this).apply {
            textSize = 14f
            setTextColor(textSecondary())
            setPadding(0, 0, 0, dp(16))
        }
        content.addView(statusLine)
        setupCard = buildSetupCard().also { content.addView(it) }
        connectedCard = buildConnectedCard().also { content.addView(it) }
        emptyCard = buildEmptyCard().also { content.addView(it) }
        remoteBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        content.addView(remoteBlock)
        pairedLabel = TextView(this).apply {
            text = getString(R.string.paired_section)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textSecondary())
            setPadding(0, dp(8), 0, dp(4))
        }
        content.addView(pairedLabel)
        listView = object : ListView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val expand = MeasureSpec.makeMeasureSpec(1 shl 20, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, expand)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            isNestedScrollingEnabled = false
        }
        content.addView(listView)
        content.addView(primaryButton(getString(R.string.scan_qr)) { startScan() }.apply {
            contentDescription = getString(R.string.cd_scan_qr)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        })
        uriField = EditText(this).apply {
            hint = getString(R.string.pair_uri_hint)
            setSingleLine()
            minHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        }
        content.addView(uriField)
        content.addView(primaryButton(getString(R.string.pair_manual)) { pairFromField() }.apply {
            contentDescription = getString(R.string.cd_pair_from_field)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        autoReconnectSwitch = toggleRow(content, "Auto-reconnect") { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_AUTO_RECONNECT, on).apply()
        }.also { sw ->
            sw.isChecked = SessionPrefs.autoReconnect(this)
            sw.layoutParams = (sw.layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = dp(12)
            }
        }
        content.addView(secondaryButton(getString(R.string.share_diagnostics)) { shareDiagnostics() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        setContentView(root)
        restoreCapturePending(savedInstanceState)
        maybeShowLastCrash()
        refreshRemoteBlock()
        refreshStatus()
        listView.onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
            startMirroring(peerRows[pos])
        }
        listView.onItemLongClickListener = AdapterView.OnItemLongClickListener { _, _, pos, _ ->
            peerContextMenu(peerRows[pos])
            true
        }
        refreshList()
        refreshSetupCard()
        handleViewIntent(intent)
        maybeMirrorLastPeer(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        CapturePending.write(
            outState,
            pendingPeer?.id,
            pendingHostOverride,
            pendingPortOverride,
            pendingResumeCapture,
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleViewIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        resumedNow = false
        tickHandler.removeCallbacks(tickRunnable)
    }

    override fun onResume() {
        super.onResume()
        resumedNow = true
        val prefs = uiPrefs()
        if (prefs.getBoolean(PREF_SENT_TO_APP_INFO, false)) {
            prefs.edit().putBoolean(PREF_SENT_TO_APP_INFO, false).apply()
            if (!InputService.InputBridge.enabled()) {
                remoteHintText = "turn on krapy"
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        if (::remoteBlock.isInitialized) {
            refreshRemoteBlock()
        }
        if (::statusLine.isInitialized) {
            refreshStatus()
        }
        if (::listView.isInitialized) {
            refreshList()
        }
        if (pendingResumeCapture) {
            pendingResumeCapture = false
            val peer = pendingPeer
            if (peer != null) {
                beginCapture(peer, pendingHostOverride, pendingPortOverride)
            }
        }
        refreshConnectedVisibility()
        if (SessionState.mirroring) {
            tickHandler.post(tickRunnable)
        }
        refreshSetupCard()
        maybeMirrorLastPeer(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (Build.VERSION.SDK_INT < 29) return
        if (!SessionBridge.clipboardSync) return
        val send = SessionBridge.sendClipboard ?: return
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return
        if (clip.itemCount < 1) return
        val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
        if (text == MirrorService.lastDesktopClipboard) return
        if (text == MirrorService.lastPhoneClipboardSent) return
        MirrorService.lastPhoneClipboardSent = text
        send(text)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        try {
            if (requestCode == REQ_SCAN && resultCode == RESULT_OK) {
                val uri = data?.getStringExtra("uri")
                if (uri != null) pairUri(uri) else Toast.makeText(this, "no uri", Toast.LENGTH_SHORT).show()
            }
            if (requestCode == REQ_CAPTURE) {
                val peer = pendingPeer
                pendingPeer = null
                if (peer == null) return
                if (resultCode != RESULT_OK || data == null) {
                    clearUsbPrompt()
                    statusLine.text = UserMessages.captureDenied()
                    Toast.makeText(this, UserMessages.captureDenied(), Toast.LENGTH_LONG).show()
                    return
                }
                MirrorService.start(
                    this,
                    peer.id,
                    resultCode,
                    data,
                    pendingHostOverride,
                    pendingPortOverride,
                )
                pendingHostOverride = null
                pendingPortOverride = null
                clearUsbPrompt()
                refreshStatus()
            }
        } catch (t: Throwable) {
            CrashLog.record(this, t, "onActivityResult")
            Toast.makeText(this, t.message ?: "capture failed", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIF) {
            val peer = pendingPeer
            if (peer != null) {
                beginCapture(peer, pendingHostOverride, pendingPortOverride)
            }
        }
        if (requestCode == REQ_AUDIO) {
            val ok = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            val sw = soundSwitch
            if (!ok) {
                sw?.isChecked = false
                SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_SOUND_PC, false).apply()
                Toast.makeText(
                    this,
                    "mic permission is needed to send sound to the PC",
                    Toast.LENGTH_SHORT,
                ).show()
            } else if (sw?.isChecked == true) {
                sendServiceBool(MirrorService.ACTION_SOUND_PC, true)
            }
        }
    }

    private fun startScan() {
        startActivityForResult(Intent(this, ScanActivity::class.java), REQ_SCAN)
    }

    private fun pairFromField() {
        pairUri(uriField.text.toString())
    }

    private fun handleViewIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW) return
        val autoStart = intent.getBooleanExtra("auto_start", false)
        when (uri.host) {
            "pair" -> pairUri(uri.toString())
            "connect" -> connectUri(uri.toString(), autoStart)
        }
    }

    private fun connectUri(raw: String, autoStart: Boolean = false) {
        try {
            val data = Pairing.parseConnect(raw)
            val peer = peers.list().firstOrNull { it.id == data.desktopId }
            if (peer == null) {
                Toast.makeText(
                    this,
                    "this PC isn't paired yet, run krapy connect --usb again",
                    Toast.LENGTH_LONG,
                ).show()
                return
            }
            if (MirrorService.activePeerName != null) {
                stopMirrorService()
            }
            if (data.host == "127.0.0.1" || data.host.equals("localhost", ignoreCase = true)) {
                showUsbPrompt(peer, data.host, data.port, autoStart)
            } else {
                pendingPeer = peer
                pendingHostOverride = data.host
                pendingPortOverride = data.port
                startWhenResumed()
            }
        } catch (e: PairingException) {
            Toast.makeText(this, UserMessages.pairingError(e.message ?: "invalid link"), Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            CrashLog.record(this, t, "connectUri")
            Toast.makeText(this, t.message ?: "connect failed", Toast.LENGTH_LONG).show()
        }
    }

    private fun pairUri(raw: String) {
        try {
            val data = Pairing.parse(raw)
            val peer = peers.fromPairing(data)
            peers.upsert(peer)
            uriField.setText("")
            refreshList()
            statusLine.text = "connecting to ${data.desktopName}…"
            Toast.makeText(this, "paired ${data.desktopName}", Toast.LENGTH_SHORT).show()
            if (MirrorService.activePeerName != null) {
                stopMirrorService()
            }
            pendingPeer = peer
            pendingHostOverride = null
            pendingPortOverride = null
            startWhenResumed()
        } catch (e: PairingException) {
            Toast.makeText(this, UserMessages.pairingError(e.message ?: "invalid link"), Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            CrashLog.record(this, t, "pairUri")
            Toast.makeText(this, t.message ?: "pair failed", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshList() {
        peerRows = peers.list()
        val empty = peerRows.isEmpty()
        emptyCard?.visibility = if (empty) View.VISIBLE else View.GONE
        pairedLabel.visibility = if (empty) View.GONE else View.VISIBLE
        listView.visibility = if (empty) View.GONE else View.VISIBLE
        val adapter = peerAdapter
        if (adapter == null) {
            peerAdapter = PeerAdapter(this, peerRows, textPrimary(), textSecondary()).also { listView.adapter = it }
        } else {
            adapter.update(peerRows)
        }
        refreshStatus()
    }

    private fun refreshStatus() {
        val mirroring = MirrorService.activePeerName
        val base = when {
            SessionState.mirroring && mirroring != null -> "connected"
            mirroring != null -> "mirroring to $mirroring"
            peerRows.isNotEmpty() -> "paired (${peerRows.size} desktop${if (peerRows.size == 1) "" else "s"})"
            else -> getString(R.string.status_idle)
        }
        val problem = MirrorService.lastProblem?.let { UserMessages.connectProblem(it) }
        statusLine.text = if (problem != null) "$base\n$problem" else base
        val mirroringNow = SessionState.mirroring
        if (mirroringNow != wasMirroring) {
            if (mirroringNow) {
                flashStatus(SessionFeedback.Kind.CONNECT)
            } else if (wasMirroring) {
                flashStatus(SessionFeedback.Kind.DISCONNECT)
            }
            wasMirroring = mirroringNow
        }
        refreshConnectedVisibility()
    }

    private fun uiPrefs() = getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)

    private fun isPlayStoreInstall(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                packageManager.getInstallSourceInfo(packageName).installingPackageName == "com.android.vending"
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(packageName) == "com.android.vending"
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshRemoteBlock() {
        remoteBlock.removeAllViews()
        if (InputService.InputBridge.enabled()) {
            remoteBlock.visibility = View.GONE
            return
        }
        remoteBlock.visibility = View.VISIBLE
        remoteBlock.addView(TextView(this).apply {
            text = remoteHintText
            textSize = 13f
            setTextColor(textSecondary())
            setPadding(0, 0, 0, dp(8))
        })
        remoteBlock.addView(secondaryButton("enable remote control") {
            onEnableRemoteControlClicked()
        })
        remoteBlock.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(16),
            )
        })
    }

    private fun onEnableRemoteControlClicked() {
        if (Build.VERSION.SDK_INT < 33 || isPlayStoreInstall()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val message =
            "1. Settings > Apps > krapy (we open it for you).\n" +
            "2. Tap the ⋮ menu (top right) > Allow restricted settings, then confirm with your PIN or fingerprint.\n" +
            "3. Come back here and we open Accessibility: krapy > turn on.\n\n" +
            "Mirroring works without this."
        AlertDialog.Builder(this)
            .setTitle("Allow remote control")
            .setMessage(message)
            .setPositiveButton("Continue") { _, _ ->
                uiPrefs().edit().putBoolean(PREF_SENT_TO_APP_INFO, true).apply()
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    },
                )
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startMirroring(
        peer: Peer,
        hostOverride: String? = null,
        portOverride: Int? = null,
    ) {
        try {
            val preset = PeerPrefs.preset(this, peer.id)
            SessionPrefs.prefs(this).edit().putInt(SessionPrefs.PREF_PRESET, preset).apply()
            updatePresetHighlight(preset)
            beginCapture(peer, hostOverride, portOverride)
        } catch (t: Throwable) {
            CrashLog.record(this, t, "startMirroring")
            Toast.makeText(this, t.message ?: "mirror failed", Toast.LENGTH_LONG).show()
        }
    }

    private fun showUsbPrompt(peer: Peer, host: String, port: Int, autoStart: Boolean) {
        pendingPeer = peer
        pendingHostOverride = host
        pendingPortOverride = port
        clearUsbPrompt()
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        block.addView(TextView(this).apply {
            text = "${peer.name} wants to mirror over USB"
            textSize = 14f
            setTextColor(textPrimary())
        })
        block.addView(primaryButton("Start") {
            beginCapture(peer, host, port)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        usbPromptBlock = block
        (statusLine.parent as? ViewGroup)?.let { parent ->
            val idx = parent.indexOfChild(statusLine)
            parent.addView(block, idx + 1)
        }
        statusLine.text = "${peer.name} wants to mirror over USB"
        if (autoStart) startWhenResumed()
    }

    // starting the capture dialog before the activity is resumed gets dropped on some phones
    private fun startWhenResumed() {
        val peer = pendingPeer ?: return
        if (resumedNow) {
            pendingResumeCapture = false
            beginCapture(peer, pendingHostOverride, pendingPortOverride)
        } else {
            pendingResumeCapture = true
        }
    }

    private fun clearUsbPrompt() {
        usbPromptBlock?.let { block ->
            (block.parent as? ViewGroup)?.removeView(block)
        }
        usbPromptBlock = null
    }

    private fun stopMirrorService() {
        startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_DISCONNECT))
    }

    private fun buildEmptyCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 0, 0, dp(12))
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.empty_title)
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textPrimary())
            })
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.empty_body)
                textSize = 14f
                setTextColor(textSecondary())
                setPadding(0, dp(8), 0, dp(12))
            })
            addView(primaryButton(getString(R.string.scan_qr)) { startScan() }.apply {
                contentDescription = getString(R.string.cd_scan_qr)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            })
        }
    }

    private fun restoreCapturePending(savedInstanceState: Bundle?) {
        val pending = CapturePending.read(savedInstanceState) ?: return
        pendingPeer = peers.list().firstOrNull { it.id == pending.peerId }
        pendingHostOverride = pending.host
        pendingPortOverride = pending.port
        pendingResumeCapture = pending.resumeWhenReady
    }

    private fun buildConnectedCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setStroke(dp(1), getColor(R.color.card_stroke))
                cornerRadius = dp(8).toFloat()
                setColor(getColor(R.color.card_fill))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) }
        }
        connectedTitle = TextView(this).apply {
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textPrimary())
        }
        card.addView(connectedTitle)
        connectedStats = TextView(this).apply {
            textSize = 13f
            setTextColor(textSecondary())
            setPadding(0, dp(4), 0, dp(8))
        }
        card.addView(connectedStats)
        notifOffBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(8))
        }
        notifOffBlock?.addView(TextView(this).apply {
            text =
                "Notifications are off, so pause and disconnect are only here. Turn on"
            textSize = 13f
            setTextColor(textSecondary())
        })
        notifOffBlock?.addView(secondaryButton("Turn on") {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                },
            )
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        })
        card.addView(notifOffBlock)
        card.addView(labelRow("Quality"))
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        presetSmooth = presetChip(presetRow, "Smooth", SessionPrefs.PRESET_SMOOTH, R.string.cd_preset_smooth)
        presetBalanced = presetChip(presetRow, "Balanced", SessionPrefs.PRESET_BALANCED, R.string.cd_preset_balanced)
        presetSharp = presetChip(presetRow, "Sharp", SessionPrefs.PRESET_SHARP, R.string.cd_preset_sharp)
        card.addView(presetRow)
        soundSwitch = toggleRow(card, "Sound on PC") { on ->
            onSoundPcToggled(on)
        }
        wakeSwitch = toggleRow(card, "Keep screen awake") { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_KEEP_AWAKE, on).apply()
            sendServiceBool(MirrorService.ACTION_WAKE, on)
        }
        clipSwitch = toggleRow(card, "Sync clipboard") { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_CLIPBOARD, on).apply()
            sendServiceBool(MirrorService.ACTION_CLIPBOARD, on)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        pauseButton = secondaryButton("Pause") {
            startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_TOGGLE_PAUSE))
        }.apply {
            contentDescription = getString(R.string.cd_pause)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(pauseButton)
        row.addView(secondaryButton("Rotate PC") {
            startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_ROTATE))
        }.apply {
            contentDescription = getString(R.string.cd_rotate_pc)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        })
        card.addView(row)
        card.addView(primaryButton("Disconnect") { stopMirrorService() }.apply {
            contentDescription = getString(R.string.cd_disconnect)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        soundSwitch?.isChecked = SessionPrefs.soundOnPc(this)
        wakeSwitch?.isChecked = SessionPrefs.keepAwake(this)
        clipSwitch?.isChecked = SessionPrefs.clipboardSync(this)
        updatePresetHighlight(SessionPrefs.preset(this))
        return card
    }

    private fun labelRow(text: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textSecondary())
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun toggleRow(parent: LinearLayout, label: String, on: (Boolean) -> Unit): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(2))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(textPrimary())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val sw = Switch(this).apply {
            contentDescription = label
            setOnCheckedChangeListener { _, checked -> on(checked) }
        }
        row.addView(sw)
        parent.addView(row)
        return sw
    }

    private fun presetChip(parent: LinearLayout, label: String, id: Int, cdRes: Int): Button {
        val b = secondaryButton(label) {
            SessionPrefs.prefs(this).edit().putInt(SessionPrefs.PREF_PRESET, id).apply()
            MirrorService.activePeerId?.let { peerId ->
                PeerPrefs.setPreset(this, peerId, id)
            }
            updatePresetHighlight(id)
            startService(
                Intent(this, MirrorService::class.java).apply {
                    action = MirrorService.ACTION_SET_PRESET
                    putExtra(MirrorService.EXTRA_PRESET, id)
                },
            )
        }
        b.contentDescription = getString(cdRes)
        b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(4)
        }
        parent.addView(b)
        return b
    }

    private fun updatePresetHighlight(active: Int) {
        val chips = listOf(
            SessionPrefs.PRESET_SMOOTH to presetSmooth,
            SessionPrefs.PRESET_BALANCED to presetBalanced,
            SessionPrefs.PRESET_SHARP to presetSharp,
        )
        for ((id, btn) in chips) {
            val on = id == active
            btn?.setTextColor(if (on) getColor(R.color.on_accent) else accentColor())
            btn?.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                if (on) setColor(accentColor()) else {
                    setStroke(dp(1), accentColor())
                    setColor(0)
                }
            }
        }
    }

    private fun onSoundPcToggled(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 23 &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
            return
        }
        SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_SOUND_PC, on).apply()
        sendServiceBool(MirrorService.ACTION_SOUND_PC, on)
    }

    private fun sendServiceBool(action: String, on: Boolean) {
        startService(
            Intent(this, MirrorService::class.java).apply {
                this.action = action
                putExtra(MirrorService.EXTRA_BOOL, on)
            },
        )
    }

    private fun refreshConnectedVisibility() {
        val show = SessionState.mirroring && MirrorService.activePeerName != null
        connectedCard?.visibility = if (show) View.VISIBLE else View.GONE
        if (show) refreshConnectedCard()
    }

    private fun refreshConnectedCard() {
        val snap = SessionState.snap
        val name = snap.peerName.ifEmpty { MirrorService.activePeerName ?: "desktop" }
        connectedTitle?.text = getString(R.string.mirroring_to, name)
        connectedStats?.text = "${snap.transport} · ${SessionState.statsLine(snap)}"
        pauseButton?.text = if (snap.paused) "Resume" else "Pause"
        val sound = SessionState.audioOnPc
        if (soundSwitch?.isChecked != sound) soundSwitch?.isChecked = sound
        clipSwitch?.isChecked = SessionBridge.clipboardSync
        notifOffBlock?.visibility =
            if (MirrorService.sessionNotificationsVisible(this)) View.GONE else View.VISIBLE
    }

    private fun beginCapture(
        peer: Peer,
        hostOverride: String? = null,
        portOverride: Int? = null,
    ) {
        try {
            pendingPeer = peer
            pendingHostOverride = hostOverride
            pendingPortOverride = portOverride
            if (Build.VERSION.SDK_INT >= 33 && !notifPermissionAsked) {
                notifPermissionAsked = true
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                    return
                }
            }
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(mgr.createScreenCaptureIntent(), REQ_CAPTURE)
        } catch (t: Throwable) {
            CrashLog.record(this, t, "beginCapture")
            Toast.makeText(this, t.message ?: "capture failed", Toast.LENGTH_LONG).show()
        }
    }

    private fun maybeShowLastCrash() {
        val text = CrashLog.readFile(this) ?: return
        val scroll = TextView(this).apply {
            this.text = text
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            movementMethod = ScrollingMovementMethod()
            setPadding(dp(8), dp(8), dp(8), dp(8))
            maxHeight = dp(280)
        }
        val wrap = android.widget.ScrollView(this).apply {
            addView(scroll)
        }
        AlertDialog.Builder(this)
            .setTitle("krapy crashed last time")
            .setView(wrap)
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("krapy crash", text))
                Toast.makeText(this, "copied", Toast.LENGTH_SHORT).show()
                CrashLog.deleteFile(this)
            }
            .setNegativeButton("Dismiss") { _, _ ->
                CrashLog.deleteFile(this)
            }
            .setCancelable(false)
            .show()
    }

    private fun peerContextMenu(peer: Peer) {
        AlertDialog.Builder(this)
            .setTitle(peer.name)
            .setItems(arrayOf("Rename", "Forget")) { _, which ->
                when (which) {
                    0 -> promptRename(peer)
                    1 -> confirmForget(peer)
                }
            }
            .show()
    }

    private fun promptRename(peer: Peer) {
        val field = EditText(this).apply {
            setText(peer.name)
            setSelection(peer.name.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(field)
            .setPositiveButton("Save") { _, _ ->
                peers.rename(peer.id, field.text.toString())
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmForget(peer: Peer) {
        AlertDialog.Builder(this)
            .setMessage("Forget ${peer.name}?")
            .setPositiveButton("Forget") { _, _ ->
                if (MirrorService.activePeerId == peer.id) {
                    stopMirrorService()
                }
                peers.forget(peer.id)
                PeerPrefs.forget(this, peer.id)
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun buildSetupCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setStroke(dp(1), getColor(R.color.card_stroke))
                cornerRadius = dp(8).toFloat()
                setColor(getColor(R.color.card_fill))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) }
        }
    }

    private fun refreshSetupCard() {
        val card = setupCard ?: return
        if (!SetupChecklist.shouldShowCard(this)) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        card.removeAllViews()
        card.addView(TextView(this).apply {
            text = getString(R.string.setup_title)
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textPrimary())
        })
        for (row in SetupChecklist.rows(this)) {
            val done = row.done
            card.addView(TextView(this).apply {
                text = "${if (done) "✓" else "○"} ${row.title}"
                textSize = 14f
                setTypeface(typeface, if (done) Typeface.NORMAL else Typeface.BOLD)
                setTextColor(if (done) textSecondary() else textPrimary())
                setPadding(0, dp(6), 0, 0)
            })
            card.addView(TextView(this).apply {
                text = row.detail
                textSize = 12f
                setTextColor(textSecondary())
                setPadding(dp(16), 0, 0, dp(4))
            })
            if (!done) {
                card.addView(secondaryButton(openLabel(row.id)) {
                    openSetupItem(row.id)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = dp(4) }
                })
            }
        }
        card.addView(secondaryButton(getString(R.string.setup_dismiss)) {
            SetupChecklist.dismiss(this)
            refreshSetupCard()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
    }

    private fun openLabel(id: SetupChecklist.ItemId): String = when (id) {
        SetupChecklist.ItemId.CAPTURE -> "Open"
        SetupChecklist.ItemId.NOTIFICATIONS -> "Open settings"
        SetupChecklist.ItemId.ACCESSIBILITY -> "Set up"
        SetupChecklist.ItemId.BATTERY -> "Open settings"
    }

    private fun openSetupItem(id: SetupChecklist.ItemId) {
        when (id) {
            SetupChecklist.ItemId.CAPTURE -> {
                Toast.makeText(this, "tap a paired PC below to mirror", Toast.LENGTH_LONG).show()
            }
            SetupChecklist.ItemId.NOTIFICATIONS -> {
                if (Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                }
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    },
                )
            }
            SetupChecklist.ItemId.ACCESSIBILITY -> onEnableRemoteControlClicked()
            SetupChecklist.ItemId.BATTERY -> {
                val pm = getSystemService(POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:$packageName")
                        },
                    )
                }
            }
        }
    }

    private fun shareDiagnostics() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, Diagnostics.buildText(this@MainActivity))
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_diagnostics)))
    }

    private fun flashStatus(kind: SessionFeedback.Kind) {
        statusLine.setTextColor(SessionFeedback.statusTint(kind))
        tickHandler.postDelayed({
            if (::statusLine.isInitialized) {
                statusLine.setTextColor(textSecondary())
            }
        }, 700)
    }

    private fun maybeMirrorLastPeer(intent: Intent?) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_MIRROR_LAST, false)) return
        intent.removeExtra(EXTRA_MIRROR_LAST)
        val peerId = intent.getStringExtra(EXTRA_PEER_ID) ?: LastMirror.peerId(this)
        val peer = peerId?.let { id -> peers.list().firstOrNull { it.id == id } } ?: return
        if (SessionState.mirroring) return
        startMirroring(peer)
    }

    private fun applyWindowInsets(root: ScrollView) {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                val cutout = insets.getInsets(WindowInsets.Type.displayCutout())
                val bottom = max(bars.bottom, ime.bottom)
                v.setPadding(
                    basePadH + max(bars.left, cutout.left),
                    basePadTop + max(bars.top, cutout.top),
                    basePadH + max(bars.right, cutout.right),
                    basePadBottom + bottom,
                )
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { v, insets ->
                val sys = insets.systemWindowInsets
                v.setPadding(
                    basePadH + sys.left,
                    basePadTop + sys.top,
                    basePadH + sys.right,
                    basePadBottom + sys.bottom,
                )
                insets
            }
        }
        root.requestApplyInsets()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun textPrimary(): Int {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.textColorPrimary, tv, true)
        return tv.data
    }

    private fun textSecondary(): Int {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.textColorSecondary, tv, true)
        return tv.data
    }

    private fun accentColor(): Int = getColor(R.color.accent)

    private fun primaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(ColorStateList.valueOf(getColor(R.color.on_accent)))
            background = GradientDrawable().apply {
                setColor(accentColor())
                cornerRadius = dp(8).toFloat()
            }
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClick() }
        }

    private fun secondaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(accentColor())
            background = GradientDrawable().apply {
                setStroke(dp(1), accentColor())
                cornerRadius = dp(8).toFloat()
                setColor(0)
            }
            stateListAnimator = null
            elevation = 0f
            setOnClickListener { onClick() }
        }

    companion object {
        const val EXTRA_MIRROR_LAST = "mirror_last"
        const val EXTRA_PEER_ID = "peer_id"

        private const val REQ_SCAN = 1
        private const val REQ_CAPTURE = 2
        private const val REQ_NOTIF = 3
        private const val REQ_AUDIO = 4
        private const val PREFS_UI = "krapy_ui"
        private const val PREF_SENT_TO_APP_INFO = "sent_to_app_info"
    }
}