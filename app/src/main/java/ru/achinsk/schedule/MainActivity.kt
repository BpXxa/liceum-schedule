package ru.achinsk.schedule

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var uiWebView: WebView
    private lateinit var loaderWebView: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Основной экран с твоим новым дизайном
        uiWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
        }
        setContentView(uiWebView)

        // Загружаем наш красивый интерфейс (пока с базовой заглушкой и парсером)
        uiWebView.loadDataWithBaseURL(null, getAppHtml(), "text/html", "UTF-8", null)

        // 2. Невидимый фоновый браузер, который идет на сайт НИКА-Софт и забирает данные
        loaderWebView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(NikaBridge(), "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    // Ждем 2 секунды, пока скрипты НИКА распакуют базу, и вытаскиваем объект NIKA
                    view?.postDelayed({
                        view.evaluateJavascript(
                            """
                            (function() {
                                if (typeof NIKA !== 'undefined') {
                                    AndroidBridge.onDataLoaded(JSON.stringify(NIKA));
                                } else {
                                    AndroidBridge.onError('Объект NIKA не найден');
                                }
                            })();
                            """.trimIndent(),
                            null
                        )
                    }, 2000)
                }
            }
        }
        loaderWebView.loadUrl("https://nikasoft.ru")
    }

    inner class NikaBridge {
        @JavascriptInterface
        fun onDataLoaded(jsonData: String) {
            runOnUiThread {
                // Передаем свежий JSON с расписанием внутрь нашего красивого HTML
                val safeJson = jsonData.replace("\\", "\\\\").replace("'", "\\'")
                uiWebView.evaluateJavascript("renderSchedule('$safeJson')", null)
            }
        }

        @JavascriptInterface
        fun onError(msg: String) {
            runOnUiThread {
                uiWebView.evaluateJavascript("showStatus('Ошибка загрузки: $msg')", null)
            }
        }
    }

    private fun getAppHtml(): String = """
        <!DOCTYPE html>
        <html lang="ru">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <style>
            :root { --bg:#f3f5f9; --card:#fff; --text:#1a1d24; --muted:#6b7280; --primary:#2563eb; --sub-bg:#fffbeb; --sub-border:#f59e0b; --border:#e5e7eb; }
            * { box-sizing:border-box; margin:0; padding:0; font-family:-apple-system,Roboto,sans-serif; }
            body { background:var(--bg); color:var(--text); padding:12px; }
            .header { background:var(--card); border-radius:16px; padding:14px 16px; margin-bottom:12px; box-shadow:0 2px 8px rgba(0,0,0,0.04); }
            .top { display:flex; justify-content:space-between; align-items:center; }
            .title { font-size:20px; font-weight:700; }
            .status { font-size:12px; color:var(--primary); background:#eff6ff; padding:4px 8px; border-radius:8px; }
            .card { background:var(--card); border-radius:14px; padding:12px 14px; margin-top:8px; box-shadow:0 1px 4px rgba(0,0,0,0.03); }
          </style>
        </head>
        <body>
          <div class="header">
            <div class="top">
              <div class="title">Лицей № 1</div>
              <div class="status" id="status">Загрузка с НИКА...</div>
            </div>
          </div>
          <div id="content">
            <div class="card">Подключаемся к raspisanie.nikasoft.ru...</div>
          </div>

          <script>
            function showStatus(text) {
              document.getElementById('status').innerText = text;
            }

            function renderSchedule(rawJson) {
              try {
                const data = JSON.parse(rawJson);
                document.getElementById('status').innerText = 'Данные получены ✓';
                
                // Выводим список классов из базы НИКА для проверки связи
                const classes = data.CLASSES || data.classes || {};
                const keys = Object.keys(classes);
                
                let html = '<div class="card"><strong>Найдено классов: ' + keys.length + '</strong><br><br>';
                html += keys.map(k => classes[k]).join(', ');
                html += '</div>';
                
                document.getElementById('content').innerHTML = html;
              } catch (e) {
                showStatus('Ошибка разбора JSON');
              }
            }
          </script>
        </body>
        </html>
    """.trimIndent()
}
