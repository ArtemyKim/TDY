package com.tdy.domain.incident.source;

import java.time.LocalDate;
import java.util.List;

import com.tdy.domain.incident.model.Incident;

/**
 * 이례상황 원천 인터페이스 (FR-11). 새 원천(예: 김포시 공지)을 붙이려면
 *   1) 이 인터페이스를 구현해 @Component 로 등록하고 (source 코드 + sourceRef 를 반드시 채운다 — 중복 수집 방지 키)
 *   2) 필요하면 TdyProperties.Incident 에 on/off 설정을 추가한다.
 * IncidentCollectJob 이 모든 구현체를 모아 매시 호출하고, 결과를 (source, sourceRef) 기준으로 upsert 한 뒤 영향 노선을 다시 계산한다.
 * 구현체는 예외를 밖으로 던지지 말고 빈 목록을 돌려준다 (한 원천의 실패가 다른 원천을 막지 않도록).
 */
public interface IncidentSource {

    /** 원천 코드: SPATIC | ITS | MANUAL (TOPIS 는 TopisAccCollectJob 이 별도 주기로 수집) */
    String sourceCode();

    /** 설정상 사용 가능한지 (키 없음 등이면 false → 호출하지 않음) */
    boolean enabled();

    /** 해당 날짜의 이례상황 목록. 실패 시 빈 목록. */
    List<Incident> fetch(LocalDate date);
}
