package com.tdy.domain.search.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.search.dto.RecentSearch;

/** recent_searches 매퍼 (XML: mapper/RecentSearchMapper.xml). FR-10. 최근 10건만 유지. */
@Mapper
public interface RecentSearchMapper {
    List<RecentSearch> findRecent(@Param("userId") long userId, @Param("limit") int limit);
    int insert(RecentSearch rs);
    /** 같은 대상의 이전 기록 삭제 (중복 방지). PLACE 는 이름+좌표로 비교 */
    int deleteSameTarget(@Param("userId") long userId, @Param("targetType") String targetType, @Param("targetId") String targetId);
    int deleteSamePlace(@Param("userId") long userId, @Param("name") String name);
    /** 최근 keep 건을 제외하고 삭제 */
    int deleteOverflow(@Param("userId") long userId, @Param("keep") int keep);
    int delete(@Param("id") long id, @Param("userId") long userId);
    int deleteAll(@Param("userId") long userId);
}
