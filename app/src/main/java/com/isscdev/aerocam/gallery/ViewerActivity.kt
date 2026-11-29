package com.isscdev.aerocam.gallery

import android.app.Activity
import android.app.AlertDialog
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.isscdev.aerocam.R
import com.isscdev.aerocam.livephoto.FrameSelectActivity
import com.isscdev.aerocam.livephoto.LiveStore
import com.isscdev.aerocam.storage.MediaExporter
import com.isscdev.aerocam.storage.ShareFiles
import com.isscdev.aerocam.ui.applySystemBarPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ViewerActivity : ComponentActivity() {
    private var items: List<MediaItem> = emptyList()
    private var currentUri: Uri? = null
    private var external = false
    private var newestFirst = true
    private var pendingDelete: ArrayList<Uri>? = null
    private var pendingExport: Uri? = null
    private var loading: Job? = null
    private val adapter = PageAdapter()
    private lateinit var pager: ViewPager2
    private lateinit var counter: TextView

    /** Dialog sistem untuk menghapus file yang tidak dimiliki instalasi ini (Android 10+). */
    private val deleteRequest =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            val uris = pendingDelete
            pendingDelete = null
            if (result.resultCode == Activity.RESULT_OK && uris != null) {
                // Android 10 hanya memberi akses, jadi penghapusan harus diulang.
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) delete(uris) else onDeleted(uris)
            }
        }

    private val exportRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val source = pendingExport
            val target = result.data?.data
            pendingExport = null
            if (result.resultCode == Activity.RESULT_OK && source != null && target != null) {
                export(source, target)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_viewer)
        applySystemBarPadding(findViewById(R.id.viewerRoot))

        external = intent.getBooleanExtra(EXTRA_EXTERNAL, false)
        newestFirst = intent.getBooleanExtra(EXTRA_NEWEST, true)
        currentUri = (savedInstanceState?.getString("current") ?: intent.getStringExtra(EXTRA_URI))?.let(Uri::parse)
        pendingDelete = savedInstanceState?.getStringArrayList("delete")
            ?.let { list -> ArrayList(list.map(Uri::parse)) }
        pendingExport = savedInstanceState?.getString("export")?.let(Uri::parse)

        counter = findViewById(R.id.counter)
        pager = findViewById(R.id.pager)
        pager.adapter = adapter
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                items.getOrNull(position)?.let { currentUri = it.uri }
                updateCounter()
                updateLiveBar()
            }
        })

        findViewById<Button>(R.id.closeButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.shareButton).setOnClickListener {
            current()?.let { pickPart(it, R.string.share, true) { uri, video -> share(uri, video) } }
        }
        findViewById<Button>(R.id.exportButton).setOnClickListener {
            current()?.let { pickPart(it, R.string.export, false) { uri, video -> chooseExportTarget(uri, video) } }
        }
        findViewById<Button>(R.id.motionButton).setOnClickListener {
            current()?.motion?.let { play(it.video) }
        }
        findViewById<Button>(R.id.frameButton).setOnClickListener {
            val motion = current()?.motion ?: return@setOnClickListener
            startActivity(
                Intent(this, FrameSelectActivity::class.java)
                    .setData(motion.video)
                    .putExtra(FrameSelectActivity.EXTRA_STILL_US, motion.link.stillUs)
                    .putExtra(FrameSelectActivity.EXTRA_DURATION_US, motion.link.durationUs)
            )
        }
        val deleteButton = findViewById<Button>(R.id.deleteButton)
        deleteButton.visibility = if (external) View.GONE else View.VISIBLE
        deleteButton.setOnClickListener { current()?.let(::confirmDelete) }
    }

    override fun onStart() {
        super.onStart()
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("current", currentUri?.toString())
        pendingDelete?.let { list ->
            outState.putStringArrayList("delete", ArrayList(list.map { it.toString() }))
        }
        outState.putString("export", pendingExport?.toString())
    }

    private fun current(): MediaItem? = items.getOrNull(pager.currentItem)

    private fun reload(fallbackIndex: Int = 0) {
        val uri = currentUri
        if (external) {
            if (items.isEmpty() && uri != null) {
                show(listOf(MediaItem(uri, intent.getBooleanExtra(EXTRA_VIDEO, false), 0, 0)), 0)
            }
            return
        }
        val app = applicationContext
        val order = newestFirst
        loading?.cancel()
        loading = lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { MediaRepository.load(app, order) }.getOrDefault(emptyList())
            }
            if (list.isEmpty()) {
                finish()
                return@launch
            }
            val found = list.indexOfFirst { it.uri == currentUri }
            show(list, if (found >= 0) found else fallbackIndex.coerceIn(0, list.lastIndex))
        }
    }

    private fun show(list: List<MediaItem>, index: Int) {
        items = list
        currentUri = list[index].uri
        @Suppress("NotifyDataSetChanged")
        adapter.notifyDataSetChanged()
        pager.setCurrentItem(index, false)
        updateCounter()
        updateLiveBar()
    }

    private fun updateCounter() {
        counter.text = if (items.size > 1) "${pager.currentItem + 1} / ${items.size}" else ""
    }

    private fun updateLiveBar() {
        findViewById<View>(R.id.liveBar).visibility =
            if (current()?.motion != null) View.VISIBLE else View.GONE
    }

    private fun play(uri: Uri) {
        startActivity(Intent(this, VideoPlayerActivity::class.java).setData(uri))
    }

    /**
     * Untuk Live Photo, tanyakan bagian yang dipakai. [forShare] menentukan apakah
     * klip privat perlu dibungkus FileProvider.
     */
    private fun pickPart(item: MediaItem, title: Int, forShare: Boolean, action: (Uri, Boolean) -> Unit) {
        val motion = item.motion ?: return action(item.uri, item.isVideo)
        val packed = motion.link.photoName.endsWith("_MP.jpg")
        val options = mutableListOf<Pair<String, () -> Unit>>()
        options += getString(R.string.as_photo) to {
            if (packed) withStill(item, forShare, action) else action(item.uri, false)
        }
        if (packed) options += getString(R.string.as_motion) to { action(item.uri, false) }
        options += getString(R.string.as_video) to {
            val file = File(motion.video.path!!)
            action(if (forShare) ShareFiles.contentUri(this, file) else motion.video, true)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(options.map { it.first }.toTypedArray()) { _, i -> options[i].second() }
            .show()
    }

    private fun withStill(item: MediaItem, forShare: Boolean, action: (Uri, Boolean) -> Unit) {
        val app = applicationContext
        val name = item.name.removeSuffix("_MP.jpg") + ".jpg"
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { ShareFiles.still(app, item.uri, name) }.getOrNull()
            }
            if (file == null) toast(getString(R.string.export_failed))
            else action(if (forShare) ShareFiles.contentUri(app, file) else Uri.fromFile(file), false)
        }
    }

    private fun share(uri: Uri, video: Boolean) {
        val type = contentResolver.getType(uri) ?: if (video) "video/*" else "image/*"
        val send = Intent(Intent.ACTION_SEND)
            .setType(type)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        try {
            startActivity(Intent.createChooser(send, getString(R.string.share)))
        } catch (e: Exception) {
            toast(getString(R.string.share_failed))
        }
    }

    /** Export = menyalin file asli ke lokasi pilihan pengguna, tanpa kompresi ulang. */
    private fun chooseExportTarget(uri: Uri, video: Boolean) {
        val type = contentResolver.getType(uri) ?: if (video) "video/mp4" else "image/jpeg"
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
            ?: uri.lastPathSegment?.takeIf { uri.scheme == "file" }
            ?: if (video) "AeroCam.mp4" else "AeroCam.jpg"
        pendingExport = uri
        try {
            exportRequest.launch(
                Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(type)
                    .putExtra(Intent.EXTRA_TITLE, name)
            )
        } catch (e: Exception) {
            toast(getString(R.string.export_failed))
        }
    }

    private fun export(source: Uri, target: Uri) {
        val app = applicationContext
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { MediaExporter.copy(app, source, target) }
            toast(getString(if (ok) R.string.export_done else R.string.export_failed))
        }
    }

    private fun confirmDelete(item: MediaItem) {
        AlertDialog.Builder(this)
            .setTitle(if (item.isVideo) R.string.delete_video else R.string.delete_photo)
            .setMessage(if (item.motion != null) R.string.delete_live_message else R.string.delete_message)
            .setPositiveButton(R.string.delete) { _, _ ->
                delete(listOf(item.uri))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun delete(uris: List<Uri>) {
        try {
            // File yang sudah tidak ada mengembalikan 0; cukup satu berhasil untuk menyegarkan daftar.
            var removed = 0
            uris.forEach { removed += contentResolver.delete(it, null, null) }
            if (removed > 0) onDeleted(uris) else toast(getString(R.string.delete_failed))
        } catch (e: SecurityException) {
            val sender: IntentSender? = runCatching {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                        MediaStore.createDeleteRequest(contentResolver, uris).intentSender
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException ->
                        e.userAction.actionIntent.intentSender
                    else -> null
                }
            }.getOrNull()
            if (sender == null) {
                toast(getString(R.string.delete_failed))
            } else {
                pendingDelete = ArrayList(uris)
                deleteRequest.launch(IntentSenderRequest.Builder(sender).build())
            }
        } catch (e: Exception) {
            toast(getString(R.string.delete_failed))
        }
    }

    private fun onDeleted(uris: List<Uri>) {
        // Berdasarkan URI yang dihapus, bukan halaman aktif, agar tidak salah membuang klip.
        val store = LiveStore.get(this)
        val links = store.all()
        uris.forEach { uri ->
            val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
            if (id != null && links[id] != null) store.remove(id)
        }
        val index = pager.currentItem
        currentUri = null
        reload(index)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private class Page(view: View) : RecyclerView.ViewHolder(view) {
        val image: ZoomImageView = view.findViewById(R.id.pageImage)
        val play: ImageButton = view.findViewById(R.id.playButton)
        var job: Job? = null
    }

    private inner class PageAdapter : RecyclerView.Adapter<Page>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Page =
            Page(LayoutInflater.from(parent.context).inflate(R.layout.item_page, parent, false))

        override fun onBindViewHolder(holder: Page, position: Int) {
            val item = items[position]
            holder.job?.cancel()
            holder.image.setImageDrawable(null)
            holder.image.zoomEnabled = !item.isVideo
            holder.play.visibility = if (item.isVideo) View.VISIBLE else View.GONE
            holder.play.setOnClickListener {
                startActivity(
                    Intent(this@ViewerActivity, VideoPlayerActivity::class.java)
                        .setData(item.uri)
                )
            }
            val app = applicationContext
            val metrics = resources.displayMetrics
            // Cukup tajam untuk zoom, dibatasi agar hemat RAM.
            val side = (maxOf(metrics.widthPixels, metrics.heightPixels) * 3 / 2).coerceAtMost(3072)
            holder.job = lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    if (item.isVideo) Images.thumbnail(app, item.uri, 720) else Images.photo(app, item.uri, side)
                }
                holder.image.setImageBitmap(bitmap)
            }
        }

        override fun onViewRecycled(holder: Page) {
            holder.job?.cancel()
            holder.image.setImageDrawable(null)
        }
    }

    companion object {
        const val EXTRA_URI = "uri"
        const val EXTRA_NEWEST = "newest"
        private const val EXTRA_EXTERNAL = "external"
        private const val EXTRA_VIDEO = "video"

        /** Untuk media dari Photo Picker: hanya lihat, bagikan, dan export. */
        fun external(context: Context, uri: Uri, video: Boolean): Intent =
            Intent(context, ViewerActivity::class.java)
                .setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(EXTRA_URI, uri.toString())
                .putExtra(EXTRA_EXTERNAL, true)
                .putExtra(EXTRA_VIDEO, video)
    }
}
