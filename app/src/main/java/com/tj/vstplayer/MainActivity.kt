package com.tj.vstplayer

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tj.vstplayer.audio.AudioDeviceHelper
import com.tj.vstplayer.audio.AudioDspCacheManager
import com.tj.vstplayer.audio.AudioEngineManager
import com.tj.vstplayer.audio.AudioEngineStats
import com.tj.vstplayer.audio.AudioFileDecoder
import com.tj.vstplayer.audio.AudioOutputDevice
import com.tj.vstplayer.audio.DecodedAudioData
import com.tj.vstplayer.audio.DspPreset
import com.tj.vstplayer.audio.DspStateParams
import com.tj.vstplayer.audio.GlobalSystemAudioEffects
import com.tj.vstplayer.audio.MusicFileItem
import com.tj.vstplayer.audio.MusicFolderHelper
import com.tj.vstplayer.audio.PresetManager
import com.tj.vstplayer.audio.VstAppFolderManager
import com.tj.vstplayer.service.SystemAudioService
import com.tj.vstplayer.ui.theme.VSTPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val audioEngineManager = AudioEngineManager()
    private val globalSystemAudioEffects = GlobalSystemAudioEffects()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            var themeSelection by remember { mutableIntStateOf(0) } // 0 = System, 1 = Dark, 2 = Light
            val isDark = when (themeSelection) {
                1 -> true
                2 -> false
                else -> isSystemInDarkTheme()
            }

            VSTPlayerTheme(darkTheme = isDark) {
                MainAppScaffold(
                    audioEngineManager = audioEngineManager,
                    globalSystemAudioEffects = globalSystemAudioEffects,
                    themeSelection = themeSelection,
                    onThemeChange = { themeSelection = it }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        globalSystemAudioEffects.disableGlobalEffects()
        audioEngineManager.teardownAudioEngine()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScaffold(
    audioEngineManager: AudioEngineManager,
    globalSystemAudioEffects: GlobalSystemAudioEffects,
    themeSelection: Int,
    onThemeChange: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0=EQ & Effects, 1=Dynamics, 2=File Player
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showProcessedSongsDialog by remember { mutableStateOf(false) }

    var stats by remember { mutableStateOf(AudioEngineStats()) }

    // System Audio Capture Mode State
    var isCaptureModeRunning by remember { mutableStateOf(SystemAudioService.isServiceRunning) }

    // Lite Mode State
    var isLiteModeEnabled by remember { mutableStateOf(false) }

    // Output Device Routing State
    val availableDevices = remember { mutableStateListOf<AudioOutputDevice>() }
    var selectedDevice by remember { mutableStateOf<AudioOutputDevice?>(null) }
    var isDeviceMenuExpanded by remember { mutableStateOf(false) }

    // Volume States
    var masterVolume by remember { mutableFloatStateOf(0.80f) }
    var audioTrackVolume by remember { mutableFloatStateOf(1.00f) }

    // 10-Band EQ States
    var isEqEnabled by remember { mutableStateOf(true) }
    val eqGains = remember { mutableStateListOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f) }

    // Compressor States
    var isCompEnabled by remember { mutableStateOf(false) }
    var compThresholdDb by remember { mutableFloatStateOf(-18.0f) }
    var compRatio by remember { mutableFloatStateOf(4.0f) }
    var compAttackMs by remember { mutableFloatStateOf(20.0f) }
    var compReleaseMs by remember { mutableFloatStateOf(150.0f) }
    var compMakeupGainDb by remember { mutableFloatStateOf(0.0f) }
    var compWetMix by remember { mutableFloatStateOf(1.0f) }
    var compGainReductionDb by remember { mutableFloatStateOf(0.0f) }

    // Digital Delay Effect States
    var isDelayEnabled by remember { mutableStateOf(false) }
    var delayTimeMs by remember { mutableFloatStateOf(250.0f) }
    var delayFeedback by remember { mutableFloatStateOf(0.40f) }
    var delayWet by remember { mutableFloatStateOf(0.40f) }

    // Reverb Effect States
    var isReverbEnabled by remember { mutableStateOf(false) }
    var reverbRoomSize by remember { mutableFloatStateOf(0.50f) }
    var reverbDamping by remember { mutableFloatStateOf(0.50f) }
    var reverbWet by remember { mutableFloatStateOf(0.33f) }

    // Brickwall Peak Limiter States
    var isLimiterEnabled by remember { mutableStateOf(true) }
    var limiterCeilingDb by remember { mutableFloatStateOf(-0.1f) }
    var limiterThresholdDb by remember { mutableFloatStateOf(-0.5f) }
    var limiterReleaseMs by remember { mutableFloatStateOf(50.0f) }
    var limiterGainReductionDb by remember { mutableFloatStateOf(0.0f) }

    // Presets State
    val presetsList = remember { mutableStateListOf<DspPreset>() }
    var selectedPresetName by remember { mutableStateOf("Flat") }
    var showSavePresetDialog by remember { mutableStateOf(false) }

    // Music Folder & App Personal Folder Tracks State
    val playlistFiles = remember { mutableStateListOf<MusicFileItem>() }
    val appFolderTracks = remember { mutableStateListOf<MusicFileItem>() }

    LaunchedEffect(Unit) {
        presetsList.clear()
        presetsList.addAll(PresetManager.getAllPresets(context))

        appFolderTracks.clear()
        appFolderTracks.addAll(VstAppFolderManager.getProcessedTracksInFolder(context))
    }

    // Decoded Audio File Player States
    var loadedAudioData by remember { mutableStateOf<DecodedAudioData?>(null) }
    var activeUri by remember { mutableStateOf<Uri?>(null) }
    var isDecodingFile by remember { mutableStateOf(false) }
    var decodingProgress by remember { mutableFloatStateOf(0.0f) }
    var decodingFileName by remember { mutableStateOf("") }
    var activeDecodeJob by remember { mutableStateOf<Job?>(null) }

    var isAudioPlaying by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(true) }
    var playbackProgress by remember { mutableFloatStateOf(0.0f) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Helper to apply a preset
    fun applyPreset(preset: DspPreset) {
        selectedPresetName = preset.name
        for (i in 0 until 10) {
            val g = preset.eqGains.getOrElse(i) { 0f }
            eqGains[i] = g
            audioEngineManager.setEqBandGain(i, g)
            if (isLiteModeEnabled) globalSystemAudioEffects.setEqBandGain(i, g)
        }

        isCompEnabled = preset.isCompEnabled
        compThresholdDb = preset.compThresholdDb
        compRatio = preset.compRatio
        compAttackMs = preset.compAttackMs
        compReleaseMs = preset.compReleaseMs
        compMakeupGainDb = preset.compMakeupGainDb
        compWetMix = preset.compWetMix
        audioEngineManager.setCompressorEnabled(isCompEnabled)
        audioEngineManager.setCompressorThresholdDb(compThresholdDb)
        audioEngineManager.setCompressorRatio(compRatio)
        audioEngineManager.setCompressorAttackMs(compAttackMs)
        audioEngineManager.setCompressorReleaseMs(compReleaseMs)
        audioEngineManager.setCompressorMakeupGainDb(compMakeupGainDb)
        audioEngineManager.setCompressorWet(compWetMix)

        isDelayEnabled = preset.isDelayEnabled
        delayTimeMs = preset.delayTimeMs
        delayFeedback = preset.delayFeedback
        delayWet = preset.delayWet
        audioEngineManager.setDelayEnabled(isDelayEnabled)
        audioEngineManager.setDelayTimeMs(delayTimeMs)
        audioEngineManager.setDelayFeedback(delayFeedback)
        audioEngineManager.setDelayWet(delayWet)

        isReverbEnabled = preset.isReverbEnabled
        reverbRoomSize = preset.reverbRoomSize
        reverbDamping = preset.reverbDamping
        reverbWet = preset.reverbWet
        audioEngineManager.setReverbEnabled(isReverbEnabled)
        audioEngineManager.setReverbRoomSize(reverbRoomSize)
        audioEngineManager.setReverbDamping(reverbDamping)
        audioEngineManager.setReverbWet(reverbWet)

        isLimiterEnabled = preset.isLimiterEnabled
        limiterCeilingDb = preset.limiterCeilingDb
        limiterThresholdDb = preset.limiterThresholdDb
        limiterReleaseMs = preset.limiterReleaseMs
        audioEngineManager.setLimiterEnabled(isLimiterEnabled)
        audioEngineManager.setLimiterCeilingDb(limiterCeilingDb)
        audioEngineManager.setLimiterThresholdDb(limiterThresholdDb)
        audioEngineManager.setLimiterReleaseMs(limiterReleaseMs)

        masterVolume = preset.masterVolume
        audioEngineManager.setMasterVolume(masterVolume)

        Toast.makeText(context, "Applied Preset: ${preset.name}", Toast.LENGTH_SHORT).show()
    }

    // Helper to decode and load audio URI
    fun loadAudioUri(uri: Uri, trackName: String? = null) {
        activeUri = uri
        isDecodingFile = true
        decodingProgress = 0.05f
        decodingFileName = trackName ?: uri.lastPathSegment ?: "Audio Track"
        errorMessage = null

        activeDecodeJob?.cancel()
        activeDecodeJob = scope.launch(Dispatchers.IO) {
            try {
                val eqArr = FloatArray(10) { eqGains[it] }
                val dspState = DspStateParams(
                    isEqEnabled = isEqEnabled,
                    eqGains = eqArr,
                    isCompEnabled = isCompEnabled, compThresh = compThresholdDb, compRatio = compRatio, compAttack = compAttackMs, compRelease = compReleaseMs, compMakeup = compMakeupGainDb, compWet = compWetMix,
                    isDelayEnabled = isDelayEnabled, delayTime = delayTimeMs, delayFeedback = delayFeedback, delayWet = delayWet,
                    isReverbEnabled = isReverbEnabled, reverbRoom = reverbRoomSize, reverbDamp = reverbDamping, reverbWet = reverbWet, reverbDry = 1.0f, reverbWidth = 1.0f,
                    isLimiterEnabled = isLimiterEnabled, limiterCeiling = limiterCeilingDb, limiterThresh = limiterThresholdDb, limiterRelease = limiterReleaseMs,
                    masterVolume = masterVolume
                )

                val fileSize = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
                val cacheKey = AudioDspCacheManager.generateCacheKey(uri, fileSize, dspState)

                val cachedData = AudioDspCacheManager.loadProcessedCache(context, cacheKey)
                val finalData = if (cachedData != null) {
                    cachedData
                } else {
                    val freshlyDecoded = AudioFileDecoder.decodeUri(context, uri) { prog ->
                        decodingProgress = prog
                    }
                    AudioDspCacheManager.saveProcessedCache(context, cacheKey, freshlyDecoded)
                    freshlyDecoded
                }

                withContext(Dispatchers.Main) {
                    loadedAudioData = finalData
                    isDecodingFile = false

                    audioEngineManager.loadAudioBuffer(
                        pcmData = finalData.pcmFloatData,
                        channels = finalData.channels,
                        sampleRate = finalData.sampleRate
                    )
                    audioEngineManager.setLooping(isLooping)
                    audioEngineManager.setWavVolume(audioTrackVolume)
                    audioEngineManager.setMasterVolume(masterVolume)
                    audioEngineManager.playAudio()
                    isAudioPlaying = true
                    playbackProgress = 0.0f

                    val durationStr = String.format(Locale.US, "%.1f", finalData.durationSeconds)
                    val cacheMsg = if (cachedData != null) " (Loaded from Cache)" else ""
                    Toast.makeText(
                        context,
                        "Playing: ${finalData.fileName} (${durationStr}s)$cacheMsg",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isDecodingFile = false
                    errorMessage = e.message ?: "Failed to decode audio file"
                    Toast.makeText(context, "Audio Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun cancelDecoding() {
        activeDecodeJob?.cancel()
        activeDecodeJob = null
        isDecodingFile = false
        decodingProgress = 0.0f
        Toast.makeText(context, "Cancelled audio processing", Toast.LENGTH_SHORT).show()
    }

    // Folder Picker Launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            scope.launch(Dispatchers.IO) {
                val scannedList = MusicFolderHelper.scanFolderForAudioFiles(context, treeUri)
                withContext(Dispatchers.Main) {
                    playlistFiles.clear()
                    playlistFiles.addAll(scannedList)
                    Toast.makeText(context, "Loaded ${scannedList.size} tracks from folder", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // File Picker Launcher
    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            loadAudioUri(uri)
        }
    }

    // MediaProjection Consent
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = Intent(context, SystemAudioService::class.java).apply {
                action = SystemAudioService.ACTION_START
                putExtra(SystemAudioService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(SystemAudioService.EXTRA_RESULT_DATA, result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            isCaptureModeRunning = true
            Toast.makeText(context, "System Audio Capture Active!", Toast.LENGTH_SHORT).show()
        } else {
            isCaptureModeRunning = false
            Toast.makeText(context, "System Audio Capture Consent Denied", Toast.LENGTH_SHORT).show()
        }
    }

    // Permissions Launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val recordAudioGranted = permissions[Manifest.permission.RECORD_AUDIO] ?: false
        if (recordAudioGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        }
    }

    fun startCaptureModeFlow() {
        val permissionsNeeded = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissionsNeeded.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(projectionManager.createScreenCaptureIntent())
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    LaunchedEffect(Unit) {
        val devices = AudioDeviceHelper.getOutputDevices(context)
        availableDevices.clear()
        availableDevices.addAll(devices)
        selectedDevice = devices.firstOrNull()
    }

    DisposableEffect(audioEngineManager) {
        val started = audioEngineManager.startAudioEngine()
        if (started) {
            stats = audioEngineManager.getStats()
            audioEngineManager.setMasterVolume(masterVolume)
            audioEngineManager.setWavVolume(audioTrackVolume)

            audioEngineManager.setEqEnabled(isEqEnabled)
            for (i in 0 until 10) {
                audioEngineManager.setEqBandGain(i, eqGains[i])
            }

            audioEngineManager.setCompressorEnabled(isCompEnabled)
            audioEngineManager.setCompressorThresholdDb(compThresholdDb)
            audioEngineManager.setCompressorRatio(compRatio)
            audioEngineManager.setCompressorAttackMs(compAttackMs)
            audioEngineManager.setCompressorReleaseMs(compReleaseMs)
            audioEngineManager.setCompressorMakeupGainDb(compMakeupGainDb)
            audioEngineManager.setCompressorWet(compWetMix)

            audioEngineManager.setDelayEnabled(isDelayEnabled)
            audioEngineManager.setDelayTimeMs(delayTimeMs)
            audioEngineManager.setDelayFeedback(delayFeedback)
            audioEngineManager.setDelayWet(delayWet)

            audioEngineManager.setReverbEnabled(isReverbEnabled)
            audioEngineManager.setReverbRoomSize(reverbRoomSize)
            audioEngineManager.setReverbDamping(reverbDamping)
            audioEngineManager.setReverbWet(reverbWet)

            audioEngineManager.setLimiterEnabled(isLimiterEnabled)
            audioEngineManager.setLimiterCeilingDb(limiterCeilingDb)
            audioEngineManager.setLimiterThresholdDb(limiterThresholdDb)
            audioEngineManager.setLimiterReleaseMs(limiterReleaseMs)
        }
        onDispose {
            audioEngineManager.stopAudioEngine()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            stats = audioEngineManager.getStats()
            compGainReductionDb = audioEngineManager.getCompressorGainReductionDb()
            limiterGainReductionDb = audioEngineManager.getLimiterGainReductionDb()
            isCaptureModeRunning = SystemAudioService.isServiceRunning
            delay(200)
        }
    }

    // Progress Monitor Loop
    LaunchedEffect(isAudioPlaying) {
        while (isAudioPlaying) {
            playbackProgress = audioEngineManager.getPlaybackProgress()
            isAudioPlaying = audioEngineManager.isAudioPlaying()
            delay(100)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("VST Player", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings Window"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("EQ & Effects") }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Dynamics") }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("File Player") }
                    )
                }
            }
        },
        bottomBar = {
            // Persistent Music Player Bottom Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = loadedAudioData?.fileName ?: "No Track Selected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isAudioPlaying) "▶ Playing" else "⏸ Paused",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledIconButton(
                                onClick = {
                                    if (isAudioPlaying) {
                                        audioEngineManager.pauseAudio()
                                        isAudioPlaying = false
                                    } else {
                                        audioEngineManager.playAudio()
                                        isAudioPlaying = true
                                    }
                                },
                                enabled = loadedAudioData != null && !isCaptureModeRunning
                            ) {
                                Icon(
                                    imageVector = if (isAudioPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isAudioPlaying) "Pause" else "Play"
                                )
                            }

                            FilledTonalIconButton(
                                onClick = {
                                    audioEngineManager.stopAudio()
                                    isAudioPlaying = false
                                    playbackProgress = 0.0f
                                },
                                enabled = loadedAudioData != null && !isCaptureModeRunning
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Stop,
                                    contentDescription = "Stop"
                                )
                            }
                        }
                    }

                    // Progress Bar & Slider
                    loadedAudioData?.let { audio ->
                        Column {
                            val currentSecs = (playbackProgress * audio.durationSeconds).coerceIn(0f, audio.durationSeconds)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatTimeSeconds(currentSecs), style = MaterialTheme.typography.labelSmall)
                                Text(formatTimeSeconds(audio.durationSeconds), style = MaterialTheme.typography.labelSmall)
                            }
                            Slider(
                                value = playbackProgress,
                                onValueChange = { progress ->
                                    playbackProgress = progress
                                    audioEngineManager.seekTo(progress)
                                },
                                valueRange = 0f..1f,
                                enabled = !isCaptureModeRunning
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> EqEffectsScreen(
                    stats = stats,
                    audioEngineManager = audioEngineManager,
                    globalSystemAudioEffects = globalSystemAudioEffects,
                    isLiteModeEnabled = isLiteModeEnabled,
                    presetsList = presetsList,
                    selectedPresetName = selectedPresetName,
                    onPresetSelected = { preset -> applyPreset(preset) },
                    onSavePresetClicked = { showSavePresetDialog = true },
                    isEqEnabled = isEqEnabled, onEqEnabledChange = { isEqEnabled = it },
                    eqGains = eqGains,
                    isDelayEnabled = isDelayEnabled, onDelayEnabledChange = { isDelayEnabled = it },
                    delayTimeMs = delayTimeMs, onDelayTimeChange = { delayTimeMs = it },
                    delayFeedback = delayFeedback, onDelayFeedbackChange = { delayFeedback = it },
                    delayWet = delayWet, onDelayWetChange = { delayWet = it },
                    isReverbEnabled = isReverbEnabled, onReverbEnabledChange = { isReverbEnabled = it },
                    reverbRoomSize = reverbRoomSize, onReverbRoomSizeChange = { reverbRoomSize = it },
                    reverbDamping = reverbDamping, onReverbDampingChange = { reverbDamping = it },
                    reverbWet = reverbWet, onReverbWetChange = { reverbWet = it },
                    masterVolume = masterVolume, onMasterVolumeChange = { masterVolume = it }
                )
                1 -> DynamicsScreen(
                    stats = stats,
                    audioEngineManager = audioEngineManager,
                    isCompEnabled = isCompEnabled, onCompEnabledChange = { isCompEnabled = it },
                    compThresholdDb = compThresholdDb, onCompThresholdChange = { compThresholdDb = it },
                    compRatio = compRatio, onCompRatioChange = { compRatio = it },
                    compAttackMs = compAttackMs, onCompAttackChange = { compAttackMs = it },
                    compReleaseMs = compReleaseMs, onCompReleaseChange = { compReleaseMs = it },
                    compMakeupGainDb = compMakeupGainDb, onCompMakeupChange = { compMakeupGainDb = it },
                    compWetMix = compWetMix, onCompWetMixChange = { compWetMix = it },
                    compGainReductionDb = compGainReductionDb,
                    isLimiterEnabled = isLimiterEnabled, onLimiterEnabledChange = { isLimiterEnabled = it },
                    limiterCeilingDb = limiterCeilingDb, onLimiterCeilingChange = { limiterCeilingDb = it },
                    limiterThresholdDb = limiterThresholdDb, onLimiterThresholdChange = { limiterThresholdDb = it },
                    limiterReleaseMs = limiterReleaseMs, onLimiterReleaseChange = { limiterReleaseMs = it },
                    limiterGainReductionDb = limiterGainReductionDb
                )
                2 -> FilePlayerScreen(
                    isCaptureModeRunning = isCaptureModeRunning,
                    stats = stats,
                    isDecodingFile = isDecodingFile,
                    decodingFileName = decodingFileName,
                    decodingProgress = decodingProgress,
                    onCancelDecoding = { cancelDecoding() },
                    errorMessage = errorMessage,
                    loadedAudioData = loadedAudioData,
                    activeUri = activeUri,
                    isAudioPlaying = isAudioPlaying,
                    isLooping = isLooping,
                    playbackProgress = playbackProgress,
                    audioTrackVolume = audioTrackVolume,
                    playlistFiles = playlistFiles,
                    appFolderTracks = appFolderTracks,
                    onSelectFile = { audioFilePickerLauncher.launch("audio/*") },
                    onSelectFolder = { folderPickerLauncher.launch(null) },
                    onSelectTrack = { musicItem -> loadAudioUri(musicItem.uri, musicItem.name) },
                    onOpenProcessedFolder = { showProcessedSongsDialog = true },
                    onSaveToAppFolder = { audio ->
                        scope.launch(Dispatchers.IO) {
                            val savedFile = VstAppFolderManager.saveProcessedTrack(
                                context = context,
                                trackName = audio.fileName,
                                pcmFloatData = audio.pcmFloatData,
                                sampleRate = audio.sampleRate,
                                channels = audio.channels
                            )
                            withContext(Dispatchers.Main) {
                                if (savedFile != null) {
                                    appFolderTracks.clear()
                                    appFolderTracks.addAll(VstAppFolderManager.getProcessedTracksInFolder(context))
                                    Toast.makeText(context, "Saved track to VSTPlayer Folder!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Failed to save track", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    onPlayPauseToggle = {
                        if (isAudioPlaying) {
                            audioEngineManager.pauseAudio()
                            isAudioPlaying = false
                        } else {
                            audioEngineManager.playAudio()
                            isAudioPlaying = true
                        }
                    },
                    onStop = {
                        audioEngineManager.stopAudio()
                        isAudioPlaying = false
                        playbackProgress = 0.0f
                    },
                    onSeek = { progress ->
                        playbackProgress = progress
                        audioEngineManager.seekTo(progress)
                    },
                    onLoopChange = { loop ->
                        isLooping = loop
                        audioEngineManager.setLooping(loop)
                    },
                    onTrackVolumeChange = { vol ->
                        audioTrackVolume = vol
                        audioEngineManager.setWavVolume(vol)
                    }
                )
            }

            // Save Preset Dialog
            if (showSavePresetDialog) {
                var newPresetName by remember { mutableStateOf("") }
                AlertDialog(
                    onDismissRequest = { showSavePresetDialog = false },
                    title = { Text("Save Custom Preset") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Type a name for your DSP preset:")
                            OutlinedTextField(
                                value = newPresetName,
                                onValueChange = { newPresetName = it },
                                singleLine = true,
                                label = { Text("Preset Name") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (newPresetName.isNotBlank()) {
                                    val eqArr = FloatArray(10) { eqGains[it] }
                                    val newPreset = DspPreset(
                                        name = newPresetName.trim(),
                                        eqGains = eqArr,
                                        isCompEnabled = isCompEnabled, compThresholdDb = compThresholdDb, compRatio = compRatio, compAttackMs = compAttackMs, compReleaseMs = compReleaseMs, compMakeupGainDb = compMakeupGainDb, compWetMix = compWetMix,
                                        isDelayEnabled = isDelayEnabled, delayTimeMs = delayTimeMs, delayFeedback = delayFeedback, delayWet = delayWet,
                                        isReverbEnabled = isReverbEnabled, reverbRoomSize = reverbRoomSize, reverbDamping = reverbDamping, reverbWet = reverbWet,
                                        isLimiterEnabled = isLimiterEnabled, limiterCeilingDb = limiterCeilingDb, limiterThresholdDb = limiterThresholdDb, limiterReleaseMs = limiterReleaseMs,
                                        masterVolume = masterVolume
                                    )
                                    PresetManager.saveCustomPreset(context, newPreset)
                                    presetsList.clear()
                                    presetsList.addAll(PresetManager.getAllPresets(context))
                                    selectedPresetName = newPreset.name
                                    showSavePresetDialog = false
                                    Toast.makeText(context, "Saved Preset '${newPreset.name}'!", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Save")
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { showSavePresetDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            // Processed Songs Folder Window / Bottom Sheet
            if (showProcessedSongsDialog) {
                ModalBottomSheet(
                    onDismissRequest = { showProcessedSongsDialog = false }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(imageVector = Icons.Default.Folder, contentDescription = "Folder", tint = MaterialTheme.colorScheme.primary)
                                Text("Processed Songs Folder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    val removed = VstAppFolderManager.detectAndRemoveDuplicates(context)
                                    appFolderTracks.clear()
                                    appFolderTracks.addAll(VstAppFolderManager.getProcessedTracksInFolder(context))
                                    Toast.makeText(context, "Cleaned $removed duplicate files!", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("Clean Duplicates")
                            }
                        }

                        if (appFolderTracks.isEmpty()) {
                            Text("No saved processed songs found in App Folder yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 350.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(appFolderTracks) { track ->
                                    val isSelected = activeUri == track.uri
                                    ElevatedCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                showProcessedSongsDialog = false
                                                loadAudioUri(track.uri, track.name)
                                            },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(track.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("%.1f MB".format(track.sizeBytes / (1024.0 * 1024.0)), style = MaterialTheme.typography.bodySmall)
                                            }
                                            Text("Play", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Settings Sheet / Modal Window
            if (showSettingsSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showSettingsSheet = false }
                ) {
                    SettingsWindowContent(
                        isCaptureModeRunning = isCaptureModeRunning,
                        onStartCaptureFlow = { startCaptureModeFlow() },
                        onStopCapture = {
                            val intent = Intent(context, SystemAudioService::class.java).apply {
                                action = SystemAudioService.ACTION_STOP
                            }
                            context.startService(intent)
                            isCaptureModeRunning = false
                        },
                        isLiteModeEnabled = isLiteModeEnabled,
                        onLiteModeChange = { enabled ->
                            if (enabled) {
                                isLiteModeEnabled = globalSystemAudioEffects.enableGlobalEffects()
                            } else {
                                globalSystemAudioEffects.disableGlobalEffects()
                                isLiteModeEnabled = false
                            }
                        },
                        globalSystemAudioEffects = globalSystemAudioEffects,
                        stats = stats,
                        availableDevices = availableDevices,
                        selectedDevice = selectedDevice,
                        isDeviceMenuExpanded = isDeviceMenuExpanded,
                        onDeviceMenuExpandedChange = { isDeviceMenuExpanded = it },
                        onDeviceSelected = { dev ->
                            selectedDevice = dev
                            isDeviceMenuExpanded = false
                            audioEngineManager.setAudioOutputDevice(dev.id)
                            stats = audioEngineManager.getStats()
                        },
                        themeSelection = themeSelection,
                        onThemeChange = onThemeChange
                    )
                }
            }
        }
    }
}

@Composable
fun EqEffectsScreen(
    stats: AudioEngineStats,
    audioEngineManager: AudioEngineManager,
    globalSystemAudioEffects: GlobalSystemAudioEffects,
    isLiteModeEnabled: Boolean,
    presetsList: List<DspPreset>,
    selectedPresetName: String,
    onPresetSelected: (DspPreset) -> Unit,
    onSavePresetClicked: () -> Unit,
    isEqEnabled: Boolean, onEqEnabledChange: (Boolean) -> Unit,
    eqGains: SnapshotStateList<Float>,
    isDelayEnabled: Boolean, onDelayEnabledChange: (Boolean) -> Unit,
    delayTimeMs: Float, onDelayTimeChange: (Float) -> Unit,
    delayFeedback: Float, onDelayFeedbackChange: (Float) -> Unit,
    delayWet: Float, onDelayWetChange: (Float) -> Unit,
    isReverbEnabled: Boolean, onReverbEnabledChange: (Boolean) -> Unit,
    reverbRoomSize: Float, onReverbRoomSizeChange: (Float) -> Unit,
    reverbDamping: Float, onReverbDampingChange: (Float) -> Unit,
    reverbWet: Float, onReverbWetChange: (Float) -> Unit,
    masterVolume: Float, onMasterVolumeChange: (Float) -> Unit
) {
    val eqLabels = listOf("31Hz", "62Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Presets Selector & Save Preset Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("DSP Presets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(onClick = onSavePresetClicked) {
                        Text("Save Preset")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presetsList.forEach { preset ->
                        FilterChip(
                            selected = selectedPresetName.equals(preset.name, ignoreCase = true),
                            onClick = { onPresetSelected(preset) },
                            label = { Text(preset.name, maxLines = 1) }
                        )
                    }
                }
            }
        }

        // 1. 10-Band Graphic Equalizer Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("10-Band Graphic Equalizer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = isEqEnabled, onCheckedChange = { en ->
                        onEqEnabledChange(en)
                        audioEngineManager.setEqEnabled(en)
                    }, enabled = stats.isRunning)
                }

                eqLabels.forEachIndexed { index, label ->
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, fontWeight = FontWeight.Medium)
                            Text(String.format(Locale.US, "%+.1f dB", eqGains[index]))
                        }
                        Slider(
                            value = eqGains[index],
                            onValueChange = { gain ->
                                eqGains[index] = gain
                                audioEngineManager.setEqBandGain(index, gain)
                                if (isLiteModeEnabled) globalSystemAudioEffects.setEqBandGain(index, gain)
                            },
                            valueRange = -15.0f..15.0f,
                            enabled = stats.isRunning && isEqEnabled
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        for (i in 0 until 10) {
                            eqGains[i] = 0.0f
                            audioEngineManager.setEqBandGain(i, 0.0f)
                            if (isLiteModeEnabled) globalSystemAudioEffects.setEqBandGain(i, 0.0f)
                        }
                    },
                    modifier = Modifier.align(Alignment.End),
                    enabled = stats.isRunning && isEqEnabled
                ) {
                    Text("Reset 10-Band EQ")
                }
            }
        }

        // 2. Digital Delay Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Digital Stereo Delay DSP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = isDelayEnabled, onCheckedChange = { en ->
                        onDelayEnabledChange(en)
                        audioEngineManager.setDelayEnabled(en)
                    }, enabled = stats.isRunning && !isLiteModeEnabled)
                }
                if (isLiteModeEnabled) {
                    Text("Delay is unavailable in Lite Mode (System Effects)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Column {
                    Text("Delay Time: ${delayTimeMs.roundToInt()} ms")
                    Slider(value = delayTimeMs, onValueChange = { t ->
                        onDelayTimeChange(t)
                        audioEngineManager.setDelayTimeMs(t)
                    }, valueRange = 10.0f..1000.0f, enabled = stats.isRunning && isDelayEnabled && !isLiteModeEnabled)
                }
                Column {
                    Text("Feedback: ${(delayFeedback * 100).roundToInt()}%")
                    Slider(value = delayFeedback, onValueChange = { fb ->
                        onDelayFeedbackChange(fb)
                        audioEngineManager.setDelayFeedback(fb)
                    }, valueRange = 0.0f..0.95f, enabled = stats.isRunning && isDelayEnabled && !isLiteModeEnabled)
                }
                Column {
                    Text("Delay Wet Mix: ${(delayWet * 100).roundToInt()}%")
                    Slider(value = delayWet, onValueChange = { wet ->
                        onDelayWetChange(wet)
                        audioEngineManager.setDelayWet(wet)
                    }, valueRange = 0.0f..1.0f, enabled = stats.isRunning && isDelayEnabled && !isLiteModeEnabled)
                }
                OutlinedButton(
                    onClick = {
                        onDelayTimeChange(250f); onDelayFeedbackChange(0.4f); onDelayWetChange(0.4f)
                        audioEngineManager.setDelayTimeMs(250f)
                        audioEngineManager.setDelayFeedback(0.4f)
                        audioEngineManager.setDelayWet(0.4f)
                    },
                    modifier = Modifier.align(Alignment.End),
                    enabled = stats.isRunning && isDelayEnabled && !isLiteModeEnabled
                ) {
                    Text("Reset Delay")
                }
            }
        }

        // 3. Lush Reverb Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Lush Reverb Effect (Freeverb DSP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = isReverbEnabled, onCheckedChange = { en ->
                        onReverbEnabledChange(en)
                        audioEngineManager.setReverbEnabled(en)
                    }, enabled = stats.isRunning)
                }
                Column {
                    Text("Room Size: ${(reverbRoomSize * 100).roundToInt()}%")
                    Slider(value = reverbRoomSize, onValueChange = { s ->
                        onReverbRoomSizeChange(s)
                        audioEngineManager.setReverbRoomSize(s)
                    }, valueRange = 0.0f..1.0f, enabled = stats.isRunning && isReverbEnabled)
                }
                Column {
                    Text("Damping: ${(reverbDamping * 100).roundToInt()}%")
                    Slider(value = reverbDamping, onValueChange = { d ->
                        onReverbDampingChange(d)
                        audioEngineManager.setReverbDamping(d)
                    }, valueRange = 0.0f..1.0f, enabled = stats.isRunning && isReverbEnabled)
                }
                Column {
                    Text("Reverb Wet Mix: ${(reverbWet * 100).roundToInt()}%")
                    Slider(value = reverbWet, onValueChange = { w ->
                        onReverbWetChange(w)
                        audioEngineManager.setReverbWet(w)
                    }, valueRange = 0.0f..1.0f, enabled = stats.isRunning && isReverbEnabled)
                }
                OutlinedButton(
                    onClick = {
                        onReverbRoomSizeChange(0.5f); onReverbDampingChange(0.5f); onReverbWetChange(0.33f)
                        audioEngineManager.setReverbRoomSize(0.5f)
                        audioEngineManager.setReverbDamping(0.5f)
                        audioEngineManager.setReverbWet(0.33f)
                    },
                    modifier = Modifier.align(Alignment.End),
                    enabled = stats.isRunning && isReverbEnabled
                ) {
                    Text("Reset Reverb")
                }
            }
        }

        // 4. Master Output Volume Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Master Output Control", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Master Volume: ${(masterVolume * 100).roundToInt()}%")
                Slider(value = masterVolume, onValueChange = { v ->
                    onMasterVolumeChange(v)
                    audioEngineManager.setMasterVolume(v)
                }, valueRange = 0f..1f, enabled = stats.isRunning)
            }
        }
    }
}

