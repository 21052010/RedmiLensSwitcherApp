
package com.redmi.lenswitcher

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF101010.toInt())
        }

        val title = TextView(this).apply {
            text = "REDMI LENS SWITCHER"
            textSize = 25f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }

        val status = TextView(this).apply {
            text = """
                
                PROJECT INITIALIZED
                
                Camera engine: Preparing
                
                Device: Redmi Note 10 Pro
                
                Version: 1.0
            """.trimIndent()
            textSize = 16f
            setTextColor(0xFFBBBBBB.toInt())
            gravity = Gravity.CENTER
        }

        layout.addView(title)
        layout.addView(status)

        setContentView(layout)
    }
}
