package `in`.diganta.aurabutler.callassistant

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.annotation.SuppressLint
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Single-stream PCM recorder for Call Assistant.
 *
 * One AudioRecord PCM microphone stream is opened per call and tees available
 * frames into the VAD/Whisper path and, optionally, a local WAV file.
 *
 * This is microphone input only, not a cellular call recording. Android may
 * restrict ordinary-app microphone capture while a voice call is active, and
 * successful AudioRecord initialization does not prove that caller audio is
 * present. The app must not claim it has a full two-way call recording or a
 * dependable live transcript unless the target handset demonstrates that behavior.
 *
 * WAV output is app-scoped and optional. If the microphone is unavailable or
 * silent, the assistant must handle that as an audio-unavailable condition.
 */
class CallAssistantRecorder constructor(
    private val context: Context,
    private val sampleRate: Int,
    private val onPcm: (FloatArray) -> Unit
) {
    private companion object {
        const val TAG = "CallAssistantRecorder"
    }

    private val recording = AtomicBoolean(false)
    private var audioRecord: AudioRecord? = null
    private var captureThread: Thread? = null
    @Volatile private var dataOutputStream: DataOutputStream? = null
    private var recordingFile: File? = null
    @Volatile private var pcmByteCount = 0L

    fun start(recordingFile: File?): Boolean {
        if (recording.get()) return true
        if (ContextCompat.checkSelfPermission(context,
            android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Record audio permission not granted; recorder will not start.")
            return false
        }
        this.recordingFile = recordingFile
        val recorder = createRecorder() ?: return false
        audioRecord = recorder
        val started = runCatching { recorder.startRecording() }.isSuccess
        if (!started || recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { recorder.release() }
            audioRecord = null
            Log.w(TAG, "AudioRecord did not reach RECORDSTATE_RECORDING")
            return false
        }

        if (recordingFile != null) {
            openRecordingFile(recordingFile)
        }

        recording.set(true)
        captureThread = thread(name = "CallAssistantRecorder", isDaemon = true) {
            val frameSize = sampleRate / 10 // 100 ms frames
            val buffer = ShortArray(frameSize.coerceAtLeast(160))
            while (recording.get()) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count < 0) break
                if (count == 0) continue
                val pcm = FloatArray(count) { buffer[it] / 32768f }
                onPcm(pcm)
                writeRecording(pcm, count)
            }
        }
        Log.i(TAG, "CallAssistantRecorder started (sampleRate=$sampleRate, recording=${recordingFile != null})")
        return true
    }

    fun stop() {
        if (!recording.compareAndSet(true, false)) return
        captureThread?.join(2_000)
        captureThread = null
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null
        closeRecordingFile()
        Log.i(TAG, "CallAssistantRecorder stopped (pcmBytes=$pcmByteCount)")
    }

    fun isRecording(): Boolean = recording.get()

    @SuppressLint("MissingPermission")
    private fun createRecorder(): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )

        val minBufferSize = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufferSize <= 0) return null

        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBufferSize * 3, 9_600)
                )
            }.getOrNull() ?: continue
            if (candidate.state == AudioRecord.STATE_INITIALIZED) return candidate
            runCatching { candidate.release() }
        }
        return null
    }

    private fun openRecordingFile(file: File) {
        try {
            if (ContextCompat.checkSelfPermission(context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w(TAG, "Write external storage permission not granted; recording file disabled.")
                dataOutputStream = null
                return
            }
            file.parentFile?.mkdirs()
            val stream = DataOutputStream(BufferedOutputStream(FileOutputStream(file)))
            writeWavHeader(stream, sampleRate)
            dataOutputStream = stream
        } catch (e: Exception) {
            Log.w(TAG, "Could not open recording file", e)
            dataOutputStream = null
        }
    }

    private fun writeRecording(pcm: FloatArray, count: Int) {
        val out = dataOutputStream ?: return
        try {
            for (i in 0 until count) {
                val sample = (pcm[i] * 32767f).toInt()
                out.write(sample and 0xFF)
                out.write((sample shr 8) and 0xFF)
            }
            pcmByteCount += count.toLong() * 2L
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write PCM frame to recording", e)
            dataOutputStream = null
        }
    }

    private fun closeRecordingFile() {
        val out = dataOutputStream
        dataOutputStream = null
        val file = recordingFile
        recordingFile = null
        if (out == null) return
        try {
            out.flush()
            out.close()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to close recording stream", e)
        }
        // Patch WAV header sizes now that we know the PCM byte count.
        file?.let { patchWavHeader(it, pcmByteCount, sampleRate) }
    }

    private fun patchWavHeader(file: File, pcmBytes: Long, sampleRate: Int) {
        try {
            RandomAccessFile(file, "rw").use { raf ->
                // RandomAccessFile writes big-endian; WAV needs little-endian.
                // Write each 4-byte int as 4 explicit little-endian bytes.
                fun writeIntLE(offset: Long, value: Int) {
                    raf.seek(offset)
                    raf.writeByte(value and 0xFF)
                    raf.writeByte((value shr 8) and 0xFF)
                    raf.writeByte((value shr 16) and 0xFF)
                    raf.writeByte((value shr 24) and 0xFF)
                }
                // RIFF chunk size = 4 (WAVE) + 8 (fmt id+size) + 16 (fmt data) + 8 (data id+size) + pcmBytes
                val riffSize = 36 + pcmBytes
                writeIntLE(4, riffSize.toInt())
                // data subchunk size at offset 40
                writeIntLE(40, pcmBytes.toInt())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to patch WAV header", e)
        }
    }

    private fun writeWavHeader(out: DataOutputStream, sampleRate: Int) {
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(0) // chunk size patched later
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // subchunk1 size
        header.putShort(1) // audio format PCM
        header.putShort(1) // channels mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2) // byte rate
        header.putShort(2) // block align
        header.putShort(16) // bits per sample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(0) // subchunk2 size patched later
        out.write(header.array())
    }
}
