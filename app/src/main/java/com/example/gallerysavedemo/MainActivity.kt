package com.example.gallerysavedemo

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private lateinit var ivPreview: ImageView
    private lateinit var btnSave: Button

    private var currentImageUri: Uri? = null
    private var currentSource: String = ""
    private var pendingCameraUri: Uri? = null

    private val albumFolder = "DemoGallerySave"

    // 从相册选图
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            showSelectedImage(uri, "相册选图")
        }
    }

    // 拍照（输出到 App 私有 cacheDir，此时图片不在相册里）
    private val takePhotoLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            showSelectedImage(pendingCameraUri!!, "拍照(私有缓存)")
        }
    }

    // 仅 Android 9 及以下需要申请存储权限
    private val requestLegacyStoragePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            saveCurrentImageToGallery()
        } else {
            tvStatus.text = "Android 9 及以下需要存储权限才能写入相册"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        ivPreview = findViewById(R.id.ivPreview)
        btnSave = findViewById(R.id.btnSave)

        val btnTakePhoto = findViewById<Button>(R.id.btnTakePhoto)
        val btnPickGallery = findViewById<Button>(R.id.btnPickGallery)

        tvStatus.text = buildEnvInfo("请先拍照或从相册选一张旧图")

        btnTakePhoto.setOnClickListener {
            val photoDir = File(cacheDir, "camera").apply { if (!exists()) mkdirs() }
            val photoFile = File(photoDir, "cam_${System.currentTimeMillis()}.jpg")
            pendingCameraUri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                photoFile
            )
            takePhotoLauncher.launch(pendingCameraUri!!)
        }

        btnPickGallery.setOnClickListener {
            pickImageLauncher.launch("image/*")
        }

        btnSave.setOnClickListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    requestLegacyStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    return@setOnClickListener
                }
            }
            saveCurrentImageToGallery()
        }
    }

    private fun showSelectedImage(uri: Uri, source: String) {
        currentImageUri = uri
        currentSource = source
        ivPreview.setImageURI(null)
        ivPreview.setImageURI(uri)
        btnSave.isEnabled = true
        tvStatus.text = buildEnvInfo("当前来源：$source\n已就绪，点击下方按钮直接存入相册")
    }

    private fun saveCurrentImageToGallery() {
        val sourceUri = currentImageUri ?: return
        btnSave.isEnabled = false
        tvStatus.text = buildEnvInfo("正在后台写入 MediaStore ...")

        Thread {
            val resultUri = runCatching { writeToGallery(sourceUri) }.getOrNull()
            runOnUiThread {
                btnSave.isEnabled = true
                if (resultUri != null) {
                    tvStatus.text = buildEnvInfo(
                        "✅ 保存成功！（无预览、无系统弹窗）\n" +
                            "来源：$currentSource\n" +
                            "目录：Pictures/$albumFolder\n" +
                            "URI：$resultUri\n" +
                            "现在去打开系统相册，它应出现在第一位。"
                    )
                    Toast.makeText(this, "已保存到相册 Pictures/$albumFolder", Toast.LENGTH_LONG).show()
                } else {
                    tvStatus.text = buildEnvInfo("❌ 保存失败，请查看 Logcat")
                }
            }
        }.start()
    }

    private fun writeToGallery(sourceUri: Uri): Uri? {
        val mimeType = contentResolver.getType(sourceUri) ?: "image/jpeg"
        val ext = when (mimeType) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }

        val nowMs = System.currentTimeMillis()
        val nowSec = nowMs / 1000
        val displayName = "DEMO_${nowMs}.$ext"

        // 1. 先拷贝到临时文件，避免直接修改原图，同时方便更新 EXIF 时间
        val tempFile = File(cacheDir, "temp_export_$nowMs.$ext")
        try {
            contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            // 2. 更新 JPEG 的 EXIF 拍摄时间为当前时间，防止部分系统相册按旧拍摄时间排序
            if (mimeType == "image/jpeg") {
                runCatching {
                    val exifDate = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                        .format(Date(nowMs))
                    val exif = ExifInterface(tempFile.absolutePath)
                    exif.setAttribute(ExifInterface.TAG_DATETIME, exifDate)
                    exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate)
                    exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDate)
                    exif.saveAttributes()
                }
            }

            // 3. 写入相册
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/$albumFolder"
                    )
                    put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
                    put(MediaStore.Images.Media.DATE_ADDED, nowSec)
                    put(MediaStore.Images.Media.DATE_MODIFIED, nowSec)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val targetUri = contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values
                ) ?: return null

                try {
                    contentResolver.openOutputStream(targetUri)?.use { out ->
                        FileInputStream(tempFile).use { input ->
                            input.copyTo(out)
                        }
                    } ?: run {
                        contentResolver.delete(targetUri, null, null)
                        return null
                    }

                    // 解除 pending 状态，系统相册立即可见
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(targetUri, values, null, null)
                    targetUri
                } catch (e: Exception) {
                    contentResolver.delete(targetUri, null, null)
                    throw e
                }
            } else {
                // Android 9 及以下兼容分支
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    albumFolder
                ).apply { if (!exists()) mkdirs() }
                val destFile = File(dir, displayName)
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(destFile).use { out ->
                        input.copyTo(out)
                    }
                }
                destFile.setLastModified(nowMs)
                MediaScannerConnection.scanFile(
                    this,
                    arrayOf(destFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
                Uri.fromFile(destFile)
            }
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun buildEnvInfo(extra: String): String {
        val permDesc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "无需申请存储权限"
        } else {
            "Android 9及以下需申请 WRITE_EXTERNAL_STORAGE"
        }
        return "系统：Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | $permDesc\n$extra"
    }
}