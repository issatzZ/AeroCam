package com.isscdev.aerocam.gallery

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.isscdev.aerocam.R
import com.isscdev.aerocam.ui.applySystemBarPadding
import com.isscdev.aerocam.utils.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class GalleryActivity : ComponentActivity() {
    private var items: List<MediaItem> = emptyList()
    private var newestFirst = true
    private var loading: Job? = null
    private val adapter = GridAdapter()
    /** Saat grid digulir cepat, paling banyak tiga thumbnail didekode bersamaan. */
    private val decodeGate = Semaphore(3)
    private lateinit var empty: TextView
    private lateinit var sortButton: Button

    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val video = contentResolver.getType(uri)?.startsWith("video") == true
            startActivity(ViewerActivity.external(this, uri, video))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gallery)
        applySystemBarPadding(findViewById(R.id.galleryRoot))
        newestFirst = savedInstanceState?.getBoolean("newest") ?: true
        empty = findViewById(R.id.emptyText)
        sortButton = findViewById(R.id.sortButton)

        val grid = findViewById<RecyclerView>(R.id.mediaGrid)
        val cell = 120 * resources.displayMetrics.density
        grid.layoutManager = GridLayoutManager(this, (resources.displayMetrics.widthPixels / cell).toInt().coerceAtLeast(3))
        grid.adapter = adapter

        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        findViewById<Button>(R.id.pickButton).setOnClickListener {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        }
        sortButton.setOnClickListener {
            newestFirst = !newestFirst
            reload()
        }
    }

    override fun onStart() {
        super.onStart()
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("newest", newestFirst)
    }

    private fun reload() {
        sortButton.text = getString(if (newestFirst) R.string.sort_newest else R.string.sort_oldest)
        loading?.cancel()
        val app = applicationContext
        val order = newestFirst
        loading = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { MediaRepository.load(app, order) } }
            if (result.isFailure) Toast.makeText(app, R.string.gallery_failed, Toast.LENGTH_SHORT).show()
            val loaded = result.getOrDefault(emptyList())
            // Tidak ada perubahan: biarkan grid agar thumbnail tidak berkedip.
            if (loaded != items) {
                items = loaded
                @Suppress("NotifyDataSetChanged")
                adapter.notifyDataSetChanged()
            }
            empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.thumb)
        val badge: TextView = view.findViewById(R.id.badge)
        var job: Job? = null
    }

    private inner class GridAdapter : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_media, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.job?.cancel()
            val cached = Images.cache.get("${item.uri}@320")
            holder.image.setImageBitmap(cached)
            val live = item.motion != null
            holder.badge.visibility = if (item.isVideo || live) View.VISIBLE else View.GONE
            holder.badge.text =
                if (live) getString(R.string.live_badge) else Format.duration(item.durationMs * 1_000_000L)
            holder.itemView.contentDescription = getString(
                when {
                    live -> R.string.live_photo
                    item.isVideo -> R.string.mode_video
                    else -> R.string.mode_photo
                }
            )
            val app = applicationContext
            holder.job = if (cached != null) null else lifecycleScope.launch {
                val bitmap = decodeGate.withPermit {
                    withContext(Dispatchers.IO) { Images.thumbnail(app, item.uri, 320) }
                }
                holder.image.setImageBitmap(bitmap)
            }
            holder.itemView.setOnClickListener {
                startActivity(
                    Intent(this@GalleryActivity, ViewerActivity::class.java)
                        .putExtra(ViewerActivity.EXTRA_URI, item.uri.toString())
                        .putExtra(ViewerActivity.EXTRA_NEWEST, newestFirst)
                )
            }
        }

        override fun onViewRecycled(holder: Holder) {
            holder.job?.cancel()
            holder.image.setImageDrawable(null)
        }
    }
}
