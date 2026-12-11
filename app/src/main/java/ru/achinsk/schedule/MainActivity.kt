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
            val prefs = getSharedPreferences("nika_prefs", Context.MODE_PRIVATE)
            val schoolId = prefs.getString("school_id", "") ?: ""
            prefs.edit().putString("selected_class_$schoolId", classId).apply()
        }

        @JavascriptInterface
        fun saveSchoolId(rawInput: String) {
            val cleanId = rawInput.filter { it.isDigit() }
            if (cleanId.isEmpty()) return
            getSharedPreferences("nika_prefs", Context.MODE_PRIVATE)
                .edit().putString("school_id", cleanId).apply()
            loadSchedule(forceRefresh = true)
        }

        @JavascriptInterface
        fun onPageReady() {
            loadSchedule(forceRefresh = false)
        }
    }

    private fun loadSchedule(forceRefresh: Boolean) {
        val prefs = getSharedPreferences("nika_prefs", Context.MODE_PRIVATE)
        val schoolId = prefs.getString("school_id", "") ?: ""

        if (schoolId.isEmpty()) {
            runOnUiThread {
                uiWebView.evaluateJavascript("askSchoolId('')", null)
            }
            return
        }

        val cachedJson = prefs.getString("nika_json_$schoolId", null)
        val savedClass = prefs.getString("selected_class_$schoolId", "") ?: ""

        if (!forceRefresh && cachedJson != null) {
            sendDataToUi(cachedJson, savedClass, schoolId, "Из кэша...")
        }

        thread {
            try {
                val baseUrl = "https://" + "raspisanie." + "nikasoft.ru/"
                val html = fetchText("$baseUrl$schoolId.html?t=" + System.currentTimeMillis())

                val dataSrcRegex = Regex("""<script[^>]+src=["']([^"']+\.js[^"']*)["']""", RegexOption.IGNORE_CASE)
                val scripts = dataSrcRegex.findAll(html).map { it.groupValues[1] }.toList()
                val dataRelUrl = scripts.firstOrNull { it.contains(schoolId) || it.contains("data", ignoreCase = true) }
                    ?: scripts.firstOrNull()
                    ?: throw Exception("Школа №$schoolId не найдена")

                val dataFullUrl = when {
                    dataRelUrl.startsWith("http") -> dataRelUrl
                    dataRelUrl.startsWith("//") -> "https:$dataRelUrl"
                    else -> baseUrl + dataRelUrl.removePrefix("/")
                }

                val rawJs = fetchText(dataFullUrl)

                val startIndex = rawJs.indexOf('{')
                val endIndex = rawJs.lastIndexOf('}')
                if (startIndex == -1 || endIndex == -1) throw Exception("Ошибка формата данных")

                val pureJson = rawJs.substring(startIndex, endIndex + 1)

                prefs.edit().putString("nika_json_$schoolId", pureJson).apply()
                sendDataToUi(pureJson, savedClass, schoolId, "Актуально")
            } catch (e: Exception) {
                val statusMsg = if (cachedJson != null) "Офлайн (кэш)" else "Ошибка: ${e.message}"
                runOnUiThread {
                    uiWebView.evaluateJavascript("setStatus(${JSONObject.quote(statusMsg)})", null)
                }
            }
        }
    }

    private fun sendDataToUi(jsonStr: String, classId: String, schoolId: String, status: String) {
        val safeJson = JSONObject.quote(jsonStr)
        val safeClass = JSONObject.quote(classId)
        val safeSchool = JSONObject.quote(schoolId)
        val safeStatus = JSONObject.quote(status)
        runOnUiThread {
            uiWebView.evaluateJavascript("initApp($safeJson, $safeClass, $safeStatus, $safeSchool)", null)
        }
    }

    private fun fetchText(urlString: String): String {
        var currentUrl = urlString
        for (i in 0..4) {
            val conn = URL(currentUrl).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location") ?: break
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
        throw Exception("Слишком много редиректов")
    }
}
