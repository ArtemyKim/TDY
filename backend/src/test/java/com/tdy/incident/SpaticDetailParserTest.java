package com.tdy.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.source.SpaticDetailParser;
import com.tdy.domain.incident.source.SpaticDetailParser.Item;
import com.tdy.domain.incident.source.SpaticDetailParser.Post;
import com.tdy.domain.incident.source.SpaticProtestSource;
import com.tdy.domain.search.dto.Place;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.PoiClient;
import com.tdy.infra.external.WalkRouteClient;
import com.tdy.domain.route.dto.PathPoint;

/**
 * SPATIC 파서·변환 테스트 — 2026-11-07/08/09 실제 페이지를 저장한 픽스처(src/test/resources/spatic/)로 검증.
 * 네트워크는 쓰지 않는다. 좌표는 가짜 PoiClient(지명 해시 → 서울 안 좌표)로 대신한다.
 */
class SpaticDetailParserTest {

    private static Document fixture(String name) throws Exception {
        try (InputStream in = SpaticDetailParserTest.class.getResourceAsStream("/spatic/" + name)) {
            assertNotNull(in, "픽스처 없음: " + name);
            return Jsoup.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void 목록_페이지에서_행사및집회_글을_찾는다() throws Exception {
        List<SpaticDetailParser.ListRow> rows = SpaticDetailParser.parseList(fixture("assem_list.html"));
        assertEquals(10, rows.size());
        assertEquals(2318, rows.get(0).mgrSeq());
        assertTrue(SpaticDetailParser.isTargetTitle(rows.get(0).title()));
        assertTrue(!SpaticDetailParser.isTargetTitle(rows.get(1).title())); // 서울시내도로공사
        assertEquals("2026-11-09", rows.get(0).date());
    }

    @Test
    void 제목_날짜와_다음글_링크() throws Exception {
        Document d = fixture("detail_2313_1107.html");
        Post p = SpaticDetailParser.parse(d, 2313);
        assertEquals("11월 07일 (토) 행사 및 집회", p.title());
        assertEquals(LocalDate.of(2026, 11, 7), p.date());
        assertEquals(2314, SpaticProtestSource.nextSeq(d));                 // 다음글 = 더 새 글
        assertNull(SpaticProtestSource.nextSeq(fixture("detail_2318_1109.html"))); // 최신 글은 다음글 없음
    }

    @Test
    void 집회_표_rowspan과_사전집회_하위표() throws Exception {
        Post p = SpaticDetailParser.parse(fixture("detail_2313_1107.html"), 2313);
        List<Item> protests = p.items().stream().filter(i -> i.kind().equals("PROTEST")).toList();
        List<Item> events = p.items().stream().filter(i -> i.kind().equals("EVENT")).toList();
        assertEquals(13, protests.size()); // 본 집회 8 + 사전 집회 5
        assertEquals(2, events.size());    // 마라톤 코스, 육의전 통제구간

        Item first = protests.stream().filter(i -> i.seqLabel().equals("1")).findFirst().orElseThrow();
        assertEquals("15:00", first.start());
        assertEquals("17:00", first.end());
        assertEquals(List.of("서울시의회", "숭례문"), first.placeNodes());   // "A∼B" 구간
        assertEquals("편도全차로", first.lanes());
        assertEquals(3, first.marches().size());                           // ※①②③행진
        assertEquals(List.of("서울시의회", "세종대로사거리", "광화문교차로", "경복궁역", "신교교차로"), first.marches().get(0).nodes());

        Item pre2 = protests.stream().filter(i -> i.seqLabel().equals("1-②")).findFirst().orElseThrow();
        assertEquals("13:00", pre2.start());
        assertEquals(List.of("고용노동청 앞"), pre2.placeNodes());          // 행진이 있으면 "→대한문" 은 장소에서 제외
        assertEquals("14:00", pre2.marches().get(0).departHHmm());          // "(14:00出, 1.1km, 2개차로)"

        Item seq7 = protests.stream().filter(i -> i.seqLabel().equals("7")).findFirst().orElseThrow();
        assertEquals("17:30", seq7.marches().get(0).departHHmm());

        Item marathon = events.get(0);
        assertEquals("07:30", marathon.start());  // 통제시간 07:30~10:00 이 일시(07:30~11:50)보다 우선
        assertEquals("10:00", marathon.end());
        assertEquals("여의도공원6문", marathon.placeNodes().get(0));
        assertEquals(12, marathon.placeNodes().size()); // 두 줄로 나뉜 코스를 이어 붙임

        Item festival = events.get(1);
        assertEquals("05:00", festival.start());  // 통제일시 05:00~20:00
        assertEquals(List.of("청계북로 청계2가교차로", "광교교차로"), festival.placeNodes());
    }

    @Test
    void 연번_rowspan_행과_행진_출발시각() throws Exception {
        Post p = SpaticDetailParser.parse(fixture("detail_2318_1109.html"), 2318);
        List<Item> protests = p.items().stream().filter(i -> i.kind().equals("PROTEST")).toList();
        assertEquals(4, protests.size()); // 1, 2~4(3행)
        // 연번 "2~4" 로 합쳐진 3행은 2, 3, 4 로 나뉜다
        assertEquals("1", protests.get(0).seqLabel());
        assertEquals("2", protests.get(1).seqLabel());
        assertEquals("3", protests.get(2).seqLabel());
        assertEquals("4", protests.get(3).seqLabel());
        assertEquals("15:30", protests.get(2).start());
        assertEquals(List.of("서초구 더베이스빌딩 앞"), protests.get(2).placeNodes());
        assertEquals(List.of("의사당역2出앞"), protests.get(0).placeNodes());
        assertEquals("12:30", protests.get(0).marches().get(0).departHHmm());
        assertEquals("사랑채 동측 건너편", protests.get(0).marches().get(0).nodes().get(7));

        List<Item> events = p.items().stream().filter(i -> i.kind().equals("EVENT")).toList();
        assertEquals(2, events.size());
        assertEquals("08:30", events.get(0).start()); // ㅁ 당제 -통제일시
        assertEquals(List.of("남이장군사당", "용문새마을금고"), events.get(0).placeNodes()); // "A(…)~B구간"
        assertEquals("11:30", events.get(1).start()); // ㅁ 장군출진: 11:30~13:00 다음 줄 경로
        assertEquals(8, events.get(1).placeNodes().size());
    }

    @Test
    void 행사_여러_통제구간은_각각_항목() throws Exception {
        Post p = SpaticDetailParser.parse(fixture("detail_2315_1108.html"), 2315);
        List<Item> events = p.items().stream().filter(i -> i.kind().equals("EVENT")).toList();
        // 자유민주마라톤 코스 1 + 쉬엄쉬엄모닝(코스, 통제) 2 + 올림픽데이런 통제 4줄
        assertEquals(7, events.size());
        assertEquals("06:30", events.get(0).start()); // 통제시간 06:30~10:00
        assertEquals("05:00", events.get(1).start()); // "(교통통제: 05:00~10:00)" 인라인
        assertEquals(List.of("올림픽로 몽촌토성역", "성내유수지삼거리"), events.get(3).placeNodes());
        assertEquals(List.of("위례성대로 올림픽공원사거리", "몽촌토성역"), events.get(6).placeNodes());
    }

    @Test
    void 일시_줄의_괄호_통제시간과_하이픈_경유지() throws Exception {
        Post p = SpaticDetailParser.parse(fixture("detail_2345_1115.html"), 2345);
        assertEquals(LocalDate.of(2026, 11, 15), p.date());
        List<Item> events = p.items().stream().filter(i -> i.kind().equals("EVENT")).toList();
        assertEquals(3, events.size()); // 런 앤 에스프레소 코스 1 + MBN 서울마라톤 코스 2
        // "-일시: … 07:00~12:00(통제: 07:20~09:00)" → 통제 시간이 우선
        assertEquals("07:20", events.get(0).start());
        assertEquals("09:00", events.get(0).end());
        // "평화의공원 입구~월드컵경기장 교차로-구룡사거리" → 하이픈도 경유지 구분
        assertEquals(List.of("평화의공원 입구", "월드컵경기장 교차로", "구룡사거리"), events.get(0).placeNodes());
        // "… 06:00~14:00 (출발: 07:30) / 교통통제 : 04:00~11:05"
        assertEquals("04:00", events.get(1).start());
        assertEquals("11:05", events.get(1).end());
        assertEquals(13, events.get(1).placeNodes().size()); // 광화문광장 … 잠실종합운동장동문
        assertEquals(2, p.items().stream().filter(i -> i.kind().equals("PROTEST")).count());
    }

    @Test
    void 긴_코스는_끝_구간을_버리지_않고_엉뚱한_좌표만_뺀다() {
        // 서쪽 → 동쪽으로 3km 씩 가는 6개 지점(전체 15km) 사이에, 30km 넘게 떨어진 좌표(서울 근방 범위 안) 하나가 끼어 있다
        java.util.Map<String, double[]> at = java.util.Map.of(
                "지점A", new double[] {37.57, 126.90}, "지점B", new double[] {37.57, 126.934}, "지점C", new double[] {37.57, 126.968},
                "엉뚱한곳", new double[] {37.40, 127.28},
                "지점D", new double[] {37.57, 127.002}, "지점E", new double[] {37.57, 127.036}, "지점F", new double[] {37.57, 127.07});
        PoiClient poi = (kw, lat, lng) -> at.containsKey(kw) ? List.of(new Place(kw, "", at.get(kw)[0], at.get(kw)[1])) : List.of();
        SpaticProtestSource src = new SpaticProtestSource(new TdyProperties(), poi, wps -> List.of(), mock(IncidentMapper.class));
        List<String> nodes = List.of("지점A", "지점B", "지점C", "엉뚱한곳", "지점D", "지점E", "지점F");
        Item course = new Item("EVENT", "긴 코스", "07:00", "11:00", "긴 코스 · 코스: A→F", nodes, null, List.of());
        List<Incident> out = src.toIncidents(new Post(1, "테스트", LocalDate.of(2026, 11, 15), List.of(course)), LocalDate.of(2026, 11, 15));
        assertEquals(1, out.size());
        List<PathPoint> pts = out.get(0).getGeometry().getPoints();
        assertEquals(6, pts.size());                        // 엉뚱한 좌표만 빠지고
        assertEquals(126.90, pts.get(0).getLng(), 1e-9);    // 첫 지점과
        assertEquals(127.07, pts.get(5).getLng(), 1e-9);    // 15km 떨어진 끝 지점이 모두 남는다 (예전엔 중앙에서 8km 넘는 양 끝이 잘렸다)
    }

    @Test
    void 도보_경로를_못_받으면_직선과_기본_반경() throws Exception {
        PoiClient poi = (kw, lat, lng) -> { int h = Math.abs(kw.hashCode()); return List.of(new Place(kw, "", 37.55 + (h % 400) / 10000.0, 126.95 + (h / 400 % 600) / 10000.0)); };
        WalkRouteClient noWalk = wps -> List.of(); // 키 없음(Mock)
        SpaticProtestSource src = new SpaticProtestSource(new TdyProperties(), poi, noWalk, mock(IncidentMapper.class));
        Post p = SpaticDetailParser.parse(fixture("detail_2318_1109.html"), 2318);
        Incident march = src.toIncidents(p, p.date()).get(1);
        assertEquals("LINE", march.getGeomType());
        assertEquals(8, march.getGeometry().getPoints().size());
        assertEquals(300, march.getRadiusM()); // 직선으로 이은 선은 지점 반경 — 행진 메모 "1개차로" = n차선 통제 300m
    }

    @Test
    void POI_검색어_정리() {
        assertEquals("의사당역2번출구", SpaticDetailParser.searchable("의사당역2出앞"));
        assertEquals("청와대 사랑채", SpaticDetailParser.searchable("청와대 사랑채 동측 건너편"));
        assertEquals("효자파출소", SpaticDetailParser.searchable("舊효자파출소 앞"));
        assertEquals("서울역광장", SpaticDetailParser.searchable("서울역광장內"));
        assertEquals("고용노동청", SpaticDetailParser.searchable("고용노동청 앞(3개차로)"));
    }

    @Test
    void Incident_변환_POINT_LINE_행진() throws Exception {
        PoiClient poi = (kw, lat, lng) -> {
            int h = Math.abs(kw.hashCode());
            return List.of(new Place(kw, "", 37.55 + (h % 400) / 10000.0, 126.95 + (h / 400 % 600) / 10000.0)); // 서울 중심 4km 안
        };
        IncidentMapper mapper = mock(IncidentMapper.class);
        // 예전 형식(날짜 6자리)·저장 파일용 임시 번호(9000000대)는 글 번호로 치지 않는다
        when(mapper.findSourceRefsBySource(anyString())).thenReturn(List.of("spatic-2313-1", "spatic-2315-2-m1", "spatic-261109-01", "spatic-9020771-1"));
        // 가짜 도보 경로: 경유지 사이마다 중간점을 하나씩 끼워 "도로를 따라간 선" 흉내 (경유지보다 점이 많아짐)
        WalkRouteClient walk = wps -> {
            java.util.List<PathPoint> out = new java.util.ArrayList<>();
            for (int i = 0; i < wps.size(); i++) {
                out.add(wps.get(i));
                if (i + 1 < wps.size()) out.add(new PathPoint((wps.get(i).getLat() + wps.get(i + 1).getLat()) / 2 + 0.0003, (wps.get(i).getLng() + wps.get(i + 1).getLng()) / 2));
            }
            return out;
        };
        SpaticProtestSource src = new SpaticProtestSource(new TdyProperties(), poi, walk, mapper);
        assertEquals(2315, src.lastKnownSeq());

        Post p = SpaticDetailParser.parse(fixture("detail_2318_1109.html"), 2318);
        List<Incident> out = src.toIncidents(p, p.date());
        // 집회 4 + 행진 2 + 행사 2
        assertEquals(8, out.size());
        Incident protest1 = out.get(0);
        assertEquals("PROTEST", protest1.getKind());
        assertEquals("POINT", protest1.getGeomType());
        assertEquals("spatic-2318-1", protest1.getSourceRef());
        assertTrue(protest1.getStartsAt().contains("T11:00"));
        assertTrue(protest1.getEndsAt().contains("T15:30"));
        assertEquals("1개차로 통제 신고", protest1.getDetourText());
        // 분류: 집회 지점은 행진 아님 · "(1개차로)" → n차선 통제
        assertFalse(protest1.isMarch());
        assertEquals(Incident.CONTROL_PARTIAL, protest1.getControlLevel());

        Incident march = out.get(1);
        assertEquals("LINE", march.getGeomType());
        assertEquals("spatic-2318-1-m1", march.getSourceRef());
        assertTrue(march.getStartsAt().contains("T12:30")); // 12:30出
        assertTrue(march.getTitle().startsWith("행진 의사당역"));
        assertEquals(15, march.getGeometry().getPoints().size()); // 경유지 8 + 도보 경로 중간점 7 = 도로를 따라간 선
        assertEquals(150, march.getRadiusM());                      // 도로를 따라간 선 · n차선 통제(1개차로) = spatic-line-radius-m.partial
        assertEquals(300, protest1.getRadiusM());                   // 지점 · n차선 통제(1개차로) = spatic-point-radius-m.partial
        assertTrue(march.isMarch());

        Incident control = out.stream().filter(i -> i.getKind().equals("CONTROL")).findFirst().orElseThrow();
        assertEquals("LINE", control.getGeomType());
        assertEquals("제44회 남이장군사당제 (통제구간)", control.getTitle());
        assertFalse(control.isMarch());
        Incident course = out.stream().filter(i -> i.getKind().equals("EVENT")).findFirst().orElseThrow();
        assertEquals("제44회 남이장군사당제 (코스)", course.getTitle());
        assertTrue(course.isMarch()); // 행사 코스 = 움직이는 행렬
        // 차로 표기 없는 행사 통제구간·코스 = 전면통제 → 도로를 따라간 선 250m
        assertEquals(Incident.CONTROL_FULL, control.getControlLevel());
        assertEquals(250, control.getRadiusM());
        // 모든 SPATIC 이례상황은 통제 수준이 채워진다
        assertTrue(out.stream().allMatch(i -> i.getControlLevel() != null));
        assertEquals("MEDIUM", course.getConfidence());
        assertEquals("SPATIC", course.getSource());
    }

    @Test
    void 통제_수준_분류() {
        // 차로 메모 → 수준
        assertEquals(Incident.CONTROL_NONE, SpaticProtestSource.controlLevelOf((String) null));
        assertEquals(Incident.CONTROL_PARTIAL, SpaticProtestSource.controlLevelOf("1개차로"));
        assertEquals(Incident.CONTROL_PARTIAL, SpaticProtestSource.controlLevelOf("하위2개차로"));
        assertEquals(Incident.CONTROL_FULL, SpaticProtestSource.controlLevelOf("편도全차로")); // 한 방향 전부 = 전면통제로 본다
        assertEquals(Incident.CONTROL_FULL, SpaticProtestSource.controlLevelOf("전 차로"));

        // 집회: 차로 메모가 없으면(인도 집회) 통제 없음, 구간이어도 메모대로
        assertEquals(Incident.CONTROL_NONE, SpaticProtestSource.controlLevelOf(
                new Item("PROTEST", "1", "11:00", "15:00", "동화면세점 앞(인도)", List.of("동화면세점 앞"), null, List.of())));
        assertEquals(Incident.CONTROL_FULL, SpaticProtestSource.controlLevelOf(
                new Item("PROTEST", "2", "11:00", "15:00", "서울시의회∼숭례문(편도全차로)", List.of("서울시의회", "숭례문"), "편도全차로", List.of())));
        // 행사: 차로 표기 없는 코스·통제구간은 전면통제, 차로 표기가 있으면 그대로, 장소만 있으면 통제 없음
        assertEquals(Incident.CONTROL_FULL, SpaticProtestSource.controlLevelOf(
                new Item("EVENT", "마라톤", "07:00", "11:00", "마라톤 · 코스: A→B", List.of("A", "B"), null, List.of())));
        assertEquals(Incident.CONTROL_PARTIAL, SpaticProtestSource.controlLevelOf(
                new Item("EVENT", "축제", "07:00", "11:00", "축제 · 통제구간: A→B(하위 2개차로)", List.of("A", "B"), "하위2개차로", List.of())));
        assertEquals(Incident.CONTROL_NONE, SpaticProtestSource.controlLevelOf(
                new Item("EVENT", "음악회", "19:00", "21:00", "음악회 · 서울광장", List.of("서울광장"), null, List.of())));
        assertEquals(Incident.CONTROL_FULL, SpaticProtestSource.controlLevelOf(
                new Item("PROTEST", "3", "11:00", "15:00", "세종대로 전면 통제", List.of("세종대로"), null, List.of())));
    }
}
