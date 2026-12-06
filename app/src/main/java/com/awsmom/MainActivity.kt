
package com.awsmom

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.*
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface
import android.view.ViewGroup

class MainActivity : Activity() {

    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var audioThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var volume = 1f

    private lateinit var status: TextView
    private lateinit var startButton: Button

    private val bg = Color.rgb(13, 15, 25)
    private val purple = Color.rgb(135, 100, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 35, 24, 20)
            setBackgroundColor(bg)
        }

        fun text(value: String, size: Float, color: Int): TextView {
            return TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
        }

        root.addView(text("VEX MIXER", 30f, Color.WHITE))
        root.addView(text("LIVE AUDIO STUDIO", 12f, purple))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(15, 25, 15, 25)
            setBackgroundColor(Color.rgb(29, 31, 46))
        }

        val mic = text("🎙 MICROPHONE INPUT", 19f, Color.WHITE)
        panel.addView(mic)

        status = text("● STOPPED", 16f, Color.LTGRAY)
        status.setPadding(0, 25, 0, 25)
        panel.addView(status)

        startButton = Button(this).apply {
            text = "START MICROPHONE"
            setTextColor(Color.WHITE)
            setBackgroundColor(purple)
            setOnClickListener {
                if (running) stopAudio() else checkPermission()
            }
        }

        panel.addView(startButton)

        root.addView(
            panel,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 35 }
        )

        root.addView(
            text("MASTER VOLUME", 17f, Color.WHITE).apply {
                setPadding(0, 35, 0, 5)
            }
        )

        val slider = SeekBar(this).apply {
            max = 200
            progress = 100
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?, value: Int, user: Boolean
                    ) {
                        volume = value / 100f
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )
        }

        root.addView(slider)

        root.addView(
            text("AUDIO ENGINE", 18f, Color.WHITE).apply {
                setPadding(0, 35, 0, 15)
            }
        )

        val info = text(
            "Microphone Monitor\n\n" +
            "Sample Rate: 48000 Hz\n" +
            "Channel: Mono\n" +
            "Engine: AudioRecord / AudioTrack\n\n" +
            "More effects coming soon",
            14f,
            Color.LTGRAY
        )
        root.addView(info)

        setContentView(root)
    }

    private fun checkPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED) {
            startAudio()
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO), 100
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )
        if (requestCode == 100 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startAudio()
        }
    }

    private fun startAudio() {
        try {
            val rate = 48000
            val bufferSize = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )

            if (bufferSize <= 0) {
                Toast.makeText(this, "Audio unavailable", Toast.LENGTH_LONG).show()
                return
            }

            recorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize * 2
            )

            player = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            recorder?.startRecording()
            player?.play()

            running = true
            startButton.text = "STOP MICROPHONE"
            status.text = "● LIVE"
            status.setTextColor(Color.GREEN)

            audioThread = Thread {
                val data = ShortArray(bufferSize / 2)

                while (running) {
                    val count = recorder?.read(data, 0, data.size) ?: -1

                    if (count > 0) {
                        for (i in 0 until count) {
                            data[i] = (
                                data[i] * volume
                            ).toInt().coerceIn(-32768, 32767).toShort()
                        }
                        player?.write(data, 0, count)
                    }
                }
            }
            audioThread?.start()

        } catch (e: Exception) {
            stopAudio()
            Toast.makeText(this, e.message ?: "Audio error", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopAudio() {
        running = false

        try { recorder?.stop() } catch (_: Exception) {}
        try { player?.pause() } catch (_: Exception) {}
        try { player?.flush() } catch (_: Exception) {}

        audioThread?.join(500)

        try { recorder?.release() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}

        recorder = null
        player = null

        runOnUiThread {
            status.text = "● STOPPED"
            status.setTextColor(Color.LTGRAY)
            startButton.text = "START MICROPHONE"
        }
    }

    override fun onDestroy() {
        stopAudio()
        super.onDestroy()
    }
}
