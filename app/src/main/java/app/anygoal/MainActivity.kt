package app.anygoal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.anygoal.notify.DueLauncher
import app.anygoal.ui.AnyGoalTheme
import app.anygoal.ui.MainViewModel
import app.anygoal.ui.Root

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { AnyGoalTheme { Root(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        DueLauncher.clear(this)
    }

    private fun handle(i: Intent?) {
        val due = i?.getBooleanExtra(EXTRA_DUE, false) == true
        val emergency = i?.getBooleanExtra(EXTRA_EMERGENCY, false) == true
        vm.onLaunch(due, emergency)
    }

    companion object {
        const val EXTRA_DUE = "app.anygoal.DUE"
        const val EXTRA_EMERGENCY = "app.anygoal.EMERGENCY"
    }
}
