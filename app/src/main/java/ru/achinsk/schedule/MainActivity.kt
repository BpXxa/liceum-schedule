package ru.achinsk.schedule

import android.annotation.SuppressLint
import android.os.Bundle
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
        }
        setContentView(uiWebView)
        uiWebView.loadDataWithBaseURL(null, getAppHtml(), "text/html", "UTF-8", null)

        // Загружаем данные в легком фоновом потоке без второго WebView
        loadScheduleInBackground()
    }

    private fun loadScheduleInBackground() {
        thread {
            try {
                val baseUrl = "https://raspisanie.nikasoft.ru/"
                val html = fetchText(baseUrl + "95807346.html")

                // Ищем подключенные JS-файлы с данными внутри HTML страницы НИКА
                val scriptRegex = Regex("""<script[^>]+src=["']([^"']+\.js[^"']*)["']""", RegexOption.IGNORE_CASE)
                val scripts = scriptRegex.findAll(html).map { it.groupValues[1] }.toList()

                var foundData = ""
                var foundFileName = ""

                for (src in scripts) {
                    val fullUrl = if (src.startsWith("http")) src else baseUrl + src.removePrefix("/")
                    // Пропускаем стандартные библиотеки (jquery и т.п.), ищем файл данных
                    val content = fetchText(fullUrl)
                    if (content.contains("CLASSES") || content.contains("LESSONS") || content.contains("TEACHERS")) {
                        foundData = content.take(4000) // Берем начало файла для анализа структуры
                        foundFileName = src
                        break
                    }
                }

                val resultMsg = if (foundData.isNotEmpty()) {
                    "Файл данных: $foundFileName\n\n$foundData"
                } else {
                    "HTML загружен (${html.length} байт). Найденные скрипты:\n" + scripts.joinToString("\n")
                }

                val safeJson = JSONObject.quote(resultMsg)
                runOnUiThread {
                    uiWebView.evaluateJavascript("showResult($safeJson)", null)
                }
            } catch (e: Exception) {
                val err = JSONObject.quote("Ошибка сети: ${e.message}")
                runOnUiThread {
                    uiWebView.evaluateJavascript("showResult($err)", null)
                }
            }
        }
    }

    private fun fetchText(urlString: String): String {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun getAppHtml(): String = """
        <!DOCTYPE html>
        <html lang="ru">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <style>
            :root { --bg:#f3f5f9; --card:#fff; --text:#1a1d24; --primary:#2563eb; }
            * { box-sizing:border-box; margin:0; padding:0; font-family:-apple-system,Roboto,sans-serif; }
            body { background:var(--bg); color:var(--text); padding:12px; }
            .header { background:var(--card); border-radius:16px; padding:14px 16px; margin-bottom:12px; }
            .top { display:flex; justify-content:space-between; align-items:center; }
            .title { font-size:20px; font-weight:700; }
            .status { font-size:12px; color:var(--primary); background:#eff6ff; padding:4px 8px; border-radius:8px; }
            .card { background:var(--card); border-radius:14px; padding:12px 14px; margin-top:8px; font-size:12px; white-space:pre-wrap; word-break:break-all; }
          </style>
        </head>
        <body>
          <div class="header">
            <div class="top">
              <div class="title">Лицей № 1</div>
              <div class="status" id="status">Скачивание текста...</div>
            </div>
          </div>
          <div class="card" id="content">Запрос данных без тяжелого движка...</div>

          <script>
            function showResult(text) {
              document.getElementById('status').innerText = 'Готово ✓';
              document.getElementById('content').innerText = text;
            }
          </script>
        </body>
        </html>
    """.trimIndent()
}
