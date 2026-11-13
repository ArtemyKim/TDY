package com.tdy.domain.incident.topis;

import java.time.OffsetDateTime;
import java.util.Collection;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** topis_accidents 매퍼 (XML: mapper/TopisAccMapper.xml) */
@Mapper
public interface TopisAccMapper {
    /** acc_id 기준 upsert. 이미 있으면 내용·last_seen_at 갱신, cleared_at 은 NULL 로 되돌린다 */
    int upsert(TopisAcc acc);
    /** 아직 열린(cleared_at NULL) 것 중 이번 목록(ids)에 없는 것 → cleared_at = now */
    int markCleared(@Param("ids") Collection<String> ids, @Param("now") OffsetDateTime now);
    int countOpen();
}
