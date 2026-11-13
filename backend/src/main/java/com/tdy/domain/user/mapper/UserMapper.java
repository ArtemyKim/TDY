package com.tdy.domain.user.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.user.dto.User;

/**
 * users 테이블 MyBatis 매퍼 (XML: mapper/UserMapper.xml). FR-08, NFR-07.
 */
@Mapper
public interface UserMapper {
    User findById(@Param("id") long id);
    User findByLoginId(@Param("loginId") String loginId);
    int insert(User user);          // useGeneratedKeys 로 id 채워짐
    int updateNickname(@Param("id") long id, @Param("nickname") String nickname);
    int updatePassword(@Param("id") long id, @Param("passwordHash") String passwordHash);
    /** 알림 설정 4개를 통째로 갱신 (부분 갱신은 서비스에서 기존 값과 합친 뒤 호출) */
    int updateSettings(User user);
    int deleteById(@Param("id") long id);   // ON DELETE CASCADE 로 루틴·즐겨찾기·구독·최근검색·닉네임도 함께 삭제
}
