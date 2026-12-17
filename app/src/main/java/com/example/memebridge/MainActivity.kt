package com.example.memebridge

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import rikka.shizuku.Shizuku
import java.io.File

class MainActivity : Activity() {

    data class Item(val file: File, val label: String)

    private lateinit var statusView: TextView
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var adapter: ItemAdapter
    private val exported = mutableListOf<Item>()
    private val seenHashes = mutableSetOf<Long>()
    private val REQUEST_CODE = 1001
    @Volatile
    private var busy = false

    private val permissionListener = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            if (requestCode == REQUEST_CODE) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    log("✅ Shizuku 授权成功")
                } else {
                    log("❌ Shizuku 授权被拒绝 (grantResult=$grantResult)")
                }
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

        statusView = TextView(this).apply {
            text = "状态：就绪"
            textSize = 16f
        }

        logView = TextView(this).apply {
            text = "日志：\n"
            textSize = 12f
        }
        logScroll = ScrollView(this).apply {
            addView(logView)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 240
            )
        }

        adapter = ItemAdapter()
        val listView = ListView(this).apply { adapter = this@MainActivity.adapter }

        root.addView(btnAuth)
        root.addView(btnQQ)
        root.addView(btnWX)
        root.addView(statusView)
        root.addView(logScroll)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

        btnAuth.setOnClickListener { checkAndRequestPermission() }
        btnQQ.setOnClickListener { exportQQ() }
        btnWX.setOnClickListener { exportWeChat() }

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position in exported.indices) shareFile(exported[position].file)
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    private fun setStatus(msg: String) {
        runOnUiThread { statusView.text = "状态：$msg" }
    }

    private fun log(msg: String) {
        runOnUiThread {
            logView.append("\n$msg")
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun checkAndRequestPermission() {
        log("检查 Shizuku 服务...")
        setStatus("检查 Shizuku")
        Thread {
            try {
                if (!Shizuku.pingBinder()) {
                    log("Shizuku 服务未运行，请先打开 Shizuku 并确认首页显示正在运行")
                    setStatus("Shizuku 未运行")
                    return@Thread
                }
                val granted = Shizuku.isPreV11() ||
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    log("Shizuku 已授权")
                    setStatus("已授权")
                } else {
                    runOnUiThread {
                        try {
                            Shizuku.requestPermission(REQUEST_CODE)
                            log("已发出授权请求，请在弹窗点允许")
                            setStatus("等待授权")
                        } catch (t: Throwable) {
                            log("请求授权失败：${t.message}")
                        }
                    }
                }
            } catch (t: Throwable) {
                log("Shizuku 检查异常：${t.message}")
                setStatus("检查异常")
            }
        }.start()
    }

    private fun hasPermission(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                (Shizuku.isPreV11() ||
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED)
        } catch (e: Exception) {
            false
        }
    }

    private fun shRun(cmd: String): Pair<Int, String> {
        val p = Shizuku.newProcess(arrayOf("sh", "-c", cmd), null, null)
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        val code = p.waitFor()
        return code to (out + err)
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

    private fun prepareOutDir(name: String): File {
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "MemeBridge/$name")
        dir.mkdirs()
        return dir
    }

    private fun exportQQ() {
        if (busy) {
            log("正在运行中，请稍候")
            return
        }
        if (!hasPermission()) {
            log("请先授权 Shizuku")
            setStatus("未授权")
            return
        }
        busy = true
        seenHashes.clear()
        setStatus("扫描 QQ 中")
        log("开始扫描 QQ 表情目录...")

        Thread {
            try {
                val base = getExternalFilesDir(Environment.DIRECTORY_PICTURES)!!.absolutePath + "/MemeBridge"
                val rawDir = "$base/raw_qq"
                val outDir = prepareOutDir("QQ")

                val roots = listOf(
                    "/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/.emotionsm",
                    "/storage/emulated/0/Android/data/com.tencent.mobileqq/files/emotions",
                    "/storage/emulated/0/tencent/MobileQQ/.emotionsm"
                )

                val existing = roots.filter { r ->
                    val (c, _) = shRun("[ -d '$r' ] && echo YES || echo NO")
                    c == 0
                }
                log("QQ 候选目录：${existing.joinToString(" ; ")}")
                if (existing.isEmpty()) {
                    log("未找到任何 QQ 表情目录")
                    setStatus("QQ 目录不存在")
                    return@Thread
                }

                shRun("rm -rf '$rawDir' && mkdir -p '$rawDir'")

                // 一次批量复制，只取大于 5KB 的候选文件，避免缩略图垃圾
                val cmd = buildString {
                    append("i=0; for d in ")
                    existing.forEach { append("'").append(it).append("' ") }
                    append("; do find \"\$d\" -type f -size +5k 2>/dev/null | while read -r f; do ")
                    append("cp \"\$f\" '$rawDir/f_'\"\$i\" 2>/dev/null; i=\$((i+1)); done; done")
                }
                val (copyCode, copyOut) = shRun(cmd)
                if (copyCode != 0 && copyOut.isNotBlank()) {
                    log("批量复制提示：${copyOut.take(200)}")
                }

                val raws = File(rawDir).listFiles()?.filter { it.isFile } ?: emptyList()
                log("已复制候选文件 ${raws.size} 个，开始校验/解密...")
                setStatus("校验 QQ 文件")

                val items = mutableListOf<Item>()
                var ok = 0
                raws.forEachIndexed { idx, f ->
                    val bytes = f.readBytes()
                    if (bytes.size < 5000) return@forEachIndexed
                    val dec = tryDecrypt(bytes)
                    val ext = detectExt(dec) ?: return@forEachIndexed
                    val hash = (dec.size.toLong() shl 32) xor dec.contentHashCode().toLong()
                    if (!seenHashes.add(hash)) return@forEachIndexed

                    val out = File(outDir, "qq_${idx}_${f.name}.$ext")
                    out.writeBytes(dec)
                    ok++
                    items.add(Item(out, "${out.name}  ${dec.size / 1024}KB"))
                    if (idx % 30 == 0) {
                        setStatus("QQ 已校验 $ok / ${raws.size}")
                    }
                }

                runOnUiThread {
                    exported.clear()
                    exported.addAll(items)
                    adapter.notifyDataSetChanged()
                }
                log("QQ 导出完成：有效表情 $ok 个（已过滤缩略图和重复文件）")
                setStatus("QQ 完成 $ok 个")
            } catch (t: Throwable) {
                log("QQ 导出异常：${t.message}")
                setStatus("QQ 导出失败")
            } finally {
                busy = false
            }
        }.start()
    }

    private fun exportWeChat() {
        if (busy) {
            log("正在运行中，请稍候")
            return
        }
        if (!hasPermission()) {
            log("请先授权 Shizuku")
            setStatus("未授权")
            return
        }
        busy = true
        seenHashes.clear()
        setStatus("扫描微信缓存中")
        log("开始扫描微信外部缓存...")

        Thread {
            try {
                val base = getExternalFilesDir(Environment.DIRECTORY_PICTURES)!!.absolutePath + "/MemeBridge"
                val rawDir = "$base/raw_wx"
                val outDir = prepareOutDir("WeChat")

                val roots = listOf(
                    "/storage/emulated/0/tencent/MicroMsg",
                    "/storage/emulated/0/Android/data/com.tencent.mm/MicroMsg"
                )

                val existing = mutableListOf<String>()
                roots.forEach { r ->
                    val (c, _) = shRun("[ -d '$r' ] && echo YES || echo NO")
                    val okDir = c == 0
                    log("检查 $r -> ${if (okDir) "存在" else "不存在"}")
                    if (okDir) existing.add(r)
                }

                if (existing.isEmpty()) {
                    log("未找到微信外部缓存目录；微信内部收藏在 /data/user/0 需要 root，非 root 读不到")
                    setStatus("微信无外部缓存")
                    return@Thread
                }

                shRun("rm -rf '$rawDir' && mkdir -p '$rawDir'")

                val cmd = buildString {
                    append("i=0; for d in ")
                    existing.forEach { append("'").append(it).append("' ") }
                    append("; do find \"\$d\" -type f -size +5k \\( -name '*_gif' -o -name '*_cover' \\) 2>/dev/null | while read -r f; do ")
                    append("cp \"\$f\" '$rawDir/w_'\"\$i\" 2>/dev/null; i=\$((i+1)); done; done")
                }
                shRun(cmd)

                val raws = File(rawDir).listFiles()?.filter { it.isFile } ?: emptyList()
                log("发现微信候选文件 ${raws.size} 个，开始校验...")
                setStatus("校验微信文件")

                val items = mutableListOf<Item>()
                var ok = 0
                raws.forEachIndexed { idx, f ->
                    val bytes = f.readBytes()
                    if (bytes.size < 5000) return@forEachIndexed
                    val ext = detectExt(bytes) ?: return@forEachIndexed
                    val hash = (bytes.size.toLong() shl 32) xor bytes.contentHashCode().toLong()
                    if (!seenHashes.add(hash)) return@forEachIndexed

                    val out = File(outDir, "wx_${idx}_${f.name}.$ext")
                    out.writeBytes(bytes)
                    ok++
                    items.add(Item(out, "${out.name}  ${bytes.size / 1024}KB"))
                    if (idx % 30 == 0) setStatus("微信已校验 $ok / ${raws.size}")
                }

                runOnUiThread {
                    exported.clear()
                    exported.addAll(items)
                    adapter.notifyDataSetChanged()
                }
                log("微信扫描完成：有效文件 $ok 个（外部缓存通常不完整）")
                setStatus("微信完成 $ok 个")
            } catch (t: Throwable) {
                log("微信扫描异常：${t.message}")
                setStatus("微信扫描失败")
            } finally {
                busy = false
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

    inner class ItemAdapter : BaseAdapter() {
        override fun getCount(): Int = exported.size
        override fun getItem(position: Int): Any = exported[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                padding = 16
            }
            val iv = ImageView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(120, 120)
                scaleType = ImageView.ScaleType.CENTER_CROP
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            iv.setImageBitmap(BitmapFactory.decodeFile(exported[position].file.absolutePath, opts))

            val tv = TextView(this@MainActivity).apply {
                text = exported[position].label
                textSize = 14f
                setPadding(24, 0, 0, 0)
            }
            row.addView(iv)
            row.addView(tv)
            return row
        }
    }
}
