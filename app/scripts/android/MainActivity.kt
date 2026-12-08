// dx(0.7.10)가 만드는 MainActivity.kt 대신 쓴다. scripts/android.sh가 dx build 뒤에 덮어쓴다.
//
// 뒤로 가기: dx의 WryActivity는 웹뷰 방문 기록만 보고 뒤로 가는데, 앱 화면 이동은 Dioxus 라우터가 해서 기록이 늘 비어 있다.
// 그래서 웹 쪽(src/components/android_back.rs)의 window.__duseBack()에 먼저 물어보고,
// 돌아갈 화면이 없으면 액티비티를 끝내지 않고 앱을 뒤로 보낸다. 끝내면 dx(wry)가 정리 중에 죽는다(2026-12-08 확인).
//
// 화면 가장자리: targetSdk 35 이상은 Android 15부터 앱이 상태 표시줄·내비게이션 바 아래까지 그려진다(edge-to-edge).
// Android 웹뷰의 env(safe-area-inset-*)는 카메라 구멍만 알려 줘서 가로 화면에서 머리글이 상태 표시줄과 겹쳤다.
// 그래서 웹뷰를 담은 화면에 시스템 바·카메라 구멍·키보드만큼 안쪽 여백을 주고, 웹뷰에는 여백을 넘기지 않는다
// (CSS의 safe-area 여백과 겹치지 않게). 여백 부분은 앱 배경색으로 칠한다.
package dev.dioxus.main

import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

typealias BuildConfig = com.webbroadcast.app.BuildConfig

class MainActivity : WryActivity() {
    private var webView: WebView? = null

    override fun onWebViewCreate(webView: WebView) {
        this.webView = webView
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val content = findViewById<View>(android.R.id.content)
        content.setBackgroundColor(APP_BACKGROUND)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val edges = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            WindowInsetsCompat.CONSUMED
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val view = webView ?: return leave()
                view.evaluateJavascript("typeof window.__duseBack === 'function' && window.__duseBack()") { handled ->
                    if (handled != "true") leave()
                }
            }
        })
    }

    private fun leave() {
        moveTaskToBack(true)
    }

    companion object {
        // assets/main.css의 --bg (icons/logo.svg 배경과 같다)
        private const val APP_BACKGROUND = 0xFF141517.toInt()
    }
}
