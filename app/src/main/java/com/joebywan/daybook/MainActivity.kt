package com.joebywan.daybook

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.joebywan.daybook.platform.DailyReminder
import com.joebywan.daybook.platform.EXTRA_FROM_REMINDER
import com.joebywan.daybook.platform.initPlatform
import com.joebywan.daybook.platform.noteOpenedFromReminder
import com.joebywan.daybook.ui.DaybookApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The analytics seam's context and crash handler (docs/stats-reporting.md).
        initPlatform(applicationContext)
        // The reminder's alarm, set again from the stored setting: a clock or time-zone change since can have moved it.
        if (savedInstanceState == null) {
            DailyReminder.reschedule(applicationContext)
            noteReminder(intent)
        }
        // DaybookApp applies the theme itself, since the player's light/dark choice is a setting.
        setContent { DaybookApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        noteReminder(intent)
    }

    private fun noteReminder(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_FROM_REMINDER, false) == true) noteOpenedFromReminder()
    }
}
