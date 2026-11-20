package com.tdy.domain.notification.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** fcm_tokens 매퍼 — 안드로이드 앱 푸시 토큰 (XML: mapper/FcmTokenMapper.xml). */
@Mapper
public interface FcmTokenMapper {
    List<String> findTokensByUser(@Param("userId") long userId);
    int upsert(@Param("userId") long userId, @Param("token") String token);
    int deleteByToken(@Param("token") String token);
    int deleteByUserAndToken(@Param("userId") long userId, @Param("token") String token);
}
