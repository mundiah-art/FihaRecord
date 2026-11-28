package com.fiha.record

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.fiha.record.service.FloatingOverlayService

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Periksa izin "Display over other apps" (Overlay)
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Mohon izinkan FihaRecord tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            finish()
        } else {
            // Langsung nyalakan Floating Bubble Service dan tutup Activity instan!
            val serviceIntent = Intent(this, FloatingOverlayService::class.java).apply {
                action = FloatingOverlayService.ACTION_SHOW_BUBBLE
            }
            startForegroundService(serviceIntent)
            finish()
        }
    }
}
