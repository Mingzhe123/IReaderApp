package com.ireader.app.ui.shelf

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ireader.app.data.Book
import com.ireader.app.databinding.ItemBookBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BookAdapter(
    private val onClick: (Book) -> Unit,
    private val onLongClick: (Book) -> Unit
) : RecyclerView.Adapter<BookAdapter.VH>() {

    private val items = ArrayList<Book>()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    fun submit(books: List<Book>) {
        items.clear()
        items.addAll(books)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemBookBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class VH(private val binding: ItemBookBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(book: Book) {
            binding.textTitle.text = book.title
            val meta = if (book.lastReadTime > 0) {
                "读过 · ${dateFormat.format(Date(book.lastReadTime))}"
            } else {
                "${book.chapterCount} 章 · ${formatSize(book.fileSize)}"
            }
            binding.textMeta.text = meta
            binding.root.setOnClickListener { onClick(book) }
            binding.root.setOnLongClickListener {
                onLongClick(book)
                true
            }
        }
    }

    private fun formatSize(size: Long): String {
        val mb = size / 1024.0 / 1024.0
        return if (mb >= 1) String.format(Locale.US, "%.1fMB", mb)
        else String.format(Locale.US, "%.0fKB", size / 1024.0)
    }
}
