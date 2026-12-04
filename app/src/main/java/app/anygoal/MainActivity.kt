package app.anygoal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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

    private fun handle(i: Intent?) {
        val home = i?.hasCategory(Intent.CATEGORY_HOME) == true
        val manual = i?.getBooleanExtra(EXTRA_CHECKIN, false) == true
        val emergency = i?.getBooleanExtra(EXTRA_EMERGENCY, false) == true
        vm.onLaunch(home, manual, emergency)
    }

    companion object {
        const val EXTRA_CHECKIN = "app.anygoal.CHECKIN"
        const val EXTRA_EMERGENCY = "app.anygoal.EMERGENCY"
    }
}
