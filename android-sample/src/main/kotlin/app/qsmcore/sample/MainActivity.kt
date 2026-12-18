package app.qsmcore.sample

import android.app.Activity
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.SeekBar
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.qsmcore.QsmCore
import app.qsmcore.android.Media3Controller
import app.qsmcore.android.resolvingAudioSource
import app.qsmcore.android.toDeferredMediaItem
import app.qsmcore.catalog.Track
import app.qsmcore.lyrics.Lyrics
import app.qsmcore.playback.RepeatMode
import app.qsmcore.sample.databinding.ActivityMainBinding
import app.qsmcore.sample.databinding.QueueRowBinding
import demo.demoCore
import java.io.File
import java.util.Locale
import kotlinx.coroutines.*

class MainActivity : Activity(), Player.Listener {
    private data class Prepared(val track: Track, val item: MediaItem, val lyrics: Lyrics)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var ui: ActivityMainBinding
    private lateinit var player: ExoPlayer
    private lateinit var controls: Media3Controller
    private lateinit var core: QsmCore
    private var rows = emptyList<QueueRowBinding>()
    private var queue = emptyList<List<Prepared>>()
    private var ticker: Job? = null
    private var searchJob: Job? = null
    private var dragging = false
    private var pendingRestore: Bundle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.version.text = BuildConfig.VERSION_NAME
        ui.play.isEnabled = false
        ui.search.isEnabled = false
        ui.progress.isEnabled = false
        pendingRestore = savedInstanceState
        load(savedInstanceState)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun createPlayer() {
        val sources = core.resolvingAudioSource(FileDataSource.Factory()) { _, uri ->
            uri.scheme == "file" && File(uri.path.orEmpty()).canonicalFile.parentFile == File(cacheDir, "music").canonicalFile
        }
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sources))
            .build()
        controls = Media3Controller(player)
        player.addListener(this)
    }

    private fun load(saved: Bundle?): Job = scope.launch {
        ui.title.setText(R.string.loading)
        ui.title.isClickable = false
        try {
            // Queue stable IDs. The loader asks the provider for a file only when needed.
            val (registry, prepared) = withContext(Dispatchers.IO) {
                val sdk = demoCore(File(cacheDir, "music"))
                sdk to sdk.search("QsmCore").hits.map { hit ->
                    (listOf(hit.primary) + hit.alternatives).map { track ->
                        Prepared(track, track.toDeferredMediaItem("audio/wav"), sdk.lyrics(track.key))
                    }
                }
            }
            core = registry
            if (!::player.isInitialized) createPlayer()
            queue = prepared
            val items = queue.map { it.first().item }.toMutableList()
            if (saved?.getBoolean("archive") == true) items[0] = queue.first().last().item
            controls.load(items, saved?.getInt("index") ?: 0, saved?.getLong("position") ?: 0L, autoplay = false)
            controls.repeatMode = RepeatMode.entries[saved?.getInt("repeat") ?: RepeatMode.All.ordinal]
            controls.shuffle = saved?.getBoolean("shuffle") == true
            showQueue()
            bindControls()
            pendingRestore = null
            render()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ui.title.setText(R.string.failed)
            ui.title.setOnClickListener { load(saved) }
        }
    }

    private fun showQueue() {
        ui.tracks.removeAllViews()
        rows = queue.mapIndexed { index, versions ->
            val track = versions.first().track
            QueueRowBinding.inflate(layoutInflater, ui.tracks, true).apply {
                art.piece = index
                name.text = track.title
                time.text = timeLabel(track.durationMs)
                providers.setText(if (versions.size > 1) R.string.two_sources else R.string.studio)
                root.setOnClickListener { controls.playAt(index) }
            }
        }
    }

    private fun bindControls() {
        ui.play.isEnabled = true
        ui.play.setOnClickListener {
            if (controls.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null) {
                controls.pause()
            } else controls.play()
        }
        ui.previous.setOnClickListener { controls.previous() }
        ui.next.setOnClickListener { controls.next() }
        ui.repeat.setOnClickListener { controls.cycleRepeat() }
        ui.shuffle.setOnClickListener { controls.shuffle = !controls.shuffle }
        ui.source.setOnClickListener {
            val options = queue.getOrNull(controls.currentIndex) ?: return@setOnClickListener
            val other = options.firstOrNull { it.item.mediaId != player.currentMediaItem?.mediaId }
            other?.let { controls.replaceCurrent(it.item) }
        }
        ui.progress.isEnabled = true
        ui.progress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                controls.seekTo(bar.progress.toLong())
            }
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (!fromUser) return
                ui.elapsed.text = timeLabel(value.toLong())
                if (!dragging) controls.seekTo(value.toLong())
            }
        })
        ui.search.isEnabled = true
        ui.search.setOnClickListener { showSearch(ui.query.visibility != View.VISIBLE) }
        ui.query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(text: Editable?) { filter(text.toString()) }
        })
    }

    private fun showSearch(open: Boolean) {
        val keyboard = getSystemService(InputMethodManager::class.java)
        ui.heading.visibility = if (open) View.GONE else View.VISIBLE
        ui.query.visibility = if (open) View.VISIBLE else View.GONE
        ui.search.setImageResource(if (open) R.drawable.close else R.drawable.search)
        ui.search.contentDescription = getString(if (open) R.string.close_search else R.string.search)
        if (open) {
            ui.query.requestFocus()
            keyboard.showSoftInput(ui.query, 0)
        } else {
            ui.query.setText("")
            keyboard.hideSoftInputFromWindow(ui.query.windowToken, 0)
        }
    }

    private fun filter(query: String) {
        searchJob?.cancel()
        searchJob = scope.launch {
            val matches = if (query.isBlank()) null else core.search(query).hits.map { it.primary.key }.toSet()
            rows.forEachIndexed { i, row ->
                val include = matches == null || queue[i].first().track.key in matches
                row.root.visibility = if (include) View.VISIBLE else View.GONE
            }
            ui.empty.visibility = if (matches?.isEmpty() == true) View.VISIBLE else View.GONE
        }
    }

    override fun onEvents(player: Player, events: Player.Events) = render()

    private fun current(): Prepared? = queue.getOrNull(controls.currentIndex)
        ?.firstOrNull { it.item.mediaId == player.currentMediaItem?.mediaId }

    private fun render() {
        val selected = current() ?: return
        val index = controls.currentIndex
        val canSwap = queue[index].size > 1
        val provider = getString(if (selected.track.key.provider == "archive") R.string.archive else R.string.studio)
        val active = controls.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
        ui.play.contentDescription = getString(if (active) R.string.pause else R.string.play)
        ui.play.setImageResource(if (active) R.drawable.pause else R.drawable.play)
        ui.next.isEnabled = player.hasNextMediaItem()
        ui.next.alpha = if (ui.next.isEnabled) 1f else .35f
        ui.title.text = selected.track.title
        ui.cover.piece = index
        ui.source.text = provider
        ui.source.isEnabled = canSwap
        ui.source.visibility = View.VISIBLE
        ui.source.contentDescription = if (canSwap) getString(R.string.choose_source, provider) else provider
        ui.source.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (canSwap) R.drawable.swap else 0, 0)
        ui.source.setTextColor(getColor(if (canSwap) R.color.accent else R.color.muted))
        ui.duration.text = timeLabel(selected.track.durationMs)
        ui.progress.max = selected.track.durationMs.toInt()
        ui.shuffle.contentDescription = getString(if (controls.shuffle) R.string.shuffle_on else R.string.shuffle_off)
        ui.shuffle.isSelected = controls.shuffle
        ui.shuffle.imageTintList = tint(controls.shuffle)
        val repeat = controls.repeatMode
        ui.repeat.contentDescription = getString(when (repeat) {
            RepeatMode.Off -> R.string.repeat_off
            RepeatMode.All -> R.string.repeat_all
            RepeatMode.One -> R.string.repeat_one
        })
        ui.repeat.setImageResource(if (repeat == RepeatMode.One) R.drawable.repeat_one else R.drawable.repeat)
        ui.repeat.isSelected = repeat != RepeatMode.Off
        ui.repeat.imageTintList = tint(ui.repeat.isSelected)
        rows.forEachIndexed { i, row ->
            row.root.isSelected = i == index
            row.name.setTextColor(getColor(if (i == index) R.color.accent else R.color.ink))
            row.current.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        updatePosition()
    }

    private fun tint(on: Boolean) = ColorStateList.valueOf(getColor(if (on) R.color.accent else R.color.muted))

    private fun updatePosition() {
        val song = current() ?: return
        val time = if (dragging) ui.progress.progress.toLong() else controls.positionMs
        if (!dragging) ui.progress.progress = time.toInt()
        val elapsed = timeLabel(time)
        if (ui.elapsed.text != elapsed) ui.elapsed.text = elapsed
        if (player.playerError != null) {
            ui.lyric.setText(R.string.failed)
            ui.lyric.setOnClickListener { controls.play() }
        } else {
            ui.lyric.isClickable = false
            val lyrics = song.lyrics
            val line = lyrics.lines.getOrNull(lyrics.indexAt(time))?.text.orEmpty()
            if (ui.lyric.text != line) ui.lyric.text = line
        }
    }

    private fun timeLabel(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)

    override fun onStart() {
        super.onStart()
        ticker = scope.launch {
            while (isActive) {
                if (::player.isInitialized && (player.isPlaying || dragging)) updatePosition()
                delay(200)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingRestore?.let { outState.putAll(it); return }
        if (queue.isEmpty()) return
        outState.putInt("index", controls.currentIndex.coerceAtLeast(0))
        outState.putLong("position", controls.positionMs)
        outState.putBoolean("archive", controls.items.firstOrNull()?.mediaId?.startsWith("archive:") == true)
        outState.putInt("repeat", controls.repeatMode.ordinal)
        outState.putBoolean("shuffle", controls.shuffle)
    }

    override fun onStop() {
        ticker?.cancel()
        if (::controls.isInitialized) controls.pause()
        super.onStop()
    }

    override fun onDestroy() {
        scope.cancel()
        if (::player.isInitialized) {
            player.removeListener(this)
            player.release()
        }
        super.onDestroy()
    }
}
