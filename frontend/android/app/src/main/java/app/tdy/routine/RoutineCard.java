package app.tdy.routine;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.widget.RemoteViews;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * 잠금화면 루틴 카드 — 서버가 보낸 값(PushCard, API.md §10 "CARD")으로 알림을 그린다. 웹의 알림·위젯 화면과 같은 내용이다.
 *   ① 출발 전  "n분 내 출발하세요"        ② 출발~탑승  "n분 뒤 버스가 도착해요"
 *   ③ 탑승 시각 후 "타셨나요?" + [탔어요][못 탔어요]   stage 0 = 카드 내리기
 * 접힌 모습은 제목·한 줄, 펼친 모습은 그 아래에 카드 그림(노선 배지·탑승 시각·좌석 또는 혼잡도·노선 띠)을 붙인다.
 * 그림은 비트맵으로 직접 그린다 — 알림 레이아웃(RemoteViews)으로는 둥근 배지·노선 띠를 만들 수 없어서.
 * 루틴마다 알림 하나(같은 id 로 갱신). 서버가 매 분 새 값을 보내고, 소리는 alert=1 일 때만 난다.
 */
final class RoutineCard {

    static final String TYPE = "CARD";
    /** 알림 채널 — 웹(usePush.js)·서버(FcmSender.CHANNEL_ID)와 같은 id */
    private static final String CHANNEL_ID = "tdy";
    private static final String TAG = "tdy-card";
    /** 서버가 카드를 못 내리는 경우(재시작 등)에 대비해 도착 시각에서 이만큼 지나면 스스로 사라진다 */
    private static final long LINGER_MS = 40 * 60_000L;

    // 색 — frontend/src/styles/tokens.css 와 같은 값
    private static final int PRIMARY = 0xFF4472B8, NAVY = 0xFF10294E, SUB = 0xFF5A6B86, LINE = 0xFFC9D4E6, LINE2 = 0xFFE8EDF5,
            SURF = 0xFFF7F7F7, SURF2 = 0xFFDCE3F0, ACCENT = 0xFFFFBE87, ACCENT_SOFT = 0xFFFFDEB3, OK_SOFT = 0xFFC0D4B6,
            WARN_SOFT = 0xFFFCD1D1, MAP = 0xFFD4E8FA;

    private RoutineCard() {}

