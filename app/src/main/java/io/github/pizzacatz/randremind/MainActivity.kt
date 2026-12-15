package io.github.pizzacatz.randremind

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.pizzacatz.randremind.data.Store
import io.github.pizzacatz.randremind.ui.*

class MainActivity : ComponentActivity() {
    private val vm: MainModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) open(intent)
        vm.autoCheck()
        setContent {
            val d by Store.data.collectAsState()
            AppTheme(d.settings) { Root(vm, d) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); open(intent) }
    override fun onResume() { super.onResume(); vm.resumed++ }

    private fun open(i: Intent) { i.getStringExtra("reminder")?.let { if (Store.now.reminder(it) != null) vm.show(Screen.Detail(it)) } }
}
