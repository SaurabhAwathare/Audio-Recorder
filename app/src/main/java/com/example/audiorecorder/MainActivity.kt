package com.example.audiorecorder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val LOG_TAG = "AudioRecordTest"
private const val REQUEST_RECORD_AUDIO_PERMISSION = 200

class MainActivity : AppCompatActivity() {

    private var player: MediaPlayer? = null
    private var isRecording = false
    private var isPlaying = false

    private lateinit var recordButton: ImageButton
    private lateinit var stopButton: ImageButton
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: RecordingAdapter

    private val recordings = mutableListOf<String>()

    // Permissions list computed at runtime
    private val requiredPermissions: Array<String>
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        recyclerView = findViewById(R.id.recyclerView)
        recordButton = findViewById(R.id.recordButton)
        stopButton = findViewById(R.id.stopButton)

        recyclerView.layoutManager = LinearLayoutManager(this)
        adapter = RecordingAdapter(recordings,
            { fileName -> startPlaying(fileName) },
            { fileName -> showRenameDialog(fileName) }
        )
        recyclerView.adapter = adapter

        stopButton.isEnabled = false

        recordButton.setOnClickListener { startRecording() }
        stopButton.setOnClickListener {
            if (isRecording) {
                stopRecording()
            } else if (isPlaying) {
                stopPlaying()
            }
        }

        checkAndRequestPermissions()
        loadRecordings()
    }

    private fun checkAndRequestPermissions() {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing, REQUEST_RECORD_AUDIO_PERMISSION)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_RECORD_AUDIO_PERMISSION) return

        // Make sure RECORD_AUDIO is granted specifically
        val audioGranted = permissions.indexOf(Manifest.permission.RECORD_AUDIO).let { idx ->
            if (idx >= 0 && idx < grantResults.size) grantResults[idx] == PackageManager.PERMISSION_GRANTED
            else ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        }

        if (!audioGranted) {
            Toast.makeText(this, "Recording permission is required.", Toast.LENGTH_LONG).show()
            finish()
        } else {
            // Permission granted — good moment to load recordings again
            loadRecordings()
        }
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "App needs microphone permission to record.", Toast.LENGTH_SHORT).show()
            checkAndRequestPermissions()
            return
        }

        val cacheDir = externalCacheDir
        if (cacheDir == null) {
            Toast.makeText(this, "External cache directory unavailable.", Toast.LENGTH_LONG).show()
            Log.e(LOG_TAG, "externalCacheDir is null; cannot create recording file.")
            return
        }

        val sdf = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.getDefault())
        val currentDateAndTime = sdf.format(Date())
        val fileName = "${cacheDir.absolutePath}/recording_$currentDateAndTime.3gp"

        val serviceIntent = Intent(this, AudioRecorderService::class.java).apply {
            action = AudioRecorderService.ACTION_START_RECORDING
            putExtra(AudioRecorderService.EXTRA_FILE_NAME, fileName)
        }

        try {
            // Use startForegroundService on O+ for long-running recording services
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(this, serviceIntent)
            } else {
                startService(serviceIntent)
            }

            isRecording = true
            updateUiStates()
        } catch (ex: Exception) {
            Log.e(LOG_TAG, "Failed to start recording service", ex)
            Toast.makeText(this, "Could not start recorder service.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopRecording() {
        val serviceIntent = Intent(this, AudioRecorderService::class.java).apply {
            action = AudioRecorderService.ACTION_STOP_RECORDING
        }
        try {
            startService(serviceIntent)
        } catch (ex: Exception) {
            Log.e(LOG_TAG, "Failed to stop recording service", ex)
        }
        isRecording = false
        updateUiStates()
        loadRecordings()
    }

    private fun startPlaying(fileName: String) {
        if (isRecording) {
            Toast.makeText(this, "Cannot play audio while recording.", Toast.LENGTH_SHORT).show()
            return
        }

        if (isPlaying) {
            stopPlaying()
        }

        val file = File(fileName)
        if (!file.exists()) {
            Toast.makeText(this, "Selected file doesn't exist.", Toast.LENGTH_SHORT).show()
            loadRecordings()
            return
        }

        val newPlayer = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
        }

        try {
            newPlayer.setDataSource(fileName)
            newPlayer.prepare()
            newPlayer.start()
            newPlayer.setOnCompletionListener { stopPlaying() }

            this.player = newPlayer
            isPlaying = true
            updateUiStates()
        } catch (e: IOException) {
            Log.e(LOG_TAG, "MediaPlayer prepare() failed for $fileName", e)
            Toast.makeText(this@MainActivity, "Could not play the recording.", Toast.LENGTH_SHORT).show()
            newPlayer.release()
            stopPlaying()
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Unexpected error starting playback", e)
            Toast.makeText(this@MainActivity, "Playback error.", Toast.LENGTH_SHORT).show()
            newPlayer.release()
            stopPlaying()
        }
    }

    private fun stopPlaying() {
        try {
            player?.stop()
        } catch (_: Exception) { /* ignore */ }
        player?.release()
        player = null
        isPlaying = false
        updateUiStates()
    }

    private fun updateUiStates() {
        // If either recording or playing, disable record button. Stop button enabled only when recording/playing.
        recordButton.isEnabled = !(isRecording || isPlaying)
        stopButton.isEnabled = (isRecording || isPlaying)
    }

    private fun loadRecordings() {
        recordings.clear()
        val files = externalCacheDir?.listFiles()
        if (files == null) {
            Log.w(LOG_TAG, "No files found in externalCacheDir (null or inaccessible).")
            runOnUiThread { adapter.notifyDataSetChanged() }
            return
        }

        files.sortedByDescending { it.lastModified() }
            .filter { it.name.endsWith(".3gp") }
            .forEach { recordings.add(it.absolutePath) }

        runOnUiThread { adapter.notifyDataSetChanged() }
    }

    private fun showRenameDialog(oldFilePath: String) {
        val editText = EditText(this)
        val oldFile = File(oldFilePath)
        AlertDialog.Builder(this)
            .setTitle("Rename recording")
            .setView(editText)
            .setPositiveButton("Rename") { _, _ ->
                val newNameRaw = editText.text.toString().trim()
                if (newNameRaw.isEmpty()) {
                    Toast.makeText(this, "Name cannot be empty.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (newNameRaw.contains("/") || newNameRaw.contains("\\")) {
                    Toast.makeText(this, "Invalid characters in file name.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val newFile = File(oldFile.parentFile, "$newNameRaw.3gp")
                if (newFile.exists()) {
                    Toast.makeText(this, "A file with that name already exists.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val ok = oldFile.renameTo(newFile)
                if (!ok) {
                    Toast.makeText(this, "Rename failed.", Toast.LENGTH_SHORT).show()
                    Log.e(LOG_TAG, "Failed to rename ${oldFile.absolutePath} -> ${newFile.absolutePath}")
                } else {
                    loadRecordings()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onStop() {
        super.onStop()
        // Release player to free resources when activity is not visible
        player?.release()
        player = null
        isPlaying = false
        updateUiStates()
    }

    override fun onDestroy() {
        super.onDestroy()
        // Extra cleanup
        player?.release()
        player = null
    }
}
