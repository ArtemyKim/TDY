package com.tdy.domain.search.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.search.dto.RecentSearch;
import com.tdy.domain.search.dto.RecentSearchRequest;
import com.tdy.domain.search.mapper.RecentSearchMapper;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/** 최근 검색 서비스 (FR-10, API.md §2). 사용자당 최근 10건만 보관한다. 비회원은 프론트 localStorage. */
@Service
public class RecentSearchService {

    public static final int KEEP = 10;

    private final RecentSearchMapper mapper;

    public RecentSearchService(RecentSearchMapper mapper) {
        this.mapper = mapper;
    }

    public List<RecentSearch> list(long userId) {
        return mapper.findRecent(userId, KEEP);
    }

    @Transactional
    public void add(long userId, RecentSearchRequest req) {
        // 같은 대상을 다시 검색하면 맨 위로 올라오도록 이전 기록을 지우고 새로 넣는다
        if (req.targetId() != null && !req.targetId().isBlank()) {
            mapper.deleteSameTarget(userId, req.targetType(), req.targetId());
        } else if ("PLACE".equals(req.targetType())) {
            mapper.deleteSamePlace(userId, req.name());
        }
        RecentSearch rs = new RecentSearch();
        rs.setUserId(userId);
        rs.setTargetType(req.targetType());
        rs.setTargetId(req.targetId());
        rs.setName(req.name());
        rs.setSub(req.sub());
        rs.setLat(req.lat());
        rs.setLng(req.lng());
        mapper.insert(rs);
        mapper.deleteOverflow(userId, KEEP);
    }

    @Transactional
    public void delete(long userId, long id) {
        if (mapper.delete(id, userId) == 0) throw new BusinessException(ErrorCode.NOT_FOUND, "최근 검색을 찾을 수 없습니다.");
    }

    @Transactional
    public void deleteAll(long userId) {
        mapper.deleteAll(userId);
    }
}
