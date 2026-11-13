package com.tdy.domain.auth.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.auth.dto.PasswordResetToken;

/**
 * 비밀번호 재설정 토큰 매퍼 (XML: mapper/AuthMapper.xml). FR-08.
 */
@Mapper
public interface AuthMapper {
    int insertResetToken(PasswordResetToken token);
    PasswordResetToken findResetToken(@Param("token") String token);
    int markTokenUsed(@Param("id") long id);
}
