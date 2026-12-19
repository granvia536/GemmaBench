package com.granvia.gemmabench

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private var modelFile: File? = null
    private val history = mutableListOf<String>()
    private lateinit var status: TextView
    private lateinit var results: TextView
    private lateinit var modelLabel: TextView
    private lateinit var specs: TextView
    private lateinit var runCpu: Button
    private lateinit var runGpu: Button
    private lateinit var runBoth: Button

    private val prompt = "Write a clear paragraph of approximately 120 words explaining why measuring on-device AI performance matters. Do not use a list."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refreshDeviceInfo()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFF10151D.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(text("GEMMABENCH", 24, 0xFFFFFFFF.toInt(), true))
        content.addView(text("On-device AI performance lab", 14, 0xFF9EADBD.toInt()))
        content.addView(gap(18))
        content.addView(section("YOUR PHONE"))
        specs = text("Reading device information…", 14, 0xFFE4EAF1.toInt())
        content.addView(specs)
        content.addView(gap(18))
        content.addView(section("MODEL"))
        modelLabel = text("No model selected", 14, 0xFFE4EAF1.toInt())
        content.addView(modelLabel)
        content.addView(actionButton("SELECT .litertlm MODEL") { chooseModel() })
        content.addView(text("Select gemma3-1b-it-int4.litertlm from your phone. The model stays on-device and is not included in the APK.", 12, 0xFF9EADBD.toInt()))
        content.addView(gap(18))
        content.addView(section("BENCHMARK"))
        status = text("Select your model to begin.", 14, 0xFFB7C7D8.toInt())
        content.addView(status)
        runCpu = actionButton("RUN CPU TEST") { startBenchmark("CPU") }
        runGpu = actionButton("RUN GPU TEST") { startBenchmark("GPU") }
        runBoth = actionButton("COMPARE CPU + GPU") { startBenchmark("BOTH") }
        content.addView(runCpu)
        content.addView(runGpu)
        content.addView(runBoth)
        content.addView(gap(10))
        content.addView(text("Each run uses LiteRT-LM's native benchmark with the same 128-token prefill and 128-token decode target. GPU is marked unavailable if its backend fails; no CPU fallback is counted as a GPU result.", 12, 0xFF9EADBD.toInt()))
        content.addView(gap(18))
        content.addView(section("RESULTS"))
        results = text("No benchmark results yet.", 14, 0xFFE4EAF1.toInt())
        content.addView(results)
        content.addView(actionButton("EXPORT RESULTS / DIAGNOSTIC LOG") { exportResults() })
        content.addView(actionButton("IMPORT TEXT DIAGNOSTIC") { importDiagnostic() })
        content.addView(gap(18))
        content.addView(text("Measurement note: tokens/second comes from LiteRT-LM's native benchmark telemetry, reported separately for prompt prefill and answer decode. Both backends receive identical benchmark settings.", 12, 0xFF9EADBD.toInt()))
        setContentView(root)
    }

    private fun refreshDeviceInfo() {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memory)
        val totalRam = memory.totalMem / (1024L * 1024L)
        val freeRam = memory.availMem / (1024L * 1024L)
        val stat = StatFs(filesDir.absolutePath)
        val freeStorage = stat.availableBytes / (1024L * 1024L * 1024L)
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempText = if (temp > 0) String.format(Locale.US, "%.1f °C", temp / 10f) else "Unavailable"
        specs.text = """
            Device: ${Build.MANUFACTURER} ${Build.MODEL}
            Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            Hardware: ${Build.HARDWARE}
            CPU cores: ${Runtime.getRuntime().availableProcessors()}
            RAM total: ${totalRam} MB
            RAM available: ${freeRam} MB
            App storage available: ${freeStorage} GB
            Battery temperature: $tempText
            Target GPU: Mali-G68 MC4 (device specification)
        """.trimIndent()
    }

    private fun startBenchmark(which: String) {
        val selected = modelFile
        if (selected == null || !selected.exists()) {
            Toast.makeText(this, "Select the .litertlm model first.", Toast.LENGTH_LONG).show()
            return
        }
        setButtons(false)
        status.text = "Benchmark running. Keep the app in the foreground…"
        worker.execute {
            val lines = mutableListOf<String>()
            fun runThree(backend: String) {
                repeat(3) { index ->
                    runOnUiThread { status.text = "Running $backend benchmark • pass ${index + 1} of 3…" }
                    lines += runOne(selected, backend, index + 1)
                }
            }
            if (which == "CPU" || which == "BOTH") runThree("CPU")
            if (which == "GPU" || which == "BOTH") runThree("GPU")
            val averages = listOf("CPU", "GPU").mapNotNull { backend ->
                val speeds = lines.filter { it.startsWith("$backend • Pass") }.mapNotNull {
                    Regex("Decode speed: ([0-9.]+) tokens/sec").find(it)?.groupValues?.get(1)?.toDoubleOrNull()
                }
                if (speeds.isEmpty()) null else "$backend average decode: ${String.format(Locale.US, "%.2f", speeds.average())} tokens/sec (3 runs)"
            }.joinToString("\n")
            runOnUiThread {
                history.addAll(lines)
                results.text = (averages + "\n\n" + history.takeLast(12).joinToString("\n\n") + "\n\n" + deviceSnapshot())
                status.text = "Benchmark finished."
                setButtons(true)
                refreshDeviceInfo()
            }
        }
    }

    @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
    private fun runOne(file: File, backendName: String, pass: Int): String {
        val started = System.currentTimeMillis()
        return try {
            val backend = if (backendName == "GPU") Backend.GPU() else Backend.CPU()
            // LiteRT-LM's native benchmark reports true prefill/decode token counts
            // and tokens/second; this is more accurate than counting text chunks.
            val info = com.google.ai.edge.litertlm.benchmark(
                modelPath = file.absolutePath,
                backend = backend,
                prefillTokens = 128,
                decodeTokens = 128,
                cacheDir = cacheDir.absolutePath,
                prompt = prompt
            )
            val totalSec = (System.currentTimeMillis() - started) / 1000.0
            val ram = (getSystemService(ACTIVITY_SERVICE) as ActivityManager).let {
                val mi = ActivityManager.MemoryInfo(); it.getMemoryInfo(mi); mi.availMem / (1024L * 1024L)
            }
            val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            val tempString = if (temp > 0) String.format(Locale.US, "%.1f °C", temp / 10f) else "n/a"
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            "$backendName • Pass $pass/3 | $stamp\nEngine + conversation init: ${String.format(Locale.US, "%.2f", info.initTimeInSecond)} sec\nTime to first token: ${String.format(Locale.US, "%.2f", info.timeToFirstTokenInSecond)} sec\nPrefill tokens: ${info.lastPrefillTokenCount}\nPrefill speed: ${String.format(Locale.US, "%.2f", info.lastPrefillTokensPerSecond)} tokens/sec\nDecode tokens: ${info.lastDecodeTokenCount}\nDecode speed: ${String.format(Locale.US, "%.2f", info.lastDecodeTokensPerSecond)} tokens/sec\nTotal benchmark: ${String.format(Locale.US, "%.1f", totalSec)} sec\nAvailable RAM after run: ${ram} MB\nBattery temperature: $tempString"
        } catch (e: Exception) {
            val reason = (e.message ?: e.javaClass.simpleName).take(500)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            "$backendName • Pass $pass/3 | $stamp | UNAVAILABLE / FAILED\nReason: $reason\nNo speed result recorded. The GPU result is not replaced with CPU performance."
        }
    }

    private fun chooseModel() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, REQUEST_MODEL)
    }

    @Deprecated("Deprecated by platform but supported for this simple document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        when (requestCode) {
            REQUEST_MODEL -> {
                status.text = "Copying model into app storage…"
                worker.execute {
                    try {
                        val target = File(filesDir, "selected-model.litertlm")
                        contentResolver.openInputStream(data.data!!).use { input ->
                            requireNotNull(input) { "Cannot open selected file" }.use { source ->
                                target.outputStream().use { output -> source.copyTo(output) }
                            }
                        }
                        runOnUiThread {
                            modelFile = target
                            modelLabel.text = "${target.name} • ${target.length() / (1024L * 1024L)} MB"
                            status.text = "Model ready. Choose CPU, GPU or comparison."
                        }
                    } catch (e: Exception) {
                        runOnUiThread { status.text = "Model copy failed: ${e.message}" }
                    }
                }
            }
            REQUEST_DIAGNOSTIC -> {
                val uri = data.data!!
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val text = reader.readText().take(100_000)
                    results.text = "IMPORTED DIAGNOSTIC (first 100 KB)\n\n" + summarizeDiagnostic(text)
                    status.text = "Diagnostic text loaded locally."
                }
            }

            REQUEST_EXPORT -> {
                val uri = data.data!!
                contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                    writer.write(pendingExport)
                }
                status.text = "Results exported."
            }        }
    }

    private fun summarizeDiagnostic(text: String): String {
        val lines = text.lines()
        val interesting = lines.filter {
            val s = it.lowercase(Locale.ROOT)
            listOf("cpu", "gpu", "token", "memory", "ram", "error", "backend", "model", "temperature", "speed").any(s::contains)
        }.take(100)
        return "Lines: ${lines.size}\nMatching diagnostic lines:\n" + interesting.joinToString("\n").ifBlank { "No familiar benchmark fields found. The file is loaded but not interpreted." }
    }

    private fun importDiagnostic() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        startActivityForResult(intent, REQUEST_DIAGNOSTIC)
    }

    private fun exportResults() {
        val content = buildString {
            appendLine("GEMMABENCH REPORT")
            appendLine(deviceSnapshot())
            appendLine()
            history.forEach { appendLine(it); appendLine() }
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, "GemmaBench-results.txt")
        }
        pendingExport = content
        startActivityForResult(intent, REQUEST_EXPORT)
    }

    private var pendingExport: String = ""

    private fun deviceSnapshot(): String {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return "DEVICE: ${Build.MANUFACTURER} ${Build.MODEL}; Android ${Build.VERSION.RELEASE}; RAM available ${mi.availMem / (1024L * 1024L)} MB; battery temp ${if (temp > 0) "${temp / 10f} C" else "n/a"}"
    }

    private fun setButtons(enabled: Boolean) {
        runCpu.isEnabled = enabled; runGpu.isEnabled = enabled; runBoth.isEnabled = enabled
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(5), 0, dp(5))
        }

    private fun section(value: String) = text(value, 12, 0xFF76D7C4.toInt(), true)
    private fun gap(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, dp(52)).apply { setMargins(0, dp(5), 0, dp(5)) }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
    }

    companion object {
        private const val REQUEST_MODEL = 100
        private const val REQUEST_DIAGNOSTIC = 101
        private const val REQUEST_EXPORT = 102
    }
}
