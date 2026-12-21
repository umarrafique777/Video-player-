package com.example.vplayer

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle

object PipState {
    @Volatile var active = false
    @Volatile var keepUntil = 0L
}

class EntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PipState.active) {
            val kind = getSharedPreferences(AppKeys.PREFS_MAIN, Context.MODE_PRIVATE).getString("lastKind", "v") ?: "v"
            startActivity(
                Intent(this, GalleryActivity::class.java)
                    .putExtra("kind", kind)
                    .putExtra("standalone", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } else if (!bringAppToFront()) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    private fun bringAppToFront(): Boolean {
        return try {
            val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val t = am.appTasks.firstOrNull {
                it.taskInfo.baseActivity?.className == MainActivity::class.java.name
            } ?: return false
            t.moveToFront()
            true
        } catch (_: Exception) {
            false
        }
    }
}
