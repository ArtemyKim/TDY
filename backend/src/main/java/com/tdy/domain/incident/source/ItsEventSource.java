package com.tdy.domain.incident.source;

import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.tdy.domain.incident.model.Incident;
import com.tdy.global.config.TdyProperties;

/**
 * [자리표시자] 국가교통정보센터(ITS) 돌발상황 원천 (FR-11). 키(tdy.incident.its-key)가 비어 있으면 아무것도 하지 않는다.
 *
 * TODO(ITS): 키를 발급받으면 아래 순서로 채운다.
 *  1. application-local.yml 의 tdy.incident.its-key 에 키 입력
 *  2. GET https://openapi.its.go.kr/eventInfo?apiKey={key}&type=all&eventType=all&minX=126.6&maxX=127.2&minY=37.4&maxY=37.7&getType=json
 *     (RestClient externalRestClient 주입해서 호출, 응답 body.items[] 의 eventType/roadName/message/coordX/coordY/startDate/endDate 사용)
 *  3. eventType → kind 매핑: 공사 → CONSTRUCTION, 사고 → ACCIDENT, 행사/집회 → EVENT/PROTEST, 통제 → CONTROL
 *  4. Incident 생성: source "ITS", sourceRef = ITS 이벤트 ID(linkId+startDate), geometry = POINT(coordY, coordX, default-radius-m),
 *     confidence HIGH (공식 데이터), endsAt 이 없으면 startsAt + 3시간
 *  5. 예외는 모두 잡아서 로그만 남기고 빈 목록을 돌려준다
 */
@Component
public class ItsEventSource implements IncidentSource {

    private static final Logger log = LoggerFactory.getLogger(ItsEventSource.class);

    private final TdyProperties props;

    public ItsEventSource(TdyProperties props) {
        this.props = props;
    }

    @Override
    public String sourceCode() { return "ITS"; }

    @Override
    public boolean enabled() { return props.getIncident().hasItsKey(); }

    @Override
    public List<Incident> fetch(LocalDate date) {
        if (!enabled()) return List.of();
        // TODO(ITS): 위 주석대로 API 호출 구현. 지금은 키가 있어도 빈 목록.
        log.info("[ITS] 돌발상황 API 연동은 아직 구현되지 않았습니다 (ItsEventSource 주석 참고)");
        return List.of();
    }
}
