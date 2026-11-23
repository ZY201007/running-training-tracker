package com.runningplan.trainer.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.runningplan.trainer.data.RunRecord
import com.runningplan.trainer.databinding.ItemRunRecordBinding
import com.runningplan.trainer.util.FormatUtils

/** 历史记录列表适配器，点击条目回传数据库主键。 */
class HistoryAdapter(private val onItemClick: (Long) -> Unit) :
    RecyclerView.Adapter<HistoryAdapter.RecordViewHolder>() {

    private val items = mutableListOf<RunRecord>()

    fun submit(list: List<RunRecord>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordViewHolder {
        val binding = ItemRunRecordBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return RecordViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RecordViewHolder, position: Int) = holder.bind(items[position])

    override fun getItemCount(): Int = items.size

    inner class RecordViewHolder(private val binding: ItemRunRecordBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(record: RunRecord) {
            binding.tvDate.text = FormatUtils.formatDateTime(record.startTimeMs)
            binding.tvSummary.text = "%.2f km · %s · 配速 %s/km".format(
                record.distanceMeters / 1_000.0,
                FormatUtils.formatDuration(record.durationMs),
                FormatUtils.formatPace(record.avgPaceSecPerKm)
            )
            binding.root.setOnClickListener { onItemClick(record.id) }
        }
    }
}
