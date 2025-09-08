package com.example.catslideshow

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.AsyncTask
import android.os.Bundle
import android.util.Log
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {

    private lateinit var catImageView: ImageView
    private lateinit var progressBar: ProgressBar
    private var currentCatTask: CatImageTask? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        catImageView = findViewById(R.id.catImageView)
        progressBar = findViewById(R.id.progressBar)

        // Start the cat image slideshow
        startCatSlideshow()
    }

    private fun startCatSlideshow() {
        currentCatTask?.cancel(true)
        currentCatTask = CatImageTask()
        currentCatTask?.execute()
    }

    override fun onDestroy() {
        super.onDestroy()
        currentCatTask?.cancel(true)
    }

    inner class CatImageTask : AsyncTask<String, Int, Bitmap?>() {

        private var currentBitmap: Bitmap? = null
        private var catId: String = ""

        override fun doInBackground(vararg params: String?): Bitmap? {
            while (!isCancelled) {
                try {
                    // Step 1: Get random cat info from API
                    Log.d("CatSlideshow", "Fetching new cat info...")
                    val catInfoJson = getCatInfo()
                    val jsonObject = JSONObject(catInfoJson)
                    catId = jsonObject.getString("id")
                    val catUrl = jsonObject.getString("url") // ✅ use directly

                    Log.d("CatSlideshow", "Cat ID: $catId, URL: $catUrl")

                    // Step 2: Check if image exists locally
                    val localFile = File(filesDir, "cat_$catId.jpg")

                    if (localFile.exists()) {
                        // Load from local storage
                        currentBitmap = BitmapFactory.decodeFile(localFile.absolutePath)
                        if (currentBitmap != null) {
                            Log.d("CatSlideshow", "Loaded local image: $catId")
                        } else {
                            Log.e("CatSlideshow", "Failed to load local image, downloading...")
                            currentBitmap = downloadImage(catUrl)
                            currentBitmap?.let {
                                saveImage(it, localFile)
                                Log.d("CatSlideshow", "Downloaded and saved new image: $catId")
                            }
                        }
                    } else {
                        // Download and save image
                        Log.d("CatSlideshow", "Downloading new image...")
                        currentBitmap = downloadImage(catUrl)
                        if (currentBitmap != null) {
                            saveImage(currentBitmap!!, localFile)
                            Log.d("CatSlideshow", "Downloaded and saved new image: $catId")
                        } else {
                            Log.e("CatSlideshow", "Failed to download image, skipping...")
                            try {
                                Thread.sleep(2000) // Wait 2 seconds before retry
                            } catch (e: InterruptedException) {
                                break
                            }
                            continue
                        }
                    }

                    // Publish progress 0 to update image immediately
                    publishProgress(0)

                    // Step 3: Update progress bar for 3 seconds
                    for (i in 1..100) {
                        if (isCancelled) break
                        publishProgress(i)
                        try {
                            Thread.sleep(30)
                        } catch (e: InterruptedException) {
                            break
                        }
                    }

                } catch (e: Exception) {
                    Log.e("CatSlideshow", "Error in cat slideshow", e)
                    // Add delay before retry
                    try {
                        Thread.sleep(3000)
                    } catch (e: InterruptedException) {
                        break
                    }
                }
            }
            return currentBitmap
        }

        override fun onProgressUpdate(vararg values: Int?) {
            super.onProgressUpdate(*values)
            val progress = values[0] ?: return

            progressBar.progress = progress

            // Update image when progress is 0 (new image)
            if (progress == 0 && currentBitmap != null) {
                runOnUiThread {
                    catImageView.setImageBitmap(currentBitmap)
                }
            }
        }

        override fun onPostExecute(result: Bitmap?) {
            // Not used since we're in infinite loop
        }

        override fun onCancelled() {
            // Clean up if task is cancelled
            Log.d("CatSlideshow", "CatImageTask cancelled")
        }

        private fun getCatInfo(): String {
            val url = URL("https://cataas.com/cat?json=true")
            val connection = url.openConnection() as HttpURLConnection
            connection.apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "CatSlideshow/1.0")
            }

            return try {
                val inputStream = connection.inputStream
                val reader = BufferedReader(InputStreamReader(inputStream))
                val response = StringBuilder()
                var line: String?

                while (reader.readLine().also { line = it } != null) {
                    response.append(line)
                }
                reader.close()

                val jsonResponse = response.toString()
                Log.d("CatSlideshow", "API Response: $jsonResponse")
                jsonResponse

            } catch (e: Exception) {
                Log.e("CatSlideshow", "Error getting cat info", e)
                // Return fallback JSON
                "{\"id\":\"error\",\"url\":\"https://cataas.com/cat\"}"
            } finally {
                connection.disconnect()
            }
        }

        private fun downloadImage(imageUrl: String): Bitmap? {
            var connection: HttpURLConnection? = null
            return try {
                Log.d("CatSlideshow", "Downloading image from: $imageUrl")

                val url = URL(imageUrl)
                connection = url.openConnection() as HttpURLConnection
                connection.apply {
                    doInput = true
                    connectTimeout = 15000
                    readTimeout = 15000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "CatSlideshow/1.0")
                }

                val responseCode = connection.responseCode
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    Log.e("CatSlideshow", "HTTP error code: $responseCode")
                    return null
                }

                val inputStream = connection.inputStream
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream.close()

                if (bitmap == null) {
                    Log.e("CatSlideshow", "Failed to decode bitmap from stream")
                } else {
                    Log.d("CatSlideshow", "Successfully downloaded image: ${bitmap.width}x${bitmap.height}")
                }

                bitmap
            } catch (e: Exception) {
                Log.e("CatSlideshow", "Error downloading image from $imageUrl: ${e.message}")
                null
            } finally {
                connection?.disconnect()
            }
        }

        private fun saveImage(bitmap: Bitmap, file: File) {
            try {
                FileOutputStream(file).use { outputStream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, outputStream)
                    outputStream.flush()
                }
                Log.d("CatSlideshow", "Image saved to: ${file.absolutePath}")
            } catch (e: Exception) {
                Log.e("CatSlideshow", "Error saving image: ${e.message}")
            }
        }
    }
}
