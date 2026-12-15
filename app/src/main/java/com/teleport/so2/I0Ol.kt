package com.teleport.so2

import com.teleport.so2.p4.*

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Isolated Crash Recovery Screen (v259):
 * Runs in `:err` process so even a fatal main-process crash presents a clean
 * recovery screen with sanitized log export to Download/Teleport/teleport_crash_*.txt & one-tap restart.
 */
class I0Ol : Activity() {

    companion object {
        @JvmField val I1l0: String = StrVault.d(26818, byteArrayOf(-22,-20,25,7,-34,-95,91,56,97,91,20,-120,41,7))
    }

    private var exportedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val rawReport = intent?.getStringExtra(I1l0).orEmpty()
            .ifBlank { StrVault.d(16028, byteArrayOf(95,16,-3,2,91,81,-39,105,-13,32,-43,123,43,85,99,-87,60,-113,-88,36,67,64,83,47,34,123,-100,-20,-27,57,112,-89,-74,-90,54,90,-78,94,100,113,16,-83,0,74,-11,71,71,-86,62,-57,119,101,0,44,-41,20,80,110,65,-105,-118,44,79,-21,29,-124,-119,-124,-59,117,-41,-122,-28,-23,-47,-101,-74,103)) }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor(StrVault.d(46457, byteArrayOf(-106,-103,-47,94,-8,96,93))))
            setPadding(dp(20), dp(36), dp(20), dp(28))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(StrVault.d(27850, byteArrayOf(-80,119,20,63,74,120,-118))))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.argb(65, 56, 189, 248))
            }
        }

        card.addView(TextView(this).apply {
            text = StrVault.d(2687, byteArrayOf(57,-119,24,-29,-2,-9,-17,37,126,-65,116,-72,108,95,51,77,-36,110,1,-70,-33,10,64,-25,-93,-120,-10,97,-57,109,-106,-2,85,35))
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        card.addView(TextView(this).apply {
            text = StrVault.d(29954, byteArrayOf(-5,-57,86,-123,-3,102,-82,-39,100,-89,121,-33,-111,4,79,-14,-4,66,-47,-112,101,80,89,-14,42,-56,-77,75,34,122,-23,-4,30,-57,-9,-87,-104,15,58,39,77,15,17,21,114,70,-121,-90,-12,-1,-30,-65,84,106,-9,120,-105,-91,-95,75,-128,115,-27,-92,-36,62,-2,64,-107,20,101,-108,99,-9,71,-112,-39,-21,-90,-6,56,-66,1,21,-118,124,-120,-26,-69,-53,92,-27,-54,-40,65,-115,5,72,-66,82,-99,109,17,-45,-67,-93,-26,-42,7,104,118,7,-79,-59,-78,-20,63,-94,96,-17,-127,-52,-58,26,-6,122,70,-4,47,-19,-37,-25,14,-55,122,-119,57,-74,-100,54,124,16,-85))
            setTextColor(Color.argb(195, 210, 224, 244))
            textSize = 12f
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6); bottomMargin = dp(12)
        })

        val scroll = ScrollView(this).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(StrVault.d(39499, byteArrayOf(-11,79,-47,121,83,-9,-98))))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.argb(40, 255, 255, 255))
            }
        }
        val reportTv = TextView(this).apply {
            text = rawReport
            setTextColor(Color.argb(230, 200, 226, 255))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
        }
        scroll.addView(reportTv)
        card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)).apply {
            bottomMargin = dp(10)
        })

        val statusTv = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor(StrVault.d(7774, byteArrayOf(-109,78,-124,-70,-96,84,102))))
            textSize = 11.5f
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        }
        card.addView(statusTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        fun makeBtn(label: String, bgHex: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(bgHex))
                    cornerRadius = dp(16).toFloat()
                }
                setOnClickListener { onClick() }
            }
        }

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(makeBtn(StrVault.d(7787, byteArrayOf(-23,111,-100,-109,-26,-71,-117,-43,7,106,60,-74,112,-25,29,-14,113,-113,-110,99,-104,-21,59,-71,-30)), StrVault.d(27520, byteArrayOf(-94,-46,107,50,-5,18,-7))) {
            val res = SafeDiagLogger.exportRawTextToDownloads(this, rawReport, StrVault.d(29728, byteArrayOf(73,-88,13,-53,3,115,111,3,29,82,75,101,-45,-1,-40)))
            if (res.ok) {
                exportedOnce = true
                val msg = (StrVault.d(42653, byteArrayOf(12,114,-6,-79,-109,104,-120,-125,-48,113,13,9,-63,116,35,-122,-107,-39,8,59,-44,14,-3,26)) + ((res.displayPath).toString()))
                statusTv.text = msg
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                SafeDiagLogger.launchShareSheet(this, res)
            } else {
                Toast.makeText(this, (StrVault.d(63152, byteArrayOf(-68,-120,94,61,-44,-112,-86,-47,75,-86,101,-55,-88,9)) + ((res.error).toString())), Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })

        actionRow.addView(makeBtn(StrVault.d(48148, byteArrayOf(37,125,45,109,49,-45,59,84,-126,-94,113,-123,-80,-119,118,-2,84,89,-55,-17,-60,35,83,35,118,-42,-80)), StrVault.d(57451, byteArrayOf(-8,115,-33,107,-95,-72,-15))) {
            val res = SafeDiagLogger.exportRawTextToDownloads(this, rawReport, StrVault.d(38905, byteArrayOf(-39,-66,-28,-55,15,24,-118,89,-56,66,91,79,-9,-44,5)))
            if (res.ok) {
                exportedOnce = true
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText(StrVault.d(29485, byteArrayOf(93,46,1,-51,-63,38,103,117,15,-73,-100,73,-64,7,-106,91)), res.exportedText))
                }
                val msg = (StrVault.d(27269, byteArrayOf(-56,-97,67,-67,-19,-6,5,-54,-17,-10,114,16,21,97,-28,96,27,10,28,94,111,78,-68,79)) + ((res.displayPath).toString()))
                statusTv.text = msg
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, (StrVault.d(51940, byteArrayOf(1,91,-72,66,118,108,104,-16,19,21,56,66,85,-27)) + ((res.error).toString())), Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(actionRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        card.addView(makeBtn(StrVault.d(49281, byteArrayOf(27,57,-119,4,-120,-100,-111,-25,121,20,-84,-87,33,39,-50,-119,49,73,62,-58,92,-113,91,-124,27,38,92,59,49,-118,-98,121,101,-107,50,83,14,-98,85,-114)), StrVault.d(35026, byteArrayOf(-26,-91,48,-37,-118,45,62))) {
            runCatching {
                val restart = Intent(this, Il0O::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(restart)
            }
            finish()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)
    }
}
