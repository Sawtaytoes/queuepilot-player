package dev.queuepilot.bench.rn

import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.ReactInstanceEventListener
import com.facebook.react.bridge.ReactContext
import com.facebook.react.defaults.DefaultReactActivityDelegate
import dev.queuepilot.bench.shared.Probe

class MainActivity : ReactActivity() {
    private lateinit var probe: Probe
    private var focusedId: String? = null
    private var ring: View? = null

    override fun getMainComponentName() = "BenchHome"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        DefaultReactActivityDelegate(this, mainComponentName, true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(null)
        probe = Probe(this)
        val tree = window.decorView.viewTreeObserver
        tree.addOnGlobalFocusChangeListener { _, view ->
            val id = view?.tag as? String ?: return@addOnGlobalFocusChangeListener
            focusedId = id
            ring = view.findViewWithTag("ring")
            probe.focused(id)
        }
        // JavaScript shows the ring by raising its opacity. The tree is drawn right after this
        // listener, so the first frame with a visible ring is the frame that draws it.
        tree.addOnDrawListener(
            ViewTreeObserver.OnDrawListener {
                val id = focusedId
                if (id != null && (ring?.alpha ?: 0f) > 0f) probe.ringDrawn(id)
            }
        )
        reactHost.addReactInstanceEventListener(
            object : ReactInstanceEventListener {
                override fun onReactContextInitialized(context: ReactContext) {
                    context.runOnJSQueueThread { Looper.myLooper()?.let(probe::watchStalls) }
                }
            }
        )
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        probe.key(event)
        return super.dispatchKeyEvent(event)
    }
}
