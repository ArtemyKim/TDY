package app.tdy.routine;

import android.os.Bundle;
import android.webkit.WebView;

import androidx.activity.OnBackPressedCallback;

import com.getcapacitor.BridgeActivity;

/**
 * 탈때야 안드로이드 앱의 단일 화면 — Capacitor 가 WebView 에 웹 앱(dist)을 띄운다.
 * 뒤로가기 키: 웹 화면 이력이 있으면 이전 화면으로, 없으면(첫 화면) 앱을 끝내지 않고 뒤로 보낸다.
 * (@capacitor/app 플러그인을 쓰지 않아, 처리하지 않으면 뒤로가기 키가 어느 화면에서든 앱을 닫는다)
 */
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView web = getBridge().getWebView();
                if (web.canGoBack()) {
                    web.goBack();
                } else {
                    moveTaskToBack(true);
                }
            }
        });
    }
}
