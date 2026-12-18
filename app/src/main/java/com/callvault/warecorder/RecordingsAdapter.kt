package com.callvault.warecorder

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.callvault.warecorder.databinding.ItemRecordingBinding
import java.io.File

class RecordingsAdapter(
    private val onPlayToggle: (File) -> Unit,
    private val onShare: (File) -> Unit,
    private val onDelete: (File) -> Unit
) : RecyclerView.Adapter<RecordingsAdapter.ViewHolder>() {

    private val items = mutableListOf<RecordingItem>()
    private var playingPath: String? = null

    fun submitList(newItems: List<RecordingItem>, currentlyPlayingPath: String?) {
        items.clear()
        items.addAll(newItems)
        playingPath = currentlyPlayingPath
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemRecordingBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], items[position].file.absolutePath == playingPath)
    }

    override fun getItemCount(): Int = items.size

    inner class ViewHolder(private val binding: ItemRecordingBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: RecordingItem, isPlaying: Boolean) {
            binding.tvTitle.text = item.title
            binding.tvMeta.text = item.metadata
            binding.btnPlay.text = if (isPlaying) "Stop" else "Play"

            binding.btnPlay.setOnClickListener { onPlayToggle(item.file) }
            binding.btnShare.setOnClickListener { onShare(item.file) }
            binding.btnDelete.setOnClickListener { onDelete(item.file) }
        }
    }
}