@Composable
fun DynamicsScreen(
    stats: AudioEngineStats,
    audioEngineManager: AudioEngineManager,
    isCompEnabled: Boolean, onCompEnabledChange: (Boolean) -> Unit,
    compThresholdDb: Float, onCompThresholdChange: (Float) -> Unit,
    compRatio: Float, onCompRatioChange: (Float) -> Unit,
    compAttackMs: Float, onCompAttackChange: (Float) -> Unit,
    compReleaseMs: Float, onCompReleaseChange: (Float) -> Unit,
    compMakeupGainDb: Float, onCompMakeupChange: (Float) -> Unit,
    compWetMix: Float, onCompWetMixChange: (Float) -> Unit,
    compGainReductionDb: Float,
    isLimiterEnabled: Boolean, onLimiterEnabledChange: (Boolean) -> Unit,
    limiterCeilingDb: Float, onLimiterCeilingChange: (Float) -> Unit,
    limiterThresholdDb: Float, onLimiterThresholdChange: (Float) -> Unit,
    limiterReleaseMs: Float, onLimiterReleaseChange: (Float) -> Unit,
    limiterGainReductionDb: Float
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Dynamic Range Compressor Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Dynamic Range Compressor DSP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = isCompEnabled, onCheckedChange = { en ->
                        onCompEnabledChange(en)
                        audioEngineManager.setCompressorEnabled(en)
                    }, enabled = stats.isRunning)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Gain Reduction:", fontWeight = FontWeight.Medium)
                    Text(String.format(Locale.US, "%.1f dB", compGainReductionDb), fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Threshold: ${String.format(Locale.US, "%.1f dB", compThresholdDb)}")
                    Slider(value = compThresholdDb, onValueChange = { th ->
                        onCompThresholdChange(th)
                        audioEngineManager.setCompressorThresholdDb(th)
                    }, valueRange = -60.0f..0.0f, enabled = stats.isRunning && isCompEnabled)
                }
                Column {
                    Text("Ratio: ${String.format(Locale.US, "%.1f:1", compRatio)}")
                    Slider(value = compRatio, onValueChange = { r ->
                        onCompRatioChange(r)
                        audioEngineManager.setCompressorRatio(r)
                    }, valueRange = 1.0f..20.0f, enabled = stats.isRunning && isCompEnabled)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Attack: ${compAttackMs.roundToInt()} ms")
                        Slider(value = compAttackMs, onValueChange = { atk ->
                            onCompAttackChange(atk)
                            audioEngineManager.setCompressorAttackMs(atk)
                        }, valueRange = 1.0f..200.0f, enabled = stats.isRunning && isCompEnabled)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Release: ${compReleaseMs.roundToInt()} ms")
                        Slider(value = compReleaseMs, onValueChange = { rel ->
                            onCompReleaseChange(rel)
                            audioEngineManager.setCompressorReleaseMs(rel)
                        }, valueRange = 10.0f..1000.0f, enabled = stats.isRunning && isCompEnabled)
                    }
                }
                Column {
                    Text("Makeup Gain: ${String.format(Locale.US, "+%.1f dB", compMakeupGainDb)}")
                    Slider(value = compMakeupGainDb, onValueChange = { m ->
                        onCompMakeupChange(m)
                        audioEngineManager.setCompressorMakeupGainDb(m)
                    }, valueRange = 0.0f..24.0f, enabled = stats.isRunning && isCompEnabled)
                }
                Column {
                    Text("Compressor Mix: ${(compWetMix * 100).roundToInt()}%")
                    Slider(value = compWetMix, onValueChange = { w ->
                        onCompWetMixChange(w)
                        audioEngineManager.setCompressorWet(w)
                    }, valueRange = 0.0f..1.0f, enabled = stats.isRunning && isCompEnabled)
                }
                OutlinedButton(
                    onClick = {
                        onCompThresholdChange(-18f); onCompRatioChange(4f); onCompAttackChange(20f); onCompReleaseChange(150f); onCompMakeupChange(0f); onCompWetMixChange(1f)
                        audioEngineManager.setCompressorThresholdDb(-18f)
                        audioEngineManager.setCompressorRatio(4f)
                        audioEngineManager.setCompressorAttackMs(20f)
                        audioEngineManager.setCompressorReleaseMs(150f)
                        audioEngineManager.setCompressorMakeupGainDb(0f)
                        audioEngineManager.setCompressorWet(1f)
                    },
                    modifier = Modifier.align(Alignment.End),
                    enabled = stats.isRunning && isCompEnabled
                ) {
                    Text("Reset Compressor")
                }
            }
        }

        // 2. Brickwall Peak Limiter Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Brickwall Peak Limiter DSP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Switch(checked = isLimiterEnabled, onCheckedChange = { en ->
                        onLimiterEnabledChange(en)
                        audioEngineManager.setLimiterEnabled(en)
                    }, enabled = stats.isRunning)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Peak Reduction:", fontWeight = FontWeight.Medium)
                    Text(String.format(Locale.US, "%.1f dB", limiterGainReductionDb), fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("Ceiling: ${String.format(Locale.US, "%.1f dBFS", limiterCeilingDb)}")
                    Slider(value = limiterCeilingDb, onValueChange = { c ->
                        onLimiterCeilingChange(c)
                        audioEngineManager.setLimiterCeilingDb(c)
                    }, valueRange = -12.0f..0.0f, enabled = stats.isRunning && isLimiterEnabled)
                }
                Column {
                    Text("Threshold: ${String.format(Locale.US, "%.1f dBFS", limiterThresholdDb)}")
                    Slider(value = limiterThresholdDb, onValueChange = { th ->
                        onLimiterThresholdChange(th)
                        audioEngineManager.setLimiterThresholdDb(th)
                    }, valueRange = -24.0f..0.0f, enabled = stats.isRunning && isLimiterEnabled)
                }
                Column {
                    Text("Release: ${limiterReleaseMs.roundToInt()} ms")
                    Slider(value = limiterReleaseMs, onValueChange = { rel ->
                        onLimiterReleaseChange(rel)
                        audioEngineManager.setLimiterReleaseMs(rel)
                    }, valueRange = 5.0f..500.0f, enabled = stats.isRunning && isLimiterEnabled)
                }
                OutlinedButton(
                    onClick = {
                        onLimiterCeilingChange(-0.1f); onLimiterThresholdChange(-0.5f); onLimiterReleaseChange(50f)
                        audioEngineManager.setLimiterCeilingDb(-0.1f)
                        audioEngineManager.setLimiterThresholdDb(-0.5f)
                        audioEngineManager.setLimiterReleaseMs(50f)
                    },
                    modifier = Modifier.align(Alignment.End),
                    enabled = stats.isRunning && isLimiterEnabled
                ) {
                    Text("Reset Limiter")
                }
            }
        }
    }
}

