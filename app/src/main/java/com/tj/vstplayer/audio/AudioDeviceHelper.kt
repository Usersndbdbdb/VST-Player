package com.tj.vstplayer.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

data class AudioOutputDevice(
    val id: Int,
    val name: String,
    val typeName: String
)

object AudioDeviceHelper {

    fun getOutputDevices(context: Context): List<AudioOutputDevice> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return listOf(AudioOutputDevice(0, "System Default", "Default"))

        val devices = mutableListOf<AudioOutputDevice>()
        devices.add(AudioOutputDevice(0, "System Default", "Default"))

        val deviceInfos = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        for (dev in deviceInfos) {
            val typeStr = getDeviceTypeName(dev.type)
            val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dev.productName.isNotBlank()) {
                "${dev.productName} ($typeStr)"
            } else {
                "$typeStr (ID ${dev.id})"
            }
            devices.add(AudioOutputDevice(dev.id, name, typeStr))
        }

        return devices
    }

    private fun getDeviceTypeName(type: Int): String {
        return when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in Speaker"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth Audio"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio Device"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Headset"
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Accessory"
            AudioDeviceInfo.TYPE_DOCK -> "Dock"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            else -> "Output Device"
        }
    }
}
