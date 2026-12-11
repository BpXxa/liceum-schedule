package ru.achinsk.schedule

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var uiWebView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        uiWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(AppBridge(), "AndroidApp")
        }
        setContentView(uiWebView)
        uiWebView.loadUrl("file:///android_asset/index.html")
    }

    inner class AppBridge {
        @JavascriptInterface
        fun refresh() {
            loadSchedule(forceRefresh = true)
        }

        @JavascriptInterface
        fun saveSelectedClass(classId: String) {
            getSharedPreferences("nika_prefs", Context.MODE_PRIVATE)
                .edit().putString("selected_class", classId).apply()
        }

        @JavascriptInterface
        fun onPageReady() {
            loadSchedule(forceRefresh = false)
        }
    }

    private fun loadSchedule(forceRefresh: Boolean) {
        val prefs = getSharedPreferences("nika_prefs", Context.MODE_PRIVATE)
        val cachedJson = prefs.getString("nika_json", null)
        val savedClass = prefs.getString("selected_class", "030") ?: "030"

        if (!forceRefresh && cachedJson != null) {
            sendDataToUi(cachedJson, savedClass, "Из кэша...")
        }

        thread {
            try {
                val baseUrl = "http://nikasoft.ru"
                val html = fetchText(baseUrl + "95807346.html?t=" + System.currentTimeMillis())

                // Ищем скрипт вида 95807346_data_...js или любой .js с данными
                val dataSrcRegex = Regex("""src=["']([^"']*(?:95807346|data)[^"']*\.js[^"']*)["']""", RegexOption.IGNORE_CASE)
                val match = dataSrcRegex.find(html)
                    ?: throw Exception("Файл данных не найден в HTML")

                val dataRelUrl = match.groupValues[1]
                val dataFullUrl = when {
                    dataRelUrl.startsWith("http") -> dataRelUrl
                    dataRelUrl.startsWith("//") -> "http:$dataRelUrl"
                    else -> baseUrl + dataRelUrl.removePrefix("/")
                }

                val rawJs = fetchText(dataFullUrl)

                val startIndex = rawJs.indexOf('{')
                val endIndex = rawJs.lastIndexOf('}')
                if (startIndex == -1 || endIndex == -1) throw Exception("Ошибка формата данных")

                val pureJson = rawJs.substring(startIndex, endIndex + 1)

                prefs.edit().putString("nika_json", pureJson).apply()
                sendDataToUi(pureJson, savedClass, "Актуально")
            } catch (e: Exception) {
                val statusMsg = if (cachedJson != null) "Офлайн (кэш)" else "Ошибка: ${e.message}"
                runOnUiThread {
                    uiWebView.evaluateJavascript("setStatus(${JSONObject.quote(statusMsg)})", null)
                }
            }
        }
    }

    private fun sendDataToUi(jsonStr: String, classId: String, status: String) {
        val safeJson = JSONObject.quote(jsonStr)
        val safeClass = JSONObject.quote(classId)
        val safeStatus = JSONObject.quote(status)
        runOnUiThread {
            uiWebView.evaluateJavascript("initApp($safeJson, $safeClass, $safeStatus)", null)
        }
    }

    private fun fetchText(urlString: String): String {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
