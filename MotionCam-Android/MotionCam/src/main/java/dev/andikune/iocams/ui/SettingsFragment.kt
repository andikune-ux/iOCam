package dev.andikune.iocams.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import dev.andikune.iocams.DeviceTestActivity
import dev.andikune.iocams.R
import dev.andikune.iocams.databinding.SettingsFragmentBinding
import dev.andikune.iocams.model.SettingsViewModel
import java.util.Locale

class SettingsFragment : Fragment() {
    private lateinit var viewModel: SettingsViewModel

    companion object {
        @JvmStatic
        fun newInstance() = SettingsFragment()
    }

    private fun setupObservers(binding: SettingsFragmentBinding) {
        viewModel.memoryUseMb.observe(viewLifecycleOwner) { value ->
            val memory = SettingsViewModel.MINIMUM_MEMORY_USE_MB + value
            binding.memoryUseText.text = String.format(Locale.US, "%d MB", memory)
            viewModel.save(requireContext())
        }

        viewModel.jpegQuality.observe(viewLifecycleOwner) { value ->
            binding.jpegQualityText.text = String.format(Locale.US, "%d%%", value)
            viewModel.save(requireContext())
        }

        viewModel.cameraPreviewQuality.observe(viewLifecycleOwner) { value ->
            binding.cameraQualityPreviewText.setText(
                when (value) {
                    0 -> R.string.low
                    1 -> R.string.medium
                    2 -> R.string.high
                    else -> R.string.low
                }
            )
            viewModel.save(requireContext())
        }

        viewModel.dualExposureControls.observe(viewLifecycleOwner) { value ->
            binding.cameraQualitySeekBar.isEnabled = value
            viewModel.save(requireContext())
        }

        viewModel.autoNightMode.observe(viewLifecycleOwner) { viewModel.save(requireContext()) }
        viewModel.raw10.observe(viewLifecycleOwner) { viewModel.save(requireContext()) }
        viewModel.raw16.observe(viewLifecycleOwner) { viewModel.save(requireContext()) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.settings_fragment, container, false)

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        super.onActivityCreated(savedInstanceState)

        viewModel = ViewModelProvider(this)[SettingsViewModel::class.java]
        val root = requireView()
        val binding = SettingsFragmentBinding.bind(root.findViewById(R.id.settingsLayout))

        binding.setViewModel(viewModel)
        binding.lifecycleOwner = this
        root.findViewById<View>(R.id.deviceTestButton).setOnClickListener {
            startActivity(Intent(requireContext(), DeviceTestActivity::class.java))
        }

        val activityManager =
            requireContext().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)

        val totalMemoryMb = memoryInfo.totalMem / (1024 * 1024)
        val maxMemory = minOf(totalMemoryMb.toInt(), SettingsViewModel.MAXIMUM_MEMORY_USE_MB)
        binding.memoryUseSeekBar.max = maxMemory - SettingsViewModel.MINIMUM_MEMORY_USE_MB

        setupObservers(binding)
        viewModel.load(requireContext())
    }

    override fun onPause() {
        super.onPause()
    }
}
