// 라우터 — DESIGN.md §3 화면→라우트 표. requiresAuth 화면은 비회원이면 토스트 후 /login?next= 로 (FR-08, DESIGN.md §4)
import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useToastStore } from '@/stores/toast'

const routes = [
  // PC 웹: 첫 화면은 왼쪽 패널 검색 (네이버 지도 PC 처럼). 지도는 App.vue 스테이지에 항상 떠 있다
  { path: '/', name: 'home', component: () => import('@/views/web/WebSearchPanel.vue') },
  { path: '/directions', name: 'directions', component: () => import('@/views/web/WebDirectionsPanel.vue') },
  { path: '/map', name: 'map', component: () => import('@/views/MapView.vue'), meta: { stage: true } },
  // 폰은 홈(/)이 지도라 검색 화면이 따로 필요하다 — 지도 위 검색바가 여기로 온다. PC 에서는 / 와 같은 패널 검색
  { path: '/search', name: 'search', component: () => import('@/views/web/WebSearchPanel.vue') },
  { path: '/place', name: 'place', component: () => import('@/views/PlaceView.vue'), meta: { stage: true } },
  { path: '/transit', name: 'transit', component: () => import('@/views/TransitRoutesView.vue') },
  { path: '/transit/map/:index', name: 'transit-map', component: () => import('@/views/TransitMapView.vue'), meta: { stage: true } },
  { path: '/transit/incident/:id', name: 'incident-map', component: () => import('@/views/IncidentMapView.vue'), meta: { stage: true } },
  { path: '/stops/:id', name: 'stop', component: () => import('@/views/StopDetailView.vue') },
  { path: '/stations/:id', name: 'station', component: () => import('@/views/StationDetailView.vue') },
  { path: '/routes/:id', name: 'route', component: () => import('@/views/RouteDetailView.vue') },
  { path: '/routes/:id/map', name: 'routeMap', component: () => import('@/views/RouteMapView.vue'), meta: { stage: true } },
  // 주변 모드(/chat): 100m 안의 정류장들, 정류장 모드(/chat/:stopId): 검색·지도의 게시판 아이콘으로 진입
  { path: '/chat', name: 'chatNear', component: () => import('@/views/MessengerView.vue') },
  { path: '/chat/:stopId', name: 'chat', component: () => import('@/views/MessengerView.vue') },
  { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue') },
  { path: '/signup', name: 'signup', component: () => import('@/views/SignupView.vue') },
  { path: '/reset', name: 'reset', component: () => import('@/views/ResetView.vue') },
  { path: '/settings', name: 'settings', component: () => import('@/views/SettingsView.vue') },
  { path: '/about/prediction', name: 'howpred', component: () => import('@/views/HowPredictView.vue') },
  { path: '/favorites', name: 'favorites', component: () => import('@/views/FavoritesView.vue'), meta: { requiresAuth: true } },
  { path: '/routines', name: 'routines', component: () => import('@/views/RoutinesView.vue'), meta: { requiresAuth: true } },
  { path: '/routines/new', name: 'routine-new', component: () => import('@/views/RoutineEditView.vue'), meta: { requiresAuth: true } },
  { path: '/routines/:id', name: 'routine-edit', component: () => import('@/views/RoutineEditView.vue'), meta: { requiresAuth: true } },
  // 스케줄러 (시연용, 일정은 브라우저 저장) — 루틴·즐겨찾기처럼 로그인한 사용자만
  { path: '/schedules', name: 'schedules', component: () => import('@/views/SchedulesView.vue'), meta: { requiresAuth: true } },
  { path: '/schedules/new', name: 'schedule-new', component: () => import('@/views/ScheduleEditView.vue'), meta: { requiresAuth: true } },
  { path: '/schedules/sync', name: 'schedule-sync', component: () => import('@/views/ScheduleSyncView.vue'), meta: { requiresAuth: true } },
  { path: '/schedules/:id', name: 'schedule-edit', component: () => import('@/views/ScheduleEditView.vue'), meta: { requiresAuth: true } },
  { path: '/schedules/:id/map', name: 'schedule-map', component: () => import('@/views/ScheduleMapView.vue'), meta: { stage: true, requiresAuth: true } },
  { path: '/notification/:routineId', name: 'notification', component: () => import('@/views/NotificationView.vue'), meta: { requiresAuth: true } },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 }),
})

// 로그인 필요한 화면 가드: 토스트 "로그인이 필요해요" → 로그인 후 next 로 복귀
router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    useToastStore().show('로그인이 필요해요')
    return { name: 'login', query: { next: to.fullPath } }
  }
  return true
})

export default router
