package com.ireader.app.ui.reader

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ireader.app.data.Chapter
import com.ireader.app.databinding.ItemChapterBinding

class ChapterAdapter(
    private val chapters: List<Chapter>,
    private val currentIndex: Int,
    private val accentColor: Int,
    private val normalColor: Int,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<ChapterAdapter.VH>() {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemChapterBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(chapters[position])

    override fun getItemCount(): Int = chapters.size

    inner class VH(private val binding: ItemChapterBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(chapter: Chapter) {
            val isCurrent = chapter.index == currentIndex
            binding.textChapterItem.text = chapter.title
            binding.textChapterItem.setTextColor(if (isCurrent) accentColor else normalColor)
            binding.textChapterItem.typeface =
                if (isCurrent) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            binding.root.setOnClickListener { onClick(chapter.index) }
        }
    }
}
