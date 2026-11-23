package com.runningplan.trainer.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.runningplan.trainer.SessionType
import com.runningplan.trainer.WeekPlan
import com.runningplan.trainer.databinding.ItemWeekBinding

/** 周计划列表适配器：点击周卡片可展开/收起当周训练明细。 */
class WeekPlanAdapter : RecyclerView.Adapter<WeekPlanAdapter.WeekViewHolder>() {

    private val items = mutableListOf<WeekPlan>()
    private val collapsedWeeks = mutableSetOf<Int>()

    fun submit(list: List<WeekPlan>) {
        items.clear()
        items.addAll(list)
        collapsedWeeks.clear()
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WeekViewHolder {
        val binding = ItemWeekBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return WeekViewHolder(binding)
    }

    override fun onBindViewHolder(holder: WeekViewHolder, position: Int) = holder.bind(items[position], position)

    override fun getItemCount(): Int = items.size

    inner class WeekViewHolder(private val binding: ItemWeekBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(plan: WeekPlan, position: Int) {
            binding.tvWeekTitle.text = plan.weekLabel
            binding.tvWeekTotal.text = "周总量 %.1f km".format(plan.totalKm)
            binding.tvSessions.text = plan.sessions.joinToString(separator = "\n") { session ->
                val distance = if (session.type == SessionType.REST || session.distanceKm <= 0.0) {
                    ""
                } else {
                    " %.1f km".format(session.distanceKm)
                }
                "· ${session.type.label}$distance — ${session.note}"
            }

            val expanded = position !in collapsedWeeks
            binding.tvSessions.visibility = if (expanded) View.VISIBLE else View.GONE
            binding.root.setOnClickListener {
                if (position in collapsedWeeks) collapsedWeeks.remove(position)
                else collapsedWeeks.add(position)
                notifyItemChanged(position)
            }
        }
    }
}
