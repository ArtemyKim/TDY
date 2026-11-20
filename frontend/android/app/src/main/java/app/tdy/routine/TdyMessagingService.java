package app.tdy.routine;

import androidx.annotation.NonNull;

import com.capacitorjs.plugins.pushnotifications.MessagingService;
import com.google.firebase.messaging.RemoteMessage;

/**
 * FCM 메시지 수신 — 잠금화면 루틴 카드(type = CARD, 데이터 전용 메시지)는 직접 그리고(RoutineCard),
 * 나머지(일반 알림·토큰 갱신)는 Capacitor 푸시 플러그인에 그대로 넘긴다.
 * 플러그인의 서비스 대신 이 서비스가 등록된다 (AndroidManifest.xml).
 */
public class TdyMessagingService extends MessagingService {

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        if (RoutineCard.TYPE.equals(message.getData().get("type"))) {
            RoutineCard.show(this, message.getData());
            return;
        }
        super.onMessageReceived(message);
    }
}
