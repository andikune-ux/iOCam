package dev.andikune.iocams

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Switch
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object CameraSettings {
 const val PREFS = "camera_preferences"
 const val RESOLUTION = "resolution"
 const val JPEG_QUALITY = "jpeg_quality"
 const val TIMER = "timer"
 const val GRID = "grid"
 const val KEEP_SCREEN = "keep_screen_on"
 const val FOLDER = "folder"
}

class SettingsActivity : AppCompatActivity() {
 private val prefs by lazy { getSharedPreferences(CameraSettings.PREFS, MODE_PRIVATE) }
 private lateinit var list: LinearLayout
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val scroll = ScrollView(this)
  list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(28)) }
  scroll.addView(list); setContentView(scroll)
  header("‹     Pengaturan iOCam")
  section("FOTO")
  choice("Resolusi foto", resolutionLabel(), arrayOf("Maksimal tersedia", "12 MP", "8 MP", "5 MP")) { i -> prefs.edit().putString(CameraSettings.RESOLUTION, arrayOf("max","12","8","5")[i]).apply(); recreate() }
  choice("Kualitas JPEG", prefs.getInt(CameraSettings.JPEG_QUALITY,95).toString()+"%", arrayOf("80%","85%","90%","95%","100%")) { i -> prefs.edit().putInt(CameraSettings.JPEG_QUALITY, intArrayOf(80,85,90,95,100)[i]).apply(); recreate() }
  choice("Timer foto", timerLabel(), arrayOf("Mati","3 detik","5 detik","10 detik")) { i -> prefs.edit().putString(CameraSettings.TIMER,arrayOf("0","3","5","10")[i]).apply(); recreate() }
  section("TAMPILAN")
  toggle("Garis grid 3×3", CameraSettings.GRID, true)
  toggle("Layar tetap menyala", CameraSettings.KEEP_SCREEN, true)
  section("PENYIMPANAN")
  choice("Folder foto", prefs.getString(CameraSettings.FOLDER,"iOCam") ?: "iOCam", arrayOf("iOCam","Camera","Pictures")) { i -> prefs.edit().putString(CameraSettings.FOLDER,arrayOf("iOCam","Camera","Pictures")[i]).apply(); recreate() }
  section("KONTROL MANUAL")
  info("ISO, shutter manual, fokus manual, white balance, dan kompensasi eksposur belum diaktifkan. Fitur ini perlu pemeriksaan karakteristik sensor dan penerapan request Camera2.")
  section("FITUR BELUM TERSEDIA")
  info("RAW/DNG, HDR komputasional, Night Mode multi-frame, burst, dan pemrosesan warna lanjutan belum didukung oleh mesin kamera saat ini.")
  choice("Reset pengaturan", "Kembalikan nilai awal", arrayOf("Batal","Reset")) { i -> if (i == 1) { prefs.edit().clear().apply(); recreate() } }
 }
 private fun header(value: String) { list.addView(TextView(this).apply { text=value; textSize=22f; setTextColor(-1); setPadding(0,dp(12),0,dp(20)); setOnClickListener { finish() } }) }
 private fun section(value: String) { list.addView(TextView(this).apply { text=value; textSize=12f; setTextColor(0xFF00A8E8.toInt()); setPadding(0,dp(20),0,dp(8)) }) }
 private fun choice(label: String, value: String, options: Array<String>, action: (Int)->Unit) {
  val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(0,dp(14),0,dp(14)) }
  row.addView(TextView(this).apply { text=label; textSize=15f; setTextColor(-1); layoutParams=LinearLayout.LayoutParams(0,-2,1f) })
  row.addView(TextView(this).apply { text=value; textSize=13f; setTextColor(0xFF00A8E8.toInt()) })
  row.setOnClickListener { AlertDialog.Builder(this).setTitle(label).setItems(options) { _, which -> action(which) }.show() }
  list.addView(row); divider()
 }
 private fun toggle(label: String, key: String, default: Boolean) {
  list.addView(Switch(this).apply { text=label; textSize=15f; setTextColor(-1); isChecked=prefs.getBoolean(key,default); setPadding(0,dp(12),0,dp(12)); setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key,checked).apply() } }); divider()
 }
 private fun info(value: String) { list.addView(TextView(this).apply { text=value; textSize=13f; setTextColor(0xFFBFC0C0.toInt()); setPadding(0,dp(8),0,dp(12)) }) }
 private fun divider() { list.addView(View(this).apply { setBackgroundColor(0x33444444); layoutParams=LinearLayout.LayoutParams(-1,dp(1)) }) }
 private fun resolutionLabel() = when(prefs.getString(CameraSettings.RESOLUTION,"max")) { "12"->"Maks. 12 MP"; "8"->"Maks. 8 MP"; "5"->"Maks. 5 MP"; else->"Maksimal tersedia" }
 private fun timerLabel(): String { val s=prefs.getString(CameraSettings.TIMER,"0") ?: "0"; return if(s=="0") "Mati" else s+" detik" }
 private fun dp(v: Int)=(v*resources.displayMetrics.density).toInt()
}