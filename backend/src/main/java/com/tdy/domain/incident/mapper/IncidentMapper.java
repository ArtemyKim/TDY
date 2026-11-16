package com.tdy.domain.incident.mapper;

import java.time.OffsetDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.model.IncidentRouteRow;

/** incidents / incident_routes 매퍼 (XML: mapper/IncidentMapper.xml). FR-11. */
@Mapper
public interface IncidentMapper {
    Incident findById(@Param("id") long id);
    /** [from, to) 기간과 겹치는 이례상황 (날짜별 목록) */
    List<Incident> findOverlapping(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);
    /** 아직 끝나지 않았고 dayEnd 전에 시작하는 것 = 오늘 진행 중/예정 */
    List<Incident> findActive(@Param("now") OffsetDateTime now, @Param("dayEnd") OffsetDateTime dayEnd);
    int countActive(@Param("now") OffsetDateTime now);
    /** (source, source_ref) 충돌 시 내용 갱신. id 는 keyProperty 로 채움 */
    int upsert(Incident incident);
    Long findIdBySourceRef(@Param("source") String source, @Param("sourceRef") String sourceRef);
    /** 지금 진행 중인 같은 출처 이례상황의 시작 시각 (인파처럼 매 회차 다시 넣는 것의 시작 시각 유지용). 없으면 null */
    java.time.OffsetDateTime findActiveStartsAt(@Param("source") String source, @Param("sourceRef") String sourceRef, @Param("now") java.time.OffsetDateTime now);
    /** 한 원천의 source_ref 전체 (SPATIC 이 마지막으로 읽은 글 번호를 알아내는 데 쓴다) */
    List<String> findSourceRefsBySource(@Param("source") String source);
    /** 끝난 지 오래된 이례상황 정리 */
    int deleteEndedBefore(@Param("before") OffsetDateTime before);
    /** 실시간 원천(TOPIS)용: 진행 중인데 이번 목록(refs)에 없는 것 = 해제됨 → ends_at 을 now 로 당긴다 */
    int closeMissing(@Param("source") String source, @Param("refs") java.util.Collection<String> refs,
                     @Param("now") OffsetDateTime now);

    // ---- 영향 노선 ----
    int deleteRoutesOf(@Param("incidentId") long incidentId);
    int insertRoute(IncidentRouteRow row);
    List<String> findAffectedRouteIds(@Param("incidentId") long incidentId);
    List<IncidentImpact> findImpactsByIncident(@Param("incidentId") long incidentId);
    List<IncidentImpact> findImpactsByRoutes(@Param("routeIds") List<String> routeIds,
                                             @Param("now") OffsetDateTime now, @Param("dayEnd") OffsetDateTime dayEnd);
}
