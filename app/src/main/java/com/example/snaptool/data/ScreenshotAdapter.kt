package com.example.snaptool.data

import android.annotation.SuppressLint
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.snaptool.databinding.ItemScreenshotBinding

class ScreenshotAdapter(
    private val onClick: (Uri) -> Unit,
    private val onLongClick: (Uri) -> Unit
) : RecyclerView.Adapter<ScreenshotAdapter.Holder>() {

    private var items: List<Screenshot> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Screenshot>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemScreenshotBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.thumbnail.clipToOutline = true
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    inner class Holder(private val binding: ItemScreenshotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: Screenshot) {
            ThumbnailLoader.load(binding.thumbnail, item.uri)
            binding.root.setOnClickListener { onClick(item.uri) }
            binding.root.setOnLongClickListener {
                onLongClick(item.uri)
                true
            }
        }
    }
}
