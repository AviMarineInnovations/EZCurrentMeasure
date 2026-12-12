package `in`.avimarine.seawatercurrentmeasure

import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Keep the action bar and screen content clear of enforced edge-to-edge system bars. */
fun AppCompatActivity.applySystemBarInsets() {
    if (android.os.Build.VERSION.SDK_INT < 35) return
    val root = findViewById<android.view.View>(androidx.appcompat.R.id.action_bar_root) ?: return
    val left = root.paddingLeft
    val top = root.paddingTop
    val right = root.paddingRight
    val bottom = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
        insets
    }
    ViewCompat.requestApplyInsets(root)
}

