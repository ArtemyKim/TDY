package com.tdy.domain.search.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.search.dto.ReverseGeocodeResponse;
import com.tdy.domain.search.dto.SearchResponse;
import com.tdy.domain.search.service.SearchService;

/**
 * 통합 검색·역지오코딩 API (API.md §2, FR-02): GET /api/search?q=&lat=&lng=, GET /api/geocode/reverse?lat&lng
 */
@RestController
public class SearchController {

    private final SearchService searchService;

    public SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping("/api/search")
    public SearchResponse search(@RequestParam String q,
                                 @RequestParam(required = false) Double lat,
                                 @RequestParam(required = false) Double lng) {
        return searchService.search(q, lat, lng);
    }

    @GetMapping("/api/geocode/reverse")
    public ReverseGeocodeResponse reverse(@RequestParam double lat, @RequestParam double lng) {
        return searchService.reverse(lat, lng);
    }
}