@Composable
fun FilePlayerScreen(
    isCaptureModeRunning: Boolean,
    stats: AudioEngineStats,
    isDecodingFile: Boolean,
    decodingFileName: String,
    decodingProgress: Float,
    onCancelDecoding: () -> Unit,
    errorMessage: String?,
    loadedAudioData: DecodedAudioData?,
    activeUri: Uri?,
    isAudioPlaying: Boolean,
    isLooping: Boolean,
    playbackProgress: Float,
    audioTrackVolume: Float,
    playlistFiles: List<MusicFileItem>,
    appFolderTracks: List<MusicFileItem>,
    onSelectFile: () -> Unit,
    onSelectFolder: () -> Unit,
    onSelectTrack: (MusicFileItem) -> Unit,
    onOpenProcessedFolder: () -> Unit,
    onSaveToAppFolder: (DecodedAudioData) -> Unit,
    onPlayPauseToggle: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Float) -> Unit,
    onLoopChange: (Boolean) -> Unit,
    onTrackVolumeChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Selection Actions & Processing Queue Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("File Player Actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSelectFile,
                        modifier = Modifier.weight(1f),
                        enabled = stats.isRunning && !isDecodingFile && !isCaptureModeRunning
                    ) {
                        Text("Select Single File")
                    }

                    OutlinedButton(
                        onClick = onSelectFolder,
                        modifier = Modifier.weight(1f),
                        enabled = !isCaptureModeRunning
                    ) {
                        Text("Select Music Folder")
                    }
                }

                // Processing Queue & Progress UI Card
                if (isDecodingFile) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Processing: $decodingFileName",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = onCancelDecoding) {
                                    Text("Cancel")
                                }
                            }

                            LinearProgressIndicator(
                                progress = { decodingProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Decoding & Applying DSP: ${(decodingProgress * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                errorMessage?.let { error ->
                    Text(text = error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // Active Track Transport Controls Card
        loadedAudioData?.let { audio ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Now Playing: ${audio.fileName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Format: ${audio.mimeType.substringAfter("/")}")
                        Text("Duration: %.1fs".format(audio.durationSeconds))
                    }

                    OutlinedButton(
                        onClick = { onSaveToAppFolder(audio) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isCaptureModeRunning
                    ) {
                        Text("Save Processed Track to App Folder")
                    }

                    // Transport controls
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = onPlayPauseToggle, modifier = Modifier.weight(1f), enabled = !isCaptureModeRunning) {
                            Text(if (isAudioPlaying) "Pause" else "Play")
                        }
                        OutlinedButton(onClick = onStop, modifier = Modifier.weight(1f), enabled = !isCaptureModeRunning) {
                            Text("Stop")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Loop", style = MaterialTheme.typography.bodyMedium)
                            Spacer(modifier = Modifier.width(4.dp))
                            Switch(checked = isLooping, onCheckedChange = onLoopChange, enabled = !isCaptureModeRunning)
                        }
                    }

                    // Progress Slider
                    Column {
                        val currentSecs = (playbackProgress * audio.durationSeconds).coerceIn(0f, audio.durationSeconds)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatTimeSeconds(currentSecs), style = MaterialTheme.typography.labelSmall)
                            Text(formatTimeSeconds(audio.durationSeconds), style = MaterialTheme.typography.labelSmall)
                        }
                        Slider(value = playbackProgress, onValueChange = onSeek, valueRange = 0f..1f, enabled = !isCaptureModeRunning)
                    }

                    // Track Volume
                    Column {
                        Text("Track Volume: ${(audioTrackVolume * 100).roundToInt()}%")
                        Slider(value = audioTrackVolume, onValueChange = onTrackVolumeChange, valueRange = 0f..1f, enabled = !isCaptureModeRunning)
                    }
                }
            }
        }

        // "Processed Songs" Dedicated Folder Card (Click to open Processed Songs Window)
        ElevatedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onOpenProcessedFolder() }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(imageVector = Icons.Default.Folder, contentDescription = "Folder", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                    Column {
                        Text("Processed Songs Folder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${appFolderTracks.size} saved processed tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("Browse ➔", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Folder Playlist Tracks Card
        if (playlistFiles.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Folder Tracks (${playlistFiles.size} files)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        playlistFiles.forEach { track ->
                            val isSelected = activeUri == track.uri
                            ElevatedCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectTrack(track) },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.name, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("%.1f MB".format(track.sizeBytes / (1024.0 * 1024.0)), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(
                                        text = if (isSelected && isAudioPlaying) "▶ Playing" else "Process & Play",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsWindowContent(
    isCaptureModeRunning: Boolean,
    onStartCaptureFlow: () -> Unit,
    onStopCapture: () -> Unit,
    isLiteModeEnabled: Boolean,
    onLiteModeChange: (Boolean) -> Unit,
    globalSystemAudioEffects: GlobalSystemAudioEffects,
    stats: AudioEngineStats,
    availableDevices: List<AudioOutputDevice>,
    selectedDevice: AudioOutputDevice?,
    isDeviceMenuExpanded: Boolean,
    onDeviceMenuExpandedChange: (Boolean) -> Unit,
    onDeviceSelected: (AudioOutputDevice) -> Unit,
    themeSelection: Int,
    onThemeChange: (Int) -> Unit
) {
    val context = LocalContext.current
    var cacheInfo by remember { mutableStateOf(AudioDspCacheManager.getCacheInfo(context)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings & Global Modes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // 1. Capture Mode Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isCaptureModeRunning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Process all system audio (capture mode)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Switch(checked = isCaptureModeRunning, onCheckedChange = { en ->
                        if (en) onStartCaptureFlow() else onStopCapture()
                    }, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                }
                Text(
                    text = if (isCaptureModeRunning) "● Active — Processing Spotify, YouTube, Games through C++ DSP" else "○ Inactive — Turn switch ON to capture device audio",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // 2. Lite Mode Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Lite mode (system audio effects)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Switch(checked = isLiteModeEnabled, onCheckedChange = onLiteModeChange)
                }
                Text(
                    text = if (isLiteModeEnabled) "● Active — Using system AudioEffect framework" else "○ Inactive — Optional fallback mode",
                    style = MaterialTheme.typography.bodySmall
                )
                if (isLiteModeEnabled) {
                    OutlinedButton(
                        onClick = {
                            globalSystemAudioEffects.testSquashCompressor()
                            Toast.makeText(context, "Test squash applied!", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Test squash")
                    }
                }
            }
        }

        // 3. Audio DSP Cache Management Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Processed Audio DSP Cache", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val cacheMb = cacheInfo.second / (1024.0 * 1024.0)
                Text("Cache Usage: ${cacheInfo.first} tracks (%.1f MB)".format(cacheMb), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(
                    onClick = {
                        AudioDspCacheManager.clearCache(context)
                        cacheInfo = AudioDspCacheManager.getCacheInfo(context)
                        Toast.makeText(context, "Cleared DSP Cache!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Clear Cache")
                }
            }
        }

        // 4. Output Device Routing Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Audio Output Device Routing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                ExposedDropdownMenuBox(
                    expanded = isDeviceMenuExpanded,
                    onExpandedChange = onDeviceMenuExpandedChange
                ) {
                    OutlinedTextField(
                        value = selectedDevice?.name ?: "System Default",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Selected Output Device") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = isDeviceMenuExpanded) },
                        modifier = Modifier.menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = isDeviceMenuExpanded,
                        onDismissRequest = { onDeviceMenuExpandedChange(false) }
                    ) {
                        availableDevices.forEach { dev ->
                            DropdownMenuItem(
                                text = { Text(dev.name) },
                                onClick = { onDeviceSelected(dev) }
                            )
                        }
                    }
                }
            }
        }

        // 5. App Theme Mode Card
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("App Theme Mode", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = themeSelection == 0,
                        onClick = { onThemeChange(0) },
                        label = { Text("System") }
                    )
                    FilterChip(
                        selected = themeSelection == 1,
                        onClick = { onThemeChange(1) },
                        label = { Text("Dark") }
                    )
                    FilterChip(
                        selected = themeSelection == 2,
                        onClick = { onThemeChange(2) },
                        label = { Text("Light") }
                    )
                }
            }
        }

        // 6. Diagnostics Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Engine Stream Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                HorizontalDivider()
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Sample Rate:")
                    Text("${stats.sampleRate} Hz")
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Buffer Size:")
                    Text("${stats.bufferSize} frames")
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Glitch / Underruns:")
                    Text("${stats.underrunCount} xruns")
                }
            }
        }
    }
}

private fun formatTimeSeconds(seconds: Float): String {
    val totalSecs = seconds.roundToInt()
    val mins = totalSecs / 60
    val secs = totalSecs % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
