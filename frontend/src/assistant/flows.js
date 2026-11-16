// 챗봇 메뉴 정의 — 첫 화면 대분류 4개, 1단계 대분류 안내 문구·화면 이동, 기능 안내의 화면 이동 버튼 (외부 API 호출 없음)
// 기능 안내 문구 자체는 서버 resources/assistant/faq.json (GET /api/assistant/faq)

/** 첫 화면 대분류 (화면 구성안 Main 보드). screen = 눌렀을 때 열 화면 */
export const CATEGORIES = [
  { id: 'route', title: '경로 찾기', desc: '출발지·도착지로 길찾기', screen: 'category' },
  { id: 'bus', title: '버스·정류장 조회', desc: '도착 시간·좌석·혼잡도', screen: 'busSearch' },
  { id: 'briefing', title: '루틴 브리핑', desc: '내 루틴 오늘 상황', screen: 'category' },
  { id: 'guide', title: '기능 안내', desc: '탈때야 기능 알아보기', screen: 'guide' },
]

/** 대분류 화면 — 아직 챗봇에서 조회하지 않는 대분류는 기존 화면으로 연결 (2-3·3단계에서 이 자리를 채운다) */
export const CATEGORY_SCREENS = {
  route: {
    message: '챗봇에서 출발지·도착지를 고르는 기능은 준비 중이에요. 지금은 길찾기 화면에서 찾아 주세요.',
    actions: [{ label: '길찾기 화면으로', to: '/directions' }],
  },
  briefing: {
    message: '루틴 브리핑은 준비 중이에요. 지금은 내 루틴 화면에서 확인해 주세요.',
    actions: [{ label: '내 루틴으로', to: '/routines' }],
  },
}

/** 기능 안내 상세의 버튼 (faq.json 의 id 기준). to = 화면 이동, action = 챗봇 안 동작. 화면 경로는 프론트 라우터 값이라 서버 파일에 두지 않는다 */
export const FEATURE_ACTIONS = {
  routine: [{ label: '내 루틴으로 이동', to: '/routines' }],
  'seat-prediction': [{ label: '예측 방식 보기', to: '/about/prediction' }],
  incident: [{ label: '오늘 이례상황 보기', action: 'incidents' }], // 화면 이동이 아니라 챗봇 안에서 목록을 보여 준다 (to 대신 action)
  scheduler: [
    { label: '스케줄러로 이동', to: '/schedules' },
    { label: 'Google 캘린더 가져오기', to: '/schedules/sync' },
  ],
  messenger: [], // 정류장을 골라야 열리는 화면이라 바로가기 대신 이용 방법(faq.json howTo)을 보여 준다
}

/** 첫 화면 예시 질문 (누르면 입력한 것과 같게 처리) */
export const EXAMPLES = ['오늘 광화문에 집회 있어?', '오늘 출근길 상황 알려줘']
