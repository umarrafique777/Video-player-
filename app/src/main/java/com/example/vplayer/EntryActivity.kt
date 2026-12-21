package com.example.vplayer

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle

// Popup (PiP) chal raha hai ya nahi: MainActivity isay set karti hai
object PipState {
    @Volatile
    var active = false

    // Is waqt tak service ko "task hata" par rukna / band nahi hona (minimize button ke liye)
    @Volatile
    var keepUntil = 0L
}

// Ye ab app ke icon wali "darwaza" activity hai (sirf kuch dair ke liye, nazar nahi aati).
//  - Popup chal raha ho: gallery alag task mein kholo (jis folder se video chalayi thi),
//    popup uske oopar chalta rahe.
//  - Warna: pehle se khuli app ko jaisa tha waisa samne lao, ya nayi shuru karo.
class EntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PipState.active) {
            val kind = getSharedPreferences("vp", Context.MODE_PRIVATE).getString("lastKind", "v") ?: "v"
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

    // App pehle se khuli ho to usay wahin se samne lao jahan thi (player ya gallery)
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
