package com.tdy.domain.chat.mapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatNickname;

/** chat_messages / chat_nicknames 매퍼 (XML: mapper/ChatMapper.xml). 익명 메신저 (API.md §12). */
@Mapper
public interface ChatMapper {
    /** since 이후 글, 최신순 limit 건. stopId·stopIds 가 모두 null 이면 전체, stopIds 는 주변 정류장 묶음(전체 탭) */
    List<ChatMessage> findRecent(@Param("stopId") String stopId, @Param("stopIds") List<String> stopIds,
                                 @Param("since") OffsetDateTime since, @Param("limit") int limit);
    List<ActiveChatStop> findActiveStops(@Param("since") OffsetDateTime since);
    int insert(ChatMessage m);
    int deleteBefore(@Param("before") OffsetDateTime before);

    ChatNickname findNickname(@Param("userId") long userId, @Param("stopId") String stopId, @Param("date") LocalDate date);
    /** 이미 있으면 무시 (동시 요청 대비) */
    int insertNickname(ChatNickname n);
    int deleteNicknamesBefore(@Param("before") LocalDate before);
}
