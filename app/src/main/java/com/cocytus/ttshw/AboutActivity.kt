package com.cocytus.ttshw

import android.graphics.Color
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import java.util.Calendar

class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#333333")),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)

        val rootView: View = findViewById(R.id.about_root)
        val toolbar: MaterialToolbar = findViewById(R.id.about_toolbar)
        val scrollView: View = findViewById(R.id.about_scroll)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.about_title)

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            toolbar.setPadding(insets.left, insets.top, insets.right, 0)
            toolbar.layoutParams.height =
                resources.getDimensionPixelSize(R.dimen.default_actionbar_height) + insets.top
            val basePad = (16 * resources.displayMetrics.density).toInt()
            scrollView.setPadding(
                basePad + insets.left,
                basePad,
                basePad + insets.right,
                basePad + insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }

        val tvAppName: TextView = findViewById(R.id.tv_app_name)
        val tvVersion: TextView = findViewById(R.id.tv_version)
        val tvPrivacy: TextView = findViewById(R.id.privacy_policy)
        val tvCopyright: TextView = findViewById(R.id.tv_copyright)

        tvAppName.text = getString(R.string.label_app_name)
        tvVersion.text = getString(R.string.label_version, BuildConfig.VERSION_NAME)
        tvPrivacy.movementMethod = LinkMovementMethod.getInstance()

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        tvCopyright.text = getString(R.string.label_copyright, currentYear)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
