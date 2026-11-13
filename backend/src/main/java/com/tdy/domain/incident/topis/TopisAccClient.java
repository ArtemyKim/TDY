package com.tdy.domain.incident.topis;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;

/**
 * 서울 열린데이터광장 TOPIS 돌발정보 호출.
 *   목록   http://openapi.seoul.go.kr:8088/{KEY}/xml/AccInfo/{시작}/{끝}/       (한 번에 최대 1,000건 → 넘으면 이어서)
 *   코드표 .../AccMainCode/1/100/ (acc_type → acc_type_nm),  .../AccSubCode/1/1000/ (acc_dtype → acc_dtype_nm)  — 하루 1번만 받아 캐시
 * 실패(네트워크·인증키 오류)는 예외로 던진다 — 수집 잡이 "목록에 없으니 해제됨" 으로 잘못 처리하지 않도록.
 */
@Component
public class TopisAccClient {

    private static final Logger log = LoggerFactory.getLogger(TopisAccClient.class);
    private static final String BASE = "http://openapi.seoul.go.kr:8088/";
    private static final int PAGE = 1000;

    private final TdyProperties props;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    private Map<String, String> mainCodes = Map.of();
    private Map<String, String> subCodes = Map.of();
    private LocalDate codesLoadedOn;

    public TopisAccClient(TdyProperties props) {
        this.props = props;
    }

    public boolean enabled() { return props.getIncident().hasTopisKey(); }

    /** 지금 목록 전체 (코드 이름 채움). 실패 시 예외 */
    public List<TopisAcc> fetchAll() {
        loadCodesIfNeeded();
        List<TopisAcc> all = new ArrayList<>();
        int start = 1;
        while (true) {
            TopisAccParser.Page p = TopisAccParser.parsePage(get("AccInfo", start, start + PAGE - 1));
            if (!p.ok()) throw new IllegalStateException("TOPIS 응답 오류 " + p.code() + " " + p.message());
            all.addAll(p.rows());
            start += PAGE;
            if (p.rows().isEmpty() || start > p.total() || start > 20000) break;
        }
        for (TopisAcc a : all) TopisAccParser.applyCodes(a, mainCodes, subCodes);
        return all;
    }

    private synchronized void loadCodesIfNeeded() {
        LocalDate today = TimeUtil.today();
        if (today.equals(codesLoadedOn)) return;
        try {
            Map<String, String> m = TopisAccParser.parseCodes(get("AccMainCode", 1, 100), "acc_type", "acc_type_nm");
            Map<String, String> s = TopisAccParser.parseCodes(get("AccSubCode", 1, 1000), "acc_dtype", "acc_dtype_nm");
            if (!m.isEmpty()) mainCodes = m;
            if (!s.isEmpty()) subCodes = s;
            codesLoadedOn = today;
            log.info("[TOPIS] 돌발 코드표 — 대분류 {}개, 세부 {}개", mainCodes.size(), subCodes.size());
        } catch (Exception e) {
            log.warn("[TOPIS] 코드표를 못 받아 기본값 사용 (다음 수집 때 재시도): {}", e.toString());
        }
    }

    private String get(String service, int start, int end) {
        String key = URLEncoder.encode(props.getIncident().getTopisKey().trim(), StandardCharsets.UTF_8);
        URI uri = URI.create(BASE + key + "/xml/" + service + "/" + start + "/" + end + "/");
        try {
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
            return res.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("TOPIS " + service + " 호출 중단", e);
        } catch (Exception e) {
            // 키가 로그에 남지 않도록 URL 대신 서비스 이름만 적는다
            throw new IllegalStateException("TOPIS " + service + " 호출 실패: " + e.getMessage(), e);
        }
    }
}
