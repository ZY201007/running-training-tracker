package com.runningplan.trainer.ui

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.runningplan.trainer.PlanGoal
import com.runningplan.trainer.databinding.ActivityPlanBinding
import com.runningplan.trainer.plan.TrainingPlanGenerator

/** 训练计划页面：输入目标，调用递进算法生成周计划。 */
class PlanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlanBinding
    private lateinit var adapter: WeekPlanAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        adapter = WeekPlanAdapter()
        binding.rvWeeks.layoutManager = LinearLayoutManager(this)
        binding.rvWeeks.adapter = adapter

        binding.btnGenerate.setOnClickListener { generatePlan() }
        updateEmptyState()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun generatePlan() {
        val target = binding.etTarget.text.toString().toDoubleOrNull()
        val weeks = binding.etWeeks.text.toString().toIntOrNull()
        val runs = binding.etRuns.text.toString().toIntOrNull()
        val longRun = binding.etLongRun.text.toString().toDoubleOrNull()

        if (target == null || weeks == null || runs == null || longRun == null ||
            target <= 0.0 || weeks <= 0 || runs < 3 || runs > 6 || longRun <= 0.0
        ) {
            Toast.makeText(this, "请完整填写：目标/当前长距离>0，周数>0，每周次数 3~6", Toast.LENGTH_LONG).show()
            return
        }

        // 构造 DataContract 约定的 PlanGoal，交给算法模块生成计划。
        val goal = PlanGoal(
            targetDistanceKm = target,
            weeksToRace = weeks,
            runsPerWeek = runs,
            currentLongRunKm = longRun
        )
        val plan = TrainingPlanGenerator.generate(goal)
        adapter.submit(plan)
        updateEmptyState()
        Toast.makeText(this, "已生成 ${plan.size} 周递进计划（点击周卡片可展开/收起明细）", Toast.LENGTH_SHORT).show()
    }

    /** 列表为空时显示引导文案，避免页面看起来"没反应"。 */
    private fun updateEmptyState() {
        binding.tvPlanEmpty.visibility = if (adapter.itemCount == 0) View.VISIBLE else View.GONE
    }
}
