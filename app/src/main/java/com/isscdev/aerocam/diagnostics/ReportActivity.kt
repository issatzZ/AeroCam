package com.isscdev.aerocam.diagnostics

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.isscdev.aerocam.R
import com.isscdev.aerocam.ui.applySystemBarPadding

/** Menampilkan seluruh isi laporan sebelum pengguna memutuskan membagikannya. */
class ReportActivity : ComponentActivity() {
    private lateinit var body: TextView
    private lateinit var shareButton: Button
    private lateinit var copyButton: Button
    private var report: String? = null
    private var generation = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_report)
        applySystemBarPadding(findViewById<View>(R.id.reportRoot))
        body = findViewById(R.id.reportText)
        shareButton = findViewById(R.id.reportShare)
        copyButton = findViewById(R.id.reportCopy)
        findViewById<Button>(R.id.reportClose).setOnClickListener { finish() }
        shareButton.setOnClickListener { share() }
        copyButton.setOnClickListener { copy() }
        findViewById<Button>(R.id.reportClear).setOnClickListener {
            CrashLog.clear(applicationContext)
            toast(getString(R.string.report_cleared))
            load()
        }
        load()
    }

    private fun load() {
        report = null
        shareButton.isEnabled = false
        copyButton.isEnabled = false
        body.text = getString(R.string.report_loading)
        val current = ++generation
        val app = applicationContext
        Thread({
            val text = runCatching { DeviceReport.build(app) }
                .getOrElse { "Laporan tidak dapat disusun: ${it.javaClass.simpleName}" }
            runOnUiThread {
                if (!isDestroyed && current == generation) {
                    report = text
                    body.text = text
                    shareButton.isEnabled = true
                    copyButton.isEnabled = true
                }
            }
        }, "device-report").start()
    }

    /** Dikirim lewat aplikasi lain pilihan pengguna; AeroCam sendiri tidak memakai jaringan. */
    private fun share() {
        val text = report ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Laporan AeroCam")
            .putExtra(Intent.EXTRA_TEXT, text)
        try {
            startActivity(Intent.createChooser(send, getString(R.string.report_share)))
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.report_no_app))
        }
    }

    private fun copy() {
        val text = report ?: return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Laporan AeroCam", text))
        toast(getString(R.string.report_copied))
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
