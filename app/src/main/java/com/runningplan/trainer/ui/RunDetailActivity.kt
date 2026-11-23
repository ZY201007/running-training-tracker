package com.runningplan.trainer.ui

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.runningplan.trainer.data.RunDatabase
import com.runningplan.trainer.databinding.ActivityRunDetailBinding
import com.runningplan.trainer.util.FormatUtils

/** 单次跑步详情页：展示统计并支持删除。 */
class RunDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRunDetailBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRunDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val id = intent.getLongExtra(EXTRA_ID, -1L)
        val record = RunDatabase.getInstance(this).getById(id)
        if (record == null) {
            Toast.makeText(this, "记录不存在或已被删除", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        binding.tvDate.text = FormatUtils.formatDateTime(record.startTimeMs)
        binding.tvDistance.text = "%.2f km".format(record.distanceMeters / 1_000.0)
        binding.tvDuration.text = FormatUtils.formatDuration(record.durationMs)
        binding.tvPace.text = "%s /km".format(FormatUtils.formatPace(record.avgPaceSecPerKm))
        binding.tvPoints.text = record.pointCount.toString()

        binding.btnDelete.setOnClickListener {
            RunDatabase.getInstance(this).delete(record.id)
            Toast.makeText(this, "记录已删除", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        const val EXTRA_ID = "extra_run_id"
    }
}
