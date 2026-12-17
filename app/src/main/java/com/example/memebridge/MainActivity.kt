package com.example.memebridge

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.core.content.FileProvider
import rikka.shizuku.Shizuku
import java.io.File

class MainActivity : Activity() {

        private lateinit var logView: TextView
            private lateinit var listView: ListView
                private lateinit var adapter: ArrayAdapter<String>
                    private val exported = mutableListOf<File>()
                        private val REQUEST_CODE = 1001

                            private val permissionListener = object : Shizuku.OnRequestPermissionResultListener {
                                        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                                                        if (requestCode == REQUEST_CODE) {
                                                                            if (grantResult == PackageManager.PERMISSION_GRANTED) log("Shizuku 已授权")
                                                                                            else log("Shizuku 授权被拒绝")
                                                        }
                                        }
                            }

                                override fun onCreate(savedInstanceState: Bundle?) {
                                            super.onCreate(savedInstanceState)
                                                    Shizuku.addRequestPermissionResultListener(permissionListener)

                                                            val root = LinearLayout(this).apply {
                                                                            orientation = LinearLayout.VERTICAL
                                                                                        setPadding(32, 32, 32, 32)
                                                            }
                                                                    val btnAuth = Button(this).apply { text = "1. 授权 Shizuku" }
                                                                            val btnQQ = Button(this).apply { text = "2. 导出 QQ 收藏表情" }
                                                                                    val btnWX = Button(this).apply { text = "3. 扫描微信外部缓存" }
                                                                                            logView = TextView(this).apply {
                                                                                                            text = "就绪。先启动 Shizuku 并授权。"
                                                                                                                        maxLines = 8
                                                                                            }
                                                                                                    adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf())
                                                                                                            listView = ListView(this).apply { adapter = this@MainActivity.adapter }

                                                                                                                    root.addView(btnAuth)
                                                                                                                            root.addView(btnQQ)
                                                                                                                                    root.addView(btnWX)
                                                                                                                                            root.addView(logView)
                                                                                                                                                    root.addView(listView, LinearLayout.LayoutParams(
                                                                                                                                                                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                                                                                                                                                    ))
                                                                                                                                                            setContentView(root)

                                                                                                                                                                    btnAuth.setOnClickListener { checkAndRequestPermission() }
                                                                                                                                                                            btnQQ.setOnClickListener { exportQQ() }
                                                                                                                                                                                    btnWX.setOnClickListener { exportWeChat() }

                                                                                                                                                                                            listView.setOnItemClickListener { _, _, position, _ ->
                                                                                                                                                                                                        if (position in exported.indices) shareFile(exported[position])
                                                                                                                                                                                            }
                                }

                                    override fun onDestroy() {
                                                Shizuku.removeRequestPermissionResultListener(permissionListener)
                                                        super.onDestroy()
                                    }

                                        private fun log(msg: String) {
                                                    runOnUiThread { logView.append("\n$msg") }
                                        }

                                            private fun checkAndRequestPermission() {
                                                        try {
                                                                        if (!Shizuku.pingBinder()) {
                                                                                            log("Shizuku 未运行，请先打开 Shizuku App 并用无线调试启动")
                                                                                                            return
                                                                        }
                                                                                    if (Shizuku.isPreV11() || Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                                                                                                        log("Shizuku 已授权")
                                                                                    } else {
                                                                                                        Shizuku.requestPermission(REQUEST_CODE)
                                                                                    }
                                                        } catch (e: Exception) {
                                                                        log("授权检查出错：${e.message}")
                                                        }
                                            }

                                                private fun hasPermission(): Boolean {
                                                            return try {
                                                                            Shizuku.pingBinder() && (Shizuku.isPreV11() || Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
                                                            } catch (e: Exception) {
                                                                            false
                                                            }
                                                }

                                                    private fun shText(cmd: String): String {
                                                                val p = Shizuku.newProcess(arrayOf("sh", "-c", cmd), null, null)
                                                                        val out = p.inputStream.bufferedReader().readText()
                                                                                p.errorStream.bufferedReader().readText()
                                                                                        p.waitFor()
                                                                                                return out
                                                    }

                                                        private fun shBytes(path: String): ByteArray? {
                                                                    return try {
                                                                                    val p = Shizuku.newProcess(arrayOf("sh", "-c", "cat '$path'"), null, null)
                                                                                                val bytes = p.inputStream.readBytes()
                                                                                                            p.waitFor()
                                                                                                                        bytes
                                                                    } catch (e: Exception) {
                                                                                    null
                                                                    }
                                                        }

                                                            private fun detectExt(b: ByteArray): String? {
                                                                        if (b.size < 12) return null
                                                                                if (b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()) return "gif"
                                                                                        if (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()) return "png"
                                                                                                if (b[0] == 'R'.code.toByte() && b[1] == 'I'.code.toByte() && b[8] == 'W'.code.toByte() && b[9] == 'E'.code.toByte()) return "webp"
                                                                                                        return null
                                                            }

                                                                private fun tryDecrypt(src: ByteArray): ByteArray {
                                                                            if (detectExt(src) != null) return src
                                                                                    val limit = minOf(24, src.size)
                                                                                            val a = src.copyOf()
                                                                                                    for (i in 0 until limit step 2) {
                                                                                                                    val v = a[i].toInt() and 0xFF
                                                                                                                                a[i] = if (v % 2 == 0) (v + 1).toByte() else (v - 1).toByte()
                                                                                                    }
                                                                                                            if (detectExt(a) != null) return a
                                                                                                                    val b = src.copyOf()
                                                                                                                            for (i in 0 until limit step 2) {
                                                                                                                                            val v = b[i].toInt() and 0xFF
                                                                                                                                                        b[i] = if (v % 2 == 0) (v - 1).toByte() else (v + 1).toByte()
                                                                                                                            }
                                                                                                                                    if (detectExt(b) != null) return b
                                                                                                                                            return src
                                                                }

                                                                    private fun exportQQ() {
                                                                                if (!hasPermission()) {
                                                                                                log("请先授权 Shizuku")
                                                                                                            return
                                                                                }
                                                                                        log("开始扫描 QQ 表情...")
                                                                                                Thread {
                                                                                                                try {
                                                                                                                                    val base = "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/.emotionsm"
                                                                                                                                                    val out = shText("find '$base' -type f 2>/dev/null")
                                                                                                                                                                    val paths = out.lines().filter { it.isNotBlank() }
                                                                                                                                                                                    log("发现 ${paths.size} 个文件")
                                                                                                                                                                                                    val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MemeBridge/QQ").apply { mkdirs() }
                                                                                                                                                                                                                    val newFiles = mutableListOf<File>()
                                                                                                                                                                                                                                    var count = 0
                                                                                                                                                                                                                                                    paths.forEachIndexed { idx, p ->
                                                                                                                                                                                                                                                                        val bytes = shBytes(p) ?: return@forEachIndexed
                                                                                                                                                                                                                                                                                            val dec = tryDecrypt(bytes)
                                                                                                                                                                                                                                                                                                                val ext = detectExt(dec) ?: return@forEachIndexed
                                                                                                                                                                                                                                                                                                                                    val f = File(dir, "qq_${System.currentTimeMillis()}_$idx.$ext")
                                                                                                                                                                                                                                                                                                                                                        f.writeBytes(dec)
                                                                                                                                                                                                                                                                                                                                                                            newFiles.add(f)
                                                                                                                                                                                                                                                                                                                                                                                                count++
                                                                                                                                                                                                                                                                                                                                                                                                                    if (idx % 50 == 0) log("处理 $idx/${paths.size}，已导出 $count")
                                                                                                                                                                                                                                                                                                                                                                                                                                    }
                                                                                                                                                                                                                                                                                                                                                                                                                                                    runOnUiThread {
                                                                                                                                                                                                                                                                                                                                                                                                                                                                            exported.clear()
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                exported.addAll(newFiles)
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    adapter.clear()
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        adapter.addAll(newFiles.map { it.name })
                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            log("QQ 导出完成：$count 个，点列表项可分享")
                                                                                                                                                                                                                                                                                                                                                                                                                                                    }
                                                                                                                } catch (e: Exception) {
                                                                                                                                    log("QQ 导出出错：${e.message}")
                                                                                                                }
                                                                                                }.start()
                                                                    }

                                                                        private fun exportWeChat() {
                                                                                    if (!hasPermission()) {
                                                                                                    log("请先授权 Shizuku")
                                                                                                                return
                                                                                    }
                                                                                            log("开始扫描微信外部缓存...")
                                                                                                    Thread {
                                                                                                                    try {
                                                                                                                                        val base = "/storage/emulated/0/tencent/MicroMsg"
                                                                                                                                                        val out1 = shText("find '$base' -type f -name '*_gif' 2>/dev/null")
                                                                                                                                                                        val out2 = shText("find '$base' -type f -name '*_cover' 2>/dev/null")
                                                                                                                                                                                        val paths = (out1 + out2).lines().filter { it.isNotBlank() }
                                                                                                                                                                                                        log("发现 ${paths.size} 个微信缓存文件")
                                                                                                                                                                                                                        val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MemeBridge/WeChat").apply { mkdirs() }
                                                                                                                                                                                                                                        val newFiles = mutableListOf<File>()
                                                                                                                                                                                                                                                        var count = 0
                                                                                                                                                                                                                                                                        paths.forEachIndexed { idx, p ->
                                                                                                                                                                                                                                                                                            val bytes = shBytes(p) ?: return@forEachIndexed
                                                                                                                                                                                                                                                                                                                val ext = detectExt(bytes) ?: return@forEachIndexed
                                                                                                                                                                                                                                                                                                                                    val f = File(dir, "wx_${System.currentTimeMillis()}_$idx.$ext")
                                                                                                                                                                                                                                                                                                                                                        f.writeBytes(bytes)
                                                                                                                                                                                                                                                                                                                                                                            newFiles.add(f)
                                                                                                                                                                                                                                                                                                                                                                                                count++
                                                                                                                                                                                                                                                                        }
                                                                                                                                                                                                                                                                                        runOnUiThread {
                                                                                                                                                                                                                                                                                                                exported.clear()
                                                                                                                                                                                                                                                                                                                                    exported.addAll(newFiles)
                                                                                                                                                                                                                                                                                                                                                        adapter.clear()
                                                                                                                                                                                                                                                                                                                                                                            adapter.addAll(newFiles.map { it.name })
                                                                                                                                                                                                                                                                                                                                                                                                log("微信扫描完成：$count 个（外部缓存可能不完整）")
                                                                                                                                                                                                                                                                                        }
                                                                                                                    } catch (e: Exception) {
                                                                                                                                        log("微信扫描出错：${e.message}")
                                                                                                                    }
                                                                                                    }.start()
                                                                        }

                                                                            private fun shareFile(file: File) {
                                                                                        try {
                                                                                                        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                                                                                                                    val mime = when (file.extension.lowercase()) {
                                                                                                                                        "gif" -> "image/gif"
                                                                                                                                                        "png" -> "image/png"
                                                                                                                                                                        "webp" -> "image/webp"
                                                                                                                                                                                        else -> "image/*"
                                                                                                                    }
                                                                                                                                val intent = Intent(Intent.ACTION_SEND).apply {
                                                                                                                                                    type = mime
                                                                                                                                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                                                                                                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                                                                                }
                                                                                                                                            startActivity(Intent.createChooser(intent, "发送到微信/QQ"))
                                                                                        } catch (e: Exception) {
                                                                                                        log("分享出错：${e.message}")
                                                                                        }
                                                                            }
}
                                                                                                                                                                                                                                                                                                                                                                                                                                                    }
                                                                                                                                                    ))
                                                        }
                                        }
                            }
}