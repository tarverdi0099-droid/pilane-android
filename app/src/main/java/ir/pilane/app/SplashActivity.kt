package ir.pilane.app

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("pilane_prefs", MODE_PRIVATE)

        val target = if (prefs.getBoolean("intro_seen", false)) {
            MainActivity::class.java
        } else {
            IntroActivity::class.java
        }

        startActivity(Intent(this, target))
        finish()
    }
}
