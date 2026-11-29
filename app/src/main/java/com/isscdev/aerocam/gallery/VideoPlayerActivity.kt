package com.isscdev.aerocam.gallery

import android.os.Bundle
import android.view.WindowManager
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import com.isscdev.aerocam.R
import com.isscdev.aerocam.ui.applySystemBarPadding

/** Pemutar berbasis VideoView bawaan Android: tanpa library tambahan. */
class VideoPlayerActivity : ComponentActivity() {
    private lateinit var video: VideoView
    private var position = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_video)
        applySystemBarPadding(findViewById(R.id.videoRoot))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        position = savedInstanceState?.getInt("position") ?: 0
        video = findViewById(R.id.video)

        val uri = intent.data ?: return finish()
        val controller = MediaController(this)
        controller.setAnchorView(video)
        video.setMediaController(controller)
        video.setOnPreparedListener { controller.show() }
        video.setOnCompletionListener {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(0)
        }
        video.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, R.string.video_failed, Toast.LENGTH_SHORT).show()
            finish()
            true
        }
        video.setVideoURI(uri)
    }

    override fun onResume() {
        super.onResume()
        video.seekTo(position)
        video.start()
    }

    override fun onPause() {
        position = video.currentPosition
        video.pause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("position", position)
    }
}
