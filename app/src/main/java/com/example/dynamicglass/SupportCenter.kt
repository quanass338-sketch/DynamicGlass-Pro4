package com.example.dynamicglass

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import android.net.Uri
import android.os.Build
import android.text.InputType
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/**
 * In-app feedback and download entry points.
 *
 * Feedback is handed to GitHub's issue composer in the user's browser.
 * Release downloads are handed to GitHub Releases; no APK is silently
 * downloaded or installed by the app.
 */
object SupportCenter {
    private const val REPO = "https://github.com/quanass338-sketch/DynamicGlass-Pro4"
    const val APK_PICK_REQUEST = 7412
    private const val MAX_APK_BYTES = 512L * 1024L * 1024L

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun text(activity: Activity, value: String, size: Float = 14f, color: Int = 0xFFEAF3FF.toInt()) =
        TextView(activity).apply {
            text = value
            textSize = size
            setTextColor(color)
            setPadding(0, dp(activity, 6), 0, dp(activity, 6))
        }

    private fun field(activity: Activity, hintText: String, multiLine: Boolean = false) =
        EditText(activity).apply {
            hint = hintText
            textSize = 14f
            setTextColor(0xFFEAF3FF.toInt())
            setHintTextColor(0xFF8293A8.toInt())
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            setBackgroundColor(0xFF182333.toInt())
            if (multiLine) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines = 3
                gravity = android.view.Gravity.TOP
            } else {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            }
        }

    private fun open(activity: Activity, url: Uri) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (_: Exception) {
            Toast.makeText(activity, "无法打开链接，请检查浏览器是否可用", Toast.LENGTH_LONG).show()
        }
    }

    private fun deviceInfo(activity: Activity): String {
        val version = try {
            val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
            "${info.versionName ?: "unknown"} (${info.longVersionCode})"
        } catch (_: Exception) { "unknown" }
        return buildString {
            append("应用版本：").append(version).append('\n')
            append("设备：").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            append("Android：").append(Build.VERSION.RELEASE).append(" / API ").append(Build.VERSION.SDK_INT)
        }
    }

    fun showFeedback(activity: Activity) {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), dp(activity, 8))
        }
        val scroll = ScrollView(activity).apply { addView(content) }

        content.addView(text(activity, "反馈将通过浏览器打开 GitHub Issue 页面。提交前可以检查并修改内容。", 13f, 0xFF9FB8D8.toInt()))
        content.addView(text(activity, "反馈类型"))
        val categories = listOf("问题反馈", "功能建议", "界面与动画", "兼容性问题", "耗电与性能", "其他")
        val category = Spinner(activity).apply {
            adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, categories)
        }
        content.addView(category, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 48)))

        content.addView(text(activity, "标题 *"))
        val title = field(activity, "简要描述问题或建议")
        content.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 52)))

        content.addView(text(activity, "详细描述 *"))
        val details = field(activity, "请描述实际表现、预期表现，以及出现问题的场景", true)
        content.addView(details, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 112)))

        content.addView(text(activity, "复现步骤（问题反馈建议填写）"))
        val steps = field(activity, "1. 打开……\n2. 点击……\n3. 出现……", true)
        content.addView(steps, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 92)))

        content.addView(text(activity, "联系方式（选填）"))
        val contact = field(activity, "邮箱或 GitHub 用户名，可留空")
        content.addView(contact, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 52)))

        content.addView(text(activity, "将附带应用版本、设备型号和 Android 版本；不会自动读取联系人、账号或设备标识。", 12f, 0xFF8293A8.toInt()))

        val dialog = AlertDialog.Builder(activity)
            .setTitle("提交反馈")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("继续提交", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val subject = title.text.toString().trim()
                val description = details.text.toString().trim()
                if (subject.isEmpty()) {
                    title.error = "请填写标题"
                    return@setOnClickListener
                }
                if (description.isEmpty()) {
                    details.error = "请填写详细描述"
                    return@setOnClickListener
                }
                val body = buildString {
                    append("## 反馈类型\n").append(categories[category.selectedItemPosition]).append("\n\n")
                    append("## 详细描述\n").append(description).append("\n\n")
                    val reproduction = steps.text.toString().trim()
                    if (reproduction.isNotEmpty()) append("## 复现步骤\n").append(reproduction).append("\n\n")
                    val reply = contact.text.toString().trim()
                    if (reply.isNotEmpty()) append("## 联系方式（用户主动提供）\n").append(reply).append("\n\n")
                    append("## 运行环境\n").append(deviceInfo(activity))
                    append("\n\n---\n由 DynamicGlass Pro 应用内反馈入口生成。")
                }
                val url = Uri.parse("$REPO/issues/new").buildUpon()
                    .appendQueryParameter("title", "[${categories[category.selectedItemPosition]}] $subject")
                    .appendQueryParameter("body", body)
                    .build()
                dialog.dismiss()
                open(activity, url)
            }
        }
        dialog.show()
    }

    /**
     * Select an APK locally and verify its package identity and signing
     * certificate against the currently installed DynamicGlass build.
     * This is fully offline. It does not install or execute the selected APK.
     */
    fun chooseApkForVerification(activity: Activity) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.android.package-archive"
        }
        try {
            activity.startActivityForResult(intent, APK_PICK_REQUEST)
        } catch (_: Exception) {
            Toast.makeText(activity, "无法打开文件选择器", Toast.LENGTH_LONG).show()
        }
    }

    fun handleApkSelection(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != APK_PICK_REQUEST || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val progress = AlertDialog.Builder(activity)
            .setTitle("APK 签名校验")
            .setMessage("正在读取 APK 并验证签名……")
            .setCancelable(false)
            .create()
        progress.show()
        Thread {
            val result = verifyApk(activity, uri)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                progress.dismiss()
                AlertDialog.Builder(activity)
                    .setTitle(result.title)
                    .setMessage(result.message)
                    .setPositiveButton("确定", null)
                    .show()
            }
        }.start()
    }

    private data class VerificationResult(val title: String, val message: String)

    private fun certificateFingerprints(signers: Array<android.content.pm.Signature>): Set<String> =
        signers.map { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { "%02X".format(it) }
        }.toSet()

    private fun verifyApk(activity: Activity, uri: Uri): VerificationResult {
        val temp = File.createTempFile("dynamicglass-apk-", ".apk", activity.cacheDir)
        try {
            var total = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            val input = activity.contentResolver.openInputStream(uri)
                ?: return VerificationResult("无法读取文件", "系统未能打开所选 APK。")
            input.use { source ->
                temp.outputStream().use { target ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_APK_BYTES) {
                            return VerificationResult("文件过大", "当前仅支持不超过 512 MB 的单个 APK 文件。")
                        }
                        digest.update(buffer, 0, count)
                        target.write(buffer, 0, count)
                    }
                }
            }
            if (total == 0L) return VerificationResult("空文件", "所选文件没有内容。")

            @Suppress("DEPRECATION")
            val archive = activity.packageManager.getPackageArchiveInfo(
                temp.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES
            ) ?: return VerificationResult("签名校验失败", "文件不是可识别的 APK，或 APK 结构已损坏。")

            val packageName = archive.packageName ?: "未知"
            if (packageName != activity.packageName) {
                return VerificationResult(
                    "应用包名不匹配",
                    "所选 APK：$packageName\n本应用：${activity.packageName}\n\n为避免误装其他应用，未通过校验。"
                )
            }

            val archiveSigning = archive.signingInfo
                ?: return VerificationResult("无法确认签名", "APK 未提供可读取的签名信息。")
            val archiveSigners = archiveSigning.apkContentsSigners
                ?: return VerificationResult("无法确认签名", "无法读取 APK 内容签名证书。")
            if (archiveSigners.isEmpty()) {
                return VerificationResult("签名缺失", "所选 APK 没有有效的签名证书。")
            }

            @Suppress("DEPRECATION")
            val installed = activity.packageManager.getPackageInfo(
                activity.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            val installedSigners = installed.signingInfo?.apkContentsSigners
                ?: return VerificationResult("无法比较签名", "无法读取当前已安装版本的签名证书。")

            val selectedFingerprints = certificateFingerprints(archiveSigners)
            val installedFingerprints = certificateFingerprints(installedSigners)
            val installedSigning = installed.signingInfo
            val archiveHistory = if (archiveSigning.hasMultipleSigners()) {
                emptySet()
            } else {
                archiveSigning.signingCertificateHistory?.let { certificateFingerprints(it) } ?: emptySet()
            }
            val supportsInstalledSignerHistory =
                installedSigning != null &&
                !installedSigning.hasMultipleSigners() &&
                installedFingerprints.size == 1 &&
                installedFingerprints.first() in archiveHistory
            val sameSigner = selectedFingerprints == installedFingerprints || supportsInstalledSignerHistory
            val sha256 = digest.digest().joinToString("") { "%02X".format(it) }
            val certList = selectedFingerprints.joinToString("\n") { it.chunked(2).joinToString(":") }

            val message = buildString {
                append("文件 SHA-256：\n").append(sha256.chunked(2).joinToString(":"))
                append("\n\n包名：").append(packageName)
                append("\nAPK 版本：").append(archive.versionName ?: "未知")
                append("\n签名证书 SHA-256：\n").append(certList)
                append("\n\n")
                if (sameSigner) {
                    append("结果：签名与当前已安装版本一致。\n")
                    append("这说明该 APK 使用相同签名证书，可用于验证发布者密钥连续性；仍需核对下载来源和版本。")
                } else {
                    append("结果：签名与当前已安装版本不一致。\n")
                    append("不要将此结果视为可信更新。若这是 CI Debug APK，临时调试密钥可能不同；正式发布应使用固定 Release 密钥。")
                }
            }
            return VerificationResult(
                if (sameSigner) "签名一致" else "签名不一致",
                message
            )
        } catch (e: SecurityException) {
            return VerificationResult("读取权限不足", "系统拒绝读取所选文件：${e.message ?: "无详细信息"}")
        } catch (e: Exception) {
            return VerificationResult("校验失败", "无法完成 APK 校验：${e.message ?: e.javaClass.simpleName}")
        } finally {
            temp.delete()
        }
    }

    fun showDownloads(activity: Activity) {
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), dp(activity, 8))
        }
        val scroll = ScrollView(activity).apply { addView(content) }
        val version = try {
            val info = activity.packageManager.getPackageInfo(activity.packageName, 0)
            "${info.versionName ?: "unknown"}  (versionCode ${info.longVersionCode})"
        } catch (_: Exception) { "无法读取" }

        content.addView(text(activity, "DynamicGlass Pro 5.0", 21f))
        content.addView(text(activity, "当前安装版本：$version", 13f, 0xFF80D8FF.toInt()))
        content.addView(text(activity, "下载与更新", 17f))
        content.addView(text(activity, "正式 APK：查看 GitHub Releases 中最新发布的版本及其 APK 附件。", 13f, 0xFFB8C7D9.toInt()))
        content.addView(text(activity, "测试 APK：GitHub Actions 构建产物可能需要登录 GitHub，且通常会在保留期限后过期。", 13f, 0xFFB8C7D9.toInt()))
        content.addView(text(activity, "安全提示：安装前请核对版本说明和发布来源。应用不会在后台静默下载或安装 APK。", 12f, 0xFFFFCC80.toInt()))

        fun action(label: String, url: String) {
            val button = android.widget.Button(activity).apply {
                text = label
                setOnClickListener {\n                    if (url == "dynamicglass-internal://verify-apk") chooseApkForVerification(activity)\n                    else open(activity, Uri.parse(url))\n                }
            }
            content.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        action("下载最新正式版 APK", "$REPO/releases/latest")
        action("选择本地 APK 并校验签名", "dynamicglass-internal://verify-apk")
        action("查看全部历史版本", "$REPO/releases")
        action("查看测试版构建（Actions）", "$REPO/actions")
        action("查看源代码", "$REPO/tree/pro-5.0-dev")
        action("反馈下载或安装问题", "$REPO/issues/new")

        AlertDialog.Builder(activity)
            .setTitle("应用下载中心")
            .setView(scroll)
            .setPositiveButton("关闭", null)
            .show()
    }
}
