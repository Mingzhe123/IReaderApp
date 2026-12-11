package com.ireader.app.ui.shelf

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.ireader.app.App
import com.ireader.app.R
import com.ireader.app.data.Book
import com.ireader.app.databinding.ActivityShelfBinding
import com.ireader.app.engine.TxtImporter
import com.ireader.app.ui.reader.ReaderActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ShelfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShelfBinding
    private val repository get() = (application as App).repository
    private lateinit var adapter: BookAdapter

    private val pickFile = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importBook(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShelfBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        adapter = BookAdapter(
            onClick = { book ->
                startActivity(
                    Intent(this, ReaderActivity::class.java)
                        .putExtra(ReaderActivity.EXTRA_BOOK_ID, book.id)
                )
            },
            onLongClick = { book -> confirmDelete(book) }
        )
        binding.recyclerBooks.layoutManager = GridLayoutManager(this, 3)
        binding.recyclerBooks.adapter = adapter

        loadBooks()
    }

    override fun onResume() {
        super.onResume()
        loadBooks()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, MENU_IMPORT, 0, getString(R.string.import_book))
            .setIcon(R.drawable.ic_add)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == MENU_IMPORT) {
            // 部分文件管理器不按 text/plain 过滤，故放开类型由导入流程自行处理
            pickFile.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun loadBooks() {
        val books = repository.getAllBooks()
        adapter.submit(books)
        binding.textEmpty.visibility = if (books.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun importBook(uri: Uri) {
        binding.layoutImporting.visibility = View.VISIBLE
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val displayName = queryDisplayName(uri)
                    TxtImporter.import(
                        this@ShelfActivity,
                        repository,
                        uri,
                        displayName
                    )
                }
            }
            binding.layoutImporting.visibility = View.GONE
            result.onSuccess {
                loadBooks()
                startActivity(
                    Intent(this@ShelfActivity, ReaderActivity::class.java)
                        .putExtra(ReaderActivity.EXTRA_BOOK_ID, it.bookId)
                )
            }.onFailure { e ->
                AlertDialog.Builder(this@ShelfActivity)
                    .setMessage("导入失败：${e.message}")
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val nameIndex = c.getColumnIndex(
                android.provider.OpenableColumns.DISPLAY_NAME
            )
            if (nameIndex >= 0 && c.moveToFirst()) {
                val name = c.getString(nameIndex)
                if (!name.isNullOrBlank()) return name
            }
        }
        return "未命名图书.txt"
    }

    private fun confirmDelete(book: Book) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_book)
            .setMessage(getString(R.string.delete_confirm, book.title))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                File(book.filePath).delete()
                repository.deleteBook(book.id)
                loadBooks()
            }
            .show()
    }

    companion object {
        private const val MENU_IMPORT = 1001
    }
}
