package com.tdy.domain.favorite.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.favorite.dto.Favorite;

/** favorites 매퍼 (XML: mapper/FavoriteMapper.xml). FR-09. */
@Mapper
public interface FavoriteMapper {
    List<Favorite> findByUser(@Param("userId") long userId);
    Favorite findById(@Param("id") long id);
    Favorite findByTarget(@Param("userId") long userId, @Param("targetType") String targetType, @Param("targetId") String targetId);
    Integer maxSortOrder(@Param("userId") long userId);
    int insert(Favorite f);
    int delete(@Param("id") long id, @Param("userId") long userId);
    int updateSortOrder(@Param("id") long id, @Param("userId") long userId, @Param("sortOrder") int sortOrder);
}
