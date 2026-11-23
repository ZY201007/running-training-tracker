package com.runningplan.trainer.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.runningplan.trainer.data.RunDatabase
import com.runningplan.trainer.databinding.ActivityHistoryBinding

/** 历史记录列表页面：数据来自 SQLite，点击进入详情。 */
class HistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHistoryBinding
    private lateinit var adapter: HistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        adapter = HistoryAdapter { id -> openDetail(id) }
        binding.rvHistory.layoutManager = LinearLayoutManager(this)
        binding.rvHistory.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    /** 每次进入都重新从 SQLite 取数，删除记录返回后列表同步刷新。 */
    private fun refreshList() {
        val records = RunDatabase.getInstance(this).getAll()
        adapter.submit(records)
        binding.tvHistoryEmpty.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun openDetail(id: Long) {
        val intent = Intent(this, RunDetailActivity::class.java).apply {
            putExtra(RunDetailActivity.EXTRA_ID, id)
        }
        startActivity(intent)
    }
}
