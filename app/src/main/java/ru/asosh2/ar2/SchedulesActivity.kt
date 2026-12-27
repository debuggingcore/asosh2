package ru.asosh2.ar2

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ru.asosh2.ar2.data.ScheduleEntry
import ru.asosh2.ar2.data.ScheduleRepository
import ru.asosh2.ar2.databinding.ActivitySchedulesBinding
import ru.asosh2.ar2.widget.ScheduleWidgetProvider
import java.util.concurrent.Executors

class SchedulesActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySchedulesBinding
    private lateinit var repo: ScheduleRepository
    private lateinit var adapter: ScheduleEntryAdapter
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySchedulesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repo = ScheduleRepository(this)

        binding.btnBack.setOnClickListener { finish() }

        binding.etCatalogUrl.setText(repo.getCatalogUrl())
        binding.catalogTitle.text = repo.getCatalogTitle()

        binding.btnLoadCatalog.setOnClickListener {
            val url = binding.etCatalogUrl.text?.toString()?.trim().orEmpty()
            if (url.isBlank() || !url.startsWith("http")) {
                Toast.makeText(this, "Введите корректную ссылку http:// или https://", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            loadCatalog(url)
        }

        binding.btnAddSchedule.setOnClickListener {
            showAddByUrlDialog()
        }

        adapter = ScheduleEntryAdapter(
            onSelect = { entry -> selectSchedule(entry) },
            onDelete = { entry -> deleteSchedule(entry) }
        )

        binding.schedulesRecycler.layoutManager = LinearLayoutManager(this)
        binding.schedulesRecycler.adapter = adapter

        reloadList()
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun reloadList() {
        val entries = repo.getAllEntries()
        adapter.submit(entries, repo.getActiveScheduleId())
        binding.catalogTitle.text = repo.getCatalogTitle()
    }

    private fun setBusy(busy: Boolean, message: String? = null) {
        binding.progressOverlay.visibility = if (busy) View.VISIBLE else View.GONE
        binding.btnLoadCatalog.isEnabled = !busy
        binding.btnAddSchedule.isEnabled = !busy
        if (message != null) {
            binding.progressText.text = message
        }
    }

    private fun loadCatalog(url: String) {
        setBusy(true, "Загрузка списка расписаний…")
        executor.execute {
            val result = repo.fetchCatalog(url)
            runOnUiThread {
                setBusy(false)
                result.onSuccess { catalog ->
                    reloadList()
                    Toast.makeText(
                        this,
                        "Загружено расписаний: ${catalog.schedules.size}",
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        "Ошибка загрузки списка: ${err.message ?: "проверьте ссылку и JSON"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun selectSchedule(entry: ScheduleEntry) {
        if (entry.isBuiltIn || entry.url.isBlank()) {
            repo.setActiveBuiltIn()
            ScheduleWidgetProvider.updateAll(this)
            reloadList()
            Toast.makeText(this, "Выбрано встроенное расписание 7Б", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setBusy(true, "Загрузка ${entry.name}…")
        executor.execute {
            val result = repo.activateCachedOrFetch(entry)
            runOnUiThread {
                setBusy(false)
                result.onSuccess { data ->
                    ScheduleWidgetProvider.updateAll(this)
                    reloadList()
                    Toast.makeText(this, "Выбрано: ${data.className}", Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        "Ошибка загрузки ${entry.name}: ${err.message ?: "нет сети"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showAddByUrlDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_schedule, null)
        val etUrl = dialogView.findViewById<EditText>(R.id.etScheduleUrl)
        val etName = dialogView.findViewById<EditText>(R.id.etScheduleName)

        AlertDialog.Builder(this)
            .setTitle("Добавить расписание по ссылке")
            .setView(dialogView)
            .setPositiveButton("Загрузить") { _, _ ->
                val url = etUrl.text?.toString()?.trim().orEmpty()
                val customName = etName.text?.toString()?.trim().orEmpty()
                if (url.isBlank() || !url.startsWith("http")) {
                    Toast.makeText(this, "Введите ссылку http:// или https://", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                addScheduleByUrl(url, customName.ifBlank { null })
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun addScheduleByUrl(url: String, customName: String?) {
        setBusy(true, "Проверка JSON по ссылке…")
        executor.execute {
            val result = repo.fetchAndActivateSchedule(
                url = url,
                preferredId = null,
                preferredName = customName
            )
            runOnUiThread {
                setBusy(false)
                result.onSuccess { data ->
                    val entry = ScheduleEntry(
                        id = data.id,
                        name = customName ?: data.className,
                        shift = data.shift,
                        url = url,
                        isBuiltIn = false,
                        isCustom = true
                    )
                    repo.addCustomEntry(entry)
                    ScheduleWidgetProvider.updateAll(this)
                    reloadList()
                    Toast.makeText(this, "Добавлено и выбрано: ${entry.name}", Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure { err ->
                    Toast.makeText(
                        this,
                        "Не удалось загрузить JSON: ${err.message ?: "проверьте ссылку"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun deleteSchedule(entry: ScheduleEntry) {
        AlertDialog.Builder(this)
            .setTitle("Удалить расписание?")
            .setMessage("«${entry.name}» будет удалено из вашего списка.")
            .setPositiveButton("Удалить") { _, _ ->
                repo.removeCustomEntry(entry)
                ScheduleWidgetProvider.updateAll(this)
                reloadList()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private class ScheduleEntryAdapter(
        private val onSelect: (ScheduleEntry) -> Unit,
        private val onDelete: (ScheduleEntry) -> Unit
    ) : RecyclerView.Adapter<ScheduleEntryAdapter.VH>() {

        private var items: List<ScheduleEntry> = emptyList()
        private var activeId: String = ""

        fun submit(newItems: List<ScheduleEntry>, newActiveId: String) {
            items = newItems
            activeId = newActiveId
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_schedule_entry, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val entry = items[position]
            val ctx = holder.itemView.context
            val isActive = entry.id == activeId

            holder.tvName.text = entry.name
            holder.tvShift.text = when {
                entry.isBuiltIn -> "Офлайн • ${entry.shift}"
                entry.shift.isNotBlank() -> entry.shift
                else -> "По ссылке"
            }

            if (isActive) {
                holder.itemView.setBackgroundResource(R.drawable.bg_lesson_current)
                holder.tvActive.visibility = View.VISIBLE
                holder.tvActive.setBackgroundResource(R.drawable.bg_badge_accent)
                holder.tvActive.setTextColor(ContextCompat.getColor(ctx, R.color.ar2_accent_fg))
            } else {
                holder.itemView.setBackgroundResource(R.drawable.bg_lesson_normal)
                holder.tvActive.visibility = View.GONE
            }

            holder.btnDelete.visibility = if (entry.isCustom) View.VISIBLE else View.GONE
            holder.btnDelete.setOnClickListener { onDelete(entry) }
            holder.itemView.setOnClickListener { onSelect(entry) }
        }

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.entryName)
            val tvShift: TextView = view.findViewById(R.id.entryShift)
            val tvActive: TextView = view.findViewById(R.id.entryActiveBadge)
            val btnDelete: ImageButton = view.findViewById(R.id.entryDelete)
        }
    }
}
