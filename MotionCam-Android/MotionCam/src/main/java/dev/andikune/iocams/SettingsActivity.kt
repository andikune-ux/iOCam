package dev.andikune.iocams

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import dev.andikune.iocams.ui.SettingsFragment

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings_activity)

        if (savedInstanceState == null) {
            val fragment = SettingsFragment.newInstance()
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.container, fragment)
                .commitNow()
        }
    }
}
