package dev.andikune.iocams

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import dev.andikune.iocams.camera.NativeCameraSessionBridge
import dev.andikune.iocams.ui.PostProcessFragment

class PostProcessActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.post_process_activity)

        val launchIntent = intent
        var nativeCameraHandle = NativeCameraSessionBridge.INVALID_NATIVE_HANDLE
        var nativeCameraId: String? = null
        var isCameraFrontFacing = false

        if (launchIntent != null) {
            nativeCameraHandle = launchIntent.getLongExtra(
                INTENT_NATIVE_CAMERA_HANDLE,
                NativeCameraSessionBridge.INVALID_NATIVE_HANDLE
            )
            nativeCameraId = launchIntent.getStringExtra(INTENT_NATIVE_CAMERA_ID)
            isCameraFrontFacing = launchIntent.getBooleanExtra(
                INTENT_NATIVE_CAMERA_FRONT_FACING,
                false
            )
        } else {
            startActivity(Intent(this, CameraActivity::class.java))
            finish()
            return
        }

        if (savedInstanceState == null) {
            val args = Bundle().apply {
                putLong(PostProcessFragment.ARGUMENT_NATIVE_CAMERA_HANDLE, nativeCameraHandle)
                putString(PostProcessFragment.ARGUMENT_NATIVE_CAMERA_ID, nativeCameraId)
                putBoolean(
                    PostProcessFragment.ARGUMENT_NATIVE_CAMERA_IS_FRONT_FACING,
                    isCameraFrontFacing
                )
            }

            val fragment = PostProcessFragment.newInstance().apply {
                arguments = args
            }

            supportFragmentManager.beginTransaction()
                .replace(R.id.container, fragment)
                .commitNow()
        }
    }

    companion object {
        const val INTENT_NATIVE_CAMERA_HANDLE = "nativeCameraHandle"
        const val INTENT_NATIVE_CAMERA_ID = "nativeCameraId"
        const val INTENT_NATIVE_CAMERA_FRONT_FACING = "nativeCameraFrontFacing"
    }
}
