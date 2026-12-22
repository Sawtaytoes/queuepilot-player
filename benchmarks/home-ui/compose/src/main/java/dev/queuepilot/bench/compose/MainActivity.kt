package dev.queuepilot.bench.compose

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dev.queuepilot.bench.shared.Catalog
import dev.queuepilot.bench.shared.Probe

class MainActivity : ComponentActivity() {
    private lateinit var probe: Probe

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        probe = Probe(this)
        val catalog = Catalog(this)
        setContent { HomeScreen(catalog, probe) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        probe.key(event)
        return super.dispatchKeyEvent(event)
    }
}
