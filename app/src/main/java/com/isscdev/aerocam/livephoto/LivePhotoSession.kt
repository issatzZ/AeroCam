package com.isscdev.aerocam.livephoto

import android.content.Context
import android.net.Uri

enum class LiveResult {
    SAVED,
    SAVED_NO_AUDIO,
    /** Live berfungsi di AeroCam, tetapi file Motion Photo tidak bisa dibuat. */
    SAVED_UNPACKED,
    STILL_SCENE,
    FAILED
}

/**
 * Menggabungkan dua hasil asinkron (foto dan klip). Foto utama sudah tersimpan
 * lebih dulu, jadi kegagalan klip tidak pernah menghilangkan foto.
 * Semua metode dipanggil di main thread.
 */
class LivePhotoSession(
    private val context: Context,
    private val auto: Boolean,
    private val onResult: (LiveResult) -> Unit
) {
    private var photo: Uri? = null
    private var clip: LiveClip? = null
    private var clipArrived = false
    private var finished = false

    fun photoSaved(uri: Uri?) {
        if (uri == null) return discard(LiveResult.FAILED)
        photo = uri
        combine()
    }

    fun clipReady(result: LiveClip?) {
        clip = result
        clipArrived = true
        combine()
    }

    fun photoFailed() {
        finished = true
        clip = null
    }

    private fun discard(result: LiveResult) {
        if (finished) return
        finished = true
        clip = null
        onResult(result)
    }

    private fun combine() {
        val uri = photo ?: return
        if (finished || !clipArrived) return
        val ready = clip ?: return discard(LiveResult.FAILED)
        if (auto && !ready.hasMotion) return discard(LiveResult.STILL_SCENE)
        finished = true
        clip = null
        LivePhotoSaver.save(context, uri, ready, onResult)
    }
}
