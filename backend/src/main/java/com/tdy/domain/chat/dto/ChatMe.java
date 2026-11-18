package com.tdy.domain.chat.dto;

import java.time.OffsetDateTime;

/**
 * GET /chat/me 🔒 — 내 참여 상태 (API.md §12).
 *
 * **신뢰도 점수는 내려주지 않는다.** 규칙상 사용자에게 숫자는 보이지 않고, 구간(band)이 정하는
 * 기능 제한과 글 표시 방식만 보여 준다.
 *
 * @param band          신뢰도 구간
 * @param freePostsLeft 오늘 더 쓸 수 있는 자유글 수 (null = 제한 없음, 0 = 오늘은 칩 제보만)
 * @param writeBlockUntil 도배 제재로 글쓰기가 막힌 시각까지 (null = 안 막힘)
 * @param adFree        광고 제거 적용 중인가
 * @param adFreeNeed    광고 제거까지 더 받아야 하는 👍 수 (적용 중이면 0)
 * @param likes7d       최근 7일 동안 정보성 제보로 받은 👍 (서로 주고받은 것 제외)
 * @param likes30d      최근 30일 동안 받은 👍 (같은 기준)
 * @param weekPosts     이번 주(월요일부터) 올린 제보 수
 * @param weekHelped    이번 주 받은 👍 수 = 도움이 된 사람 수
 */
public record ChatMe(ChatBand band, Integer freePostsLeft, OffsetDateTime writeBlockUntil,
                     boolean adFree, int adFreeNeed, int likes7d, int likes30d,
                     int weekPosts, int weekHelped) {
}