    static void show(Context ctx, Map<String, String> d) {
        long routineId = num(d.get("routineId"), 0);
        int id = (int) routineId;
        NotificationManagerCompat nm = NotificationManagerCompat.from(ctx);
        int stage = (int) num(d.get("stage"), 0);
        if (stage <= 0) {
            nm.cancel(TAG, id);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        ensureChannel(ctx);

        long now = System.currentTimeMillis();
        long departAt = num(d.get("departAt"), now), arriveAt = num(d.get("arriveAt"), now);
        String number = d.get("number");
        String ride = number != null ? "버스" : "열차";
        String what = number != null ? number + "번" : nz(d.get("summary"), "열차");
        String url = nz(d.get("url"), "/notification/" + routineId);
        boolean alert = "1".equals(d.get("alert"));

        String title, text;
        if (stage == 1) {
            long min = minsUntil(departAt, now);
            title = min <= 0 ? "지금 출발하세요" : min + "분 내 출발하세요";
            text = what + " · " + hhmm(arriveAt) + " 도착" + seatText(d);
        } else if (stage == 2) {
            long min = minsUntil(arriveAt, now);
            title = min >= 1 ? min + "분 뒤 " + ride + "가 도착해요" : ride + "가 곧 도착해요";
            text = what + " · " + hhmm(arriveAt) + " 도착" + seatText(d);
        } else {
            title = "타셨나요?";
            text = what + " · " + nz(d.get("boardName"), "") + " " + hhmm(arriveAt) + " 도착";
        }

        RemoteViews small = new RemoteViews(ctx.getPackageName(), R.layout.card_collapsed);
        small.setTextViewText(R.id.card_title, title);
        small.setTextViewText(R.id.card_text, text);
        RemoteViews big = new RemoteViews(ctx.getPackageName(), R.layout.card_expanded);
        big.setTextViewText(R.id.card_title, title);
        big.setTextViewText(R.id.card_text, text);
        if (stage < 3) big.setImageViewBitmap(R.id.card_image, draw(ctx, d, arriveAt));
        else big.setViewVisibility(R.id.card_image, android.view.View.GONE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tdy)
                .setColor(PRIMARY)
                .setSubText(nz(d.get("name"), "루틴") + " 루틴")
                .setContentTitle(title) // 맞춤 레이아웃을 못 쓰는 곳(워치 등)에서 보이는 글
                .setContentText(text)
                .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(small)
                .setCustomBigContentView(big)
                .setContentIntent(open(ctx, id * 10, url))
                .setCategory(NotificationCompat.CATEGORY_EVENT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // 잠금화면에서도 내용을 보인다
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setOnlyAlertOnce(!alert)
                .setSilent(!alert)
                .setTimeoutAfter(Math.max(5 * 60_000L, arriveAt + LINGER_MS - now));
        if (stage < 3) {
            // 머리줄에 남은 시간이 스스로 줄어든다 — 다음 갱신이 늦어도 시간은 맞는다
            b.setWhen(stage == 1 ? departAt : arriveAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        } else {
            b.setShowWhen(false);
            // 누르면 앱의 알림·위젯 화면이 열리며 바로 기록된다 (NotificationView 가 ?answer= 를 읽는다)
            b.addAction(0, "탔어요", open(ctx, id * 10 + 1, url + "?answer=BOARDED"));
            b.addAction(0, "못 탔어요", open(ctx, id * 10 + 2, url + "?answer=MISSED"));
        }
        nm.notify(TAG, id, b.build());
    }

    /**
     * 앱을 열어 url 화면으로 보내는 인텐트. Capacitor 푸시 플러그인이 "google.message_id" 가 있는 인텐트를
     * 알림 탭으로 보고 나머지 값을 웹으로 넘긴다(pushNotificationActionPerformed) → main.js 가 data.url 로 이동한다.
     */
    private static PendingIntent open(Context ctx, int requestCode, String url) {
        Intent i = new Intent(ctx, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("google.message_id", "tdy-card-" + requestCode)
                .putExtra("url", url)
                .putExtra("type", TYPE);
        return PendingIntent.getActivity(ctx, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** 앱에서 알림을 켜기 전에 카드가 먼저 오는 경우를 대비 — 채널이 없으면 알림이 아예 뜨지 않는다 */
    private static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "탈때야 알림", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("출발 · 탑승 확인 · 이례상황 · 일정 알림");
        nm.createNotificationChannel(ch);
    }

    // ---------------------------------------------------------------- 카드 그림

    /** 흰 카드: 윗줄 = 노선 배지 · 탑승 시각 · 좌석(광역)/혼잡도(일반), 아랫줄 = 노선 띠 (정류장이 있을 때) */
    private static Bitmap draw(Context ctx, Map<String, String> d, long arriveAt) {
        float dp = ctx.getResources().getDisplayMetrics().density;
        String[] stops = d.containsKey("stops") ? d.get("stops").split("\n") : new String[0];
        boolean strip = d.get("number") != null && stops.length > 0;
        float w = 328 * dp, h = (strip ? 152 : 72) * dp;
        Bitmap bmp = Bitmap.createBitmap(Math.round(w), Math.round(h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        // 카드 바탕 (알림 배경이 어두운 테마여도 카드가 구분되게 흰 바탕을 직접 그린다)
        RectF r = new RectF(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp);
        p.setColor(Color.WHITE);
        c.drawRoundRect(r, 16 * dp, 16 * dp, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp); p.setColor(LINE2);
        c.drawRoundRect(r, 16 * dp, 16 * dp, p);
        p.setStyle(Paint.Style.FILL);

        // ---- 윗줄
        float rowTop = 10 * dp, rowBottom = 62 * dp, cy = (rowTop + rowBottom) / 2;
        p.setColor(SURF);
        c.drawRoundRect(new RectF(10 * dp, rowTop, w - 10 * dp, rowBottom), 14 * dp, 14 * dp, p);

        // 오른쪽 칸부터 (남는 폭을 배지·시각이 쓴다)
        float right = w - 16 * dp;
        String number = d.get("number");
        if (number != null && "1".equals(d.get("express"))) {
            right = tile(c, p, tp, dp, right, cy, 48, ACCENT_SOFT, "예측", nz(d.get("seatPred"), "-"), 18) - 6 * dp;
            right = tile(c, p, tp, dp, right, cy, 48, Color.WHITE, "현재", nz(d.get("seatNow"), "-"), 18) - 6 * dp;
        } else if (number != null) {
            String crowd = d.get("crowd");
            int bg = crowd == null ? Color.WHITE : "여유".equals(crowd) ? OK_SOFT : "혼잡".equals(crowd) ? WARN_SOFT : ACCENT_SOFT;
            right = tile(c, p, tp, dp, right, cy, 60, bg, "혼잡도", nz(crowd, "-"), 15) - 6 * dp;
        }

        float x = 18 * dp;
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        if (number != null) {
            tp.setTextSize(14 * dp); tp.setColor(Color.WHITE);
            float bw = tp.measureText(number) + 20 * dp;
            p.setColor(color(d.get("color"), PRIMARY));
            c.drawRoundRect(new RectF(x, cy - 15 * dp, x + bw, cy + 15 * dp), 8 * dp, 8 * dp, p);
            c.drawText(number, x + 10 * dp, baseline(tp, cy), tp);
            x += bw + 10 * dp;
        } else {
            // 지하철로 시작하는 경로: 배지 대신 경로 요약
            tp.setTextSize(13 * dp); tp.setColor(NAVY);
            String sum = TextUtils.ellipsize(nz(d.get("summary"), ""), tp, w * 0.45f, TextUtils.TruncateAt.END).toString();
            c.drawText(sum, x, baseline(tp, cy), tp);
            x += tp.measureText(sum) + 10 * dp;
        }
        tp.setTextSize(21 * dp); tp.setColor(NAVY);
        String time = hhmm(arriveAt);
        if (x + tp.measureText(time) <= right) c.drawText(time, x, baseline(tp, cy), tp);

        if (strip) drawStrip(c, p, tp, dp, w, 66 * dp, stops, d.get("stopsBefore"));
        return bmp;
    }

    /** 좌석·혼잡도 칸 하나를 right 에 붙여 그리고 왼쪽 끝 x 를 돌려준다 */
    private static float tile(Canvas c, Paint p, TextPaint tp, float dp, float right, float cy, int widthDp, int bg,
                              String label, String value, int valueSp) {
        float left = right - widthDp * dp;
        p.setColor(bg);
        c.drawRoundRect(new RectF(left, cy - 21 * dp, right, cy + 21 * dp), 10 * dp, 10 * dp, p);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Typeface.DEFAULT); tp.setTextSize(9.5f * dp); tp.setColor(bg == Color.WHITE ? SUB : NAVY);
        c.drawText(label, (left + right) / 2, cy - 7 * dp, tp);
        tp.setTypeface(Typeface.DEFAULT_BOLD); tp.setTextSize(valueSp * dp); tp.setColor(NAVY);
        c.drawText(value, (left + right) / 2, cy + 14 * dp, tp);
        tp.setTextAlign(Paint.Align.LEFT);
        return left;
    }

    /**
     * 노선 띠 — 승차 정류장(맨 오른쪽, 주황 점)과 그 앞 정거장들, 버스가 남은 정거장만큼 떨어져 있다.
     * 위치 비율은 웹(NotificationView.vue)과 같다: 점선 시작 10% · 첫 정류장 27.5% · 승차 정류장 91.5%.
     * 버스가 띠보다 멀리 있으면 왼쪽 점선 구간에 머문다.
     */
    private static void drawStrip(Canvas c, Paint p, TextPaint tp, float dp, float w, float top, String[] stops, String stopsBefore) {
        float xf = w * 0.10f, xa = w * 0.275f, x1 = w * 0.915f, y = top + 40 * dp;
        int n = stops.length;
        float step = n > 1 ? (x1 - xa) / (n - 1) : x1 - xa;
        Float busX = null;
        if (stopsBefore != null) {
            long away = num(stopsBefore, 0);
            busX = away > n - 1 ? xa - Math.min(1f, (away - (n - 1)) / 2f) * (xa - xf) : x1 - away * step;
        }

        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3 * dp); p.setColor(LINE); p.setPathEffect(new DashPathEffect(new float[] { 6 * dp, 6 * dp }, 0));
        c.drawLine(xf, y, xa, y, p);
        p.setPathEffect(null);
        p.setStrokeWidth(4 * dp); p.setColor(SURF2);
        c.drawLine(xa, y, x1, y, p);
        if (busX != null && busX > xa) { p.setColor(PRIMARY); c.drawLine(xa, y, busX, y, p); }
        p.setStrokeCap(Paint.Cap.BUTT);

        tp.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            boolean mine = i == n - 1;
            float x = n > 1 ? xa + i * step : x1;
            if (mine) {
                p.setStyle(Paint.Style.FILL); p.setColor(NAVY); c.drawCircle(x, y, 13 * dp, p);
                p.setColor(Color.WHITE); c.drawCircle(x, y, 11 * dp, p);
                p.setColor(ACCENT); c.drawCircle(x, y, 7 * dp, p);
            } else {
                p.setStyle(Paint.Style.FILL); p.setColor(busX != null && x <= busX + dp ? PRIMARY : Color.WHITE); c.drawCircle(x, y, 5 * dp, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(PRIMARY); c.drawCircle(x, y, 5 * dp, p);
            }
            tp.setTypeface(mine ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tp.setTextSize((mine ? 10.5f : 9.5f) * dp); tp.setColor(mine ? NAVY : SUB);
            String name = TextUtils.ellipsize(stops[i], tp, Math.max(48 * dp, step - 4 * dp), TextUtils.TruncateAt.END).toString();
            // 승차 정류장 이름은 오른쪽 끝에 닿지 않게 카드 안쪽으로 당긴다
            float half = tp.measureText(name) / 2;
            c.drawText(name, Math.min(x, w - 10 * dp - half), y + 30 * dp, tp);
        }
        tp.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        if (busX != null) drawBus(c, p, dp, busX, y - 12 * dp);
    }

    /** 버스 옆모습 (오른쪽 = 진행 방향). (cx, bottom) = 바퀴가 닿는 자리의 가운데 */
    private static void drawBus(Canvas c, Paint p, float dp, float cx, float bottom) {
        float bw = 44 * dp, bh = 22 * dp, left = cx - bw / 2, top = bottom - bh - 3 * dp;
        RectF body = new RectF(left, top, left + bw, top + bh);
        p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(body.left - 1.5f * dp, body.top - 1.5f * dp, body.right + 1.5f * dp, body.bottom + 1.5f * dp), 7 * dp, 7 * dp, p);
        p.setColor(PRIMARY);
        c.drawRoundRect(body, 6 * dp, 6 * dp, p);
        p.setColor(MAP);
        for (int i = 0; i < 4; i++) {
            float wx = left + 4 * dp + i * 9.5f * dp;
            c.drawRoundRect(new RectF(wx, top + 4 * dp, wx + 7.5f * dp, top + 11 * dp), 1.5f * dp, 1.5f * dp, p);
        }
        for (float wx : new float[] { left + 11 * dp, left + bw - 11 * dp }) {
            p.setColor(Color.WHITE); c.drawCircle(wx, top + bh, 5 * dp, p);
            p.setColor(NAVY); c.drawCircle(wx, top + bh, 3.6f * dp, p);
        }
    }

    // ---------------------------------------------------------------- 작은 도우미

    /** 접힌 줄 끝에 붙는 좌석·혼잡도 글 */
    private static String seatText(Map<String, String> d) {
        if (d.get("number") == null) return "";
        if ("1".equals(d.get("express"))) return d.get("seatPred") != null ? " · 예측 " + d.get("seatPred") + "석" : "";
        return d.get("crowd") != null ? " · 혼잡도 " + d.get("crowd") : "";
    }

    /** 남은 분 — 올림 (웹과 같다: "1분 내" 는 그 시각이 될 때까지) */
    private static long minsUntil(long at, long now) {
        return Math.max(0, (long) Math.ceil((at - now) / 60000.0));
    }

    /** 서버가 서울 기준이라 폰 시간대와 무관하게 서울 시각으로 보인다 */
    private static String hhmm(long epochMs) {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", Locale.KOREA);
        f.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return f.format(new Date(epochMs));
    }

    private static float baseline(Paint tp, float centerY) {
        return centerY - (tp.descent() + tp.ascent()) / 2;
    }

    private static long num(String s, long dflt) {
        try { return s == null ? dflt : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return dflt; }
    }

    private static int color(String hex, int dflt) {
        try { return hex == null ? dflt : Color.parseColor(hex); } catch (IllegalArgumentException e) { return dflt; }
    }

    private static String nz(String s, String dflt) {
        return s == null || s.isEmpty() ? dflt : s;
    }
}
