<!-- 사이드 드로어 — 프로토타입 V.drawer: TDY 로고, 사용자/비회원, 로그인·즐겨찾기·루틴·알림 미리보기, 하단 설정 (폭 300, 슬라이드) (FR-08, FR-09, FR-06) -->
<script setup>
import { computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useUiStore } from '@/stores/ui'
import { useAuthStore } from '@/stores/auth'
import { useRoutineStore } from '@/stores/routine'
import { useFavoriteStore } from '@/stores/favorite'
import { useToast } from '@/composables/useToast'
import Icon from '@/components/common/Icon.vue'

const ui = useUiStore()
const auth = useAuthStore()
const routines = useRoutineStore()
const favorites = useFavoriteStore()
const router = useRouter()
const { toast } = useToast()

// 드로어가 열릴 때 루틴 수를 보여주기 위해 한 번 불러온다
watch(
  () => ui.drawerOpen,
  (open) => {
    if (open && auth.isLoggedIn && !routines.loaded) routines.load().catch(() => {})
  },
)

/** 오늘 탑승 구간에 이례상황이 걸린 루틴 수 (Routine.incidents 는 /routines 목록이 함께 준다) */
const incidentRoutineCount = computed(() => (auth.isLoggedIn ? routines.list.filter((r) => r.incidents?.length).length : 0))

const subText = computed(() =>
  auth.isLoggedIn ? `루틴 ${routines.list.length}개 · 즐겨찾기 동기화 중` : '루틴·스케줄러·즐겨찾기·메신저 글쓰기는 로그인 후',
)

function go(path) {
  ui.closeDrawer()
  router.push(path)
}
function logout() {
  auth.logout()
  routines.clear()
  favorites.clear()
  ui.closeDrawer()
  toast('로그아웃했어요')
  router.replace('/')
}
/** 알림 · 위젯 미리보기: 켜진 루틴이 있어야 들어갈 수 있다 */
function previewNotification() {
  if (!auth.isLoggedIn) return go('/login?next=/routines')
  const r = routines.enabledFirst
  if (!r) {
    ui.closeDrawer()
    toast('루틴을 먼저 만들어 주세요')
    router.push('/routines')
    return
  }
  go(`/notification/${r.id}`)
}
</script>

<template>
  <template v-if="ui.drawerOpen">
    <button class="scrim" aria-label="메뉴 닫기" @click="ui.closeDrawer()"></button>
    <div class="drawer">
      <div class="col" style="padding:0 24px 24px;gap:14px;border-bottom:1px solid var(--line2)">
        <div style="display:flex;align-items:baseline;gap:8px">
          <span style="font-size:20px;font-weight:800;color:var(--primary);letter-spacing:-.3px">TDY</span>
          <span style="font-size:13px;font-weight:500;color:var(--sub)">탈때야</span>
        </div>
        <div class="row" style="gap:12px">
          <span style="width:44px;height:44px;border-radius:50%;background:var(--surf2);display:flex;align-items:center;justify-content:center"><Icon name="user" /></span>
          <span class="col" style="gap:2px">
            <span style="font-size:15px;font-weight:700">{{ auth.isLoggedIn ? auth.nickname + '님' : '비회원으로 둘러보는 중' }}</span>
            <span style="font-size:12px;color:var(--sub)">{{ subText }}</span>
          </span>
        </div>
      </div>
      <nav class="nav col" style="padding:12px" aria-label="주요 메뉴">
        <button type="button" @click="go('/')"><Icon name="bus" color="#10294E" :size="22" /><span>홈</span></button>
        <button type="button" @click="go('/map')"><Icon name="locate" /><span>지도 · 주변 정류장</span></button>
        <button v-if="auth.isLoggedIn" type="button" @click="logout"><Icon name="login" /><span>로그아웃</span></button>
        <button v-else type="button" @click="go('/login')"><Icon name="login" /><span>로그인</span></button>
        <button type="button" @click="go('/favorites')"><Icon name="star" :on="false" /><span>즐겨찾기</span></button>
        <button type="button" @click="go('/routines')">
          <Icon name="clock" /><span>내 루틴</span>
          <!-- 오늘 이례상황이 걸린 루틴이 있으면 표시 -->
          <span v-if="incidentRoutineCount" class="badge" :title="`이례상황이 걸린 루틴 ${incidentRoutineCount}개`">이례상황 {{ incidentRoutineCount }}</span>
        </button>
        <button type="button" @click="go('/schedules')"><Icon name="clock" /><span>스케줄러</span><span class="badge" style="background:var(--surf2);color:var(--sub)">시연</span></button>
        <button type="button" @click="previewNotification"><Icon name="bell" color="#10294E" /><span>알림 · 위젯 미리보기</span></button>
      </nav>
      <div style="margin-top:auto;padding:0 24px">
        <button type="button" class="row" style="gap:8px;font-size:14px;font-weight:500;color:var(--body);height:44px" @click="go('/settings')">
          <Icon name="gear" /><span>설정</span>
        </button>
      </div>
    </div>
  </template>
</template>
