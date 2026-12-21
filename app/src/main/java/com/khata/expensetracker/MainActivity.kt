package com.khata.expensetracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.khata.expensetracker.ui.KhataRoot
import com.khata.expensetracker.ui.LaunchRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    /** Set when a notification asks us to open a particular screen. */
    val launchRequest = mutableStateOf<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { KhataRoot(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Pick up a new day, generate due monthly income and refresh all figures.
        val app = KhataApplication.of(this)
        lifecycleScope.launch(Dispatchers.IO) {
            app.repo.generateRecurring()
            app.repo.notifyChanged()
        }
    }

    private fun handleIntent(intent: Intent?) {
        val open = intent?.getStringExtra(EXTRA_OPEN) ?: return
        val day = intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        launchRequest.value = LaunchRequest(open, day, System.nanoTime())
        intent.removeExtra(EXTRA_OPEN)
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val EXTRA_DAY = "day"
        const val OPEN_ADD_EXPENSE = "add_expense"
        const val OPEN_HOME = "home"
    }
}
