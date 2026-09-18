package com.oncab.driver.Classes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

object ImageCompressor {

    var currentPhotoPath: String? = null

    fun compressBitmap(
        bitmap: Bitmap,
        maxWidth: Int = 1024,
        maxHeight: Int = 1024,
        quality: Int = 80
    ): ByteArray {
        var scaledBitmap = bitmap

        val width = bitmap.width
        val height = bitmap.height

        if (width > maxWidth || height > maxHeight) {
            val ratio = width.toFloat() / height.toFloat()
            val newWidth: Int
            val newHeight: Int

            if (ratio > 1) {
                newWidth = maxWidth
                newHeight = (maxWidth / ratio).toInt()
            } else {
                newHeight = maxHeight
                newWidth = (maxHeight * ratio).toInt()
            }
            scaledBitmap = Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
        }

        val byteArrayOutputStream = ByteArrayOutputStream()
        scaledBitmap.compress(Bitmap.CompressFormat.JPEG, quality, byteArrayOutputStream)

        var currentQuality = quality
        while (byteArrayOutputStream.size() > 800 * 1024 && currentQuality > 20) {
            byteArrayOutputStream.reset()
            currentQuality -= 10
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, currentQuality, byteArrayOutputStream)
        }

        val result = byteArrayOutputStream.toByteArray()
        
        if (scaledBitmap != bitmap) {
            scaledBitmap.recycle()
        }
        
        return result
    }

    fun handleSamplingAndRotation(context: Context, imageUri: Uri): Bitmap? {
        val MAX_HEIGHT = 1280 
        val MAX_WIDTH = 1280

        return try {
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            var imageStream: InputStream? = context.contentResolver.openInputStream(imageUri)
            BitmapFactory.decodeStream(imageStream, null, options)
            imageStream?.close()

            options.inSampleSize = calculateInSampleSize(options, MAX_WIDTH, MAX_HEIGHT)
            options.inJustDecodeBounds = false
            imageStream = context.contentResolver.openInputStream(imageUri)
            var img = BitmapFactory.decodeStream(imageStream, null, options)
            imageStream?.close()

            if (img != null) {
                img = rotateImageIfRequired(context, img, imageUri)
            }
            img
        } catch (e: Exception) {
            Log.e("ImageCompressor", "Error sampling and rotating image", e)
            null
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1

        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2

            while (halfHeight / inSampleSize > reqHeight && halfWidth / inSampleSize > reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun rotateImageIfRequired(context: Context, img: Bitmap, selectedImage: Uri): Bitmap {
        var input: InputStream? = null
        return try {
            val ei = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                input = context.contentResolver.openInputStream(selectedImage)
                if (input != null) ExifInterface(input) else null
            } else {
                val path = if (selectedImage.scheme == "file") {
                    selectedImage.path
                } else {
                    getRealPathFromUri(context, selectedImage)
                }
                if (path != null) ExifInterface(path) else null
            }

            val orientation = ei?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ?: ExifInterface.ORIENTATION_NORMAL

            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> rotateImage(img, 90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> rotateImage(img, 180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> rotateImage(img, 270f)
                else -> img
            }
        } catch (e: Exception) {
            Log.e("ImageCompressor", "Error rotating image", e)
            img
        } finally {
            try { input?.close() } catch (e: Exception) {}
        }
    }

    private fun getRealPathFromUri(context: Context, contentUri: Uri): String? {
        var path: String? = null
        val proj = arrayOf(android.provider.MediaStore.Images.Media.DATA)
        val cursor = context.contentResolver.query(contentUri, proj, null, null, null)
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                val columnIndex = cursor.getColumnIndex(android.provider.MediaStore.Images.Media.DATA)
                if (columnIndex != -1) {
                    path = cursor.getString(columnIndex)
                }
            }
            cursor.close()
        }
        
        if (path == null) {
            // Fallback: Copy to a temporary file if we can't get the path directly
            try {
                val tempFile = File(context.cacheDir, "temp_exif_image.jpg")
                context.contentResolver.openInputStream(contentUri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                path = tempFile.absolutePath
            } catch (e: Exception) {
                Log.e("ImageCompressor", "Failed to create temp file for EXIF", e)
            }
        }
        return path
    }

    private fun rotateImage(img: Bitmap, degree: Float): Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degree)
        val rotatedImg = Bitmap.createBitmap(img, 0, 0, img.width, img.height, matrix, true)
        if (rotatedImg != img) {
            img.recycle()
        }
        return rotatedImg
    }

    fun createImageFile(context: Context): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir).apply {
            currentPhotoPath = absolutePath
        }
    }
    
    fun getUriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "com.oncab.driver.fileprovider", file)
    }
}
