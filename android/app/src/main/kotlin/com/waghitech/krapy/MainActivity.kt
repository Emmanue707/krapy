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
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.AdapterView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.view.View.MeasureSpec
import kotlin.math.min

class MainActivity : Activity() {
    private lateinit var peers: Peers
    private lateinit var listView: ListView
    private lateinit var statusDot: View
    private lateinit var statusTitle: TextView
    private lateinit var statusSubtitle: TextView
    private lateinit var primaryBtn: Button
    private lateinit var mirroringRow: LinearLayout
    private lateinit var reconnectBlock: LinearLayout
    private lateinit var reconnectName: TextView
    private lateinit var reconnectWhen: TextView
    private lateinit var peersSection: LinearLayout
    private lateinit var pasteLinkView: TextView
    private lateinit var setupTip: LinearLayout
    private lateinit var settingsPanel: LinearLayout
    private lateinit var settingsToggle: LinearLayout
    private var peerRows: List<Peer> = emptyList()
    private var peerAdapter: PeerAdapter? = null
    private var pendingPeer: Peer? = null
    private var pendingHostOverride: String? = null
    private var pendingPortOverride: Int? = null
    private var pendingResumeCapture = false
    private var resumedNow = false
    private var usbPromptBlock: LinearLayout? = null
    private var pauseButton: Button? = null
    private var notifPermissionAsked = false
    private var presetSmooth: Button? = null
    private var presetBalanced: Button? = null
    private var presetSharp: Button? = null
    private var autoReconnectSwitch: Switch? = null
    private var soundSwitch: Switch? = null
    private var wakeSwitch: Switch? = null
    private var clipSwitch: Switch? = null
    private var settingsOpen = false
    private var wasMirroring = false
    private var forceIdle = false
    private val tickHandler = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (resumedNow) {
                refreshStatus()
                if (SessionState.mirroring) {
                    tickHandler.postDelayed(this, 1000)
                }
            }
        }
    }
    private val padScreen by lazy { dp(24) }
    private val padBlock by lazy { dp(16) }
    private val maxContentW by lazy { dp(560) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        peers = Peers(this)
        val content = buildContent()
        val hWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addView(content)
        }
        val scroll = ScrollView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            isFillViewport = true
            addView(hWrap)
        }
        applyWindowInsets(scroll)
        setContentView(scroll)
        restoreCapturePending(savedInstanceState)
        maybeShowLastCrash()
        refreshStatus()
        listView.onItemClickListener = AdapterView.OnItemClickListener { _, _, pos, _ ->
            val row = peersForList()
            if (pos in row.indices) startMirroring(row[pos])
        }
        refreshList()
        refreshSetupTip()
        handleViewIntent(intent)
        maybeMirrorLastPeer(intent)
    }

    private fun buildContent(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        col.post {
            val w = resources.displayMetrics.widthPixels
            col.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                width = min(maxContentW, w - padScreen * 2)
            }
        }
        col.addView(headerBlock())
        col.addView(
            statusCard(),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = padBlock },
        )
        reconnectBlock = buildReconnectBlock()
        col.addView(reconnectBlock)
        peersSection = buildPeersSection()
        col.addView(peersSection)
        setupTip = buildSetupTip()
        col.addView(setupTip)
        primaryBtn = primaryButton(getString(R.string.action_scan_connect)) { onPrimaryAction() }
        col.addView(
            primaryBtn.apply {
                contentDescription = getString(R.string.cd_scan_qr)
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = padBlock },
        )
        mirroringRow = buildMirroringRow()
        col.addView(mirroringRow)
        pasteLinkView = pasteLink()
        col.addView(
            pasteLinkView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) },
        )
        val settings = buildSettings()
        col.addView(settings)
        col.setPadding(padScreen, padScreen, padScreen, padScreen)
        return col
    }

    private fun headerBlock(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.app_title)
                textSize = 25f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            })
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.app_subtitle)
                textSize = 14f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(4), 0, 0)
            })
        }

    private fun statusCard(): LinearLayout {
        val card = cardShell()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                marginEnd = dp(12)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(R.color.text_secondary))
            }
            contentDescription = getString(R.string.cd_status_dot)
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusTitle = TextView(this).apply {
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
        }
        statusSubtitle = TextView(this).apply {
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(4), 0, 0)
        }
        texts.addView(statusTitle)
        texts.addView(statusSubtitle)
        row.addView(statusDot)
        row.addView(texts)
        card.addView(row)
        return card
    }

    private fun buildSetupTip(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = cardBg()
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = padBlock }
        }

    private fun usbPlaceholder(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

    private fun buildReconnectBlock(): LinearLayout {
        val card = cardShell()
        card.addView(TextView(this).apply {
            text = getString(R.string.reconnect_title)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_secondary))
        })
        reconnectName = TextView(this).apply {
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, dp(4), 0, 0)
        }
        reconnectWhen = TextView(this).apply {
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(2), 0, dp(12))
        }
        card.addView(reconnectName)
        card.addView(reconnectWhen)
        card.addView(secondaryButton(getString(R.string.action_connect)) {
            lastUsedPeer()?.let { startMirroring(it) }
        })
        card.visibility = View.GONE
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = padBlock }
        return card
    }

    private fun buildPeersSection(): LinearLayout {
        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = padBlock }
        }
        block.addView(TextView(this).apply {
            text = getString(R.string.your_pcs)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, 0, 0, dp(8))
        })
        val listCard = cardShell()
        listView = object : ListView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val expand = MeasureSpec.makeMeasureSpec(1 shl 20, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, expand)
            }
        }.apply {
            divider = null
            isNestedScrollingEnabled = false
            setPadding(0, 0, 0, 0)
        }
        listCard.addView(listView)
        block.addView(listCard)
        return block
    }

    private fun buildMirroringRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        pauseButton = secondaryButton(getString(R.string.action_pause)) {
            startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_TOGGLE_PAUSE))
        }.apply {
            contentDescription = getString(R.string.cd_pause)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(pauseButton)
        row.addView(secondaryButton(getString(R.string.action_rotate_pc)) {
            startService(Intent(this, MirrorService::class.java).setAction(MirrorService.ACTION_ROTATE))
        }.apply {
            contentDescription = getString(R.string.cd_rotate_pc)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        })
        return row
    }

    private fun pasteLink(): TextView =
        TextView(this).apply {
            text = getString(R.string.paste_link)
            textSize = 14f
            setTextColor(accentColor())
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { showPasteDialog() }
        }

    private fun buildSettings(): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = padBlock }
        }
        settingsToggle = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setOnClickListener {
                settingsOpen = !settingsOpen
                settingsPanel.visibility = if (settingsOpen) View.VISIBLE else View.GONE
                (getChildAt(1) as TextView).text = if (settingsOpen) "▾" else "▸"
            }
            addView(TextView(this@MainActivity).apply {
                text = getString(R.string.settings)
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(this@MainActivity).apply {
                text = "▸"
                textSize = 16f
                setTextColor(getColor(R.color.text_secondary))
            })
        }
        settingsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        autoReconnectSwitch = toggleRow(settingsPanel, getString(R.string.setting_auto_reconnect)) { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_AUTO_RECONNECT, on).apply()
        }.also { it.isChecked = SessionPrefs.autoReconnect(this) }
        settingsPanel.addView(TextView(this).apply {
            text = getString(R.string.setting_quality)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(8), 0, dp(4))
        })
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        presetSmooth = presetChip(presetRow, getString(R.string.preset_smooth), SessionPrefs.PRESET_SMOOTH, R.string.cd_preset_smooth)
        presetBalanced = presetChip(presetRow, getString(R.string.preset_balanced), SessionPrefs.PRESET_BALANCED, R.string.cd_preset_balanced)
        presetSharp = presetChip(presetRow, getString(R.string.preset_sharp), SessionPrefs.PRESET_SHARP, R.string.cd_preset_sharp)
        settingsPanel.addView(presetRow)
        soundSwitch = toggleRow(settingsPanel, getString(R.string.setting_sound_pc)) { on ->
            onSoundPcToggled(on)
        }
        wakeSwitch = toggleRow(settingsPanel, getString(R.string.setting_keep_awake)) { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_KEEP_AWAKE, on).apply()
            sendServiceBool(MirrorService.ACTION_WAKE, on)
        }
        clipSwitch = toggleRow(settingsPanel, getString(R.string.setting_clipboard)) { on ->
            SessionPrefs.prefs(this).edit().putBoolean(SessionPrefs.PREF_CLIPBOARD, on).apply()
            sendServiceBool(MirrorService.ACTION_CLIPBOARD, on)
        }
        settingsPanel.addView(secondaryButton(getString(R.string.setting_remote_control)) {
            onEnableRemoteControlClicked()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        settingsPanel.addView(secondaryButton(getString(R.string.setting_share_diagnostics)) {
            shareDiagnostics()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        })
        settingsPanel.addView(TextView(this).apply {
            text = getString(R.string.version_label, versionName())
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(12), 0, 0)
        })
        soundSwitch?.isChecked = SessionPrefs.soundOnPc(this)
        wakeSwitch?.isChecked = SessionPrefs.keepAwake(this)
        clipSwitch?.isChecked = SessionPrefs.clipboardSync(this)
        updatePresetHighlight(SessionPrefs.preset(this))
        wrap.addView(settingsToggle)
        wrap.addView(settingsPanel)
        return wrap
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
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        refreshStatus()
        refreshList()
        if (pendingResumeCapture) {
            pendingResumeCapture = false
            val peer = pendingPeer
            if (peer != null) {
                beginCapture(peer, pendingHostOverride, pendingPortOverride)
            }
        }
        if (SessionState.mirroring) {
            tickHandler.post(tickRunnable)
        }
        refreshSetupTip()
        maybeMirrorLastPeer(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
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
                if (uri != null) pairUri(uri) else Toast.makeText(this, getString(R.string.no_uri), Toast.LENGTH_SHORT).show()
            }
            if (requestCode == REQ_CAPTURE) {
                val peer = pendingPeer
                pendingPeer = null
                if (peer == null) return
                if (resultCode != RESULT_OK || data == null) {
                    clearUsbPrompt()
                    applyStatusError(UserMessages.captureDenied())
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
                forceIdle = false
                refreshStatus()
            }
        } catch (t: Throwable) {
            CrashLog.record(this, t, "onActivityResult")
            Toast.makeText(this, getString(R.string.status_error_generic), Toast.LENGTH_LONG).show()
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
                Toast.makeText(this, getString(R.string.mic_denied), Toast.LENGTH_SHORT).show()
            } else if (sw?.isChecked == true) {
                sendServiceBool(MirrorService.ACTION_SOUND_PC, true)
            }
        }
    }

    private fun onPrimaryAction() {
        if (SessionState.mirroring || pendingPeer != null || MirrorService.activePeerName != null) {
            forceIdle = true
            stopMirrorService()
            pendingPeer = null
            refreshStatus()
        } else {
            startScan()
        }
    }

    private fun startScan() {
        startActivityForResult(Intent(this, ScanActivity::class.java), REQ_SCAN)
    }

    private fun showPasteDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.paste_link_hint)
            setSingleLine()
            minHeight = dp(48)
        }
        val error = TextView(this).apply {
            textSize = 13f
            setTextColor(getColor(R.color.error))
            visibility = View.GONE
            setPadding(0, dp(4), 0, 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
            addView(error)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.paste_link_title))
            .setView(box)
            .setPositiveButton(getString(R.string.action_connect)) { _, _ ->
                val text = input.text.toString().trim().lineSequence().first().trim()
                if (text.isEmpty()) return@setPositiveButton
                try {
                    Pairing.validateAny(text)
                    pairUri(text)
                } catch (e: PairingException) {
                    error.text = getString(R.string.paste_link_invalid)
                    error.visibility = View.VISIBLE
                }
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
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
                    UserMessages.pairingError("pair again"),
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
                forceIdle = false
                startWhenResumed()
            }
        } catch (e: PairingException) {
            Toast.makeText(this, UserMessages.pairingError(e.message ?: "invalid link"), Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            CrashLog.record(this, t, "connectUri")
            Toast.makeText(this, getString(R.string.status_error_generic), Toast.LENGTH_LONG).show()
        }
    }

    private fun pairUri(raw: String) {
        try {
            val data = Pairing.parse(raw)
            val peer = peers.fromPairing(data)
            peers.upsert(peer)
            refreshList()
            forceIdle = false
            Toast.makeText(this, getString(R.string.paired_toast, data.desktopName), Toast.LENGTH_SHORT).show()
            if (MirrorService.activePeerName != null) {
                stopMirrorService()
            }
            pendingPeer = peer
            pendingHostOverride = null
            pendingPortOverride = null
            refreshStatus()
            startWhenResumed()
        } catch (e: PairingException) {
            Toast.makeText(this, UserMessages.pairingError(e.message ?: "invalid link"), Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            CrashLog.record(this, t, "pairUri")
            Toast.makeText(this, getString(R.string.status_error_generic), Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshList() {
        peerRows = peers.list()
        refreshReconnectBlock()
        if (peerAdapter == null) {
            peerAdapter = PeerAdapter(
                this,
                peersForList(),
                getColor(R.color.text_primary),
                getColor(R.color.text_secondary),
            ) { peerContextMenu(it) }.also { listView.adapter = it }
        }
        refreshStatus()
    }

    private fun refreshStatus() {
        if (forceIdle) {
            applyIdleStatus()
            updateActionRow()
            updatePeersListVisibility()
            return
        }
        val problem = MirrorService.lastProblem
        val peerName = statusPeerName()
        when {
            problem != null && !SessionState.mirroring && pendingPeer == null -> applyStatusError(
                UserMessages.connectProblem(problem).lineSequence().first(),
            )
            MirrorService.isReconnecting && peerName != null -> applyReconnecting(peerName)
            SessionState.mirroring && peerName != null -> applyMirroring(peerName)
            pendingPeer != null || pendingResumeCapture -> applyConnecting(peerName ?: pendingPeer?.name ?: "PC")
            else -> applyIdleStatus()
        }
        val mirroringNow = SessionState.mirroring
        if (mirroringNow != wasMirroring) {
            if (mirroringNow) {
                flashStatus(SessionFeedback.Kind.CONNECT)
            } else if (wasMirroring) {
                flashStatus(SessionFeedback.Kind.DISCONNECT)
            }
            wasMirroring = mirroringNow
        }
        if (!SessionState.mirroring && !forceIdle && MirrorService.activePeerName == null) {
            forceIdle = false
        }
        updateActionRow()
        refreshReconnectBlock()
        updatePeersListVisibility()
    }

    private fun updatePeersListVisibility() {
        val listPeers = peersForList()
        peersSection.visibility = if (listPeers.isNotEmpty()) View.VISIBLE else View.GONE
        peerAdapter?.update(listPeers)
    }

    private fun statusPeerName(): String? {
        val snap = SessionState.snap
        if (snap.peerName.isNotEmpty()) return snap.peerName
        return MirrorService.activePeerName ?: pendingPeer?.name
    }

    private fun applyIdleStatus() {
        setStatusDot(getColor(R.color.text_secondary), getString(R.string.status_not_connected))
        statusTitle.text = getString(R.string.status_not_connected)
        statusSubtitle.text = getString(R.string.status_idle_hint)
        statusSubtitle.visibility = View.VISIBLE
    }

    private fun applyConnecting(name: String) {
        setStatusDot(getColor(R.color.warning), getString(R.string.status_connecting, name))
        statusTitle.text = getString(R.string.status_connecting, name)
        statusSubtitle.visibility = View.GONE
    }

    private fun applyMirroring(name: String) {
        setStatusDot(getColor(R.color.success), getString(R.string.status_mirroring, name))
        statusTitle.text = getString(R.string.status_mirroring, name)
        statusSubtitle.text = getString(R.string.status_mirroring_hint)
        statusSubtitle.visibility = View.VISIBLE
        val snap = SessionState.snap
        pauseButton?.text = if (snap.paused) getString(R.string.action_resume) else getString(R.string.action_pause)
        val sound = SessionState.audioOnPc
        if (soundSwitch?.isChecked != sound) soundSwitch?.isChecked = sound
        clipSwitch?.isChecked = SessionBridge.clipboardSync
    }

    private fun applyReconnecting(name: String) {
        setStatusDot(getColor(R.color.warning), getString(R.string.status_reconnecting, name))
        statusTitle.text = getString(R.string.status_reconnecting, name)
        statusSubtitle.visibility = View.GONE
    }

    private fun applyStatusError(msg: String) {
        setStatusDot(getColor(R.color.error), msg)
        statusTitle.text = msg
        statusSubtitle.visibility = View.GONE
    }

    private fun setStatusDot(color: Int, stateLabel: String) {
        (statusDot.background as? GradientDrawable)?.setColor(color)
        statusDot.contentDescription = "${getString(R.string.cd_status_dot)}: $stateLabel"
    }

    private fun updateActionRow() {
        val active = !forceIdle && (SessionState.mirroring || pendingPeer != null ||
            MirrorService.activePeerName != null || MirrorService.isReconnecting)
        pasteLinkView.visibility = if (active) View.GONE else View.VISIBLE
        if (active) {
            primaryBtn.text = getString(R.string.action_stop_mirroring)
            primaryBtn.contentDescription = getString(R.string.cd_disconnect)
            stylePrimaryButton(primaryBtn, getColor(R.color.error), getColor(R.color.on_accent))
            mirroringRow.visibility = if (SessionState.mirroring) View.VISIBLE else View.GONE
        } else {
            primaryBtn.text = getString(R.string.action_scan_connect)
            primaryBtn.contentDescription = getString(R.string.cd_scan_qr)
            stylePrimaryButton(primaryBtn, accentColor(), getColor(R.color.on_accent))
            mirroringRow.visibility = View.GONE
        }
    }

    private fun refreshReconnectBlock() {
        val peer = lastUsedPeer()
        val show = !SessionState.mirroring && !forceIdle && peer != null &&
            peerRows.isNotEmpty() && usedBefore(peer)
        if (!show) {
            reconnectBlock.visibility = View.GONE
            return
        }
        reconnectBlock.visibility = View.VISIBLE
        reconnectName.text = peer!!.name
        val at = PeerPrefs.lastConnectedAtMs(this, peer.id)
        reconnectWhen.text = if (at > 0L) {
            getString(
                R.string.last_used_time,
                PmTime.formatLastUsedFriendly(at, System.currentTimeMillis()),
            )
        } else {
            ""
        }
    }

    private fun usedBefore(peer: Peer): Boolean =
        PeerPrefs.lastConnectedAtMs(this, peer.id) > 0L ||
            LastMirror.peerId(this) == peer.id

    private fun lastUsedPeer(): Peer? {
        val all = peers.list()
        if (all.isEmpty()) return null
        val id = LastMirror.peerId(this)
        if (id != null) {
            all.firstOrNull { it.id == id }?.let { return it }
        }
        return all.maxByOrNull { PeerPrefs.lastConnectedAtMs(this, it.id) }
    }

    private fun peersForList(): List<Peer> {
        var list = peerRows
        mirroringActivePeerId()?.let { id -> list = list.filter { it.id != id } }
        val showReconnect = reconnectBlock.visibility == View.VISIBLE
        if (showReconnect || list.size >= 2) {
            lastUsedPeer()?.let { last -> list = list.filter { it.id != last.id } }
        }
        return list
    }

    private fun mirroringActivePeerId(): String? {
        if (forceIdle) return null
        val active = SessionState.mirroring || pendingPeer != null ||
            MirrorService.activePeerName != null || MirrorService.isReconnecting
        if (!active) return null
        MirrorService.activePeerId?.let { return it }
        pendingPeer?.id?.let { return it }
        val name = MirrorService.activePeerName?.takeIf { it.isNotEmpty() }
            ?: SessionState.snap.peerName.takeIf { it.isNotEmpty() }
        if (name != null) {
            peerRows.firstOrNull { it.name == name }?.let { return it.id }
        }
        return null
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

    private fun onEnableRemoteControlClicked() {
        if (Build.VERSION.SDK_INT < 33 || isPlayStoreInstall()) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.remote_control_title))
            .setMessage(getString(R.string.remote_control_message))
            .setPositiveButton(getString(R.string.action_continue)) { _, _ ->
                uiPrefs().edit().putBoolean(PREF_SENT_TO_APP_INFO, true).apply()
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    },
                )
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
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
            forceIdle = false
            beginCapture(peer, hostOverride, portOverride)
        } catch (t: Throwable) {
            CrashLog.record(this, t, "startMirroring")
            Toast.makeText(this, getString(R.string.status_error_generic), Toast.LENGTH_LONG).show()
        }
    }

    private fun showUsbPrompt(peer: Peer, host: String, port: Int, autoStart: Boolean) {
        pendingPeer = peer
        pendingHostOverride = host
        pendingPortOverride = port
        clearUsbPrompt()
        val card = cardShell()
        card.addView(TextView(this).apply {
            text = getString(R.string.usb_prompt_title, peer.name)
            textSize = 16f
            setTextColor(getColor(R.color.text_primary))
        })
        card.addView(primaryButton(getString(R.string.usb_prompt_start)) {
            beginCapture(peer, host, port)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        })
        usbPromptBlock = card
        val parent = setupTip.parent as ViewGroup
        val idx = parent.indexOfChild(setupTip)
        parent.addView(card, idx + 1, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = padBlock })
        applyConnecting(peer.name)
        if (autoStart) startWhenResumed()
    }

    private fun startWhenResumed() {
        val peer = pendingPeer ?: return
        refreshStatus()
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

    private fun restoreCapturePending(savedInstanceState: Bundle?) {
        val pending = CapturePending.read(savedInstanceState) ?: return
        pendingPeer = peers.list().firstOrNull { it.id == pending.peerId }
        pendingHostOverride = pending.host
        pendingPortOverride = pending.port
        pendingResumeCapture = pending.resumeWhenReady
    }

    private fun toggleRow(parent: LinearLayout, label: String, on: (Boolean) -> Unit): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            minimumHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(getColor(R.color.text_primary))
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
        if (on &&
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

    private fun beginCapture(
        peer: Peer,
        hostOverride: String? = null,
        portOverride: Int? = null,
    ) {
        try {
            pendingPeer = peer
            pendingHostOverride = hostOverride
            pendingPortOverride = portOverride
            refreshStatus()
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
            Toast.makeText(this, getString(R.string.status_error_generic), Toast.LENGTH_LONG).show()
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
        val wrap = ScrollView(this).apply { addView(scroll) }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.crash_title))
            .setView(wrap)
            .setPositiveButton(getString(R.string.crash_copy)) { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("krapy crash", text))
                Toast.makeText(this, getString(R.string.crash_copy), Toast.LENGTH_SHORT).show()
                CrashLog.deleteFile(this)
            }
            .setNegativeButton(getString(R.string.crash_dismiss)) { _, _ ->
                CrashLog.deleteFile(this)
            }
            .setCancelable(false)
            .show()
    }

    private fun peerContextMenu(peer: Peer) {
        AlertDialog.Builder(this)
            .setTitle(peer.name)
            .setItems(arrayOf(getString(R.string.peer_rename), getString(R.string.peer_forget))) { _, which ->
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
            .setTitle(getString(R.string.rename_title))
            .setView(field)
            .setPositiveButton(getString(R.string.action_save)) { _, _ ->
                peers.rename(peer.id, field.text.toString())
                refreshList()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun confirmForget(peer: Peer) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.peer_forget_confirm, peer.name))
            .setPositiveButton(getString(R.string.peer_forget)) { _, _ ->
                if (MirrorService.activePeerId == peer.id) {
                    forceIdle = true
                    stopMirrorService()
                }
                peers.forget(peer.id)
                PeerPrefs.forget(this, peer.id)
                refreshList()
            }
            .setNegativeButton(getString(R.string.action_cancel), null)
            .show()
    }

    private fun refreshSetupTip() {
        if (!SetupChecklist.shouldShowCard(this)) {
            setupTip.visibility = View.GONE
            return
        }
        val row = SetupChecklist.rows(this).firstOrNull { !it.done } ?: run {
            setupTip.visibility = View.GONE
            return
        }
        setupTip.visibility = View.VISIBLE
        setupTip.removeAllViews()
        setupTip.addView(TextView(this).apply {
            text = row.title
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
        })
        setupTip.addView(TextView(this).apply {
            text = row.detail
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(4), 0, dp(8))
        })
        val rowBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rowBtns.addView(secondaryButton(openLabel(row.id)) {
            openSetupItem(row.id)
        })
        rowBtns.addView(secondaryButton(setupDismissLabel(row.id)) {
            SetupChecklist.dismiss(this)
            refreshSetupTip()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
        })
        setupTip.addView(rowBtns)
    }

    private fun openLabel(id: SetupChecklist.ItemId): String = when (id) {
        SetupChecklist.ItemId.NOTIFICATIONS -> getString(R.string.setup_turn_on)
        SetupChecklist.ItemId.ACCESSIBILITY -> getString(R.string.setting_remote_control)
        SetupChecklist.ItemId.BATTERY -> getString(R.string.open_settings)
    }

    private fun setupDismissLabel(id: SetupChecklist.ItemId): String = when (id) {
        SetupChecklist.ItemId.NOTIFICATIONS -> getString(R.string.setup_not_now)
        else -> getString(R.string.setup_dismiss)
    }

    private fun openSetupItem(id: SetupChecklist.ItemId) {
        when (id) {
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
        statusTitle.setTextColor(SessionFeedback.statusTint(kind))
        tickHandler.postDelayed({
            if (::statusTitle.isInitialized) {
                statusTitle.setTextColor(getColor(R.color.text_primary))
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

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun cardShell(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(20), dp(20), dp(20), dp(20))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

    private fun cardBg(): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(getColor(R.color.card_fill))
        }

    private fun applyWindowInsets(root: ScrollView) {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                val cutout = insets.getInsets(WindowInsets.Type.displayCutout())
                val bottom = maxOf(bars.bottom, ime.bottom)
                v.setPadding(
                    maxOf(bars.left, cutout.left),
                    maxOf(bars.top, cutout.top),
                    maxOf(bars.right, cutout.right),
                    bottom,
                )
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            root.setOnApplyWindowInsetsListener { v, insets ->
                val sys = insets.systemWindowInsets
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
                insets
            }
        }
        root.requestApplyInsets()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun accentColor(): Int = getColor(R.color.accent)

    private fun primaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            stylePrimaryButton(this, accentColor(), getColor(R.color.on_accent))
            setOnClickListener { onClick() }
        }

    private fun stylePrimaryButton(btn: Button, fill: Int, text: Int) {
        btn.setTextColor(ColorStateList.valueOf(text))
        btn.background = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(16).toFloat()
        }
        btn.stateListAnimator = null
        btn.elevation = 0f
    }

    private fun secondaryButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(accentColor())
            background = GradientDrawable().apply {
                setStroke(dp(1), getColor(R.color.divider))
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