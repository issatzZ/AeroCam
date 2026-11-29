package com.isscdev.aerocam.livephoto

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.isscdev.aerocam.R
import com.isscdev.aerocam.storage.MediaStorage
import com.isscdev.aerocam.ui.applySystemBarPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Memilih frame dari klip dan menyimpannya sebagai foto baru. Foto utama tidak
 * ditimpa karena resolusi frame klip jauh lebih rendah.
 */
class FrameSelectActivity : ComponentActivity() {
    // Satu thread: MediaMetadataRetriever tidak aman dipakai bersamaan.
    private val worker = Executors.newSingleThreadExecutor()
    private val dispatcher = worker.asCoroutineDispatcher()
    private val retriever = MediaMetadataRetriever()
    private var frame: Bitmap? = null
    private var loading: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_frame_select)
        applySystemBarPadding(findViewById(R.id.frameRoot))
        val uri: Uri = intent.data ?: return finish()
        val stillUs = intent.getLongExtra(EXTRA_STILL_US, 0)
        val durationUs = intent.getLongExtra(EXTRA_DURATION_US, 0).coerceAtLeast(1)

        val image = findViewById<ImageView>(R.id.framePreview)
        val label = findViewById<TextView>(R.id.frameLabel)
        val slider = findViewById<SeekBar>(R.id.frameSlider)
        val save = findViewById<Button>(R.id.frameSave)
        save.isEnabled = false
        slider.max = (durationUs / 1000).toInt()
        slider.progress = savedInstanceState?.getInt("position") ?: (stillUs / 1000).toInt()

        worker.execute { runCatching { retriever.setDataSource(applicationContext, uri) } }

        fun show(positionMs: Int) {
            loading?.cancel()
            save.isEnabled = false
            loading = lifecycleScope.launch {
                val bitmap = withContext(dispatcher) {
                    runCatching {
                        retriever.getFrameAtTime(positionMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                    }.getOrNull()
                }
                if (bitmap != null) {
                    frame = bitmap
                    image.setImageBitmap(bitmap)
                    label.text = getString(R.string.frame_info, positionMs / 1000f, bitmap.width, bitmap.height)
                    save.isEnabled = true
                }
            }
        }

        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) show(progress)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        findViewById<Button>(R.id.frameBack).setOnClickListener { finish() }
        save.setOnClickListener {
            val bitmap = frame ?: return@setOnClickListener
            save.isEnabled = false
            val app = applicationContext
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { MediaStorage(app).publishFrame(bitmap) }.isSuccess
                }
                Toast.makeText(app, if (ok) R.string.frame_saved else R.string.frame_failed, Toast.LENGTH_SHORT)
                    .show()
                if (ok) finish() else save.isEnabled = true
            }
        }
        show(slider.progress)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        findViewById<SeekBar>(R.id.frameSlider)?.let { outState.putInt("position", it.progress) }
    }

    override fun onDestroy() {
        worker.execute { runCatching { retriever.release() } }
        worker.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_STILL_US = "still_us"
        const val EXTRA_DURATION_US = "duration_us"
    }
}
