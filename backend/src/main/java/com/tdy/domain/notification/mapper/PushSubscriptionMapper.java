package com.tdy.domain.notification.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.notification.dto.PushSubscription;

/** push_subscriptions 매퍼 (XML: mapper/PushSubscriptionMapper.xml). */
@Mapper
public interface PushSubscriptionMapper {
    List<PushSubscription> findByUser(@Param("userId") long userId);
    int upsert(PushSubscription s);
    int deleteByEndpoint(@Param("endpoint") String endpoint);
    int deleteByUserAndEndpoint(@Param("userId") long userId, @Param("endpoint") String endpoint);
}
