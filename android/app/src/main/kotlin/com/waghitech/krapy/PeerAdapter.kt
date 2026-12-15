package com.waghitech.krapy

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class PeerAdapter(
    private val context: Context,
    private var rows: List<Peer>,
    private val primary: Int,
    private val secondary: Int,
    private val onMenu: (Peer) -> Unit,
) : BaseAdapter() {

    fun update(next: List<Peer>) {
        rows = next
        notifyDataSetChanged()
    }

    override fun getCount(): Int = rows.size
    override fun getItem(position: Int): Peer = rows[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = convertView as? LinearLayout ?: newRow()
        val peer = rows[position]
        (row.getChildAt(0) as LinearLayout).let { textCol ->
            (textCol.getChildAt(0) as TextView).text = peer.name
            val sub = textCol.getChildAt(1) as TextView
            val whenMs = PeerPrefs.lastConnectedAtMs(context, peer.id)
            if (whenMs > 0L) {
                sub.text = context.getString(
                    R.string.last_used_time,
                    PmTime.formatLastUsedFriendly(whenMs, System.currentTimeMillis()),
                )
                sub.visibility = View.VISIBLE
            } else {
                sub.visibility = View.GONE
            }
        }
        (row.getChildAt(1) as Button).apply {
            contentDescription = context.getString(R.string.peer_menu_cd, peer.name)
            setOnClickListener { onMenu(peer) }
        }
        row.contentDescription = context.getString(R.string.cd_peer_row, peer.name)
        return row
    }

    private fun newRow(): LinearLayout {
        val dm = context.resources.displayMetrics
        val pad = (12 * dm.density).toInt()
        val minTouch = (48 * dm.density).toInt()
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(primary)
            })
            addView(TextView(context).apply {
                textSize = 13f
                setTextColor(secondary)
            })
        }
        val menu = Button(context).apply {
            text = "⋮"
            isAllCaps = false
            textSize = 18f
            minWidth = minTouch
            minHeight = minTouch
            setTextColor(primary)
            background = GradientDrawable().apply {
                setColor(0)
                cornerRadius = (8 * dm.density)
            }
            stateListAnimator = null
            elevation = 0f
            contentDescription = ""
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = minTouch
            setPadding(pad, pad / 2, pad / 2, pad / 2)
            addView(textCol)
            addView(menu)
        }
    }
}