package com.tdy.domain.schedule.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.schedule.dto.Schedule;
import com.tdy.domain.schedule.dto.ScheduleInput;
import com.tdy.domain.schedule.dto.SchedulePlace;
import com.tdy.domain.schedule.mapper.ScheduleMapper;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 스케줄러 일정 서비스 (API.md §11-1) — 계정별 CRUD.
 * 경로 스냅샷(Itinerary)은 itinerary_json 한 칸에 JSON 으로 담는다 (루틴의 routine_itineraries 와 같은 방식).
 * 모든 조회·수정·삭제는 user_id 로 걸러 남의 일정에 손대지 못하게 한다.
 */
@Service
public class ScheduleService {

    private final ScheduleMapper mapper;
    private final ObjectMapper om;

    public ScheduleService(ScheduleMapper mapper, ObjectMapper om) {
        this.mapper = mapper;
        this.om = om;
    }

    public List<Schedule> list(long userId) {
        List<Schedule> list = mapper.findByUser(userId);
        list.forEach(this::readItinerary);
        return list;
    }

    public Schedule get(long userId, long id) {
        Schedule s = mapper.findOne(userId, id);
        if (s == null) throw new BusinessException(ErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다.");
        readItinerary(s);
        return s;
    }

    @Transactional
    public Schedule create(long userId, ScheduleInput in) {
        // 구글 캘린더에서 같은 일정을 또 가져오면 새로 만들지 않고 기존 것을 돌려준다
        if (in.gcalId() != null && !in.gcalId().isBlank()) {
            Schedule dup = mapper.findByGcalId(userId, in.gcalId());
            if (dup != null) {
                readItinerary(dup);
                return dup;
            }
        }
        Schedule s = new Schedule();
        s.setUserId(userId);
        apply(s, in);
        mapper.insert(s);
        return get(userId, s.getId());
    }

    @Transactional
    public Schedule update(long userId, long id, ScheduleInput in) {
        Schedule s = mapper.findOne(userId, id);
        if (s == null) throw new BusinessException(ErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다.");
        s.setUserId(userId);
        apply(s, in);
        mapper.update(s);
        return get(userId, id);
    }

    @Transactional
    public void delete(long userId, long id) {
        if (mapper.delete(userId, id) == 0) throw new BusinessException(ErrorCode.NOT_FOUND, "일정을 찾을 수 없습니다.");
    }

    /** 입력 → 저장용 필드 (장소·경로는 비어 있을 수 있다) */
    private void apply(Schedule s, ScheduleInput in) {
        SchedulePlace from = in.from();
        SchedulePlace to = in.to();
        s.setTitle(in.title() == null || in.title().isBlank()
                ? (to != null && to.name() != null ? to.name() + " 가기" : "일정")
                : in.title().trim());
        s.setColor(in.color());
        s.setOn(in.on() == null || in.on());
        s.setDate(in.date());
        s.setTime(in.time());
        s.setFromName(from == null ? null : from.name());
        s.setFromLat(from == null ? null : from.lat());
        s.setFromLng(from == null ? null : from.lng());
        s.setToName(to == null ? null : to.name());
        s.setToLat(to == null ? null : to.lat());
        s.setToLng(to == null ? null : to.lng());
        s.setSource(in.source());
        s.setPre(in.pre());
        s.setLead(in.lead() == null ? 5 : in.lead());
        s.setSrc(in.src() == null || in.src().isBlank() ? "직접" : in.src());
        s.setGcalId(in.gcalId() == null || in.gcalId().isBlank() ? null : in.gcalId());
        s.setItinerary(in.itinerary());
        s.setItineraryJson(writeItinerary(in.itinerary()));
    }

    private String writeItinerary(Itinerary it) {
        if (it == null) return null;
        try {
            return om.writeValueAsString(it);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "경로를 저장할 수 없습니다.");
        }
    }

    /** itinerary_json → Itinerary (깨진 스냅샷은 경로 없음으로 둔다) */
    private void readItinerary(Schedule s) {
        if (s.getItineraryJson() == null || s.getItineraryJson().isBlank()) return;
        try {
            s.setItinerary(om.readValue(s.getItineraryJson(), Itinerary.class));
        } catch (Exception e) {
            s.setItinerary(null);
        }
    }
}
