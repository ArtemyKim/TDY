package com.tdy.domain.incident.citydata;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.tdy.global.config.TdyProperties;

/**
 * 서울시 실시간 도시데이터 호출 — 장소 하나씩.
 *   http://openapi.seoul.go.kr:8088/{KEY}/json/citydata/1/5/{장소명 또는 장소코드(POI001 …)}
 * 키는 tdy.incident.citydata-key, 비어 있으면 topis-key (둘 다 서울 열린데이터광장 키).
 * 실패(네트워크·HTTP 오류)는 예외로 던진다. 로그에 키가 남지 않게 메시지에는 장소만 적는다.
 * 121곳을 차례로 부르므로 한 곳이 오래 붙잡지 않게 응답 대기는 10초.
 */
@Component
public class CitydataClient {

    private static final String BASE = "http://openapi.seoul.go.kr:8088/";

    private final TdyProperties props;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public CitydataClient(TdyProperties props) {
        this.props = props;
    }

    public boolean enabled() {
        return props.getIncident().isCitydataEnabled() && !props.getIncident().effectiveCitydataKey().isBlank();
    }

    /** 장소 하나의 응답 JSON 문자열. areaName = 장소명 또는 장소코드 */
    public String fetch(String areaName) {
        String key = URLEncoder.encode(props.getIncident().effectiveCitydataKey(), StandardCharsets.UTF_8);
        // 장소명은 경로에 들어가므로 공백도 %20 으로 (URLEncoder 는 + 로 바꾸기 때문에 고친다)
        String area = URLEncoder.encode(areaName.trim(), StandardCharsets.UTF_8).replace("+", "%20");
        URI uri = URI.create(BASE + key + "/json/citydata/1/5/" + area);
        try {
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
            return res.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("도시데이터 '" + areaName + "' 호출 중단", e);
        } catch (Exception e) {
            throw new IllegalStateException("도시데이터 '" + areaName + "' 호출 실패: " + e.getMessage(), e);
        }
    }
}
