package com.example.audiorecorder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.IOException

class AudioRecorderService : Service() {

    private var recorder: MediaRecorder? = null
    private var fileName: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        fileName = intent?.getStringExtra(EXTRA_FILE_NAME) ?: ""

        when (intent?.action) {
            ACTION_START_RECORDING -> startRecording()
            ACTION_STOP_RECORDING -> stopRecording()
        }

        return START_NOT_STICKY
    }

    private fun startRecording() {
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Audio Recorder")
            .setContentText("Recording in progress")
            .setSmallIcon(R.drawable.ic_mic)
            .build()

        startForeground(NOTIFICATION_ID, notification)

        recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            MediaRecorder()
        }.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.THREE_GPP)
            setOutputFile(fileName)
            setAudioEncoder(MediaRecorder.AudioEncoder.AMR_NB)

            try {
                prepare()
            } catch (e: IOException) {
                Log.e(LOG_TAG, "prepare() failed")
            }

            start()
        }
    }

    private fun stopRecording() {
        recorder?.apply {
            stop()
            release()
        }
        recorder = null
        stopForeground(true)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID, 
                "Audio Recorder Service Channel",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        const val ACTION_START_RECORDING = "com.example.audiorecorder.START_RECORDING"
        const val ACTION_STOP_RECORDING = "com.example.audiorecorder.STOP_RECORDING"
        const val EXTRA_FILE_NAME = "com.example.audiorecorder.FILE_NAME"
        const val CHANNEL_ID = "AudioRecorderServiceChannel"
        const val NOTIFICATION_ID = 1
        private const val LOG_TAG = "AudioRecorderService"
    }
}